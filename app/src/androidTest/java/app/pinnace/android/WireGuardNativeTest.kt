package app.pinnace.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pinnace.wireguard.WireGuardConfig
import app.pinnace.wireguard.WireGuardNative
import app.pinnace.wireguard.WireGuardPeer
import app.pinnace.wireguard.WireGuardProbeOutcome
import app.pinnace.wireguard.WireGuardTunnelManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Proves the gomobile library loads on the device ABI, the Go parser is
 * reachable through the Kotlin bridge, and a userspace tunnel starts and stops.
 * It does not reach a peer; the host-side Go tests prove the WireGuard data path.
 */
@RunWith(AndroidJUnit4::class)
class WireGuardNativeTest {

    private val privateKey = "GAloQLtowh0qtls49aZb2Hj+0xD6LCz1eKMV6jEaqn8="
    private val publicKey = "sOg0lTL/AxfPMrV6H8JFKSXJwehGRrB3FeVRzb3FDmI="
    private val presharedKey = "QCVDWbpJW9lQyuPXtQlBeowhFl7hUYakNhEvN2CyJGw="

    @Test
    fun startsAndStopsAUserspaceTunnel() = runBlocking {
        val manager = WireGuardTunnelManager()
        val config = WireGuardConfig(
            privateKey = privateKey,
            addresses = listOf("10.13.0.1/24"),
            mtu = 1280,
            peers = listOf(
                WireGuardPeer(
                    publicKey = publicKey,
                    endpoint = "127.0.0.1:51820",
                    allowedIPs = listOf("10.13.0.2/32"),
                ),
            ),
        )
        val lease = manager.acquireTunnel("instrumented", config)
        try {
            val status = withTimeout(5_000) {
                manager.statusFlow("instrumented").first { it != null }
            }
            assertNotNull(status)
            assertFalse(status!!.hasHandshake)
            assertTrue(status.listenPort != 0)
        } finally {
            lease.release()
            manager.shutdown()
        }
    }

    @Test
    fun bindsOneLoopbackPortForTCPAndUDP() = runBlocking {
        val manager = WireGuardTunnelManager()
        val config = WireGuardConfig(
            privateKey = privateKey,
            addresses = listOf("10.13.0.1/24"),
            mtu = 1280,
            peers = listOf(
                WireGuardPeer(
                    publicKey = publicKey,
                    endpoint = "127.0.0.1:51820",
                    allowedIPs = listOf("10.13.0.2/32"),
                ),
            ),
        )
        val lease = manager.acquireRoute("instrumented-forwarder", config, "10.13.0.2", 5988)
        try {
            assertTrue(lease.localPort in 1..65535)
        } finally {
            lease.release()
            manager.shutdown()
        }
    }

    @Test
    fun remoteProbeDoesNotTrustTheLocalForwarder() = runBlocking {
        val manager = WireGuardTunnelManager()
        val config = WireGuardConfig(
            privateKey = privateKey,
            addresses = listOf("10.13.0.1/24"),
            mtu = 1280,
            peers = listOf(
                WireGuardPeer(
                    publicKey = publicKey,
                    endpoint = "127.0.0.1:51820", // no peer listens here
                    allowedIPs = listOf("10.13.0.2/32"),
                ),
            ),
        )
        // acquireRoute binds a healthy loopback listener, exactly the situation
        // the old probe mistook for a reachable remote host.
        val lease = manager.acquireRoute("instrumented-probe", config, "10.13.0.2", 5988)
        try {
            val result = lease.probeTcp(1_500)
            assertTrue(
                "a live local forwarder must not make an unreachable remote target reachable",
                result.outcome != WireGuardProbeOutcome.Reachable,
            )
            assertTrue(
                "the remote failure was not classified: $result",
                result.outcome == WireGuardProbeOutcome.Timeout ||
                    result.outcome == WireGuardProbeOutcome.Unreachable,
            )
        } finally {
            lease.release()
            manager.shutdown()
        }
    }

    @Test
    fun parsesWgQuickConfiguration() = runBlocking {
        val config = WireGuardNative.parse(
            """
            [Interface]
            PrivateKey = $privateKey
            Address = 10.8.0.2/32, fd00:8::2/64
            DNS = 1.1.1.1
            MTU = 1280

            [Peer]
            PublicKey = $publicKey
            PresharedKey = $presharedKey
            Endpoint = 192.0.2.1:51820
            AllowedIPs = 10.8.0.0/24, fd00:8::/64
            PersistentKeepalive = 25
            """.trimIndent(),
        )
        assertEquals(1280, config.mtu)
        assertEquals(listOf("10.8.0.2/32", "fd00:8::2/64"), config.addresses)
        assertEquals(1, config.peers.size)
        assertEquals(25, config.peers.single().persistentKeepalive)
        assertNotNull(config.privateKey)
    }

    @Test
    fun refusesUnsupportedWgQuickDirectives() = runBlocking {
        try {
            WireGuardNative.parse(
                """
                [Interface]
                PrivateKey = $privateKey
                Address = 10.8.0.2/32
                PostUp = echo hello

                [Peer]
                PublicKey = $publicKey
                AllowedIPs = 0.0.0.0/0
                """.trimIndent(),
            )
            fail("PostUp must not be accepted")
        } catch (_: WireGuardNative.Failure) {
        }
    }
}
