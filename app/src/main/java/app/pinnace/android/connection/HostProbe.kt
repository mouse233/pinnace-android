package app.pinnace.android.connection

import app.pinnace.android.data.DiscoveredTailnetHost
import app.pinnace.android.data.HostAddress
import app.pinnace.android.data.HostProfile
import app.pinnace.android.data.IdentityStorage
import app.pinnace.android.data.WireGuardRepository
import app.pinnace.android.remote.CloudflareAttempt
import app.pinnace.android.remote.CloudflareManager
import app.pinnace.android.remote.TailnetManager
import app.pinnace.core.ffi.Identity
import app.pinnace.core.ffi.PathGroup
import app.pinnace.core.ffi.PathKind
import app.pinnace.core.ffi.PinnaceException
import app.pinnace.core.ffi.TailnetPeer
import app.pinnace.core.ffi.use
import app.pinnace.wireguard.WireGuardProbeOutcome
import app.pinnace.wireguard.WireGuardTunnelManager
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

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
    data class VersionMismatch(val peer: UByte, val own: UByte) : HostReachability
    data class Failed(val detail: String) : HostReachability
}

/** Reachability result for an automatic remote route (Tailscale or Cloudflare) on the Edit screen. */
data class RemoteRouteStatus(
    val kind: PathKind?,
    val millis: Long,
)

/**
 * Probes a saved host without starting a session, through all eligible routes.
 *
 * A paired host is confirmed by the Rust core's real transport handshake with the pinned key.
 * Foreground device-list checks pass `allowCloudflare = false` so the D1 mailbox is never polled
 * automatically; explicit test actions pass `allowCloudflare = true`.
 */
class HostProbe(
    private val identityStorage: IdentityStorage,
    private val routeProvider: RouteProvider = DirectRouteProvider,
    private val tailnet: TailnetManager? = null,
    private val cloudflare: CloudflareManager? = null,
    private val tunnels: WireGuardTunnelManager? = null,
    private val wireGuardRepository: WireGuardRepository? = null,
) {

    suspend fun probe(
        profile: HostProfile,
        timeoutMs: UInt = 2_000u,
        allowCloudflare: Boolean = true,
    ): HostReachability = withContext(Dispatchers.IO) {
        if (profile.usesWireGuardOnly && profile.wireGuard == null) {
            return@withContext HostReachability.Failed("No WireGuard tunnel is selected for this device.")
        }
        val lease = try {
            routeProvider.acquire(profile, allowCloudflare = allowCloudflare)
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
                val directAddresses = lease.routes.filterIsInstance<ConnectionRoute.Direct>().map { it.address }
                val wgRoute = lease.routes.filterIsInstance<ConnectionRoute.WireGuard>().firstOrNull()
                val hasTailOrCf = lease.routes.any {
                    it is ConnectionRoute.Tailscale || it is ConnectionRoute.Cloudflare
                }
                return@withContext when {
                    profile.usesWireGuardOnly && wgRoute != null ->
                        probeRemoteTcp(lease, wgRoute, wireGuardProbeTimeout(timeoutMs))

                    directAddresses.isEmpty() && wgRoute != null && !hasTailOrCf ->
                        probeRemoteTcp(lease, wgRoute, wireGuardProbeTimeout(timeoutMs))

                    lease.routes.all { it is ConnectionRoute.Direct } ->
                        probeFirstDirectTcp(directAddresses)

                    directAddresses.isEmpty() && wgRoute == null ->
                        probeRemoteWay(lease, route, timeoutMs)

                    else -> probeUnpairedMultiRoute(
                        addresses = directAddresses,
                        lease = lease,
                        route = route,
                        wgRoute = wgRoute,
                        hasTailOrCf = hasTailOrCf,
                        timeoutMs = timeoutMs,
                    )
                }
            }
            probeAuthenticated(profile, lease, route, hostKey, timeoutMs)
        } finally {
            lease.close()
        }
    }

    /** Probes only Direct IP addresses (without remote routes), for per-route feedback in EditHostScreen. */
    suspend fun probeDirect(
        addresses: List<HostAddress>,
        hostKey: String?,
        timeoutMs: UInt = 3_000u,
    ): HostReachability = withContext(Dispatchers.IO) {
        if (addresses.isEmpty()) {
            return@withContext HostReachability.Failed("No address is saved.")
        }
        val lease = DirectRouteProvider.acquire(HostProfile(id = "direct-probe", name = "", addresses = addresses))
        try {
            if (hostKey == null) {
                probeFirstDirectTcp(addresses)
            } else {
                probeAuthenticated(
                    profile = HostProfile(id = "direct-probe", name = "", addresses = addresses, hostKey = hostKey),
                    lease = lease,
                    route = lease.routes.first(),
                    hostKey = hostKey,
                    timeoutMs = timeoutMs,
                )
            }
        } finally {
            lease.close()
        }
    }

    /** Probes whether [profile] is reachable through its configured WireGuard tunnel, or null if unavailable. */
    suspend fun probeWireGuard(
        profile: HostProfile,
        timeoutMs: Long = 10_000L,
    ): RemoteRouteStatus? = withContext(Dispatchers.IO) {
        val manager = tunnels ?: return@withContext null
        val repo = wireGuardRepository ?: return@withContext null
        val binding = profile.wireGuard ?: return@withContext null
        val tunnel = repo.get(binding.tunnelId) ?: return@withContext null
        if (!WireGuardRoutes.covers(tunnel.config, binding.targetHost)) return@withContext null

        val wgLease = try {
            manager.acquireRoute(
                key = tunnel.id,
                config = tunnel.config,
                targetHost = binding.targetHost,
                targetPort = binding.targetPort,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return@withContext null
        }

        try {
            val hostKey = profile.hostKey
            if (hostKey == null) {
                val tcp = withTimeoutOrNull(timeoutMs) { wgLease.probeTcp(timeoutMs.toInt()) }
                    ?: return@withContext null
                return@withContext if (tcp.outcome == WireGuardProbeOutcome.Reachable) {
                    RemoteRouteStatus(kind = null, millis = tcp.millis)
                } else {
                    null
                }
            }

            val identity = runCatching { identityStorage.loadOrCreate() }.getOrNull()
                ?: return@withContext null
            val group = try {
                PathGroup(identity, listOf(hostKey))
            } catch (_: PinnaceException) {
                identity.destroy()
                return@withContext null
            }
            val started = System.nanoTime()
            try {
                group.addAddress("127.0.0.1", wgLease.localPort.toUShort())
                withTimeoutOrNull(timeoutMs) {
                    group.connect().use { connection ->
                        val millis = (System.nanoTime() - started) / 1_000_000
                        try {
                            RemoteRouteStatus(kind = group.best(), millis = millis)
                        } finally {
                            runCatching { connection.shutdown() }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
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
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } finally {
            wgLease.release()
        }
    }

    /** Identifies Pinnace hosts by their Tailnet transport handshake before admission. */
    internal fun discoverTailnetHosts(peers: List<TailnetPeer>): Flow<DiscoveredTailnetHost> = channelFlow {
        val manager = tailnet ?: return@channelFlow
        val identity = try {
            identityStorage.loadOrCreate()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return@channelFlow
        }
        identity.use {
            coroutineScope {
                val permits = Semaphore(4)
                for (peer in peers) {
                    launch {
                        val key = permits.withPermit { confirmTailnetHostKey(manager, identity, peer) }
                        if (key != null) send(DiscoveredTailnetHost(peer.name.ifBlank { peer.ip }, peer.ip, key))
                    }
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun confirmTailnetHostKey(
        manager: TailnetManager,
        identity: Identity,
        peer: TailnetPeer,
    ): String? = try {
        withTimeoutOrNull(10_000L) {
            PathGroup(identity, null).use { group ->
                // An explicit IP and no key keep this probe on this peer alone.
                if (!manager.join(group, null, peer.ip, peer.name)) return@use null
                group.connect().use { connection ->
                    try {
                        connection.peerKey()
                    } finally {
                        connection.shutdown()
                    }
                }
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    /** Probes whether [profile] is reachable via the embedded Tailscale node, or null if unavailable. */
    suspend fun probeTailscale(
        profile: HostProfile,
        timeoutMs: Long = 10_000L,
    ): RemoteRouteStatus? = withContext(Dispatchers.IO) {
        val manager = tailnet ?: return@withContext null
        manager.ensureStarted()
        if (!manager.state.value.signedIn) return@withContext null
        if (profile.hostKey == null && profile.tailnetIp == null) return@withContext null

        val identity = runCatching { identityStorage.loadOrCreate() }.getOrNull() ?: return@withContext null
        val group = try {
            PathGroup(identity, profile.hostKey?.let { listOf(it) })
        } catch (_: PinnaceException) {
            identity.destroy()
            return@withContext null
        }
        val started = System.nanoTime()
        try {
            val label = "Tailscale · ${profile.tailnetIp ?: profile.displayName}"
            val ok = withTimeoutOrNull(timeoutMs) {
                manager.join(group, profile.hostKey, profile.tailnetIp, label)
            }
            if (ok != true) return@withContext null
            val millis = (System.nanoTime() - started) / 1_000_000
            RemoteRouteStatus(kind = group.best(), millis = millis)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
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

    /** Probes whether [profile] is listed and reachable via Cloudflare ICE, or null if unavailable. */
    suspend fun probeCloudflare(
        profile: HostProfile,
        timeoutMs: Long = 45_000L,
    ): RemoteRouteStatus? = withContext(Dispatchers.IO) {
        val manager = cloudflare ?: return@withContext null
        manager.ensureRestored()
        if (!manager.state.value.signedIn) return@withContext null
        val target = profile.hostKey ?: profile.cloudflareTargetKey ?: return@withContext null

        val identity = runCatching { identityStorage.loadOrCreate() }.getOrNull() ?: return@withContext null
        val group = try {
            PathGroup(identity, profile.hostKey?.let { listOf(it) })
        } catch (_: PinnaceException) {
            identity.destroy()
            return@withContext null
        }
        var attempt: CloudflareAttempt? = null
        val started = System.nanoTime()
        try {
            val startedAttempt = manager.begin(
                group = group,
                profile = profile,
                targetKey = target,
                ownKey = identity.key(),
                includeProfileAddresses = false,
            ) ?: return@withContext null
            attempt = startedAttempt
            val ok = withTimeoutOrNull(timeoutMs) { startedAttempt.await() }
            if (ok != true) return@withContext null
            val millis = (System.nanoTime() - started) / 1_000_000
            RemoteRouteStatus(kind = group.best(), millis = millis)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } finally {
            attempt?.cancel()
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
        val hasRemote = lease.routes.any {
            it is ConnectionRoute.Tailscale || it is ConnectionRoute.Cloudflare
        }
        val hasWg = lease.routes.any { it is ConnectionRoute.WireGuard }
        val directWaitMs = if (profile.usesWireGuardOnly || hasWg) {
            maxOf(timeoutMs, 10_000u).toLong()
        } else {
            maxOf(timeoutMs, 5_000u).toLong()
        }
        val wait = when {
            profile.usesWireGuardOnly -> directWaitMs
            hasRemote -> maxOf(directWaitMs, minOf(lease.connectBudgetMs, MAX_REMOTE_PROBE_PREPARE_MS) + 5_000L)
            else -> directWaitMs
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
            val exhaustedEarly = AtomicBoolean(false)
            val connection = try {
                withTimeout(wait) {
                    coroutineScope {
                        val beganAt = System.nanoTime()
                        val connectDeferred = async(Dispatchers.IO) { lease.connect(group) }
                        val exhaustWatcher = if (wait > directWaitMs) {
                            launch {
                                lease.awaitExhausted()
                                withContext(Dispatchers.IO) { group.settled() }
                                val remaining = lease.remainingTcpWindowMs(beganAt, directWaitMs)
                                if (remaining > 0) delay(remaining)
                                exhaustedEarly.set(true)
                                connectDeferred.cancel()
                            }
                        } else {
                            null
                        }
                        try {
                            connectDeferred.await()
                        } finally {
                            exhaustWatcher?.cancel()
                        }
                    }
                }
            } catch (_: TimeoutCancellationException) {
                return if (group.refusedKey()) {
                    HostReachability.IdentityChanged
                } else {
                    HostReachability.TimedOut(wait.toInt(), route.label)
                }
            } catch (cancelled: CancellationException) {
                if (exhaustedEarly.get()) {
                    return if (group.refusedKey()) {
                        HostReachability.IdentityChanged
                    } else {
                        HostReachability.TimedOut(wait.toInt(), route.label)
                    }
                }
                throw cancelled
            } catch (error: PinnaceException) {
                return when {
                    group.refusedKey() || error.indicatesKeyMismatch() ->
                        HostReachability.IdentityChanged

                    error is PinnaceException.VersionMismatch ->
                        HostReachability.VersionMismatch(error.peer, error.own)

                    error is PinnaceException.Dead ->
                        HostReachability.TimedOut(wait.toInt(), route.label)

                    else -> HostReachability.Failed(error.message ?: "The probe failed.")
                }
            }
            val millis = (System.nanoTime() - started) / 1_000_000
            val wgRoute = lease.routes.filterIsInstance<ConnectionRoute.WireGuard>().firstOrNull()
            val rawLabel = runCatching { group.active()?.label }.getOrNull()
            val activeLabel = when {
                rawLabel == null -> null
                wgRoute != null && rawLabel.startsWith("127.0.0.1") -> wgRoute.label
                else -> rawLabel
            }
            try {
                connection.shutdown()
            } catch (_: Exception) {
            }
            return HostReachability.Online(
                millis = millis,
                kind = group.best(),
                label = if (profile.usesWireGuardOnly) route.label else activeLabel ?: route.label,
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

    private suspend fun probeUnpairedMultiRoute(
        addresses: List<HostAddress>,
        lease: RouteLease,
        route: ConnectionRoute,
        wgRoute: ConnectionRoute.WireGuard?,
        hasTailOrCf: Boolean,
        timeoutMs: UInt,
    ): HostReachability = coroutineScope {
        val jobCount = (if (addresses.isNotEmpty()) 1 else 0) +
            (if (wgRoute != null) 1 else 0) +
            (if (hasTailOrCf) 1 else 0)
        if (jobCount == 0) return@coroutineScope HostReachability.TimedOut(timeoutMs.toInt(), route.label)
        val winner = CompletableDeferred<HostReachability>()
        val remaining = AtomicInteger(jobCount)
        val directJob = if (addresses.isNotEmpty()) {
            launch {
                try {
                    val res = probeFirstDirectTcp(addresses)
                    if (res is HostReachability.Reachable) winner.complete(res)
                } finally {
                    if (remaining.decrementAndGet() == 0 && !winner.isCompleted) {
                        winner.complete(HostReachability.TimedOut(timeoutMs.toInt(), route.label))
                    }
                }
            }
        } else {
            null
        }
        val wgJob = if (wgRoute != null) {
            launch {
                try {
                    val res = probeRemoteTcp(lease, wgRoute, wireGuardProbeTimeout(timeoutMs))
                    if (res is HostReachability.Reachable) winner.complete(res)
                } finally {
                    if (remaining.decrementAndGet() == 0 && !winner.isCompleted) {
                        winner.complete(HostReachability.TimedOut(timeoutMs.toInt(), route.label))
                    }
                }
            }
        } else {
            null
        }
        val remoteJob = if (hasTailOrCf) {
            launch {
                try {
                    val res = probeRemoteWay(lease, route, timeoutMs)
                    if (res is HostReachability.Reachable) winner.complete(res)
                } finally {
                    if (remaining.decrementAndGet() == 0 && !winner.isCompleted) {
                        winner.complete(HostReachability.TimedOut(timeoutMs.toInt(), route.label))
                    }
                }
            }
        } else {
            null
        }
        try {
            winner.await()
        } finally {
            directJob?.cancel()
            wgJob?.cancel()
            remoteJob?.cancel()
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
            val prepared = withTimeoutOrNull(budget) { lease.prepare(group, identity.key()) }
            if (prepared != true) {
                return HostReachability.TimedOut(budget.toInt(), route.label)
            }
            if (lease.routes.any { it !is ConnectionRoute.Direct }) {
                val confirmed = awaitRemoteConfirmation(
                    budget,
                    confirm = { group.confirmed(budget.toUInt()) },
                    settled = {
                        lease.awaitExhausted()
                        group.settled()
                        group.best() != null
                    },
                )
                if (!confirmed) return HostReachability.TimedOut(budget.toInt(), route.label)
            }
            val millis = (System.nanoTime() - started) / 1_000_000
            val activeLabel = runCatching { group.active()?.label }.getOrNull()
            HostReachability.Reachable(millis, activeLabel ?: route.label)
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

    private suspend fun probeFirstDirectTcp(addresses: List<HostAddress>): HostReachability {
        if (addresses.isEmpty()) return HostReachability.Failed("No address is saved.")
        var fallback: HostReachability = HostReachability.Unreachable
        for (address in addresses) {
            val route = ConnectionRoute.Direct(address)
            val result = probeDirectTcp(route)
            if (result is HostReachability.Reachable) return result
            fallback = result
        }
        return fallback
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

// Settling can win the race even when a path answered. The winning waiter must
// return evidence of a confirmed path before we report a reachable host.
internal suspend fun awaitRemoteConfirmation(
    budgetMs: Long,
    confirm: suspend () -> Boolean,
    settled: suspend () -> Boolean,
): Boolean = withTimeoutOrNull(budgetMs) {
    coroutineScope {
        val result = CompletableDeferred<Boolean>()
        val confirmation = launch { result.complete(confirm()) }
        val exhaustion = launch { result.complete(settled()) }
        try {
            result.await()
        } finally {
            confirmation.cancel()
            exhaustion.cancel()
        }
    }
} ?: false
