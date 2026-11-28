package app.blyric

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.blyric.lyrics.Lyrics
import app.blyric.lyrics.LyricsRepository
import app.blyric.lyrics.Romanizer
import app.blyric.lyrics.Scripts
import app.blyric.lyrics.SourcedLyrics
import app.blyric.lyrics.SyncLevel
import app.blyric.lyrics.TrackInfo
import app.blyric.media.AlbumArt
import app.blyric.media.NowPlaying
import app.blyric.media.NowPlayingTracker
import app.blyric.ui.AlbumPalette
import app.blyric.ui.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

sealed interface LyricsUi {
    data object Idle : LyricsUi
    data object Loading : LyricsUi
    data object NotFound : LyricsUi

    /** [sources] terurut sesuai prioritas; [index] = sumber yang sedang ditampilkan. */
    data class Ready(val sources: List<SourcedLyrics>, val index: Int) : LyricsUi {
        val current: SourcedLyrics get() = sources[index]
        val lyrics: Lyrics get() = current.lyrics
    }
}

class LyricsViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = LyricsRepository(app)

    val nowPlaying: StateFlow<NowPlaying?> = NowPlayingTracker.state

    private val _ui = MutableStateFlow<LyricsUi>(LyricsUi.Idle)
    val ui: StateFlow<LyricsUi> = _ui.asStateFlow()

    private val _palette = MutableStateFlow(AlbumPalette.Default)

    /** Warna gradasi latar, diturunkan dari sampul album lagu yang sedang diputar. */
    val palette: StateFlow<Palette> = _palette.asStateFlow()

    // Status lagu yang sedang ditangani (semua diakses dari thread utama).
    private var currentTrack: TrackInfo? = null
    private var sources: List<SourcedLyrics> = emptyList()
    private var userPick: String? = null
    private var streamDone = false
    private val romanTried = HashSet<String>()
    private val romanized = HashMap<String, Lyrics>() // providerId -> lirik yang sudah diromanisasi

    init {
        // Lirik: muat ulang hanya saat lagu berganti (bukan tiap update posisi).
        viewModelScope.launch {
            NowPlayingTracker.state
                .map { np -> np?.track?.let { it.title to it.artist } }
                .distinctUntilChanged()
                .collectLatest { key ->
                    val track = NowPlayingTracker.state.value?.track
                    currentTrack = track
                    sources = emptyList()
                    userPick = null
                    streamDone = false
                    romanTried.clear()
                    romanized.clear()
                    if (key == null || track == null) {
                        _ui.value = LyricsUi.Idle
                        return@collectLatest
                    }
                    _ui.value = LyricsUi.Loading
                    repo.stream(track).collect { list -> onSources(list) }
                    streamDone = true
                    if (sources.isEmpty()) {
                        _ui.value = LyricsUi.NotFound
                    } else {
                        repo.save(track, sources)
                    }
                }
        }

        // Warna latar: ikuti sampul album.
        viewModelScope.launch {
            NowPlayingTracker.state
                .map { np -> np?.let { "${it.track.title}|${it.track.artist}|${artKey(it)}" } }
                .distinctUntilChanged()
                .collectLatest { key ->
                    val np = NowPlayingTracker.state.value
                    if (key == null || np == null) {
                        _palette.value = AlbumPalette.Default
                        return@collectLatest
                    }
                    val p = try {
                        AlbumArt.palette(app, np)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    _palette.value = p ?: AlbumPalette.Default
                }
        }

        // Romanisasi dinyalakan di Pengaturan -> proses sumber yang sedang tampil.
        viewModelScope.launch {
            Prefs.romanize.collect { ensureRomanized() }
        }
    }

    private fun artKey(np: NowPlaying): String? =
        np.artUri ?: np.artBitmap?.let { "bmp${it.generationId}" }

    /** Pindah ke sumber berikutnya (+1) atau sebelumnya (-1), melingkar. */
    fun cycleSource(delta: Int) {
        val ready = _ui.value as? LyricsUi.Ready ?: return
        val n = ready.sources.size
        if (n < 2) return
        val next = ((ready.index + delta) % n + n) % n
        userPick = ready.sources[next].providerId
        _ui.value = ready.copy(index = next)
        ensureRomanized()
    }

    private fun onSources(incoming: List<SourcedLyrics>) {
        // Pertahankan romanisasi yang sudah selesai (stream mengirim ulang versi tanpa romanisasi).
        val list = incoming.map { s -> romanized[s.providerId]?.let { s.copy(lyrics = it) } ?: s }
        sources = list
        val picked = userPick?.let { id -> list.indexOfFirst { it.providerId == id } }?.takeIf { it >= 0 }
        _ui.value = LyricsUi.Ready(list, picked ?: bestIndex(list))
        ensureRomanized()
    }

    /** Otomatis: sinkron per kata > per baris > tanpa sinkron; seri -> sumber berprioritas lebih tinggi. */
    private fun bestIndex(list: List<SourcedLyrics>): Int {
        fun rank(s: SyncLevel) = when (s) {
            SyncLevel.WORD -> 2
            SyncLevel.LINE -> 1
            SyncLevel.UNSYNCED -> 0
        }
        var best = 0
        for (i in 1 until list.size) {
            if (rank(list[i].lyrics.sync) > rank(list[best].lyrics.sync)) best = i
        }
        return best
    }

    private fun ensureRomanized() {
        if (!Prefs.romanize.value) return
        val track = currentTrack ?: return
        val ready = _ui.value as? LyricsUi.Ready ?: return
        val src = ready.current
        if (src.lyrics.lines.none { it.roman == null && Scripts.needsRomanization(it.text) }) return
        if (!romanTried.add("${track.artist}|${track.title}|${src.providerId}")) return

        viewModelScope.launch {
            val updated = try {
                Romanizer.annotate(src.lyrics)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@launch
            }
            if (currentTrack != track) return@launch // lagu sudah berganti
            romanized[src.providerId] = updated
            val i = sources.indexOfFirst { it.providerId == src.providerId }
            if (i < 0) return@launch
            val newSources = sources.toMutableList()
            newSources[i] = newSources[i].copy(lyrics = updated)
            sources = newSources

            val shownId = (_ui.value as? LyricsUi.Ready)?.current?.providerId ?: src.providerId
            val idx = newSources.indexOfFirst { it.providerId == shownId }.coerceAtLeast(0)
            _ui.value = LyricsUi.Ready(newSources, idx)
            if (streamDone) repo.save(track, newSources)
        }
    }
}
