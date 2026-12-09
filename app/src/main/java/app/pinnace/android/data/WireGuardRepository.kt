package app.pinnace.android.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.pinnace.wireguard.WireGuardConfig
import app.pinnace.wireguard.WireGuardNative
import app.pinnace.wireguard.WireGuardTunnel
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.wireGuardDataStore by preferencesDataStore(name = "wireguard_tunnels")

/** The non-secret metadata the tunnel list can show without opening the Keystore. */
@Serializable
data class WireGuardTunnelSummary(
    val id: String,
    val name: String,
    val addedEpochMs: Long = 0,
)

/**
 * The list of saved WireGuard tunnels. Metadata is in DataStore; the encrypted
 * configuration document is in [WireGuardConfigStore]. A tunnel is separate from
 * any host profile, so several devices can bind the same tunnel.
 */
class WireGuardRepository(
    private val context: Context,
    private val store: WireGuardConfigStore,
) {

    private val key = stringPreferencesKey("tunnels_json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val tunnels: Flow<List<WireGuardTunnelSummary>> =
        context.wireGuardDataStore.data
            .map { preferences -> decode(preferences[key]) }
            .distinctUntilChanged()

    suspend fun get(id: String): WireGuardTunnel? = store.load(id)

    /** Saves a new or edited tunnel. The secret-bearing document is written first. */
    suspend fun save(tunnel: WireGuardTunnel) {
        store.save(tunnel)
        mutate { current ->
            val summary = WireGuardTunnelSummary(tunnel.id, tunnel.name, tunnel.importedAtEpochMs)
            val index = current.indexOfFirst { it.id == tunnel.id }
            if (index >= 0) current.toMutableList().also { it[index] = summary } else current + summary
        }
    }

    /**
     * Parses a wg-quick file with the Go parser, so import and runtime accept the
     * same grammar. [name] is the person's chosen label, else a name derived from
     * the first peer's endpoint.
     */
    suspend fun import(text: String, name: String = ""): WireGuardTunnel {
        val config = WireGuardNative.parse(text)
        val tunnel = WireGuardTunnel(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { deriveName(config) },
            config = config,
            importedAtEpochMs = System.currentTimeMillis(),
        )
        save(tunnel)
        return tunnel
    }

    suspend fun delete(id: String) {
        store.delete(id)
        mutate { current -> current.filterNot { it.id == id } }
    }

    /** Removes every tunnel and the wrapping Keystore key. */
    suspend fun deleteAll() {
        store.deleteAll()
        context.wireGuardDataStore.edit { preferences -> preferences.remove(key) }
    }

    private suspend fun mutate(block: (List<WireGuardTunnelSummary>) -> List<WireGuardTunnelSummary>) {
        context.wireGuardDataStore.edit { preferences ->
            val updated = block(decode(preferences[key]))
            preferences[key] = json.encodeToString(updated)
        }
    }

    private fun decode(text: String?): List<WireGuardTunnelSummary> {
        if (text.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<WireGuardTunnelSummary>>(text) }
            .getOrElse { emptyList() }
    }

    private fun deriveName(config: WireGuardConfig): String {
        val endpoint = config.peers.firstOrNull()?.endpoint?.takeIf { it.isNotBlank() }
            ?: return "WireGuard"
        return if (endpoint.startsWith("[")) {
            endpoint.substringAfter('[').substringBefore(']')
        } else {
            endpoint.substringBeforeLast(':')
        }.ifBlank { "WireGuard" }
    }
}
