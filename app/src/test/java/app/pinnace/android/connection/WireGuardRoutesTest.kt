package app.pinnace.android.connection

import app.pinnace.wireguard.WireGuardConfig
import app.pinnace.wireguard.WireGuardPeer
import java.net.InetAddress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WireGuardRoutesTest {

    private fun config(vararg allowed: String) = WireGuardConfig(
        peers = listOf(
            WireGuardPeer(
                publicKey = "public",
                allowedIPs = allowed.toList(),
            ),
        ),
    )

    @Test
    fun coversIpv4AndIpv6Prefixes() {
        val config = config("10.8.0.0/24", "fd00:8::/64")
        assertTrue(WireGuardRoutes.covers(config, "10.8.0.5"))
        assertTrue(WireGuardRoutes.covers(config, "10.8.0.255"))
        assertTrue(WireGuardRoutes.covers(config, "fd00:8::5"))
        assertFalse(WireGuardRoutes.covers(config, "10.8.1.5"))
        assertFalse(WireGuardRoutes.covers(config, "fd00:9::5"))
    }

    @Test
    fun hostRouteMatchesOnlyThatAddress() {
        val config = config("192.0.2.10/32")
        assertTrue(WireGuardRoutes.covers(config, "192.0.2.10"))
        assertFalse(WireGuardRoutes.covers(config, "192.0.2.11"))
    }

    @Test
    fun aNameIsNeverTreatedAsAnAddress() {
        assertFalse(WireGuardRoutes.covers(config("0.0.0.0/0"), "mac.local"))
        assertFalse(WireGuardRoutes.covers(config("0.0.0.0/0"), ""))
    }

    @Test
    fun addressFamiliesDoNotCross() {
        assertFalse(WireGuardRoutes.covers(config("10.0.0.0/8"), "fd00::1"))
        assertFalse(WireGuardRoutes.covers(config("fd00::/8"), "10.0.0.1"))
    }

    @Test
    fun partialBytePrefixesAreMasked() {
        val config = config("10.0.0.0/25")
        assertTrue(WireGuardRoutes.covers(config, "10.0.0.0"))
        assertTrue(WireGuardRoutes.covers(config, "10.0.0.127"))
        assertFalse(WireGuardRoutes.covers(config, "10.0.0.128"))
    }

    @Test
    fun prefixWithoutLengthIsIgnored() {
        assertFalse(
            WireGuardRoutes.matches(
                "10.0.0.0",
                InetAddress.getByName("10.0.0.1"),
            ),
        )
    }
}
