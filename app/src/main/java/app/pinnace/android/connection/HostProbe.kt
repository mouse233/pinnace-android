package app.pinnace.android.connection

import app.pinnace.android.data.ConnectionMode
import app.pinnace.android.data.HostProfile
import app.pinnace.android.data.IdentityStorage
import app.pinnace.core.ffi.PathGroup
import app.pinnace.core.ffi.PathKind
import app.pinnace.core.ffi.PinnaceException
import app.pinnace.wireguard.WireGuardProbeOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * How a saved host answers right now.
 *
 * [Online] means the pinned host key proved itself in a TLS/QUIC handshake; nothing was admitted and no
 * pairing prompt was raised. [Reachable] is the weaker answer for a host that has not been paired
 * yet, where a TCP handshake is all that can be checked without trusting a stranger. [label] names
 * the route the check used, so a WireGuard probe reports the tunnel target rather than 127.0.0.1.
 *
 * [Refused] and [TimedOut] keep the remote probe's distinction: a closed target port is not the same
 * as a peer or path that never answered.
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
    data class Refused(val detail: String, val label: String? = null) : HostReachability
    data class TimedOut(val timeoutMs: Int, val label: String? = null) : HostReachability
    data object Unreachable : HostReachability
    data object IdentityChanged : HostReachability
    data class Failed(val detail: String) : HostReachability
}

/**
 * Probes a saved host without starting a session, through the route the person chose.
 *
 * A paired host is confirmed by the Rust core's real transport handshake with the pinned key. This
 * deliberately does not wait on `confirmed()` first: that call observes only QUIC probes, while the
 * QUIC/TCP race lives in `connect()`. Calling `connect()` directly lets a TCP-only network succeed
 * and still rejects a changed host key.
 *
 * An unpaired WireGuard host is probed by dialing the real target through gVisor, never by opening
 * the forwarder's loopback listener, which would prove nothing about the remote side. A direct
 * unpaired host keeps the existing TCP reachability check.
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
            val route = lease.routes.firstOrNull()
                ?: return@withContext HostReachability.Failed("No address is saved.")
            val hostKey = profile.hostKey
            if (hostKey == null) {
                return@withContext when (route) {
                    is ConnectionRoute.Direct -> probeDirectTcp(route)
                    is ConnectionRoute.WireGuard ->
                        probeRemoteTcp(lease, route, wireGuardProbeTimeout(timeoutMs))

                    is ConnectionRoute.Tailscale, is ConnectionRoute.Cloudflare ->
                        probeRemoteWay(lease, route, timeoutMs)
                }
            }
            probeAuthenticated(profile, lease, route, hostKey, timeoutMs)
        } finally {
            lease.close()
        }
    }

    /**
     * Verifies a paired host through the Rust core. `connect()` owns the QUIC/TCP race; a short
     * outer timeout bounds the wait when neither carrier can reach the host.
     */
    private suspend fun probeAuthenticated(
        profile: HostProfile,
        lease: RouteLease,
        route: ConnectionRoute,
        hostKey: String,
        timeoutMs: UInt,
    ): HostReachability {
        val identity = try {
            identityStorage.loadOrCreate()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return HostReachability.Failed(error.message ?: error.javaClass.simpleName)
        }
        val group = try {
            PathGroup(identity, listOf(hostKey))
        } catch (error: PinnaceException) {
            identity.destroy()
            return HostReachability.Failed(error.message ?: "Path group failed.")
        }
        val prepareBudget = minOf(lease.prepareBudgetMs, MAX_REMOTE_PROBE_PREPARE_MS)
        val wait = when (profile.connectionMode) {
            ConnectionMode.WireGuard -> maxOf(timeoutMs, 10_000u)
            ConnectionMode.Tailscale, ConnectionMode.Cloudflare ->
                maxOf(timeoutMs, prepareBudget.toUInt() + 15_000u)

            ConnectionMode.Direct -> maxOf(timeoutMs, 5_000u)
        }
        try {
            val prepared = try {
                withTimeout(prepareBudget) { lease.prepare(group, identity.key()) }
            } catch (_: TimeoutCancellationException) {
                if (group.refusedKey()) return HostReachability.IdentityChanged
                return HostReachability.TimedOut(prepareBudget.toInt(), route.label)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (group.refusedKey() || (error is PinnaceException && error.indicatesKeyMismatch())) {
                    return HostReachability.IdentityChanged
                }
                return HostReachability.Failed(error.message ?: "The route failed.")
            }
            if (!prepared) {
                return if (group.refusedKey()) {
                    HostReachability.IdentityChanged
                } else {
                    HostReachability.TimedOut(prepareBudget.toInt(), route.label)
                }
            }
            val started = System.nanoTime()
            val connection = try {
                withTimeout(wait.toLong()) { group.connect() }
            } catch (timedOut: TimeoutCancellationException) {
                return if (group.refusedKey()) {
                    HostReachability.IdentityChanged
                } else {
                    HostReachability.TimedOut(wait.toInt(), route.label)
                }
            } catch (error: PinnaceException) {
                return when {
                    group.refusedKey() || error.indicatesKeyMismatch() ->
                        HostReachability.IdentityChanged

                    error is PinnaceException.Dead ->
                        HostReachability.TimedOut(wait.toInt(), route.label)

                    else -> HostReachability.Failed(error.message ?: "The probe failed.")
                }
            }
            val millis = (System.nanoTime() - started) / 1_000_000
            try {
                connection.close()
            } catch (_: Exception) {
            }
            return HostReachability.Online(
                millis = millis,
                kind = group.best(),
                // The Rust group was handed 127.0.0.1 for a tunneled route; the
                // route's own label names the real target.
                label = route.label,
            )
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

    /**
     * An unpaired Tailscale/Cloudflare host: the route's own join confirms that some host answered
     * over the way. It is reachability, not identity; pairing still proves the key.
     */
    private suspend fun probeRemoteWay(
        lease: RouteLease,
        route: ConnectionRoute,
        timeoutMs: UInt,
    ): HostReachability {
        val identity = try {
            identityStorage.loadOrCreate()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return HostReachability.Failed(error.message ?: error.javaClass.simpleName)
        }
        val group = try {
            PathGroup(identity, null)
        } catch (error: PinnaceException) {
            identity.destroy()
            return HostReachability.Failed(error.message ?: "Path group failed.")
        }
        val budget = maxOf(timeoutMs.toLong(), minOf(lease.prepareBudgetMs, MAX_REMOTE_PROBE_PREPARE_MS))
        val started = System.nanoTime()
        return try {
            val prepared = withTimeout(budget) { lease.prepare(group, identity.key()) }
            val millis = (System.nanoTime() - started) / 1_000_000
            if (prepared) {
                HostReachability.Reachable(millis, route.label)
            } else {
                HostReachability.TimedOut(budget.toInt(), route.label)
            }
        } catch (_: TimeoutCancellationException) {
            HostReachability.TimedOut(budget.toInt(), route.label)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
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

    private suspend fun probeRemoteTcp(
        lease: RouteLease,
        route: ConnectionRoute.WireGuard,
        timeoutMs: UInt,
    ): HostReachability {
        val result = lease.probeRemoteTcp(timeoutMs.toInt())
            ?: return HostReachability.Failed("The WireGuard probe is unavailable.")
        return when (result.outcome) {
            WireGuardProbeOutcome.Reachable ->
                HostReachability.Reachable(result.millis, route.label)

            WireGuardProbeOutcome.Refused ->
                HostReachability.Refused(result.detail, route.label)

            WireGuardProbeOutcome.Timeout ->
                HostReachability.TimedOut(timeoutMs.toInt(), route.label)

            WireGuardProbeOutcome.Unreachable ->
                HostReachability.Unreachable

            WireGuardProbeOutcome.Unavailable ->
                HostReachability.Failed(result.detail.ifBlank { "The WireGuard tunnel is not running." })

            // The app cancels the coroutine that owns the probe; let cancellation
            // propagate instead of turning it into an offline status.
            WireGuardProbeOutcome.Canceled ->
                throw CancellationException("The WireGuard probe was canceled.")

            WireGuardProbeOutcome.Failed ->
                HostReachability.Failed(result.detail.ifBlank { "The probe failed." })
        }
    }

    private suspend fun probeDirectTcp(route: ConnectionRoute.Direct): HostReachability =
        when (val probe = ConnectionDiagnostics.probeTcp(route.address)) {
            is ConnectionDiagnostics.Probe.Reachable ->
                HostReachability.Reachable(probe.millis, route.label)

            is ConnectionDiagnostics.Probe.Refused ->
                HostReachability.Refused(probe.detail, route.label)

            is ConnectionDiagnostics.Probe.TimedOut ->
                HostReachability.TimedOut(probe.timeoutMs, route.label)

            is ConnectionDiagnostics.Probe.Failed ->
                HostReachability.Failed(probe.detail)
        }

    private fun wireGuardProbeTimeout(timeoutMs: UInt): UInt = maxOf(timeoutMs, 8_000u)

    /**
     * rustls reports a wrong pinned certificate as an InvalidCertificate error;
     * the generic typed error only says Network. This keeps the UI's "different
     * device" diagnosis for a TCP-only mismatch.
     */
    private fun PinnaceException.indicatesKeyMismatch(): Boolean {
        if (this !is PinnaceException.Network) return false
        return detail.contains("ApplicationVerificationFailure", ignoreCase = true) ||
            detail.contains("InvalidCertificate", ignoreCase = true)
    }

    private companion object {
        const val MAX_REMOTE_PROBE_PREPARE_MS = 65_000L
    }
}
