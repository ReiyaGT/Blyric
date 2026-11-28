package app.blyric.lyrics

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Cache lirik di cacheDir: satu file JSON per lagu berisi hasil dari semua sumber (plus romanisasi),
 * supaya hemat request, bisa dipakai offline, dan pilihan sumber langsung tersedia.
 */
class LyricsCache(private val dir: File) {
    init { dir.mkdirs() }

    private fun file(t: TrackInfo): File {
        val raw = "${t.artist.lowercase()}|${t.title.lowercase()}"
        val hash = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.v2.json")
    }

    fun get(t: TrackInfo): List<SourcedLyrics>? = try {
        val f = file(t)
        if (!f.exists()) {
            null
        } else {
            val o = JSONObject(f.readText())
            if (System.currentTimeMillis() - o.optLong("ts") > MAX_AGE_MS) {
                null
            } else {
                val arr = o.getJSONArray("items")
                (0 until arr.length()).map { decodeItem(arr.getJSONObject(it)) }.takeIf { it.isNotEmpty() }
            }
        }
    } catch (e: Exception) {
        null
    }

    fun put(t: TrackInfo, items: List<SourcedLyrics>) {
        if (items.isEmpty()) return
        try {
            val o = JSONObject()
                .put("ts", System.currentTimeMillis())
                .put("items", JSONArray(items.map { encodeItem(it) }))
            file(t).writeText(o.toString())
        } catch (e: Exception) {
            // cache hanyalah optimisasi
        }
    }

    private fun encodeItem(s: SourcedLyrics) = JSONObject()
        .put("id", s.providerId)
        .put("name", s.providerName)
        .put("lyrics", encode(s.lyrics))

    private fun decodeItem(o: JSONObject) = SourcedLyrics(
        o.getString("id"),
        o.getString("name"),
        decode(o.getJSONObject("lyrics")),
    )

    private fun encode(l: Lyrics) = JSONObject()
        .put("source", l.source)
        .put("sync", l.sync.name)
        .put("lines", JSONArray(l.lines.map { line ->
            JSONObject()
                .put("s", line.startMs).put("e", line.endMs).put("t", line.text)
                .put("bg", line.isBackground).put("a", line.agent ?: "")
                .put("r", line.roman ?: "")
                .put("w", JSONArray(line.words.map { w ->
                    JSONObject().put("s", w.startMs).put("e", w.endMs).put("t", w.text)
                }))
        }))

    private fun decode(o: JSONObject): Lyrics {
        val arr = o.getJSONArray("lines")
        val lines = (0 until arr.length()).map { i ->
            val l = arr.getJSONObject(i)
            val wa = l.optJSONArray("w") ?: JSONArray()
            LyricLine(
                startMs = l.getLong("s"), endMs = l.getLong("e"), text = l.getString("t"),
                words = (0 until wa.length()).map { j ->
                    val w = wa.getJSONObject(j)
                    LyricWord(w.getLong("s"), w.getLong("e"), w.getString("t"))
                },
                isBackground = l.optBoolean("bg", false),
                agent = l.optString("a").ifEmpty { null },
                roman = l.optString("r").ifEmpty { null },
            )
        }
        return Lyrics(lines, SyncLevel.valueOf(o.getString("sync")), o.getString("source"))
    }

    private companion object {
        const val MAX_AGE_MS = 14L * 24 * 60 * 60 * 1000
    }
}
