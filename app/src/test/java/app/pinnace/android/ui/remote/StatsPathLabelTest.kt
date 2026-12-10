package app.pinnace.android.ui.remote

import app.pinnace.android.connection.ConnectionRoute
import app.pinnace.android.data.HostAddress
import app.pinnace.core.ffi.Carrier
import app.pinnace.core.ffi.PathKind
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsPathLabelTest {

    @Test
    fun `direct route formats path kind and carrier`() {
        val route = ConnectionRoute.Direct(HostAddress("192.168.1.10", 9888))
        assertEquals("LAN · QUIC", statsPathLabel(route, PathKind.LAN, Carrier.QUIC))
        assertEquals("Relayed · TCP", statsPathLabel(route, PathKind.RELAYED, Carrier.STREAM))
    }

    @Test
    fun `wireguard route names tunnel instead of loopback path kind`() {
        val route = ConnectionRoute.WireGuard(
            localAddress = HostAddress("127.0.0.1", 41234),
            tunnelName = "Home",
            target = HostAddress("10.0.0.2", 9888),
        )
        assertEquals("WireGuard · Home · QUIC", statsPathLabel(route, PathKind.LAN, Carrier.QUIC))
    }
}
