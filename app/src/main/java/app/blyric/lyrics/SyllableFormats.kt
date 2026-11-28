package app.blyric.lyrics

import java.io.ByteArrayOutputStream
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/**
 * Format lirik sinkron per kata milik layanan musik Tiongkok.
 *
 *  NetEase YRC : [lineStart,lineDur](wordStart,wordDur,0)kata(wordStart,wordDur,0)kata   (waktu kata absolut)
 *  KuGou  KRC  : [lineStart,lineDur]<wordOffset,wordDur,0>kata<wordOffset,wordDur,0>kata (waktu kata relatif ke baris)
 */
internal object SyllableFormats {
    private val lineHead = Regex("^\\[(\\d+),(\\d+)](.*)$")
    private val yrcWord = Regex("\\((\\d+),(\\d+),-?\\d+\\)")
    private val krcWord = Regex("<(\\d+),(\\d+),-?\\d+>")

    fun parseYrc(text: String, source: String): Lyrics? = parse(text, yrcWord, relative = false, source = source)

    fun parseKrc(text: String, source: String): Lyrics? = parse(text, krcWord, relative = true, source = source)

    private fun parse(text: String, wordMark: Regex, relative: Boolean, source: String): Lyrics? {
        val lines = mutableListOf<LyricLine>()
        text.lineSequence().forEach { raw ->
            val m = lineHead.find(raw.trim()) ?: return@forEach
            val lineStart = m.groupValues[1].toLong()
            val lineDur = m.groupValues[2].toLong()
            val body = m.groupValues[3]
            val marks = wordMark.findAll(body).toList()

            if (marks.isEmpty()) {
                val t = body.trim()
                if (t.isNotEmpty()) lines.add(LyricLine(lineStart, lineStart + lineDur, t))
                return@forEach
            }

            val words = mutableListOf<LyricWord>()
            marks.forEachIndexed { i, mk ->
                val textStart = mk.range.last + 1
                val textEnd = if (i + 1 < marks.size) marks[i + 1].range.first else body.length
                val t = body.substring(textStart, textEnd)
                if (t.isEmpty()) return@forEachIndexed
                val offset = mk.groupValues[1].toLong()
                val dur = mk.groupValues[2].toLong()
                val start = if (relative) lineStart + offset else offset
                words.add(LyricWord(start, start + dur, t))
            }
            if (words.isEmpty()) return@forEach
            val full = words.joinToString("") { it.text }.trim()
            if (full.isEmpty()) return@forEach
            val end = maxOf(lineStart + lineDur, words.last().endMs)
            lines.add(LyricLine(lineStart, end, full, words))
        }
        if (lines.isEmpty()) return null
        val sync = if (lines.any { it.words.size > 1 }) SyncLevel.WORD else SyncLevel.LINE
        return Lyrics(lines.sortedBy { it.startMs }, sync, source)
    }
}

/** Dekripsi file KRC KuGou: buang header 4 byte "krc1", XOR dengan kunci 16 byte, lalu zlib-inflate. */
internal object Krc {
    val KEY = intArrayOf(64, 71, 97, 119, 94, 50, 116, 71, 81, 54, 49, 45, 206, 210, 110, 105)

    fun decrypt(data: ByteArray): String? {
        if (data.size <= 4) return null
        val body = ByteArray(data.size - 4) { i -> (data[i + 4].toInt() xor KEY[i % KEY.size]).toByte() }
        val inflater = Inflater()
        return try {
            inflater.setInput(body)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                out.write(buf, 0, n)
            }
            val text = out.toString("UTF-8").removePrefix("\uFEFF")
            if (text.isBlank()) null else text
        } catch (e: DataFormatException) {
            null
        } finally {
            inflater.end()
        }
    }
}
