package app.blyric

import app.blyric.ui.AlbumPalette
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class AlbumPaletteTest {
    @Test fun convertsPrimaryColorsToHsv() {
        assertArrayEquals(floatArrayOf(0f, 1f, 1f), AlbumPalette.rgbToHsv(255, 0, 0), 0.01f)
        assertArrayEquals(floatArrayOf(120f, 1f, 1f), AlbumPalette.rgbToHsv(0, 255, 0), 0.01f)
        assertArrayEquals(floatArrayOf(240f, 1f, 1f), AlbumPalette.rgbToHsv(0, 0, 255), 0.01f)
    }

    @Test fun grayHasNoSaturation() {
        val hsv = AlbumPalette.rgbToHsv(128, 128, 128)
        assertArrayEquals(floatArrayOf(0f, 0f, 128 / 255f), hsv, 0.01f)
    }
}
