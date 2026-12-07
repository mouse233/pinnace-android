package app.pinnace.android.connection

import app.pinnace.android.data.HostAddress
import app.pinnace.android.data.HostProfile
import app.pinnace.core.ffi.PathGroup

/**
 * One way of reaching a host. The MVP ships [Direct] only; embedded Tailscale and WireGuard add variants
 * here and a [RouteProvider] that produces them, without changing the session layer.
 */
sealed interface ConnectionRoute {
    val label: String

    /** An IP literal (already validated by [Addresses]) and port. */
    data class Direct(val address: HostAddress) : ConnectionRoute {
        override val label: String get() = Addresses.display(address)
    }
}

interface RouteProvider {
    /** The routes to try for [profile], best first. */
    fun routesFor(profile: HostProfile): List<ConnectionRoute>
}

/**
 * Direct IP routes only. QUIC and TCP are chosen by the Rust path group from the same address; a future
 * Tailscale provider would add a route that joins the group through a Tailnet peer instead.
 */
object DirectRouteProvider : RouteProvider {
    override fun routesFor(profile: HostProfile): List<ConnectionRoute> =
        profile.addresses.map(ConnectionRoute::Direct)
}

/**
 * Adds every route to [group]. Returns the labels added, for diagnostics.
 */
internal suspend fun RouteProvider.addTo(group: PathGroup, profile: HostProfile): List<String> {
    val added = mutableListOf<String>()
    for (route in routesFor(profile)) {
        when (route) {
            is ConnectionRoute.Direct -> {
                group.addAddress(route.address.host, route.address.port.toUShort())
                added += route.label
            }
        }
    }
    return added
}
