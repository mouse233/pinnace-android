package app.pinnace.android.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.hostDataStore by preferencesDataStore(name = "hosts")

/**
 * Host profiles are small and relational enough for one JSON list; the whitepaper allows DataStore
 * for preferences and Room only when relation queries are actually needed. All mutations are
 * serialized by DataStore's `edit` transaction.
 */
class HostRepository(private val context: Context) {

    private val key = stringPreferencesKey("profiles_json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val hosts: Flow<List<HostProfile>> =
        context.hostDataStore.data
            .map { preferences -> decode(preferences[key]) }
            .distinctUntilChanged()

    suspend fun get(id: String): HostProfile? = hosts.first().firstOrNull { it.id == id }

    suspend fun upsert(profile: HostProfile) {
        mutate { current -> current.upserting(profile) }
    }

    /** Resolve and save in one transaction so repeated discoveries share one profile. */
    internal suspend fun saveDiscoveredTailnetHost(discovered: DiscoveredTailnetHost): HostProfile {
        lateinit var saved: HostProfile
        mutate { current ->
            saved = discovered.profileFor(current)
            current.upserting(saved)
        }
        return saved
    }

    suspend fun add(name: String, addresses: List<HostAddress>): HostProfile {
        val profile = HostProfile(
            id = UUID.randomUUID().toString(),
            name = name,
            addresses = addresses,
        )
        upsert(profile)
        return profile
    }

    suspend fun delete(id: String) {
        mutate { current -> current.filterNot { it.id == id } }
    }

    suspend fun setTrustedKey(id: String, hostKey: String, computerName: String?, seenEpochMs: Long) {
        mutate { current ->
            current.map { profile ->
                if (profile.id == id) profile.withTrustedKey(hostKey, computerName, seenEpochMs) else profile
            }
        }
    }

    suspend fun forgetTrust(id: String) {
        mutate { current ->
            current.map { profile ->
                if (profile.id == id) profile.copy(hostKey = null, tailnetDiscoveredKey = null) else profile
            }
        }
    }

    /** Points every host that used [tunnelId] back at its direct addresses. */
    suspend fun clearWireGuardTunnel(tunnelId: String) {
        mutate { current ->
            current.map { profile ->
                if (profile.wireGuard?.tunnelId == tunnelId) {
                    profile.copy(
                        connectionMode = ConnectionMode.Direct,
                        wireGuard = null,
                        wireGuardOnly = false,
                    )
                } else {
                    profile
                }
            }
        }
    }

    /** Drops every saved host key, for when the device identity itself was replaced. */
    suspend fun forgetAllTrust() {
        mutate { current -> current.map { it.copy(hostKey = null, tailnetDiscoveredKey = null) } }
    }

    suspend fun markSeen(id: String, epochMs: Long) {
        mutate { current ->
            current.map { profile ->
                if (profile.id == id) profile.copy(lastSeenEpochMs = epochMs) else profile
            }
        }
    }

    private fun List<HostProfile>.upserting(profile: HostProfile): List<HostProfile> {
        val index = indexOfFirst { it.id == profile.id }
        return if (index >= 0) toMutableList().also { it[index] = profile } else this + profile
    }

    private suspend fun mutate(block: (List<HostProfile>) -> List<HostProfile>) {
        context.hostDataStore.edit { preferences ->
            val updated = block(decode(preferences[key]))
            preferences[key] = json.encodeToString(updated)
        }
    }

    private fun decode(text: String?): List<HostProfile> {
        if (text.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<HostProfile>>(text) }.getOrElse { emptyList() }
    }
}
