package app.pinnace.android.connection

import app.pinnace.android.data.HostAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutePermissionTest {
    private val lan = ConnectionRoute.Direct(HostAddress("192.168.1.20"))
    private val tailnet = ConnectionRoute.Tailscale("100.100.100.20", "Mac")
    private val cloudflare = ConnectionRoute.Cloudflare("Mac")
    private val wireGuard = ConnectionRoute.WireGuard(
        HostAddress("127.0.0.1", 20_000), "Tunnel", HostAddress("192.0.2.20"),
    )

    @Test fun aRemoteOnlyProfileCanConnectWithoutLocalNetworkPermission() {
        for (route in listOf(tailnet, cloudflare, wireGuard)) {
            assertEquals(listOf(route), routesWithLocalNetworkPermission(listOf(route), false))
        }
    }

    @Test fun deniedPermissionRemovesOnlyTheDirectCandidateFromARace() {
        val routes = listOf(lan, wireGuard, tailnet, cloudflare)
        assertEquals(routes, routesWithLocalNetworkPermission(routes, true))
        assertEquals(routes.drop(1), routesWithLocalNetworkPermission(routes, false))
    }

    @Test fun aDirectOnlyProfileCanRequestPermissionBeforeOpeningAnySocket() {
        val error = runCatching { routesWithLocalNetworkPermission(listOf(lan), false) }.exceptionOrNull()
        assertTrue((error as RouteUnavailable).localNetworkPermissionRequired)
    }
}
