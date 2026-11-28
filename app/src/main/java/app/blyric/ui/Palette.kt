package app.blyric.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlin.math.abs

/** Dua warna gradasi latar (atas -> bawah). Selalu cukup gelap agar teks putih tetap terbaca. */
data class Palette(val top: Color, val bottom: Color)

val LocalPalette = staticCompositionLocalOf { AlbumPalette.Default }

/** Gradasi latar yang berubah halus mengikuti warna sampul album. */
@Composable
fun blyricBrush(): Brush {
    val p = LocalPalette.current
    val top by animateColorAsState(p.top, tween(900), label = "gradientTop")
    val bottom by animateColorAsState(p.bottom, tween(900), label = "gradientBottom")
    return Brush.verticalGradient(listOf(top, bottom))
}

object AlbumPalette {
    val Default = Palette(Color(0xFF123A8C), Color(0xFF0A1226))

    private const val BUCKETS = 12

    /** Warna dominan dari piksel ARGB (gambar yang sudah diperkecil). Murni Kotlin, tanpa API Bitmap. */
    fun fromPixels(pixels: IntArray): Palette {
        val w = DoubleArray(BUCKETS)
        val sr = DoubleArray(BUCKETS)
        val sg = DoubleArray(BUCKETS)
        val sb = DoubleArray(BUCKETS)
        var counted = 0
        var brightness = 0.0

        for (p in pixels) {
            if (((p ushr 24) and 0xFF) < 128) continue
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val hsv = rgbToHsv(r, g, b)
            counted++
            brightness += hsv[2]
            // Abaikan piksel abu-abu/hampir hitam: tidak membawa informasi warna.
            if (hsv[1] < 0.18f || hsv[2] < 0.12f) continue
            val bi = ((hsv[0] / 360f) * BUCKETS).toInt().coerceIn(0, BUCKETS - 1)
            val weight = (hsv[1] * hsv[2]).toDouble()
            w[bi] += weight
            sr[bi] += r * weight
            sg[bi] += g * weight
            sb[bi] += b * weight
        }

        // Sampul hitam-putih / nyaris tanpa warna -> gradasi netral kebiruan.
        if (counted == 0 || w.sum() < counted * 0.02) {
            val v = if (counted == 0) 0.3f else (brightness / counted).toFloat().coerceIn(0.22f, 0.45f)
            return Palette(Color.hsv(220f, 0.16f, v), Color.hsv(220f, 0.22f, 0.10f))
        }

        var best = 0
        for (i in 1 until BUCKETS) if (w[i] > w[best]) best = i
        val primary = rgbToHsv((sr[best] / w[best]).toInt(), (sg[best] / w[best]).toInt(), (sb[best] / w[best]).toInt())

        // Warna kedua: bucket berbeda cukup jauh (>= 60 derajat) dan cukup signifikan.
        var second = -1
        for (i in 0 until BUCKETS) {
            val d = abs(i - best)
            if (minOf(d, BUCKETS - d) < 2) continue
            if (w[i] < w[best] * 0.25) continue
            if (second == -1 || w[i] > w[second]) second = i
        }

        val top = Color.hsv(primary[0], primary[1].coerceIn(0.45f, 0.85f), 0.52f)
        val bottom = if (second >= 0) {
            val s2 = rgbToHsv((sr[second] / w[second]).toInt(), (sg[second] / w[second]).toInt(), (sb[second] / w[second]).toInt())
            Color.hsv(s2[0], s2[1].coerceIn(0.35f, 0.75f), 0.15f)
        } else {
            Color.hsv(primary[0], primary[1].coerceIn(0.40f, 0.80f), 0.11f)
        }
        return Palette(top, bottom)
    }

    /** [h 0..360, s 0..1, v 0..1] */
    internal fun rgbToHsv(r: Int, g: Int, b: Int): FloatArray {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val max = maxOf(rf, gf, bf)
        val min = minOf(rf, gf, bf)
        val d = max - min
        val h = when {
            d == 0f -> 0f
            max == rf -> 60f * (((gf - bf) / d) % 6f)
            max == gf -> 60f * (((bf - rf) / d) + 2f)
            else -> 60f * (((rf - gf) / d) + 4f)
        }
        val hue = if (h < 0f) h + 360f else h
        val s = if (max == 0f) 0f else d / max
        return floatArrayOf(hue, s, max)
    }
}
