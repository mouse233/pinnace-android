package app.pinnace.android.remote

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class HttpReply(val status: Int, val body: String, val retryAfter: String? = null)

/**
 * The small HTTP surface the Cloudflare client needs, on `HttpURLConnection` so the app does not
 * grow a networking dependency. Every call runs on IO and closes its connection.
 */
internal object Http {

    suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null,
        contentType: String? = null,
    ): HttpReply = withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.instanceFollowRedirects = true
            connection.useCaches = false
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (contentType != null) connection.setRequestProperty("Content-Type", contentType)
            if (body != null) {
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            HttpReply(status, text, connection.getHeaderField("Retry-After"))
        } finally {
            connection.disconnect()
        }
    }

    suspend fun postForm(url: String, fields: Map<String, String>): HttpReply {
        val body = fields.entries.joinToString("&") { (name, value) ->
            "${encode(name)}=${encode(value)}"
        }
        return request(
            method = "POST",
            url = url,
            body = body.toByteArray(Charsets.UTF_8),
            contentType = "application/x-www-form-urlencoded",
        )
    }

    fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
