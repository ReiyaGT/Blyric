package app.blyric.lyrics

import app.blyric.util.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * YouTube Music — lirik teks biasa (tanpa sinkron waktu) lewat API internal (innertube):
 * search -> videoId, next -> tab lirik (browseId MPLY...), browse -> teks lirik.
 * Catatan: API tidak resmi dan paling mudah berubah dibanding sumber lain; hasilnya UNSYNCED.
 */
class YouTubeMusicProvider : LyricsProvider {
    override val id = "ytmusic"
    override val name = "YouTube Music"

    private val api = "https://music.youtube.com/youtubei/v1"
    private val clientVersion = "1.20250101.01.00"
    private val songsFilter = "EgWKAQIIAWoMEA4QChADEAQQCRAF"

    private val headers = mapOf(
        "Origin" to "https://music.youtube.com",
        "Referer" to "https://music.youtube.com/",
        "User-Agent" to Http.BROWSER_UA,
    )

    override suspend fun fetch(track: TrackInfo): Lyrics? = withContext(Dispatchers.IO) {
        val query = "${track.title} ${track.artist}".trim()

        var videoId = search(query, songsFilter)
        if (videoId == null) videoId = search(query, null)
        if (videoId == null) return@withContext null

        val next = post("next", JSONObject().put("videoId", videoId)) ?: return@withContext null
        val browseId = findLyricsBrowseId(next) ?: return@withContext null

        val browse = post("browse", JSONObject().put("browseId", browseId)) ?: return@withContext null
        val text = findDescription(browse)
        if (text.isNullOrBlank()) null else LrcParser.parse(text, name)
    }

    private fun search(query: String, params: String?): String? {
        val body = JSONObject().put("query", query)
        if (params != null) body.put("params", params)
        val json = post("search", body) ?: return null
        val item = findKey(json, "musicResponsiveListItemRenderer") ?: return null
        return findKey(item, "videoId") as? String
    }

    private fun post(endpoint: String, extra: JSONObject): JSONObject? {
        val client = JSONObject()
            .put("clientName", "WEB_REMIX")
            .put("clientVersion", clientVersion)
            .put("hl", "en")
            .put("gl", "US")
        extra.put("context", JSONObject().put("client", client))
        val res = Http.post("$api/$endpoint?prettyPrint=false", extra.toString(), headers)
        if (!res.ok) return null
        return JSONObject(res.body)
    }

    /** Cari nilai pertama dari [key] di mana pun dalam pohon JSON. */
    private fun findKey(node: Any?, key: String): Any? {
        when (node) {
            is JSONObject -> {
                if (node.has(key)) return node.get(key)
                for (k in node.keys()) findKey(node.opt(k), key)?.let { return it }
            }
            is JSONArray -> for (i in 0 until node.length()) findKey(node.opt(i), key)?.let { return it }
        }
        return null
    }

    private fun findLyricsBrowseId(node: Any?): String? {
        when (node) {
            is JSONObject -> {
                val b = node.optString("browseId")
                if (b.startsWith("MPLY")) return b
                for (k in node.keys()) findLyricsBrowseId(node.opt(k))?.let { return it }
            }
            is JSONArray -> for (i in 0 until node.length()) findLyricsBrowseId(node.opt(i))?.let { return it }
        }
        return null
    }

    private fun findDescription(root: JSONObject): String? {
        val shelf = findKey(root, "musicDescriptionShelfRenderer") as? JSONObject ?: return null
        val runs = shelf.optJSONObject("description")?.optJSONArray("runs") ?: return null
        return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }
    }
}
