package app.pinnace.android.remote

import java.io.BufferedReader
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URLDecoder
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
) : Exception(message)

@Serializable
internal data class CloudflareTokens(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expiry") val expiryEpochSeconds: Long,
)

@Serializable
private data class TokenResponse(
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

    suspend fun signIn(open: (String) -> Unit): CloudflareTokens {
        val redirect = LoopbackRedirect()
        try {
            val verifier = CloudflarePkce.randomString()
            val state = CloudflarePkce.randomString()
            open(authorizeUrl(redirect.url, CloudflarePkce.challenge(verifier), state))
            val params = redirect.await(state)
            params["error"]?.let { error ->
                throw CloudflareException(params["error_description"] ?: error)
            }
            val code = params["code"] ?: throw CloudflareException("Cloudflare returned no code.")
            return exchange(code, verifier, redirect.url)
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
        val response = decodeToken(reply)
        return CloudflareTokens(
            accessToken = response.accessToken ?: throw CloudflareException("Cloudflare returned no access token.", true),
            refreshToken = response.refreshToken ?: tokens.refreshToken,
            expiryEpochSeconds = expiresAt(response.expiresIn),
        )
    }

    suspend fun revoke(tokens: CloudflareTokens) {
        runCatching {
            Http.postForm(
                revokeEndpoint,
                mapOf(
                    "token" to tokens.refreshToken,
                    "token_type_hint" to "refresh_token",
                    "client_id" to clientId,
                ),
            )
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

    private fun decodeToken(reply: HttpReply): TokenResponse {
        val response = runCatching { json.decodeFromString<TokenResponse>(reply.body) }.getOrNull()
            ?: throw CloudflareException("Cloudflare's token reply could not be read.", reply.status == 401)
        if (reply.status !in 200..299 || response.error != null) {
            throw CloudflareException(
                response.errorDescription ?: response.error ?: "Cloudflare refused the sign-in (${reply.status}).",
                reply.status == 401 || reply.status == 403,
            )
        }
        return response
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
internal class LoopbackRedirect : Closeable {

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
                    val params = socket.use { connection ->
                        val reader = connection.getInputStream().bufferedReader(Charsets.UTF_8)
                        val request = reader.readLine().orEmpty()
                        val target = request.split(' ').getOrNull(1).orEmpty()
                        val query = target.substringAfter('?', "")
                        val values = query.split('&').filter { it.isNotBlank() }.associate { pair ->
                            val name = URLDecoder.decode(pair.substringBefore('='), "UTF-8")
                            val value = URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
                            name to value
                        }
                        val response = if (values["state"] == state &&
                            (values.containsKey("code") || values.containsKey("error"))
                        ) {
                            "Sign-in received. You can return to Pinnace."
                        } else {
                            "Waiting for the Cloudflare sign-in to finish."
                        }
                        val body = "<!doctype html><meta charset=utf-8><p>$response</p>"
                        connection.getOutputStream().use { output ->
                            output.write(
                                ("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                                    "Cache-Control: no-store\r\nConnection: close\r\n" +
                                    "Content-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\n\r\n$body")
                                    .toByteArray(Charsets.UTF_8),
                            )
                        }
                        values
                    }
                    if (params["state"] == state &&
                        (params.containsKey("code") || params.containsKey("error"))
                    ) {
                        return@withTimeout params
                    }
                }
                emptyMap()
            }
        }

    override fun close() {
        runCatching { server.close() }
    }
}
