package app.pinnace.android.remote

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

@Serializable
internal data class CloudflareAccount(val id: String, val name: String)

@Serializable
internal data class CloudflareDatabase(val uuid: String, val name: String)

@Serializable
private data class CloudflareError(val code: Int = 0, val message: String = "")

@Serializable
private data class Envelope<T>(
    val success: Boolean = false,
    val errors: List<CloudflareError> = emptyList(),
    val result: T? = null,
)

@Serializable
private data class QueryResult(val results: List<JsonElement> = emptyList())

@Serializable
private data class QueryBody(val sql: String, val params: List<String> = emptyList())

/** The parts of Cloudflare's v4 API the client uses: accounts, D1 and its query endpoint. */
internal class CloudflareApi(private val token: String) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun accounts(): List<CloudflareAccount> {
        val reply = get("accounts")
        val envelope = decode<Envelope<List<CloudflareAccount>>>(reply)
        return unwrap(reply, envelope) ?: emptyList()
    }

    suspend fun database(accountId: String, name: String): CloudflareDatabase? {
        val reply = get("accounts/$accountId/d1/database?name=${Http.encode(name)}")
        val envelope = decode<Envelope<List<CloudflareDatabase>>>(reply)
        return unwrap(reply, envelope)?.firstOrNull { it.name == name }
    }

    /**
     * Runs one SQL statement and returns its rows as JSON. The client only ever reads the
     * host-owned mailbox, inserts an offer and deletes its own answer.
     */
    suspend fun query(
        accountId: String,
        databaseId: String,
        sql: String,
        params: List<String> = emptyList(),
    ): List<JsonElement> {
        val body = json.encodeToString(QueryBody.serializer(), QueryBody(sql, params))
        val reply = Http.request(
            method = "POST",
            url = "$base/accounts/$accountId/d1/database/$databaseId/query",
            headers = headers(),
            body = body.toByteArray(Charsets.UTF_8),
            contentType = "application/json",
        )
        val envelope = decode<Envelope<List<QueryResult>>>(reply)
        return unwrap(reply, envelope)?.flatMap { it.results } ?: emptyList()
    }

    private suspend fun get(path: String): HttpReply = Http.request(
        method = "GET",
        url = "$base/$path",
        headers = headers(),
    )

    private fun headers(): Map<String, String> = mapOf(
        "Authorization" to "Bearer $token",
        "Accept" to "application/json",
    )

    private inline fun <reified T> decode(reply: HttpReply): T? =
        runCatching { json.decodeFromString<T>(reply.body) }.getOrNull()

    private fun <T> unwrap(reply: HttpReply, envelope: Envelope<T>?): T? {
        if (reply.status == 401) {
            throw CloudflareException("Cloudflare sign-in expired.", signInExpired = true)
        }
        if (reply.status == 403) {
            val detail = envelope?.errors?.joinToString("; ") { it.message }?.ifBlank { null }
            throw CloudflareException(detail ?: "Cloudflare refused the request (403).")
        }
        if (envelope == null) {
            throw CloudflareException("Cloudflare's reply could not be read (${reply.status}).")
        }
        if (!envelope.success) {
            throw CloudflareException(
                envelope.errors.joinToString("; ") { it.message }.ifBlank {
                    "Cloudflare refused the request (${reply.status})."
                },
            )
        }
        if (reply.status !in 200..299) {
            throw CloudflareException("Cloudflare refused the request (${reply.status}).")
        }
        return envelope.result
    }

    private companion object {
        const val base = "https://api.cloudflare.com/client/v4"
    }
}
