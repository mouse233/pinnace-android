package app.pinnace.android.connection

import app.pinnace.android.data.HostAddress
import app.pinnace.android.data.HostProfile
import app.pinnace.android.data.WireGuardRepository
import app.pinnace.android.remote.CloudflareAttempt
import app.pinnace.android.remote.CloudflareManager
import app.pinnace.android.remote.TailnetManager
import app.pinnace.core.ffi.PathGroup
import app.pinnace.wireguard.WireGuardConfig
import app.pinnace.wireguard.WireGuardNative
import app.pinnace.wireguard.WireGuardTcpProbe
import app.pinnace.wireguard.WireGuardTunnelManager
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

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
    private val prepareAction: (suspend (PathGroup, String?) -> Boolean)? = null,
) {
    fun close() = release()

    /**
     * Adds this route to [group]. Direct and WireGuard routes only add their address; Tailscale
     * and Cloudflare routes run their own join here. Returns whether a host answered, which an
     * unpaired remote probe uses as its reachability answer.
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
class RouteUnavailable(message: String, cause: Throwable? = null) : Exception(message, cause)

interface RouteProvider {
    /** The routes to try for [profile], best first. The caller closes the lease. */
    suspend fun acquire(profile: HostProfile): RouteLease
}

/** Direct IP routes only. QUIC and TCP are chosen by the Rust path group. */
object DirectRouteProvider : RouteProvider {
    override suspend fun acquire(profile: HostProfile): RouteLease =
        RouteLease(profile.addresses.map(ConnectionRoute::Direct), release = {})
}

/**
 * Selects the person's saved connection mode. A Direct profile never falls back
 * to a tunnel, and a WireGuard profile never falls back to its direct addresses:
 * silently sending an in-tunnel target through the system network would defeat
 * the choice and could expose traffic that was meant to stay inside WireGuard.
 */
class SavedRouteProvider(
    private val tunnels: WireGuardTunnelManager,
    private val repository: WireGuardRepository,
    private val tailnet: TailnetManager,
    private val cloudflare: CloudflareManager,
) : RouteProvider {

    override suspend fun acquire(profile: HostProfile): RouteLease = when (profile.connectionMode) {
        app.pinnace.android.data.ConnectionMode.Direct ->
            RouteLease(profile.addresses.map(ConnectionRoute::Direct), release = {})

        app.pinnace.android.data.ConnectionMode.WireGuard -> acquireWireGuard(profile)
        app.pinnace.android.data.ConnectionMode.Tailscale -> acquireTailscale(profile)
        app.pinnace.android.data.ConnectionMode.Cloudflare -> acquireCloudflare(profile)
    }

    private suspend fun acquireTailscale(profile: HostProfile): RouteLease {
        tailnet.ensureStarted()
        if (!tailnet.state.value.signedIn) {
            throw RouteUnavailable("Sign in to Tailscale first.")
        }
        val ip = profile.tailnetIp
        val hostKey = profile.hostKey
        if (ip == null && hostKey == null) {
            throw RouteUnavailable("Choose a Tailscale host first.")
        }
        val label = "Tailscale · ${ip ?: profile.displayName}"
        return RouteLease(
            routes = listOf(ConnectionRoute.Tailscale(ip, profile.displayName)),
            release = {},
            prepareBudgetMs = 40_000,
            prepareAction = { group, _ -> tailnet.join(group, hostKey, ip, label) },
        )
    }

    private suspend fun acquireCloudflare(profile: HostProfile): RouteLease {
        cloudflare.ensureRestored()
        if (!cloudflare.state.value.signedIn) {
            throw RouteUnavailable("Sign in to Cloudflare first.")
        }
        // The pinned key, when there is one, is the authoritative mailbox address; the
        // discovered key only stands in before the first pairing.
        val target = profile.hostKey ?: profile.cloudflareTargetKey
            ?: throw RouteUnavailable("Choose a Cloudflare host first.")
        val attempt = AtomicReference<CloudflareAttempt?>(null)
        val released = AtomicBoolean(false)
        return RouteLease(
            routes = listOf(ConnectionRoute.Cloudflare(profile.displayName)),
            release = {
                released.set(true)
                attempt.getAndSet(null)?.cancel()
            },
            prepareBudgetMs = 120_000,
            prepareAction = { group, ownKey ->
                val started = cloudflare.begin(group, profile, target, ownKey)
                attempt.set(started)
                if (released.get()) {
                    attempt.getAndSet(null)?.cancel()
                    false
                } else {
                    started.await()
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
