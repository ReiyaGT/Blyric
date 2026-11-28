package app.blyric.lyrics

import android.content.Context
import app.blyric.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Menanyakan SEMUA sumber lirik secara paralel. Urutan di daftar ini = prioritas (dan urutan saat
 * berpindah sumber dengan tombol < >).
 */
class LyricsRepository(context: Context) {
    private val cache = LyricsCache(File(context.cacheDir, "lyrics"))

    private val providers: List<LyricsProvider> = listOf(
        BetterLyricsProvider(BuildConfig.LYRICS_API_BASE),
        UnisonProvider(),
        LrclibProvider(),
        QQMusicProvider(),
        KuGouProvider(),
        NetEaseProvider(),
        BiniLyricsProvider(),
        YouTubeMusicProvider(),
    )
    private val order: Map<String, Int> = providers.mapIndexed { i, p -> p.id to i }.toMap()

    /**
     * Mengalirkan daftar sumber yang ditemukan, bertambah seiring tiap sumber selesai (selalu terurut
     * sesuai prioritas). Selesai setelah semua sumber menjawab atau kena timeout.
     */
    fun stream(track: TrackInfo): Flow<List<SourcedLyrics>> = channelFlow {
        val cached = cache.get(track)
        if (cached != null) {
            send(cached)
            return@channelFlow
        }

        val title = TrackNormalizer.title(track.title)
        val artists = TrackNormalizer.artistCandidates(track.artist)
        val found = mutableListOf<SourcedLyrics>()
        val lock = Mutex()

        coroutineScope {
            for (p in providers) {
                launch {
                    val result = withTimeoutOrNull(PROVIDER_TIMEOUT_MS) { fetchWithArtists(p, track, title, artists) }
                    if (result != null) {
                        lock.withLock {
                            found.add(SourcedLyrics(p.id, p.name, result))
                            found.sortBy { order[it.providerId] ?: Int.MAX_VALUE }
                            send(found.toList())
                        }
                    }
                }
            }
        }
    }

    /** Simpan daftar sumber (termasuk romanisasi) ke cache. */
    fun save(track: TrackInfo, items: List<SourcedLyrics>) = cache.put(track, items)

    private suspend fun fetchWithArtists(
        provider: LyricsProvider,
        track: TrackInfo,
        title: String,
        artists: List<String>,
    ): Lyrics? {
        for (artist in artists) {
            val result = try {
                provider.fetch(track.copy(title = title, artist = artist))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (result != null && result.lines.isNotEmpty()) return result
        }
        return null
    }

    private companion object {
        const val PROVIDER_TIMEOUT_MS = 12_000L
    }
}
