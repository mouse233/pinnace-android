package app.pinnace.android.ui.remote

import app.pinnace.android.connection.ConnectionRoute
import app.pinnace.android.data.HostAddress
import app.pinnace.core.ffi.ActivePath
import app.pinnace.core.ffi.Carrier
import app.pinnace.core.ffi.PathKind
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsPathLabelTest {

    @Test
    fun `direct route formats path kind and carrier`() {
        val route = ConnectionRoute.Direct(HostAddress("192.168.1.10", 9888))
        val active = activePath(PathKind.LAN, "192.168.1.10")
        assertEquals("LAN · QUIC", statsPathLabel(listOf(route), active, PathKind.LAN, Carrier.QUIC))
        assertEquals(
            "Relayed · TCP",
            statsPathLabel(listOf(route), active, PathKind.RELAYED, Carrier.STREAM),
        )
    }

    @Test
    fun `wireguard route names tunnel instead of loopback path kind`() {
        val route = ConnectionRoute.WireGuard(
            localAddress = HostAddress("127.0.0.1", 41234),
            tunnelName = "Home",
            target = HostAddress("10.0.0.2", 9888),
        )
        val active = activePath(PathKind.LAN, "127.0.0.1")
        assertEquals(
            "WireGuard · Home · QUIC",
            statsPathLabel(listOf(route), active, PathKind.LAN, Carrier.QUIC),
        )
    }

    @Test
    fun `wireguard lease names its tunnel before the core confirms a way`() {
        val route = ConnectionRoute.WireGuard(
            localAddress = HostAddress("127.0.0.1", 41234),
            tunnelName = "Home",
            target = HostAddress("10.0.0.2", 9888),
        )
        assertEquals(
            "WireGuard · Home · QUIC",
            statsPathLabel(listOf(route), null, PathKind.UNKNOWN, Carrier.QUIC),
        )
    }

    @Test
    fun `tailscale route names how the tailnet way travels instead of its ip`() {
        val route = ConnectionRoute.Tailscale(ip = null, name = "Studio Mac")
        fun label(kind: PathKind) = statsPathLabel(
            listOf(route),
            activePath(kind, "Tailscale · 100.64.0.5"),
            kind,
            Carrier.QUIC,
        )
        assertEquals("Tailscale · LAN · QUIC", label(PathKind.LAN))
        assertEquals("Tailscale · Punched · QUIC", label(PathKind.PUNCHED))
        assertEquals("Tailscale · Peer relay · QUIC", label(PathKind.PEER_RELAY))
        assertEquals("Tailscale · DERP · QUIC", label(PathKind.RELAYED))
    }

    @Test
    fun `tailscale lease names the provider before the core confirms a way`() {
        val route = ConnectionRoute.Tailscale(ip = null, name = "Studio Mac")
        assertEquals(
            "Tailscale · QUIC",
            statsPathLabel(listOf(route), null, PathKind.UNKNOWN, Carrier.QUIC),
        )
    }

    @Test
    fun `multiroute names cloudflare when it beats the direct address`() {
        val routes = listOf(
            ConnectionRoute.Direct(HostAddress("192.168.1.10", 9888)),
            ConnectionRoute.Cloudflare(name = "Studio Mac"),
        )
        val active = activePath(PathKind.RELAYED, "Cloudflare · TURN")
        assertEquals(
            "Cloudflare · TURN · TCP",
            statsPathLabel(routes, active, PathKind.RELAYED, Carrier.STREAM),
        )
    }

    private fun activePath(kind: PathKind, label: String) =
        ActivePath(kind = kind, label = label, ip = "")
}
