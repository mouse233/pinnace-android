package app.pinnace.android.remote

import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudflareOAuthTest {

    private val oauth = CloudflareOAuth("test-client-id")

    @Test fun refreshInvalidGrantOnHttp400MarksSignInExpired() {
        val reply = HttpReply(
            status = 400,
            body = """{"error":"invalid_grant","error_description":"The refresh token expired."}""",
        )
        val thrown = runCatching { oauth.decodeToken(reply, isRefresh = true) }.exceptionOrNull()
        val cloudflareError = thrown as CloudflareException
        assertTrue(cloudflareError.signInExpired)
        assertEquals("The refresh token expired.", cloudflareError.message)
    }

    @Test fun refreshHttp500DoesNotMarkSignInExpired() {
        val reply = HttpReply(status = 500, body = """{"error":"server_error"}""")
        val thrown = runCatching { oauth.decodeToken(reply, isRefresh = true) }.exceptionOrNull()
        val cloudflareError = thrown as CloudflareException
        assertFalse(cloudflareError.signInExpired)
    }

    @Test fun refreshRateLimitPreservesSignInAndUsesRetryAfter() {
        val reply = HttpReply(status = 429, body = "", retryAfter = "120")
        val thrown = runCatching { oauth.decodeToken(reply, isRefresh = true) }.exceptionOrNull()
        val cloudflareError = thrown as CloudflareException
        assertFalse(cloudflareError.signInExpired)
        assertEquals(120L, cloudflareError.retryAfterSeconds)
    }

    @Test fun otherRefreshHttp400DoesNotClearCredentials() {
        val reply = HttpReply(status = 400, body = """{"error":"temporarily_unavailable"}""")
        val thrown = runCatching { oauth.decodeToken(reply, isRefresh = true) }.exceptionOrNull()
        assertFalse((thrown as CloudflareException).signInExpired)
    }

    @Test fun loopbackRedirectHandlesFaviconAndMalformedQueryBeforeCallback() = runBlocking {
        val returnMessage = "请关闭此页面，返回 Pinnace。"
        val redirect = LoopbackRedirect(returnMessage)
        try {
            val port = redirect.url.substringAfterLast(':').toInt()
            val waiter = async(Dispatchers.IO) { redirect.await(state = "expected-state", timeoutMs = 5_000) }

            withContext(Dispatchers.IO) {
                // Browser favicon fetch should get 204 and leave await() listening.
                Socket("127.0.0.1", port).use { socket ->
                    socket.soTimeout = 3_000
                    socket.getOutputStream().write(
                        "GET /favicon.ico HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n".toByteArray(),
                    )
                    val status = socket.getInputStream().bufferedReader().readLine()
                    assertTrue(status.contains("204"))
                }

                // Malformed percent encoding should not crash await().
                Socket("127.0.0.1", port).use { socket ->
                    socket.soTimeout = 3_000
                    socket.getOutputStream().write(
                        "GET /?code=%ZZ&state=expected-state HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n".toByteArray(),
                    )
                    val status = socket.getInputStream().bufferedReader().readLine()
                    assertTrue(status.contains("200"))
                }

                // Mismatched state should be ignored.
                Socket("127.0.0.1", port).use { socket ->
                    socket.soTimeout = 3_000
                    socket.getOutputStream().write(
                        "GET /?code=wrong&state=other-state HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n".toByteArray(),
                    )
                    val response = socket.getInputStream().bufferedReader(Charsets.UTF_8).readText()
                    assertTrue(response.startsWith("HTTP/1.1 200"))
                    assertFalse(response.contains(returnMessage))
                }

                // Valid callback resolves await().
                Socket("127.0.0.1", port).use { socket ->
                    socket.soTimeout = 3_000
                    socket.getOutputStream().write(
                        "GET /?code=ok-code&state=expected-state HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n".toByteArray(),
                    )
                    val response = socket.getInputStream().bufferedReader(Charsets.UTF_8).readText()
                    assertTrue(response.startsWith("HTTP/1.1 200"))
                    assertTrue(response.contains(returnMessage))
                }
            }

            val params = waiter.await()
            assertEquals("ok-code", params["code"])
            assertEquals("expected-state", params["state"])
        } finally {
            redirect.close()
        }
    }
}
