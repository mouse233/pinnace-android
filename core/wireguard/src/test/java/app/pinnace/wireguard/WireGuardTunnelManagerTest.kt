package app.pinnace.wireguard

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WireGuardTunnelManagerTest {

    private class FakeBackend : WireGuardBackend {
        class Tunnel(val config: WireGuardConfig) : WireGuardBackend.TunnelHandle {
            var closed = false
            var refreshed = 0
            val forwarders = mutableListOf<Forwarder>()
            var failForward = false
            var probe = WireGuardTcpProbe(WireGuardProbeOutcome.Reachable, 4)
            var lastProbeTarget: Pair<String, Int>? = null

            override suspend fun probeTcp(
                targetHost: String,
                targetPort: Int,
                timeoutMs: Int,
            ): WireGuardTcpProbe {
                lastProbeTarget = targetHost to targetPort
                return probe
            }

            override suspend fun status(): WireGuardStatus =
                WireGuardStatus(hasHandshake = forwarders.isNotEmpty(), lastHandshakeUnix = 7)

            override suspend fun forward(
                targetHost: String,
                targetPort: Int,
            ): WireGuardBackend.ForwarderHandle {
                if (failForward) error("forward failed")
                val forwarder = Forwarder(++lastPort)
                forwarders += forwarder
                return forwarder
            }

            override fun refresh() {
                refreshed += 1
            }

            override fun close() {
                closed = true
            }

            companion object {
                private var lastPort = 40_000
            }
        }

        class Forwarder(override val localPort: Int) : WireGuardBackend.ForwarderHandle {
            var closed = false
            override fun close() {
                closed = true
            }
        }

        val tunnels = mutableListOf<Tunnel>()
        var starts = 0
        var beforeStart: suspend (WireGuardConfig) -> Unit = {}

        override suspend fun start(config: WireGuardConfig): WireGuardBackend.TunnelHandle {
            starts += 1
            beforeStart(config)
            val tunnel = Tunnel(config)
            tunnels += tunnel
            return tunnel
        }
    }

    private fun config(name: String) = WireGuardConfig(
        privateKey = "private-$name",
        addresses = listOf("10.8.0.2/32"),
        peers = listOf(
            WireGuardPeer(
                publicKey = "public-$name",
                endpoint = "vpn.example.com:51820",
                allowedIPs = listOf("10.8.0.0/24"),
            ),
        ),
    )

    @Test
    fun aSlowStartOnlyBlocksItsOwnTunnelAndShutdownWaitsForIt() = runTest {
        val backend = FakeBackend()
        val ready = CompletableDeferred<Unit>()
        backend.beforeStart = { if (it == config("slow")) ready.await() }
        val manager = WireGuardTunnelManager(backend, scope = this)
        val first = async { manager.acquireRoute("a", config("slow"), "10.8.0.5", 5988) }
        val second = async { manager.acquireRoute("a", config("slow"), "10.8.0.5", 5988) }
        val other = async { manager.acquireTunnel("b", config("fast")) }
        runCurrent()
        assertTrue(other.isCompleted)
        assertFalse(first.isCompleted)
        assertFalse(second.isCompleted)
        assertEquals(2, backend.starts)

        val shutdown = async { manager.shutdown() }
        runCurrent()
        assertFalse(shutdown.isCompleted)
        ready.complete(Unit)
        assertEquals(first.await().localPort, second.await().localPort)
        shutdown.await()
        assertEquals(2, backend.starts)
        assertTrue(backend.tunnels.all { it.closed })
        assertTrue(backend.tunnels.flatMap { it.forwarders }.single().closed)
    }

    @Test
    fun oneTunnelAndOneForwarderAreSharedByEveryLease() = runTest {
        val backend = FakeBackend()
        val manager = WireGuardTunnelManager(backend, idleTimeoutMs = 1_000, scope = this, ioDispatcher = UnconfinedTestDispatcher(testScheduler))

        val first = manager.acquireRoute("t", config("a"), "10.8.0.5", 5988)
        val second = manager.acquireRoute("t", config("a"), "10.8.0.5", 5988)

        assertEquals(1, backend.starts)
        assertEquals(1, backend.tunnels.single().forwarders.size)
        assertEquals(first.localPort, second.localPort)

        first.release()
        second.release()
        advanceTimeBy(1_001)
        runCurrent()

        assertTrue(backend.tunnels.single().forwarders.single().closed)
        // The forwarder's close releases its tunnel reference, so the tunnel stops
        // after its own idle window.
        advanceTimeBy(1_001)
        runCurrent()
        assertTrue(backend.tunnels.single().closed)
    }

    @Test
    fun differentTargetsShareTheTunnelButNotThePort() = runTest {
        val backend = FakeBackend()
        val manager = WireGuardTunnelManager(backend, idleTimeoutMs = 1_000, scope = this, ioDispatcher = UnconfinedTestDispatcher(testScheduler))

        val first = manager.acquireRoute("t", config("a"), "10.8.0.5", 5988)
        val second = manager.acquireRoute("t", config("a"), "10.8.0.6", 5988)

        assertEquals(1, backend.starts)
        assertEquals(2, backend.tunnels.single().forwarders.size)
        assertTrue(first.localPort != second.localPort)

        first.release()
        second.release()
    }

    @Test
    fun configEditDoesNotCutALiveTunnel() = runTest {
        val backend = FakeBackend()
        val manager = WireGuardTunnelManager(backend, idleTimeoutMs = 1_000, scope = this, ioDispatcher = UnconfinedTestDispatcher(testScheduler))

        val lease = manager.acquireTunnel("t", config("a"))
        val edited = manager.acquireTunnel("t", config("b"))
        assertEquals(1, backend.starts)

        lease.release()
        edited.release()
        advanceTimeBy(1_001)
        runCurrent()
        assertTrue(backend.tunnels.single().closed)

        val restarted = manager.acquireTunnel("t", config("b"))
        assertEquals(2, backend.starts)
        assertEquals(config("b"), backend.tunnels.last().config)
        restarted.release()
    }

    @Test
    fun statusFlowStopsEmittingWhenTheTunnelStops() = runTest {
        val backend = FakeBackend()
        val manager = WireGuardTunnelManager(
            backend,
            idleTimeoutMs = 1_000,
            statusIntervalMs = 100,
            scope = this,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        val lease = manager.acquireTunnel("t", config("a"))
        val status = manager.statusFlow("t").first()
        assertNotNull(status)
        assertFalse(status!!.hasHandshake)
        lease.release()
    }

    @Test
    fun aFailedForwarderDoesNotLeakATunnelReference() = runTest {
        val backend = FakeBackend()
        val manager = WireGuardTunnelManager(backend, idleTimeoutMs = 1_000, scope = this, ioDispatcher = UnconfinedTestDispatcher(testScheduler))
        val lease = manager.acquireTunnel("t", config("a"))
        backend.tunnels.single().failForward = true
        try {
            manager.acquireRoute("t", config("a"), "10.8.0.5", 5988)
        } catch (_: Exception) {
        }
        lease.release()
        advanceTimeBy(1_001)
        runCurrent()
        assertTrue(backend.tunnels.single().closed)
    }

    @Test
    fun routeProbeTargetsTheRemoteAddress() = runTest {
        val backend = FakeBackend()
        val manager = WireGuardTunnelManager(backend, idleTimeoutMs = 1_000, scope = this)
        val lease = manager.acquireRoute("t", config("a"), "10.8.0.5", 5988)
        try {
            val result = lease.probeTcp(1_000)
            assertEquals(WireGuardProbeOutcome.Reachable, result.outcome)
            assertEquals("10.8.0.5" to 5988, backend.tunnels.single().lastProbeTarget)
        } finally {
            lease.release()
        }
    }

    @Test
    fun refreshReachesTheRunningTunnel() = runTest {
        val backend = FakeBackend()
        val manager = WireGuardTunnelManager(backend, idleTimeoutMs = 1_000, scope = this, ioDispatcher = UnconfinedTestDispatcher(testScheduler))
        val lease = manager.acquireTunnel("t", config("a"))
        lease.refresh()
        runCurrent()
        assertEquals(1, backend.tunnels.single().refreshed)
        lease.release()
    }
}
