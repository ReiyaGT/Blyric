package app.blyric.lyrics

import kotlin.math.abs

/** Pembersihan hasil dari layanan Tiongkok: baris kredit dan romanisasi terpisah. */
internal object LyricsCleanup {
    private val credit = Regex(
        "^(作词|作詞|作曲|编曲|編曲|词|詞|曲|制作人|製作人|监制|混音|母带|录音|企划|出品|发行|" +
            "OP|SP|Lyrics?|Lyricist|Composer|Arranger|Producer|Written\\s+by|Words|Music|" +
            "Mixed\\s+by|Mastered\\s+by)\\s*[:：].*$",
        RegexOption.IGNORE_CASE,
    )

    /** Buang baris kredit ("作词：xxx", "Composer: xxx") yang muncul di 10 baris pertama. */
    fun stripCredits(l: Lyrics): Lyrics {
        val kept = l.lines.filterIndexed { i, line -> !(i < 10 && credit.matches(line.text.trim())) }
        return if (kept.isEmpty() || kept.size == l.lines.size) l else l.copy(lines = kept)
    }

    /** Tempelkan romanisasi dari LRC terpisah (mis. `romalrc` NetEase) berdasarkan kedekatan waktu mulai. */
    fun attachRoman(l: Lyrics, romanLrc: String, toleranceMs: Long = 400): Lyrics {
        val r = LrcParser.parse(romanLrc, "roman") ?: return l
        if (r.sync == SyncLevel.UNSYNCED) return l
        val lines = l.lines.map { line ->
            if (line.isBackground || !Scripts.needsRomanization(line.text)) {
                line
            } else {
                val m = r.lines.minByOrNull { abs(it.startMs - line.startMs) }
                if (m != null && abs(m.startMs - line.startMs) <= toleranceMs && m.text.isNotBlank()) {
                    line.copy(roman = m.text.trim())
                } else {
                    line
                }
            }
        }
        return l.copy(lines = lines)
    }

    private val numericEntity = Regex("&#(\\d+);")

    /** QQ Music kadang mengembalikan teks dengan entitas HTML (&#10; untuk newline, dst.). */
    fun unescapeHtml(s: String): String =
        s.replace(numericEntity) { it.groupValues[1].toInt().toChar().toString() }
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
}
