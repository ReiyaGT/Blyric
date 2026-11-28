package app.blyric

import app.blyric.lyrics.LyricLine
import app.blyric.lyrics.Lyrics
import app.blyric.lyrics.LyricsCleanup
import app.blyric.lyrics.SyncLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsCleanupTest {
    @Test fun stripsCreditLines() {
        val l = Lyrics(
            listOf(
                LyricLine(0, 1000, "作词：张三"),
                LyricLine(1000, 2000, "作曲：李四"),
                LyricLine(2000, 3000, "Hello world"),
            ),
            SyncLevel.LINE, "t",
        )
        assertEquals(listOf("Hello world"), LyricsCleanup.stripCredits(l).lines.map { it.text })
    }

    @Test fun attachesRomanFromSeparateLrc() {
        val l = Lyrics(
            listOf(LyricLine(1000, 3000, "こんにちは"), LyricLine(3000, 5000, "Hello")),
            SyncLevel.LINE, "t",
        )
        val r = LyricsCleanup.attachRoman(l, "[00:01.00]konnichiwa\n[00:03.00]sayonara")
        assertEquals("konnichiwa", r.lines[0].roman)
        assertNull(r.lines[1].roman) // baris Latin tidak diberi romanisasi
    }

    @Test fun unescapesHtmlEntities() {
        assertEquals("a\nb's", LyricsCleanup.unescapeHtml("a&#10;b&apos;s"))
    }
}
