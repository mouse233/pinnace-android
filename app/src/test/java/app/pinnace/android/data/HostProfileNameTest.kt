package app.pinnace.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostProfileNameTest {

    private fun profile(
        name: String,
        hostName: String? = null,
        address: String? = "192.168.1.20",
    ) = HostProfile(
        id = "host",
        name = name,
        hostName = hostName,
        addresses = address?.let { listOf(HostAddress(it)) }.orEmpty(),
    )

    @Test
    fun `the server computer name wins over a local alias`() {
        val host = profile(name = "Studio", hostName = "Zoë's Mac mini")
        assertEquals("Zoë's Mac mini", host.deviceName)
    }

    @Test
    fun `an alias is used when the computer name is not known yet`() {
        val host = profile(name = "Studio")
        assertEquals("Studio", host.deviceName)
    }

    @Test
    fun `an address is the fallback when no name is saved`() {
        val host = profile(name = "")
        assertEquals("192.168.1.20", host.deviceName)
    }

    @Test
    fun `a blank profile still has a readable name`() {
        val host = profile(name = "", address = null)
        assertEquals("Pinnace host", host.deviceName)
    }

    @Test
    fun `non-wireguard profiles surface remote route labels regardless of connection mode`() {
        val directWithTailscale = HostProfile(
            id = "h1",
            name = "Mac",
            connectionMode = ConnectionMode.Direct,
            tailnetIp = "100.116.137.0",
            cloudflareTargetKey = "cf-key",
        )
        assertFalse(directWithTailscale.usesWireGuardOnly)
        assertEquals("Tailscale · 100.116.137.0", directWithTailscale.remoteRouteLabel)

        val cloudflareOnly = HostProfile(
            id = "h2",
            name = "Mac",
            connectionMode = ConnectionMode.Direct,
            cloudflareTargetKey = "cf-key",
        )
        assertFalse(cloudflareOnly.usesWireGuardOnly)
        assertEquals("Cloudflare", cloudflareOnly.remoteRouteLabel)

        val parallelWireGuard = HostProfile(
            id = "h3",
            name = "Mac",
            wireGuard = WireGuardBinding("wg-1", "10.8.0.5"),
            wireGuardOnly = false,
            tailnetIp = "100.116.137.0",
            cloudflareTargetKey = "cf-key",
        )
        assertFalse(parallelWireGuard.usesWireGuardOnly)
        assertEquals("WireGuard · 10.8.0.5", parallelWireGuard.remoteRouteLabel)

        val isolatedWireGuard = parallelWireGuard.copy(wireGuardOnly = true)
        assertTrue(isolatedWireGuard.usesWireGuardOnly)
        assertEquals("WireGuard · 10.8.0.5", isolatedWireGuard.remoteRouteLabel)
    }
}
