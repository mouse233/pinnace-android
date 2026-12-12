package app.pinnace.android.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataUsageDataStore by preferencesDataStore(name = "data_usage")

/**
 * Persists daily traffic grouped by host and by the system's metering verdict. The whole table is
 * tiny (one record per host per network class per day), so it fits the same JSON-in-DataStore
 * approach as [HostRepository]; no relation queries are needed.
 */
class DataUsageRepository(private val context: Context) {

    private val key = stringPreferencesKey("entries_json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val entries: Flow<List<DataUsageEntry>> =
        context.dataUsageDataStore.data
            .map { preferences -> decode(preferences[key]) }
            .distinctUntilChanged()

    /** Adds [additions] to the matching day/host/metering buckets in one transaction. */
    suspend fun add(additions: List<DataUsageEntry>) {
        if (additions.isEmpty()) return
        context.dataUsageDataStore.edit { preferences ->
            val merged = merge(decode(preferences[key]), additions)
            preferences[key] = json.encodeToString(merged)
        }
    }

    suspend fun clear() {
        context.dataUsageDataStore.edit { preferences -> preferences.remove(key) }
    }

    private fun decode(text: String?): List<DataUsageEntry> {
        if (text.isNullOrBlank()) return emptyList()
        val entries = runCatching { json.decodeFromString<List<DataUsageEntry>>(text) }
            .getOrElse { emptyList() }
        val firstDay = retentionStart()
        return entries.filter { it.day >= firstDay }
    }

    private fun merge(
        existing: List<DataUsageEntry>,
        additions: List<DataUsageEntry>,
    ): List<DataUsageEntry> {
        val buckets = LinkedHashMap<Triple<Long, String, Boolean>, DataUsageEntry>()
        (existing + additions).forEach { entry ->
            val key = Triple(entry.day, entry.hostId, entry.metered)
            val current = buckets[key]
            buckets[key] = if (current == null) {
                entry
            } else {
                current.copy(
                    // Renames should show the newest name until the host list catches up.
                    hostName = entry.hostName,
                    receivedBytes = current.receivedBytes + entry.receivedBytes,
                    sentBytes = current.sentBytes + entry.sentBytes,
                )
            }
        }
        val firstDay = retentionStart()
        return buckets.values.filter { it.day >= firstDay }
    }

    private fun retentionStart(): Long =
        LocalDate.now().toEpochDay() - DATA_USAGE_RETENTION_DAYS + 1
}
