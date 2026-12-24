package app.pinnace.android.session

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pinnace.android.connection.DirectRouteProvider
import app.pinnace.android.connection.HostProbe
import app.pinnace.android.connection.HostReachability
import app.pinnace.android.data.HostAddress
import app.pinnace.android.data.HostProfile
import app.pinnace.android.data.IdentityStorage
import app.pinnace.core.ffi.Carrier
import app.pinnace.core.ffi.Connection
import app.pinnace.core.ffi.Identity
import app.pinnace.core.ffi.Listener
import app.pinnace.core.ffi.PathGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.Closeable
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * End-to-end transport tests against the real pinned Rust core's [Listener]:
 * real TLS 1.3/QUIC, pinned host keys, and a controllable TCP/UDP forwarder.
 *
 * These exercise the P1-2 rule that `connect()` (which owns the QUIC/TCP race)
 * must be called directly, rather than gated on the QUIC-only `confirmed()`.
 */
@RunWith(AndroidJUnit4::class)
class PathGroupTransportTest {

    private val cleanups = mutableListOf<() -> Unit>()

    @After
    fun tearDown() {
        cleanups.reversed().forEach { cleanup -> runCatching { cleanup() } }
        cleanups.clear()
    }

    private fun <T : Closeable> keepCloseable(value: T): T {
        cleanups += { value.close() }
        return value
    }

    private fun keepIdentity(value: Identity): Identity {
        cleanups += { value.destroy() }
        return value
    }

    private class Host(
        val identity: Identity,
        val listener: Listener,
        val port: Int,
    ) : Closeable {
        override fun close() {
            // The transport listener completes the host preamble in its own Rust
            // task; the test never needs to poll accept(). Avoiding a concurrent
            // UniFFI async call from the same process keeps the client's
            // connect() poll independent, like a real remote host.
            runCatching { listener.shutdown() }
            identity.destroy()
        }
    }

    private suspend fun startHost(): Host {
        val identity = Identity.generate()
        val listener = Listener.bind(identity, 0u)
        return Host(identity, listener, listener.port().toInt())
    }

    private fun startClient(hostKey: String): Pair<Identity, PathGroup> {
        val identity = Identity.generate()
        return identity to PathGroup(identity, listOf(hostKey))
    }

    private suspend fun connect(
        group: PathGroup,
        port: Int,
        address: String = "127.0.0.1",
        timeoutMs: Long = 15_000,
    ): Connection {
        group.addAddress(address, port.toUShort())
        return withTimeout(timeoutMs) {
            withContext(Dispatchers.IO) { group.connect() }
        }
    }

    @Test(timeout = 30_000)
    fun udpBlockedAndTcpAvailableFallsBackToTls() = runBlocking {
        val host = keepCloseable(startHost())
        val forwarder = keepCloseable(TcpOnlyForwarder(host.port))
        val (identity, group) = startClient(host.identity.key())
        try {
            val connection = connect(group, forwarder.port)
            assertEquals(Carrier.STREAM, connection.carrier())
            connection.shutdown()
        } finally {
            group.destroy()
            identity.destroy()
        }
    }

    @Test(timeout = 30_000)
    fun noCarrierFailsWithinTheTimeout() = runBlocking {
        val port = freePort()
        val pinned = keepIdentity(Identity.generate())
        val (identity, group) = startClient(pinned.key())
        try {
            try {
                connect(group, port, timeoutMs = 3_000)
                fail("connect() must not succeed with no UDP or TCP path")
            } catch (_: TimeoutCancellationException) {
                // Finite failure; the group is still usable to destroy.
            }
        } finally {
            group.destroy()
            identity.destroy()
        }
    }

    @Test(timeout = 30_000)
    fun cancellingConnectReleasesTheWaitingCall() = runBlocking {
        val port = freePort()
        val pinned = keepIdentity(Identity.generate())
        val (identity, group) = startClient(pinned.key())
        try {
            val attempt = async(Dispatchers.IO) {
                group.addAddress("127.0.0.1", port.toUShort())
                group.connect()
            }
            delay(500)
            withTimeout(3_000) { attempt.cancelAndJoin() }
            assertTrue(attempt.isCancelled)
        } finally {
            group.destroy()
            identity.destroy()
        }
    }

    /**
     * TCP-only host: the online check must use `connect()`'s TCP fallback, not
     * the QUIC-only `confirmed()`.
     */
    @Test(timeout = 30_000)
    fun hostProbeFindsATcpOnlyHostOnline() = runBlocking {
        val host = keepCloseable(startHost())
        val forwarder = keepCloseable(TcpOnlyForwarder(host.port))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val probe = HostProbe(IdentityStorage(context), DirectRouteProvider)
        val profile = HostProfile(
            id = "transport-test",
            name = "Transport test",
            addresses = listOf(HostAddress("127.0.0.1", forwarder.port)),
            hostKey = host.identity.key(),
        )
        when (val result = probe.probe(profile, 2_000u)) {
            is HostReachability.Online -> Unit
            else -> fail("a TCP-only host must be online, got $result")
        }
    }

    private fun freePort(): Int {
        val loopback = InetAddress.getByName("127.0.0.1")
        while (true) {
            val tcp = ServerSocket(0, 1, loopback)
            val port = tcp.localPort
            val udp = runCatching { DatagramSocket(port, loopback) }.getOrNull()
            tcp.close()
            if (udp != null) {
                udp.close()
                return port
            }
        }
    }

    private class TcpOnlyForwarder(private val targetPort: Int) : Closeable {
        private val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val port: Int = server.localPort

        init {
            scope.launch {
                while (isActive) {
                    val client = try {
                        server.accept()
                    } catch (_: Exception) {
                        return@launch
                    }
                    scope.launch { relay(client) }
                }
            }
        }

        private suspend fun relay(client: Socket) = coroutineScope {
            client.use {
                Socket("127.0.0.1", targetPort).use { upstream ->
                    client.tcpNoDelay = true
                    upstream.tcpNoDelay = true
                    val clientToHost = launch {
                        runCatching {
                            client.getInputStream().copyTo(upstream.getOutputStream())
                            upstream.shutdownOutput()
                        }
                    }
                    val hostToClient = launch {
                        runCatching {
                            upstream.getInputStream().copyTo(client.getOutputStream())
                            client.shutdownOutput()
                        }
                    }
                    clientToHost.join()
                    hostToClient.join()
                }
            }
        }

        override fun close() {
            scope.cancel()
            runCatching { server.close() }
        }
    }


}
