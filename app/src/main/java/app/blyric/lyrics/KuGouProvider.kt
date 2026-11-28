package app.blyric.lyrics

import app.blyric.util.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Base64

/**
 * KuGou — cari lagu (hash) -> cari lirik -> unduh. Memakai KRC (sinkron per kata, terenkripsi) bila bisa
 * didekripsi, kalau tidak jatuh ke LRC biasa.
 * Catatan: ini API tidak resmi; bisa berubah sewaktu-waktu.
 */
class KuGouProvider : LyricsProvider {
    override val id = "kugou"
    override val name = "KuGou"

    private class Song(val hash: String, val durationMs: Long)

    override suspend fun fetch(track: TrackInfo): Lyrics? = withContext(Dispatchers.IO) {
        val kw = "${track.title} ${track.artist}".trim()

        // 1) Lagu -> hash (opsional; memperkuat kecocokan)
        var song: Song? = null
        val search = Http.get(
            "https://mobileservice.kugou.com/api/v3/search/song?format=json&keyword=${Http.enc(kw)}" +
                "&page=1&pagesize=8&showtype=1",
        )
        if (search.ok) {
            val info = JSONObject(search.body).optJSONObject("data")?.optJSONArray("info")
            if (info != null) {
                val candidates = mutableListOf<TrackMatcher.Candidate<Song>>()
                for (i in 0 until info.length()) {
                    val s = info.optJSONObject(i) ?: continue
                    val hash = s.optString("hash")
                    if (hash.isEmpty()) continue
                    val dur = s.optLong("duration") * 1000
                    candidates.add(
                        TrackMatcher.Candidate(Song(hash, dur), s.optString("songname"), s.optString("singername"), dur),
                    )
                }
                song = TrackMatcher.pick(track, candidates)
            }
        }
        // Tanpa hash yang cocok, hanya lanjut bila durasi diketahui (pencarian lirik memfilter lewat durasi).
        if (song == null && track.durationMs <= 0) return@withContext null

        // 2) Cari lirik
        val durMs = song?.durationMs?.takeIf { it > 0 } ?: track.durationMs
        val lyricSearch = Http.get(
            "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=${Http.enc(kw)}" +
                "&duration=$durMs&hash=${song?.hash.orEmpty()}",
        )
        if (!lyricSearch.ok) return@withContext null
        val cands = JSONObject(lyricSearch.body).optJSONArray("candidates") ?: return@withContext null
        val c = cands.optJSONObject(0) ?: return@withContext null
        val lyricId = c.optString("id")
        val key = c.optString("accesskey")
        if (lyricId.isEmpty() || key.isEmpty()) return@withContext null

        // 3) Unduh: KRC (kata) dulu, lalu LRC
        val krc = download(lyricId, key, "krc")
            ?.let { Krc.decrypt(it) }
            ?.let { SyllableFormats.parseKrc(it, name) }
        val lyrics = krc ?: download(lyricId, key, "lrc")
            ?.let { String(it, Charsets.UTF_8).removePrefix("\uFEFF") }
            ?.let { LrcParser.parse(it, name) }
        lyrics?.let { LyricsCleanup.stripCredits(it) }
    }

    private fun download(id: String, key: String, fmt: String): ByteArray? {
        val res = Http.get(
            "https://lyrics.kugou.com/download?ver=1&client=pc&id=$id&accesskey=$key&fmt=$fmt&charset=utf8",
        )
        if (!res.ok) return null
        val content = JSONObject(res.body).optString("content")
        if (content.isBlank()) return null
        return try {
            Base64.getMimeDecoder().decode(content)
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
