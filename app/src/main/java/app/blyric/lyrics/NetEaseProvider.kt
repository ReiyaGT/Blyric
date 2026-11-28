package app.blyric.lyrics

import app.blyric.util.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * NetEase Cloud Music (music.163.com) — API web publik tanpa login.
 * Pencarian -> /api/song/lyric. Memakai YRC (sinkron per kata) bila ada, lalu LRC, dan `romalrc` (romanisasi) bila tersedia.
 * Catatan: ini API tidak resmi; bisa berubah sewaktu-waktu.
 */
class NetEaseProvider : LyricsProvider {
    override val id = "netease"
    override val name = "NetEase"

    private val headers = mapOf(
        "Referer" to "https://music.163.com/",
        "User-Agent" to Http.BROWSER_UA,
        "Cookie" to "os=pc; appver=2.9.7",
    )

    override suspend fun fetch(track: TrackInfo): Lyrics? = withContext(Dispatchers.IO) {
        val kw = "${track.title} ${track.artist}".trim()
        val search = Http.get(
            "https://music.163.com/api/search/get/web?csrf_token=&hlpretag=&hlposttag=" +
                "&s=${Http.enc(kw)}&type=1&offset=0&total=true&limit=6",
            headers,
        )
        if (!search.ok) return@withContext null
        val songs = JSONObject(search.body).optJSONObject("result")?.optJSONArray("songs") ?: return@withContext null

        val candidates = mutableListOf<TrackMatcher.Candidate<Long>>()
        for (i in 0 until songs.length()) {
            val s = songs.optJSONObject(i) ?: continue
            val artists = s.optJSONArray("artists") ?: s.optJSONArray("ar")
            val artist = if (artists == null) "" else (0 until artists.length())
                .mapNotNull { artists.optJSONObject(it)?.optString("name") }
                .joinToString(" ")
            candidates.add(
                TrackMatcher.Candidate(s.optLong("id"), s.optString("name"), artist, s.optLong("duration")),
            )
        }
        val songId = TrackMatcher.pick(track, candidates) ?: return@withContext null

        val res = Http.get(
            "https://music.163.com/api/song/lyric?id=$songId&lv=1&kv=1&tv=-1&rv=1&yv=1",
            headers,
        )
        if (!res.ok) return@withContext null
        val o = JSONObject(res.body)
        val yrc = o.optJSONObject("yrc")?.optString("lyric").orEmpty()
        val lrc = o.optJSONObject("lrc")?.optString("lyric").orEmpty()
        val roma = o.optJSONObject("romalrc")?.optString("lyric").orEmpty()

        var lyrics = (if (yrc.isNotBlank()) SyllableFormats.parseYrc(yrc, name) else null)
            ?: (if (lrc.isNotBlank()) LrcParser.parse(lrc, name) else null)
            ?: return@withContext null
        lyrics = LyricsCleanup.stripCredits(lyrics)
        if (roma.isNotBlank()) lyrics = LyricsCleanup.attachRoman(lyrics, roma)
        lyrics
    }
}
