package app.blyric

import app.blyric.lyrics.Krc
import app.blyric.lyrics.SyllableFormats
import app.blyric.lyrics.SyncLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.zip.Deflater

class SyllableFormatsTest {
    @Test fun parsesNetEaseYrc() {
        val text = "{\"t\":0,\"c\":[{\"tx\":\"x\"}]}\n[1000,2000](1000,500,0)Hel(1500,500,0)lo (2000,1000,0)world"
        val l = SyllableFormats.parseYrc(text, "t")!!
        assertEquals(SyncLevel.WORD, l.sync)
        assertEquals(1, l.lines.size)
        val line = l.lines[0]
        assertEquals("Hello world", line.text)
        assertEquals(3, line.words.size)
        assertEquals("lo ", line.words[1].text)
        assertEquals(1500L, line.words[1].startMs)
        assertEquals(3000L, line.endMs)
    }

    @Test fun parsesKuGouKrcWithRelativeOffsets() {
        val text = "[id:\$00000000]\n[1000,2000]<0,500,0>Hel<500,500,0>lo <1000,1000,0>world"
        val l = SyllableFormats.parseKrc(text, "t")!!
        assertEquals(SyncLevel.WORD, l.sync)
        val w = l.lines[0].words
        assertEquals(listOf(1000L, 1500L, 2000L), w.map { it.startMs })
        assertEquals("Hello world", l.lines[0].text)
    }

    @Test fun lineWithoutWordMarksIsLineSynced() {
        val l = SyllableFormats.parseKrc("[5000,1000]plain text", "t")!!
        assertEquals(SyncLevel.LINE, l.sync)
        assertEquals("plain text", l.lines[0].text)
    }

    @Test fun decryptsKrcRoundTrip() {
        val plain = "[1000,2000]<0,500,0>Hi<500,500,0>there"
        val d = Deflater()
        d.setInput(plain.toByteArray(Charsets.UTF_8))
        d.finish()
        val buf = ByteArray(1024)
        val n = d.deflate(buf)
        d.end()
        val enc = ByteArray(n) { i -> (buf[i].toInt() xor Krc.KEY[i % Krc.KEY.size]).toByte() }
        val data = "krc1".toByteArray(Charsets.US_ASCII) + enc
        assertEquals(plain, Krc.decrypt(data))
    }

    @Test fun garbageKrcReturnsNull() {
        assertNull(Krc.decrypt(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)))
    }
}
