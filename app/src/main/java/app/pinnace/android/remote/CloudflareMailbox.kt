package app.pinnace.android.remote

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement

@Serializable
internal data class CloudflareIceServer(
    val urls: List<String>,
    val username: String? = null,
    val credential: String? = null,
)

data class CloudflareHost(
    val key: String,
    val name: String,
    val addresses: List<String>,
)

@Serializable
private data class HostRow(
    val key: String,
    val name: String,
    val addresses: String,
)

@Serializable
private data class IceServersRow(val iceServers: String)

@Serializable
private data class SignalRow(
    val id: Int = 0,
    val sender: String,
    val recipient: String,
    val body: String,
)

/**
 * The D1 mailbox the Mac made in the person's Cloudflare account (Protocol v1 section 11).
 *
 * A client only reads the `host` directory, inserts offers into `signal`, and deletes the answer
 * to its own attempt. It never creates the database, a TURN key or a host row.
 */
internal class CloudflareMailbox(
    private val accountId: String,
    private val databaseId: String,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun hosts(api: CloudflareApi): List<CloudflareHost> =
        api.query(accountId, databaseId, "SELECT key, name, addresses FROM host").mapNotNull { row ->
            val host = runCatching { json.decodeFromJsonElement<HostRow>(row) }.getOrNull() ?: return@mapNotNull null
            val addresses = runCatching {
                json.decodeFromString<List<String>>(host.addresses)
            }.getOrNull() ?: return@mapNotNull null
            CloudflareHost(host.key, host.name, addresses.filter { it.isNotBlank() }.take(3))
        }

    suspend fun iceServers(key: String, api: CloudflareApi): List<CloudflareIceServer> {
        val rows = api.query(
            accountId, databaseId,
            "SELECT iceServers FROM host WHERE key = ?1", listOf(key),
        )
        val row = rows.firstOrNull()?.let {
            runCatching { json.decodeFromJsonElement<IceServersRow>(it) }.getOrNull()
        } ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<CloudflareIceServer>>(row.iceServers)
        }.getOrDefault(emptyList())
    }

    suspend fun send(sender: String, recipient: String, body: SignalBody, api: CloudflareApi) {
        api.query(
            accountId, databaseId,
            "INSERT INTO signal (recipient, sender, body, created) VALUES (?1, ?2, ?3, unixepoch())",
            listOf(recipient, sender, SignalCodec.encode(body)),
        )
    }

    /**
     * Takes the answer to `attempt` for `recipient`, leaving answers to other attempts alone.
     * Expired signals go with it. A row that is not a well-formed answer for this attempt is
     * dropped.
     */
    suspend fun takeAnswer(attempt: String, recipient: String, api: CloudflareApi): SignalAnswer? {
        val rows = api.query(
            accountId, databaseId,
            "DELETE FROM signal WHERE (recipient = ?1 AND json_extract(body, '$.attempt') = ?2) " +
                "OR created < unixepoch() - ${SignalCodec.LIFETIME_SECONDS} " +
                "RETURNING id, sender, recipient, body",
            listOf(recipient, attempt),
        )
        return rows.asSequence().mapNotNull { element ->
            val row = runCatching { json.decodeFromJsonElement<SignalRow>(element) }.getOrNull()
                ?: return@mapNotNull null
            if (row.recipient != recipient) return@mapNotNull null
            val body = SignalCodec.decode(row.body) ?: return@mapNotNull null
            if (body.type != "answer" || body.attempt != attempt) return@mapNotNull null
            SignalAnswer(row.sender, body)
        }.firstOrNull()
    }

    companion object {
        private const val databaseName = "pinnace"

        /** The mailbox in the first account the sign-in can see, or null before a Mac made one. */
        suspend fun find(api: CloudflareApi): CloudflareMailbox? {
            val account = api.accounts().firstOrNull()
                ?: throw CloudflareException("Cloudflare returned no account.")
            val database = api.database(account.id, databaseName) ?: return null
            return CloudflareMailbox(account.id, database.uuid)
        }
    }
}
