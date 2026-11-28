package app.blyric.lyrics

import android.icu.text.Transliterator
import app.blyric.util.Http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Romanisasi lirik berhuruf non-Latin, dari yang paling akurat ke yang paling sederhana:
 *
 *  1. Romanisasi bawaan sumber lirik (TTML `transliteration`, `romalrc` NetEase) — sudah ada di `line.roman`.
 *  2. Online: endpoint `/translate` milik Unison (Google lyrics_translate di sisi server). Satu-satunya jalur
 *     yang membaca KANJI dengan benar (konteks kalimat), dan mencakup Korea/Mandarin/Rusia/Arab/Thai dst.
 *  3. Offline: ICU bawaan Android (android.icu). Kana -> Hepburn, Hangul, pinyin, Kiril, dll. Kanji pada lirik
 *     Jepang TIDAK dibaca (ICU akan membacanya sebagai pinyin Mandarin, yang salah), jadi dibiarkan apa adanya.
 *
 * Hasil disimpan di cache lirik, jadi jalur online hanya dipakai sekali per lagu.
 */
object Romanizer {
    private val lock = Any()
    private var transliterator: Transliterator? = null
    private var unavailable = false
    private val spaces = Regex("\\s+")

    /** Mengisi `roman` untuk baris berhuruf non-Latin yang belum punya romanisasi. */
    suspend fun annotate(lyrics: Lyrics): Lyrics = withContext(Dispatchers.IO) {
        val lines = lyrics.lines
        val need = lines.indices.filter { lines[it].roman == null && Scripts.needsRomanization(lines[it].text) }
        if (need.isEmpty()) return@withContext lyrics

        val japanese = lines.any { Scripts.hasKana(it.text) }
        val from = when {
            japanese -> "ja"
            lines.any { Scripts.hasHangul(it.text) } -> "ko"
            else -> null
        }

        val online: List<String?> = try {
            OnlineRomanizer.romanize(need.map { lines[it].text }, from)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }

        val updated = lines.toMutableList()
        need.forEachIndexed { k, idx ->
            val line = lines[idx]
            val fromOnline = online.getOrNull(k)?.let { tidy(it) }
                ?.takeIf { it.isNotBlank() && !it.equals(line.text.trim(), ignoreCase = true) }
            val r = fromOnline ?: romanizeOffline(line.text, japanese)
            if (r != null) updated[idx] = line.copy(roman = r)
        }
        lyrics.copy(lines = updated)
    }

    /** Offline (ICU). Null bila hasilnya kosong atau sama dengan teks asli. */
    fun romanizeOffline(text: String, japanese: Boolean): String? {
        val raw = if (japanese) {
            Scripts.splitKana(text).joinToString("") { part ->
                if (part.second) toLatin(part.first) else part.first
            }
        } else {
            toLatin(text)
        }
        val r = tidy(raw)
        return if (r.isBlank() || r.equals(text.trim(), ignoreCase = true)) null else r
    }

    private fun tidy(s: String): String = s.replace(spaces, " ").trim().replaceFirstChar { it.uppercaseChar() }

    private fun toLatin(s: String): String = synchronized(lock) {
        val t = obtain() ?: return s
        try {
            t.transliterate(s)
        } catch (e: Exception) {
            s
        }
    }

    private fun obtain(): Transliterator? {
        if (unavailable) return null
        transliterator?.let { return it }
        return try {
            val t = Transliterator.getInstance("Any-Latin; Latin-ASCII")
            transliterator = t
            t
        } catch (e: Exception) {
            unavailable = true
            null
        }
    }
}

/** Klien `POST /translate` Unison: mengembalikan romanisasi per baris (sejajar dengan input). */
internal object OnlineRomanizer {
    private val bases = listOf("https://unison.betterlyrics.org", "https://unison.boidu.dev")
    private const val MAX_LINES = 200
    private const val MAX_CHARS = 500

    fun romanize(lines: List<String>, from: String?): List<String?> {
        val out = arrayOfNulls<String>(lines.size)
        var start = 0
        while (start < lines.size) {
            val chunk = lines.subList(start, minOf(start + MAX_LINES, lines.size))
            val res = requestChunk(chunk, from) ?: break
            for (i in chunk.indices) out[start + i] = res.getOrNull(i)
            start += chunk.size
        }
        return out.toList()
    }

    private fun requestChunk(chunk: List<String>, from: String?): List<String?>? {
        val body = JSONObject()
            .put("lines", JSONArray(chunk.map { it.take(MAX_CHARS) }))
            .put("to", "en")
        if (from != null) body.put("from", from)
        val json = body.toString()

        for (base in bases) {
            val res = try {
                Http.post("$base/translate", json)
            } catch (e: IOException) {
                continue
            }
            if (res.ok) return parse(res.body, chunk.size)
            if (res.code in 400..499) return null // permintaan ditolak; host lain sama saja
        }
        return null
    }

    private fun parse(body: String, expected: Int): List<String?>? {
        val arr = JSONObject(body).optJSONArray("lines") ?: return null
        if (arr.length() != expected) return null
        return (0 until expected).map { i ->
            val o = arr.optJSONObject(i)
            if (o == null || o.isNull("romanization")) null else o.optString("romanization").takeIf { it.isNotBlank() }
        }
    }
}
