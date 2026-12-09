package app.pinnace.android.connection

import app.pinnace.android.data.ConnectionMode
import app.pinnace.android.data.HostProfile
import app.pinnace.android.data.IdentityStorage
import app.pinnace.core.ffi.PathGroup
import app.pinnace.core.ffi.PathKind
import app.pinnace.core.ffi.PinnaceException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * How a saved host answers right now.
 *
 * [Online] means the pinned host key proved itself in a TLS handshake; nothing was admitted and no
 * pairing prompt was raised. [Reachable] is the weaker answer for a host that has not been paired
 * yet, where a TCP port is all that can be checked without trusting a stranger. [label] names the
 * route the check used, so a WireGuard probe reports the tunnel target rather than 127.0.0.1.
 */
sealed interface HostReachability {
    data object Unknown : HostReachability
    data object Checking : HostReachability

    data class Online(
        val millis: Long,
        val kind: PathKind?,
        val label: String?,
    ) : HostReachability

    data class Reachable(val millis: Long, val label: String) : HostReachability
    data object Unreachable : HostReachability
    data object IdentityChanged : HostReachability
    data class Failed(val detail: String) : HostReachability
}

/**
 * Probes a saved host without starting a session, through the route the person chose.
 *
 * A paired host is confirmed through [PathGroup], which runs a QUIC/TLS handshake with the pinned
 * key; `refusedKey` separates a changed host from an unreachable one. An unpaired host only gets
 * the TCP reachability check, because accepting any key would prove nothing. The route lease is
 * released on every path, so a status sweep does not leave tunnels open.
 */
class HostProbe(
    private val identityStorage: IdentityStorage,
    private val routeProvider: RouteProvider = DirectRouteProvider,
) {

    suspend fun probe(
        profile: HostProfile,
        timeoutMs: UInt = 2_000u,
    ): HostReachability = withContext(Dispatchers.IO) {
        if (profile.connectionMode == ConnectionMode.WireGuard && profile.wireGuard == null) {
            return@withContext HostReachability.Failed("No WireGuard tunnel is selected for this device.")
        }
        val lease = try {
            routeProvider.acquire(profile)
        } catch (error: RouteUnavailable) {
            return@withContext HostReachability.Failed(
                error.message ?: "The connection route is unavailable.",
            )
        }
        try {
            if (lease.routes.isEmpty()) {
                return@withContext HostReachability.Failed("No address is saved.")
            }
            if (profile.hostKey == null) {
                return@withContext probeTcp(
                    lease.routes.first(),
                    if (profile.connectionMode == ConnectionMode.WireGuard) 8_000 else 2_500,
                )
            }
            val identity = try {
                identityStorage.loadOrCreate()
            } catch (cancelled: CancellationException) {
                throw cancelled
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
                lease.addTo(group)
                val started = System.nanoTime()
                // A cold WireGuard handshake can take longer than a direct LAN
                // handshake; still cap it so the device list never hangs.
                val wait = if (profile.connectionMode == ConnectionMode.WireGuard) {
                    maxOf(timeoutMs, 8_000u)
                } else {
                    timeoutMs
                }
                val confirmed = group.confirmed(wait)
                val millis = (System.nanoTime() - started) / 1_000_000
                when {
                    confirmed -> HostReachability.Online(
                        millis = millis,
                        kind = group.best(),
                        label = lease.routes.first().label,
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
        } finally {
            lease.close()
        }
    }

    private suspend fun probeTcp(
        route: ConnectionRoute,
        timeoutMs: Int = 2_500,
    ): HostReachability {
        val address = when (route) {
            is ConnectionRoute.Direct -> route.address
            is ConnectionRoute.WireGuard -> route.localAddress
        }
        return when (val probe = ConnectionDiagnostics.probeTcp(address, timeoutMs)) {
            is ConnectionDiagnostics.Probe.Reachable ->
                HostReachability.Reachable(probe.millis, route.label)

            is ConnectionDiagnostics.Probe.Refused -> HostReachability.Unreachable
            is ConnectionDiagnostics.Probe.TimedOut -> HostReachability.Unreachable
            is ConnectionDiagnostics.Probe.Failed -> HostReachability.Failed(probe.detail)
        }
    }
}
