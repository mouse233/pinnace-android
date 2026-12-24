package app.pinnace.android.connection

import app.pinnace.android.data.HostAddress
import app.pinnace.android.data.HostProfile
import app.pinnace.android.data.WireGuardRepository
import app.pinnace.android.remote.CloudflareAttempt
import app.pinnace.android.remote.CloudflareManager
import app.pinnace.android.remote.TailnetManager
import app.pinnace.core.ffi.PathGroup
import app.pinnace.core.ffi.PathKind
import app.pinnace.wireguard.WireGuardConfig
import app.pinnace.wireguard.WireGuardNative
import app.pinnace.wireguard.WireGuardTcpProbe
import app.pinnace.wireguard.WireGuardTunnelManager
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One way of reaching a host. The address handed to the Rust path group is
 * always the real carrier endpoint: a direct address, or the loopback forwarder
 * that a WireGuard tunnel exposes. [label] is what diagnostics show, so a
 * tunneled route names its actual target rather than 127.0.0.1.
 */
sealed interface ConnectionRoute {
    val label: String

    /** An IP literal (already validated by [Addresses]) and port. */
    data class Direct(val address: HostAddress) : ConnectionRoute {
        override val label: String get() = Addresses.display(address)
    }

    /**
     * A loopback endpoint whose TCP and UDP ports are forwarded into a WireGuard
     * tunnel to [target]. The Rust core still performs QUIC/TLS and host
     * authentication exactly as for a direct route.
     */
    data class WireGuard(
        val localAddress: HostAddress,
        val tunnelName: String,
        val target: HostAddress,
    ) : ConnectionRoute {
        override val label: String get() = "WireGuard · ${Addresses.display(target)}"
    }

    /** A way the embedded Tailnet node adds to the path group. */
    data class Tailscale(val ip: String?, val name: String) : ConnectionRoute {
        override val label: String get() = "Tailscale · ${ip ?: name}"
    }

    /** A punched or relayed pair a Cloudflare ICE attempt adds to the path group. */
    data class Cloudflare(val name: String) : ConnectionRoute {
        override val label: String get() = "Cloudflare · $name"
    }
}

/** The routes resolved for one profile, plus whatever must be released with them. */
class RouteLease internal constructor(
    val routes: List<ConnectionRoute>,
    private val release: () -> Unit,
    private val refreshAction: () -> Unit = {},
    private val probeRemote: (suspend (timeoutMs: Int) -> WireGuardTcpProbe?)? = null,
    /** How long [prepare] may take before the route is declared unavailable. */
    val prepareBudgetMs: Long = 20_000,
    /** How long `group.connect()` may wait while remote ways race in the background. */
    val connectBudgetMs: Long = 15_000,
    internal val localNetworkPermissionBlocked: Boolean = false,
    private val exhaustedSignal: CompletableDeferred<Unit>? = null,
    private val addressUpdates: StateFlow<Long>? = null,
    private val prepareAction: (suspend (PathGroup, String?) -> Boolean)? = null,
) {
    fun close() = release()

    /**
     * Adds this route to [group]. Direct and WireGuard routes add their addresses; Tailscale
     * and Cloudflare routes run their joins concurrently against the same group.
     */
    suspend fun prepare(group: PathGroup, ownKey: String? = null): Boolean {
        prepareAction?.let { return it(group, ownKey) }
        for (route in routes) {
            when (route) {
                is ConnectionRoute.Direct ->
                    group.addAddress(route.address.host, route.address.port.toUShort())

                is ConnectionRoute.WireGuard ->
                    group.addAddress(route.localAddress.host, route.localAddress.port.toUShort())

                is ConnectionRoute.Tailscale, is ConnectionRoute.Cloudflare -> Unit
            }
        }
        return true
    }

    /** Suspends until all background remote route jobs on this lease have finished. */
    suspend fun awaitExhausted() {
        exhaustedSignal?.await()
    }

    internal fun remainingTcpWindowMs(connectStarted: Long, windowMs: Long): Long {
        val lastAddress = addressUpdates?.value ?: connectStarted
        val elapsedMs = (System.nanoTime() - maxOf(connectStarted, lastAddress)) / 1_000_000
        return (windowMs - elapsedMs).coerceAtLeast(0)
    }

    internal suspend fun connect(group: PathGroup) = if (addressUpdates != null) {
        connectWithAddressUpdates(addressUpdates, group::connect) { connection ->
            try {
                connection.shutdown()
            } catch (_: Exception) {
            } finally {
                connection.destroy()
            }
        }
    } else {
        group.connect()
    }

    /** Re-binds the carrier after Android changed networks. */
    fun refresh() = refreshAction()

    /**
     * A real TCP probe to the remote target through a WireGuard tunnel, or null
     * for a direct route (whose probe uses an ordinary LAN socket). This never
     * connects to the forwarder's loopback listener.
     */
    suspend fun probeRemoteTcp(timeoutMs: Int): WireGuardTcpProbe? = probeRemote?.invoke(timeoutMs)
}

/** Thrown when the chosen connection mode cannot produce a route. */
class RouteUnavailable(
    message: String,
    cause: Throwable? = null,
    val localNetworkPermissionRequired: Boolean = false,
) : Exception(message, cause)

internal fun routesWithLocalNetworkPermission(
    routes: List<ConnectionRoute>,
    permissionGranted: Boolean,
): List<ConnectionRoute> {
    if (permissionGranted) return routes
    val available = routes.filterNot { it is ConnectionRoute.Direct }
    if (available.isEmpty() && routes.isNotEmpty()) {
        throw RouteUnavailable(
            "Allow local network access to connect to this device.",
            localNetworkPermissionRequired = true,
        )
    }
    return available
}

interface RouteProvider {
    /** The routes to try for [profile], best first. The caller closes the lease. */
    suspend fun acquire(profile: HostProfile, allowCloudflare: Boolean = true): RouteLease
}

/** Direct IP routes only. QUIC and TCP are chosen by the Rust path group. */
object DirectRouteProvider : RouteProvider {
    override suspend fun acquire(profile: HostProfile, allowCloudflare: Boolean): RouteLease =
        RouteLease(profile.addresses.map(ConnectionRoute::Direct), release = {})
}

/**
 * Selects the person's connection routes.
 *
 * A WireGuard profile is strictly isolated inside its tunnel and never falls back to direct,
 * Tailscale, or Cloudflare routes. Every non-WireGuard profile automatically races all saved
 * Direct addresses together with signed-in Tailscale and Cloudflare ways on the same [PathGroup],
 * letting the Rust core pick the lowest-latency confirmed path.
 */
class SavedRouteProvider(
    private val tunnels: WireGuardTunnelManager,
    private val repository: WireGuardRepository,
    private val tailnet: TailnetManager,
    private val cloudflare: CloudflareManager,
    private val hasLocalNetworkPermission: () -> Boolean,
) : RouteProvider {

    override suspend fun acquire(profile: HostProfile, allowCloudflare: Boolean): RouteLease =
        if (profile.usesWireGuardOnly) {
            acquireWireGuard(profile)
        } else {
            acquireMultiRoute(profile, allowCloudflare)
        }

    private suspend fun acquireMultiRoute(
        profile: HostProfile,
        allowCloudflare: Boolean,
    ): RouteLease {
        tailnet.ensureStarted()
        cloudflare.ensureRestored()

        val wgBinding = profile.wireGuard
        val wgTunnel = wgBinding?.let { repository.get(it.tunnelId) }
        val wgValidTunnel = wgTunnel?.takeIf { WireGuardRoutes.covers(it.config, wgBinding.targetHost) }
        val tailscaleEligible = tailnet.state.value.signedIn &&
            (profile.hostKey != null || profile.tailnetIp != null)
        val cloudflareTarget = profile.hostKey ?: profile.cloudflareTargetKey
        val cloudflareEligible = allowCloudflare &&
            cloudflare.state.value.signedIn &&
            cloudflareTarget != null

        if (profile.addresses.isEmpty() && wgValidTunnel == null && !tailscaleEligible && !cloudflareEligible) {
            if (wgBinding != null && wgTunnel == null) {
                throw RouteUnavailable("The selected WireGuard tunnel no longer exists.")
            }
            if (wgBinding != null && wgTunnel != null) {
                throw RouteUnavailable("${wgBinding.targetHost} is not covered by the tunnel's AllowedIPs.")
            }
            throw RouteUnavailable("Add an address or configure WireGuard, Tailscale, or Cloudflare.")
        }

        val candidates = buildList {
            profile.addresses.forEach { add(ConnectionRoute.Direct(it)) }
            if (wgValidTunnel != null) {
                add(
                    ConnectionRoute.WireGuard(
                        localAddress = HostAddress(LOOPBACK, 0),
                        tunnelName = wgValidTunnel.name,
                        target = HostAddress(wgBinding.targetHost, wgBinding.targetPort),
                    ),
                )
            }
            if (tailscaleEligible) add(ConnectionRoute.Tailscale(profile.tailnetIp, profile.displayName))
            if (cloudflareEligible) add(ConnectionRoute.Cloudflare(profile.displayName))
        }
        val routes = routesWithLocalNetworkPermission(candidates, hasLocalNetworkPermission())
        val directAddresses = routes.filterIsInstance<ConnectionRoute.Direct>().map { it.address }
        val (literals, hostnames) = directAddresses.partition { Addresses.canonicalIp(it.host) != null }

        val leaseScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val cloudflareAttempt = AtomicReference<CloudflareAttempt?>(null)
        val wgMutex = Mutex()
        val wgLeaseRef = AtomicReference<WireGuardTunnelManager.RouteLease?>(null)
        val released = AtomicBoolean(false)
        val hasDirect = directAddresses.isNotEmpty()
        val hasWireGuard = wgValidTunnel != null
        val remoteCount = (if (hasWireGuard) 1 else 0) +
            (if (tailscaleEligible) 1 else 0) +
            (if (cloudflareEligible) 1 else 0)
        val backgroundCount = AtomicInteger(remoteCount + if (hostnames.isEmpty()) 0 else 1)
        val exhaustedSignal = if (backgroundCount.get() > 0) CompletableDeferred<Unit>() else null
        val addressUpdates = MutableStateFlow(System.nanoTime())
        val prepareBudget = when {
            cloudflareEligible -> 120_000L
            tailscaleEligible -> 40_000L
            else -> 20_000L
        }
        val connectBudget = if (hasDirect) {
            maxOf(15_000L, prepareBudget)
        } else {
            15_000L
        }

        suspend fun getOrStartWgLease(): WireGuardTunnelManager.RouteLease? {
            val tunnel = wgValidTunnel ?: return null
            val binding = wgBinding
            if (released.get()) return null
            wgLeaseRef.get()?.let { return it }
            return wgMutex.withLock {
                if (released.get()) return@withLock null
                wgLeaseRef.get()?.let { return@withLock it }
                val started = tunnels.acquireRoute(
                    key = tunnel.id,
                    config = tunnel.config,
                    targetHost = binding.targetHost,
                    targetPort = binding.targetPort,
                )
                wgLeaseRef.set(started)
                if (!released.get()) return@withLock started
                wgLeaseRef.getAndSet(null)?.release()
                null
            }
        }

        fun finishBackgroundJob() {
            if (backgroundCount.decrementAndGet() == 0) exhaustedSignal?.complete(Unit)
        }

        suspend fun addLateAddress(group: PathGroup, host: String, port: Int) {
            try {
                group.addAddress(host, port.toUShort())
            } finally {
                // The core registers the TCP address before setting up UDP, which can fail.
                addressUpdates.update { maxOf(it + 1, System.nanoTime()) }
            }
        }

        return RouteLease(
            routes = routes,
            release = {
                released.set(true)
                cloudflareAttempt.getAndSet(null)?.cancel()
                wgLeaseRef.getAndSet(null)?.release()
                leaseScope.coroutineContext[Job]?.cancel()
            },
            refreshAction = { wgLeaseRef.get()?.refresh() },
            probeRemote = if (hasWireGuard) {
                { timeoutMs ->
                    try {
                        getOrStartWgLease()?.probeTcp(timeoutMs)
                    } catch (_: WireGuardNative.Failure) {
                        null
                    }
                }
            } else {
                null
            },
            prepareBudgetMs = prepareBudget,
            connectBudgetMs = connectBudget,
            localNetworkPermissionBlocked = routes.size < candidates.size,
            exhaustedSignal = exhaustedSignal,
            addressUpdates = addressUpdates.takeIf { hostnames.isNotEmpty() || hasWireGuard },
            prepareAction = { group, ownKey ->
                for (address in literals) {
                    try {
                        group.addAddress(address.host, address.port.toUShort())
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                    }
                }
                if (hostnames.isNotEmpty()) {
                    leaseScope.launch {
                        try {
                            for (address in hostnames) {
                                if (!isActive || released.get()) break
                                try {
                                    addLateAddress(group, address.host, address.port)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                }
                            }
                        } finally {
                            finishBackgroundJob()
                        }
                    }
                }

                if (remoteCount == 0) {
                    return@RouteLease true
                }

                val firstRemote = CompletableDeferred<Boolean>()
                val remaining = AtomicInteger(remoteCount)
                val firstFailure = AtomicReference<Throwable?>(null)

                fun finishRemoteJob() {
                    finishBackgroundJob()
                    if (remaining.decrementAndGet() == 0) {
                        if (!firstRemote.isCompleted) {
                            val error = firstFailure.get()
                            if (error != null) {
                                firstRemote.completeExceptionally(error)
                            } else {
                                firstRemote.complete(false)
                            }
                        }
                    }
                }

                if (hasWireGuard) {
                    leaseScope.launch {
                        try {
                            val wgLease = getOrStartWgLease()
                            if (wgLease != null) {
                                addLateAddress(group, LOOPBACK, wgLease.localPort)
                                firstRemote.complete(true)
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: WireGuardNative.Failure) {
                            firstFailure.compareAndSet(
                                null,
                                RouteUnavailable(error.message ?: "The WireGuard tunnel could not start.", error),
                            )
                        } catch (error: Throwable) {
                            firstFailure.compareAndSet(null, error)
                        } finally {
                            finishRemoteJob()
                        }
                    }
                }

                if (tailscaleEligible) {
                    val tailscaleLabel = "Tailscale · ${profile.tailnetIp ?: profile.displayName}"
                    leaseScope.launch {
                        try {
                            val ok = tailnet.join(group, profile.hostKey, profile.tailnetIp, tailscaleLabel)
                            if (ok) firstRemote.complete(true)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            firstFailure.compareAndSet(null, error)
                        } finally {
                            finishRemoteJob()
                        }
                    }
                }

                if (cloudflareEligible) {
                    val target = cloudflareTarget
                    leaseScope.launch {
                        try {
                            val started = cloudflare.begin(
                                group = group,
                                profile = profile,
                                targetKey = target,
                                ownKey = ownKey,
                                includeProfileAddresses = false,
                            )
                            if (started != null) {
                                cloudflareAttempt.set(started)
                                if (released.get()) {
                                    cloudflareAttempt.getAndSet(null)?.cancel()
                                } else if (started.await()) {
                                    firstRemote.complete(true)
                                }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            firstFailure.compareAndSet(null, error)
                        } finally {
                            finishRemoteJob()
                        }
                    }
                }

                if (hasDirect) {
                    // Direct addresses are already probing on `group` (including TCP fallback).
                    // If a Direct/LAN path confirms, cancel redundant Cloudflare ICE/TURN work.
                    if (cloudflareEligible) {
                        leaseScope.launch {
                            while (isActive && !released.get()) {
                                if (runCatching { group.confirmed(250u) }.getOrDefault(false)) {
                                    val best = runCatching { group.best() }.getOrNull()
                                    if (best == PathKind.DIRECT || best == PathKind.LAN) {
                                        cloudflareAttempt.getAndSet(null)?.cancel()
                                        break
                                    }
                                }
                            }
                        }
                    }
                    true
                } else {
                    firstRemote.await()
                }
            },
        )
    }

    private suspend fun acquireWireGuard(profile: HostProfile): RouteLease {
        val binding = profile.wireGuard
            ?: throw RouteUnavailable("No WireGuard tunnel is selected for this device.")
        val tunnel = repository.get(binding.tunnelId)
            ?: throw RouteUnavailable("The selected WireGuard tunnel no longer exists.")
        if (!WireGuardRoutes.covers(tunnel.config, binding.targetHost)) {
            throw RouteUnavailable(
                "${binding.targetHost} is not covered by the tunnel's AllowedIPs.",
            )
        }
        val lease = try {
            tunnels.acquireRoute(
                key = tunnel.id,
                config = tunnel.config,
                targetHost = binding.targetHost,
                targetPort = binding.targetPort,
            )
        } catch (error: WireGuardNative.Failure) {
            throw RouteUnavailable(error.message ?: "The WireGuard tunnel could not start.", error)
        }
        return RouteLease(
            routes = listOf(
                ConnectionRoute.WireGuard(
                    localAddress = HostAddress(LOOPBACK, lease.localPort),
                    tunnelName = tunnel.name,
                    target = HostAddress(binding.targetHost, binding.targetPort),
                ),
            ),
            release = lease::release,
            refreshAction = lease::refresh,
            probeRemote = { timeoutMs -> lease.probeTcp(timeoutMs) },
        )
    }

    private companion object {
        const val LOOPBACK = "127.0.0.1"
    }
}

/** Prefix matching for the UI and for the route provider's own guard. */
object WireGuardRoutes {

    fun covers(config: WireGuardConfig, host: String): Boolean {
        val canonical = Addresses.canonicalIp(host) ?: return false
        val address = runCatching { InetAddress.getByName(canonical) }.getOrNull() ?: return false
        return config.peers.any { peer ->
            peer.allowedIPs.any { prefix -> matches(prefix, address) }
        }
    }

    internal fun matches(prefixText: String, address: InetAddress): Boolean {
        val slash = prefixText.lastIndexOf('/')
        if (slash <= 0) return false
        val host = Addresses.canonicalIp(prefixText.substring(0, slash)) ?: return false
        val length = prefixText.substring(slash + 1).toIntOrNull() ?: return false
        val network = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
        val networkBytes = network.address
        val addressBytes = address.address
        if (networkBytes.size != addressBytes.size) return false
        if (length !in 0..addressBytes.size * 8) return false
        var remaining = length
        for (index in addressBytes.indices) {
            if (remaining <= 0) break
            val mask = if (remaining >= 8) 0xFF else (0xFF shl (8 - remaining)) and 0xFF
            if ((networkBytes[index].toInt() xor addressBytes[index].toInt()) and mask != 0) {
                return false
            }
            remaining -= 8
        }
        return true
    }
}
