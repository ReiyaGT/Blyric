package app.blyric.util

import app.blyric.BuildConfig
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class HttpResponse(val code: Int, val body: String) {
    val ok: Boolean get() = code in 200..299
}

object Http {
    private val userAgent = "Blyric/${BuildConfig.VERSION_NAME} (https://github.com/${BuildConfig.GITHUB_REPO})"

    /** User-Agent browser desktop untuk API yang menolak UA non-browser (layanan musik Tiongkok, YouTube Music). */
    const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"

    /** Melempar IOException bila jaringan gagal. Kode non-2xx dikembalikan apa adanya. */
    fun get(url: String, headers: Map<String, String> = emptyMap()): HttpResponse {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("User-Agent", userAgent)
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return HttpResponse(code, body)
        } finally {
            c.disconnect()
        }
    }

    /** POST dengan body JSON. */
    fun post(url: String, jsonBody: String, headers: Map<String, String> = emptyMap()): HttpResponse {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("User-Agent", userAgent)
            c.setRequestProperty("Content-Type", "application/json")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            c.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return HttpResponse(code, body)
        } finally {
            c.disconnect()
        }
    }

    /** Unduh biner (mis. sampul album). Null bila bukan 2xx atau lebih besar dari [maxBytes]. */
    fun getBytes(url: String, maxBytes: Int = 6_000_000): ByteArray? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("User-Agent", userAgent)
            if (c.responseCode !in 200..299) return null
            if (c.contentLength > maxBytes) return null
            return c.inputStream.use { it.readBytes() }.takeIf { it.size <= maxBytes }
        } finally {
            c.disconnect()
        }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
