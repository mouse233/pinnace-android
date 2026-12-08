package app.pinnace.android.connection

import app.pinnace.android.data.HostProfile
import app.pinnace.android.data.IdentityStorage
import app.pinnace.core.ffi.PathGroup
import app.pinnace.core.ffi.PathKind
import app.pinnace.core.ffi.PinnaceException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * How a saved host answers right now.
 *
 * [Online] means the pinned host key proved itself in a TLS handshake; nothing was admitted and no
 * pairing prompt was raised. [Reachable] is the weaker answer for a host that has not been paired
 * yet, where a TCP port is all that can be checked without trusting a stranger.
 */
sealed interface HostReachability {
    data object Unknown : HostReachability
    data object Checking : HostReachability

    data class Online(
        val millis: Long,
        val kind: PathKind?,
        val label: String?,
    ) : HostReachability

    data class Reachable(val millis: Long) : HostReachability
    data object Unreachable : HostReachability
    data object IdentityChanged : HostReachability
    data class Failed(val detail: String) : HostReachability
}

/**
 * Probes a saved host without starting a session.
 *
 * A paired host is confirmed through [PathGroup], which runs a QUIC/TLS handshake with the pinned
 * key; `refusedKey` separates a changed host from an unreachable one. An unpaired host only gets
 * the TCP reachability check, because accepting any key would prove nothing.
 */
class HostProbe(
    private val identityStorage: IdentityStorage,
) {

    suspend fun probe(
        profile: HostProfile,
        timeoutMs: UInt = 2_000u,
    ): HostReachability = withContext(Dispatchers.IO) {
        if (profile.addresses.isEmpty()) {
            return@withContext HostReachability.Failed("No address is saved.")
        }
        if (profile.hostKey == null) {
            return@withContext probeTcp(profile)
        }
        val identity = try {
            identityStorage.loadOrCreate()
        } catch (error: Exception) {
            return@withContext HostReachability.Failed(
                error.message ?: error.javaClass.simpleName,
            )
        }
        val group = try {
            PathGroup(identity, listOf(profile.hostKey))
        } catch (error: PinnaceException) {
            identity.destroy()
            return@withContext HostReachability.Failed(error.message ?: "Path group failed.")
        }
        try {
            profile.addresses.forEach { address ->
                group.addAddress(address.host, address.port.toUShort())
            }
            val started = System.nanoTime()
            val confirmed = group.confirmed(timeoutMs)
            val millis = (System.nanoTime() - started) / 1_000_000
            when {
                confirmed -> HostReachability.Online(
                    millis = millis,
                    kind = group.best(),
                    label = group.active()?.label,
                )

                group.refusedKey() -> HostReachability.IdentityChanged
                else -> HostReachability.Unreachable
            }
        } catch (error: PinnaceException) {
            HostReachability.Failed(error.message ?: "The probe failed.")
        } finally {
            try {
                group.destroy()
            } catch (_: Exception) {
            }
            try {
                identity.destroy()
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun probeTcp(profile: HostProfile): HostReachability {
        val address = profile.addresses.first()
        return when (val probe = ConnectionDiagnostics.probeTcp(address)) {
            is ConnectionDiagnostics.Probe.Reachable -> HostReachability.Reachable(probe.millis)
            is ConnectionDiagnostics.Probe.Refused -> HostReachability.Unreachable
            is ConnectionDiagnostics.Probe.TimedOut -> HostReachability.Unreachable
            is ConnectionDiagnostics.Probe.Failed -> HostReachability.Failed(probe.detail)
        }
    }
}
