package app.pinnace.android.ui.devices

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.pinnace.android.connection.HostReachability
import app.pinnace.android.data.HostProfile
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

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

    internal suspend fun probeHosts(
        hosts: List<HostProfile>,
        canReachLan: Boolean,
        tailnetSignedIn: suspend () -> Boolean,
        probe: suspend (HostProfile) -> HostReachability,
    ) = coroutineScope {
        // Wait for stored sign-in before excluding Tailnet-only hosts on a cold launch.
        val tailnetCandidates = hosts.filter {
            !it.usesWireGuardOnly && (it.hostKey != null || it.tailnetIp != null)
        }
        val tailnetIds = if (tailnetCandidates.isNotEmpty() && tailnetSignedIn()) {
            tailnetCandidates.mapTo(mutableSetOf()) { it.id }
        } else {
            emptySet()
        }
        // Foreground checks never poll Cloudflare D1.
        val eligible = hosts.filter {
            it.wireGuard != null || it.id in tailnetIds ||
                (!it.usesWireGuardOnly && it.addresses.isNotEmpty() && canReachLan)
        }
        beginProbe(hosts.mapTo(mutableSetOf()) { it.id }, eligible.mapTo(mutableSetOf()) { it.id })
        val permits = Semaphore(4)
        for (host in eligible) {
            launch {
                permits.withPermit {
                    // Queue time should not consume a cold tunnel's handshake budget.
                    val slow = host.wireGuard != null || host.id in tailnetIds
                    val result = withTimeoutOrNull(if (slow) 15_000L else 8_000L) { probe(host) }
                    publish(host.id, result ?: HostReachability.Unknown)
                }
            }
        }
    }

    internal fun publish(id: String, result: HostReachability) {
        statuses = statuses + (id to result)
    }

    fun clear() {
        statuses = emptyMap()
    }
}
