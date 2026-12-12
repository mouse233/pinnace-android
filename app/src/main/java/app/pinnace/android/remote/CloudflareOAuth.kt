package app.pinnace.android.remote

import java.io.BufferedReader
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal class CloudflareException(
    message: String,
    val signInExpired: Boolean = false,
    val retryAfterSeconds: Long? = null,
) : Exception(message)

@Serializable
internal data class CloudflareTokens(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expiry") val expiryEpochSeconds: Long,
)

@Serializable
internal data class TokenResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresIn: Long? = null,
    @SerialName("error") val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
)

/**
 * Cloudflare's Authorization Code flow with PKCE for a native app: no client secret, a loopback
 * redirect on 127.0.0.1, and rotating refresh tokens. The OAuth client must allow loopback
 * redirects (the Mac host uses the same form) and the `refresh_token` grant.
 */
internal class CloudflareOAuth(private val clientId: String) {

    private val json = Json { ignoreUnknownKeys = true }

    val scopes = listOf("account-settings.read", "d1.read", "d1.write", "offline_access")

    suspend fun signIn(returnMessage: String, open: (String) -> Unit): CloudflareTokens = withContext(Dispatchers.IO) {
        val redirect = LoopbackRedirect(returnMessage)
        try {
            val verifier = CloudflarePkce.randomString()
            val state = CloudflarePkce.randomString()
            open(authorizeUrl(redirect.url, CloudflarePkce.challenge(verifier), state))
            val params = redirect.await(state)
            params["error"]?.let { error ->
                throw CloudflareException(params["error_description"] ?: error)
            }
            val code = params["code"] ?: throw CloudflareException("Cloudflare returned no code.")
            exchange(code, verifier, redirect.url)
        } finally {
            redirect.close()
        }
    }

    suspend fun refresh(tokens: CloudflareTokens): CloudflareTokens {
        val reply = Http.postForm(
            tokenEndpoint,
            mapOf(
                "grant_type" to "refresh_token",
                "refresh_token" to tokens.refreshToken,
                "client_id" to clientId,
            ),
        )
        val response = decodeToken(reply, isRefresh = true)
        return CloudflareTokens(
            accessToken = response.accessToken ?: throw CloudflareException("Cloudflare returned no access token."),
            refreshToken = response.refreshToken ?: tokens.refreshToken,
            expiryEpochSeconds = expiresAt(response.expiresIn),
        )
    }

    suspend fun revoke(tokens: CloudflareTokens) {
        try {
            Http.postForm(
                revokeEndpoint,
                mapOf(
                    "token" to tokens.refreshToken,
                    "token_type_hint" to "refresh_token",
                    "client_id" to clientId,
                ),
            )
        } catch (_: Exception) {
        }
    }

    private suspend fun exchange(code: String, verifier: String, redirect: String): CloudflareTokens {
        val reply = Http.postForm(
            tokenEndpoint,
            mapOf(
                "grant_type" to "authorization_code",
                "code" to code,
                "redirect_uri" to redirect,
                "code_verifier" to verifier,
                "client_id" to clientId,
            ),
        )
        val response = decodeToken(reply)
        return CloudflareTokens(
            accessToken = response.accessToken ?: throw CloudflareException("Cloudflare returned no access token."),
            refreshToken = response.refreshToken ?: throw CloudflareException("Cloudflare returned no refresh token."),
            expiryEpochSeconds = expiresAt(response.expiresIn),
        )
    }

    internal fun decodeToken(reply: HttpReply, isRefresh: Boolean = false): TokenResponse {
        if (reply.status == 429) {
            throw CloudflareException(
                "Cloudflare is rate limiting sign-in. Try again shortly.",
                retryAfterSeconds = retryAfterSeconds(reply.retryAfter),
            )
        }
        val response = runCatching { json.decodeFromString<TokenResponse>(reply.body) }.getOrNull()
            ?: throw CloudflareException("Cloudflare's token reply could not be read.")
        if (reply.status !in 200..299 || response.error != null) {
            throw CloudflareException(
                response.errorDescription ?: response.error ?: "Cloudflare refused the sign-in (${reply.status}).",
                signInExpired = isRefresh && reply.status in 400..499 && response.error == "invalid_grant",
            )
        }
        return response
    }

    private fun retryAfterSeconds(header: String?): Long {
        val value = header?.trim() ?: return 30
        val seconds = value.toLongOrNull() ?: runCatching {
            ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toEpochSecond() -
                Instant.now().epochSecond
        }.getOrDefault(30)
        return seconds.coerceIn(0, Int.MAX_VALUE.toLong())
    }

    private fun authorizeUrl(redirect: String, challenge: String, state: String): String {
        val params = listOf(
            "client_id" to clientId,
            "response_type" to "code",
            "redirect_uri" to redirect,
            "scope" to scopes.joinToString(" "),
            "state" to state,
            "code_challenge" to challenge,
            "code_challenge_method" to "S256",
        )
        return "$authorizeEndpoint?" + params.joinToString("&") { (name, value) ->
            "${Http.encode(name)}=${Http.encode(value)}"
        }
    }

    private fun expiresAt(seconds: Long?): Long =
        System.currentTimeMillis() / 1000 + (seconds ?: 3600) - 30

    private companion object {
        const val authorizeEndpoint = "https://dash.cloudflare.com/oauth2/auth"
        const val tokenEndpoint = "https://dash.cloudflare.com/oauth2/token"
        const val revokeEndpoint = "https://dash.cloudflare.com/oauth2/revoke"
    }
}

/**
 * A one-shot loopback HTTP listener for the OAuth redirect. Cloudflare accepts
 * `http://127.0.0.1:<port>` (the same form the Mac host uses), so no external redirect endpoint
 * is needed. Requests that are not the callback are answered and ignored.
 */
internal class LoopbackRedirect(private val returnMessage: String) : Closeable {

    private val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).apply {
        soTimeout = 1_000
    }

    val url: String = "http://127.0.0.1:${server.localPort}"

    suspend fun await(state: String, timeoutMs: Long = 300_000): Map<String, String> =
        withContext(Dispatchers.IO) {
            withTimeout(timeoutMs) {
                while (isActive) {
                    val socket = try {
                        server.accept()
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    val params = runCatching {
                        socket.use { connection ->
                            connection.soTimeout = 5_000
                            val reader = connection.getInputStream().bufferedReader(Charsets.UTF_8)
                            val request = reader.readLine().orEmpty()
                            // Drain request headers before replying so the browser does not see a reset.
                            while (!reader.readLine().isNullOrEmpty()) {}
                            val parts = request.split(' ')
                            val method = parts.getOrNull(0).orEmpty()
                            val target = parts.getOrNull(1).orEmpty()
                            if (method == "GET" && target.startsWith("/favicon.ico")) {
                                connection.getOutputStream().use { output ->
                                    output.write(
                                        "HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n"
                                            .toByteArray(Charsets.UTF_8),
                                    )
                                }
                                return@use emptyMap()
                            }
                            val values = if (method == "GET") parseQuery(target) else emptyMap()
                            val response = if (isCallback(values, state)) {
                                returnMessage
                            } else {
                                "Waiting for the Cloudflare sign-in to finish."
                            }
                            val body = "<!doctype html><meta charset=utf-8>" +
                                "<meta name=viewport content=\"width=device-width, initial-scale=1\"><p>$response</p>"
                            val bodyBytes = body.toByteArray(Charsets.UTF_8)
                            connection.getOutputStream().use { output ->
                                output.write(
                                    ("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                                        "Cache-Control: no-store\r\nConnection: close\r\n" +
                                        "Content-Length: ${bodyBytes.size}\r\n\r\n")
                                        .toByteArray(Charsets.UTF_8) + bodyBytes,
                                )
                            }
                            values
                        }
                    }.getOrDefault(emptyMap())
                    if (isCallback(params, state)) {
                        return@withTimeout params
                    }
                }
                emptyMap()
            }
        }

    override fun close() {
        try {
            server.close()
        } catch (_: Exception) {
        }
    }

    private fun parseQuery(target: String): Map<String, String> = runCatching {
        val query = target.substringAfter('?', "")
        if (query.isEmpty()) return@runCatching emptyMap()
        query.split('&').filter { it.isNotBlank() }.associate { pair ->
            val name = URLDecoder.decode(pair.substringBefore('='), "UTF-8")
            val value = URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
            name to value
        }
    }.getOrDefault(emptyMap())

    private fun isCallback(values: Map<String, String>, state: String): Boolean =
        values["state"] == state && (values.containsKey("code") || values.containsKey("error"))
}
