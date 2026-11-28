package app.blyric.lyrics

import app.blyric.util.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Base64

/**
 * QQ Music (y.qq.com) — endpoint web publik. Pencarian -> fcg_query_lyric_new. Sinkron per baris (LRC).
 * Catatan: ini API tidak resmi; bisa berubah sewaktu-waktu.
 */
class QQMusicProvider : LyricsProvider {
    override val id = "qq"
    override val name = "QQ Music"

    private val headers = mapOf("Referer" to "https://y.qq.com/", "User-Agent" to Http.BROWSER_UA)

    override suspend fun fetch(track: TrackInfo): Lyrics? = withContext(Dispatchers.IO) {
        val kw = "${track.title} ${track.artist}".trim()
        val search = Http.get(
            "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?ct=24&qqmusic_ver=1298&new_json=1" +
                "&remoteplace=txt.yqq.song&t=0&aggr=1&cr=1&catZhida=1&lossless=0&flag_qc=0&p=1&n=6" +
                "&w=${Http.enc(kw)}&g_tk=5381&loginUin=0&hostUin=0&format=json&inCharset=utf8" +
                "&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0",
            headers,
        )
        if (!search.ok) return@withContext null
        val list = JSONObject(search.body).optJSONObject("data")?.optJSONObject("song")?.optJSONArray("list")
            ?: return@withContext null

        val candidates = mutableListOf<TrackMatcher.Candidate<String>>()
        for (i in 0 until list.length()) {
            val s = list.optJSONObject(i) ?: continue
            val mid = s.optString("mid").ifEmpty { s.optString("songmid") }
            if (mid.isEmpty()) continue
            val singers = s.optJSONArray("singer")
            val artist = if (singers == null) "" else (0 until singers.length())
                .mapNotNull { singers.optJSONObject(it)?.optString("name") }
                .joinToString(" ")
            val title = s.optString("name").ifEmpty { s.optString("songname") }
            candidates.add(TrackMatcher.Candidate(mid, title, artist, s.optLong("interval") * 1000))
        }
        val mid = TrackMatcher.pick(track, candidates) ?: return@withContext null

        val res = Http.get(
            "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=$mid&g_tk=5381" +
                "&format=json&inCharset=utf8&outCharset=utf-8&nobase64=1",
            headers,
        )
        if (!res.ok) return@withContext null
        var text = JSONObject(res.body).optString("lyric")
        if (text.isBlank()) return@withContext null
        if (!text.contains("[")) {
            // Tanpa nobase64 respons berupa base64.
            text = try {
                String(Base64.getMimeDecoder().decode(text), Charsets.UTF_8)
            } catch (e: IllegalArgumentException) {
                return@withContext null
            }
        }
        text = LyricsCleanup.unescapeHtml(text)
        LrcParser.parse(text, name)?.let { LyricsCleanup.stripCredits(it) }
    }
}
