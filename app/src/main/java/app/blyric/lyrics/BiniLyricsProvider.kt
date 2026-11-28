package app.blyric.lyrics

import app.blyric.util.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * BiniLyrics (https://lyrics.binimum.org) — katalog TTML komunitas, tanpa API key.
 * GET https://lyrics-api.binimum.org/?track=&artist=&album=&duration=  ->  { total, results: [ { lyricsUrl, ... } ] }
 * lalu GET lyricsUrl untuk mengambil dokumen TTML.
 */
class BiniLyricsProvider : LyricsProvider {
    override val id = "binilyrics"
    override val name = "BiniLyrics"

    override suspend fun fetch(track: TrackInfo): Lyrics? = withContext(Dispatchers.IO) {
        val seconds = (track.durationMs / 1000).toInt()
        val attempts = if (seconds > 0) listOf(seconds, 0) else listOf(0)
        for (dur in attempts) {
            val url = buildString {
                append("https://lyrics-api.binimum.org/?track=${Http.enc(track.title)}&artist=${Http.enc(track.artist)}")
                track.album?.takeIf { it.isNotBlank() }?.let { append("&album=${Http.enc(it)}") }
                if (dur > 0) append("&duration=$dur")
            }
            val res = Http.get(url, mapOf("Accept" to "application/json"))
            if (!res.ok) continue
            val results = JSONObject(res.body).optJSONArray("results") ?: continue

            var best: Lyrics? = null
            for (i in 0 until minOf(results.length(), 3)) {
                val r = results.optJSONObject(i) ?: continue
                val ttmlUrl = lyricsUrl(r) ?: continue
                val ttml = Http.get(ttmlUrl)
                if (!ttml.ok) continue
                val parsed = TtmlParser.parse(ttml.body, name) ?: continue
                if (parsed.sync == SyncLevel.WORD) return@withContext parsed // utamakan sinkron per kata
                if (best == null) best = parsed
            }
            if (best != null) return@withContext best
        }
        null
    }

    private fun lyricsUrl(r: JSONObject): String? {
        r.optString("lyricsUrl").takeIf { it.startsWith("http") }?.let { return it }
        for (k in r.keys()) {
            val v = r.optString(k)
            if (v.startsWith("http") && (v.contains("ttml", true) || v.contains("lyrics-storage", true))) return v
        }
        return null
    }
}
