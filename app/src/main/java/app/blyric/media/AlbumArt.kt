package app.blyric.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import app.blyric.ui.AlbumPalette
import app.blyric.ui.Palette
import app.blyric.util.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Mengambil sampul album dari sesi media (bitmap atau URI) dan mengubahnya menjadi palet gradasi. */
object AlbumArt {
    private const val SAMPLE = 40

    /** Null bila lagu tidak punya sampul yang bisa dibaca. */
    suspend fun palette(context: Context, np: NowPlaying): Palette? = withContext(Dispatchers.IO) {
        val bmp = np.artBitmap ?: loadUri(context, np.artUri) ?: return@withContext null
        val soft = if (bmp.config == Bitmap.Config.HARDWARE) bmp.copy(Bitmap.Config.ARGB_8888, false) else bmp
        val small = Bitmap.createScaledBitmap(soft, SAMPLE, SAMPLE, true)
        val px = IntArray(SAMPLE * SAMPLE)
        small.getPixels(px, 0, SAMPLE, 0, 0, SAMPLE, SAMPLE)
        AlbumPalette.fromPixels(px)
    }

    private fun loadUri(context: Context, uriString: String?): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        return try {
            val uri = Uri.parse(uriString)
            val bytes: ByteArray = when (uri.scheme) {
                "http", "https" -> Http.getBytes(uriString.replaceFirst("http://", "https://"))
                else -> context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } ?: return null
            decodeSampled(bytes)
        } catch (e: Exception) {
            null
        }
    }

    private fun decodeSampled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 128 && bounds.outHeight / (sample * 2) >= 128) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }
}
