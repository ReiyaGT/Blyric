package app.blyric.lyrics

import app.blyric.util.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Unison — lirik hasil kontribusi komunitas untuk Better Lyrics (https://github.com/better-lyrics/unison).
 * GET /lyrics?song=&artist=&album=&duration=  ->  { success, data: { lyrics, format: ttml|lrc|plain, syncType, ... } }
 * Lirik dikembalikan sebagai string dalam format yang disebut `format`.
 */
class UnisonProvider : LyricsProvider {
    override val id = "unison"
    override val name = "Unison"

    private val bases = listOf("https://unison.betterlyrics.org", "https://unison.boidu.dev")

    override suspend fun fetch(track: TrackInfo): Lyrics? = withContext(Dispatchers.IO) {
        val seconds = (track.durationMs / 1000).toInt()
        // Duration mempersempit hasil (toleransi ±2 dtk); bila tidak cocok, coba lagi tanpa duration.
        val attempts = if (seconds > 0) listOf(true, false) else listOf(false)
        for (useDuration in attempts) {
            val q = query(track, if (useDuration) seconds else 0)
            for (base in bases) {
                val res = try {
                    Http.get("$base/lyrics?$q", mapOf("Accept" to "application/json"))
                } catch (e: IOException) {
                    continue
                }
                if (res.code == 404) break // host lain memakai database yang sama
                if (!res.ok) continue
                val parsed = parse(res.body)
                if (parsed != null) return@withContext parsed
                break
            }
        }
        null
    }

    private fun query(track: TrackInfo, seconds: Int): String = buildString {
        append("song=${Http.enc(track.title)}&artist=${Http.enc(track.artist)}")
        track.album?.takeIf { it.isNotBlank() }?.let { append("&album=${Http.enc(it)}") }
        if (seconds > 0) append("&duration=$seconds")
    }

    private fun parse(body: String): Lyrics? {
        val root = JSONObject(body)
        val data = root.optJSONObject("data") ?: findLyricsObject(root) ?: return null
        val text = data.optString("lyrics")
        if (text.isBlank()) return null
        val format = data.optString("format").lowercase()
        return if (format == "ttml" || text.contains("<tt") || text.contains("<p ")) {
            TtmlParser.parse(text, name)
        } else {
            LrcParser.parse(text, name) // lrc atau plain (plain -> UNSYNCED)
        }
    }

    /** Respons /lyrics/search bisa berupa array; ambil objek pertama yang punya field `lyrics`. */
    private fun findLyricsObject(node: Any?): JSONObject? = when (node) {
        is JSONObject -> if (node.optString("lyrics").isNotBlank()) {
            node
        } else {
            node.keys().asSequence().firstNotNullOfOrNull { findLyricsObject(node.opt(it)) }
        }
        is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { findLyricsObject(node.opt(it)) }
        else -> null
    }
}
