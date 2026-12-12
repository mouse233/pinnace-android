package app.pinnace.android.ui.devices

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.pinnace.android.connection.HostReachability

/**
 * Last-known reachability for every saved host, kept outside the composition.
 *
 * Navigation 3 removes a page from composition when another route covers it, so state held in a
 * plain `remember` is lost on the way back. Re-checking every host on return is required, but a
 * status map that resets to [HostReachability.Checking] makes the online label flash to
 * "Checking…" on every return. This holder keeps the earlier result on screen while the new round
 * runs, and shows "Checking…" only for a host that has never had one.
 */
class DevicesStatusViewModel : ViewModel() {
    var statuses by mutableStateOf<Map<String, HostReachability>>(emptyMap())
        private set

    /**
     * Starts a probe round: [present] is every listed host, [probed] the hosts this round can
     * check. A host that cannot be checked now is no longer "Online", and a host that is no longer
     * listed drops out; a listed host that still has a result keeps showing it during the round.
     */
    fun beginProbe(present: Set<String>, probed: Set<String>) {
        statuses = present.associateWith { id ->
            val current = statuses[id]
            when {
                id !in probed -> HostReachability.Unknown
                current != null && current != HostReachability.Unknown -> current
                else -> HostReachability.Checking
            }
        }
    }

    /** Publishes the finished round. A probed host without a result (it timed out) is unknown. */
    fun publish(present: Set<String>, results: Map<String, HostReachability>) {
        statuses = present.associateWith { results[it] ?: HostReachability.Unknown }
    }

    fun clear() {
        statuses = emptyMap()
    }
}
