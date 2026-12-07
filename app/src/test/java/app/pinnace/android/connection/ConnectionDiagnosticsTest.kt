package app.pinnace.android.connection

import app.pinnace.android.data.HostAddress
import java.net.ServerSocket
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionDiagnosticsTest {

    @Test
    fun reportsAPortThatAcceptsTcp() = runBlocking {
        ServerSocket(0).use { server ->
            val probe = ConnectionDiagnostics.probeTcp(HostAddress("127.0.0.1", server.localPort), 2_000)
            assertTrue("expected reachable, got $probe", probe is ConnectionDiagnostics.Probe.Reachable)
        }
    }

    @Test
    fun reportsAClosedPort() = runBlocking {
        val port = ServerSocket(0).use { it.localPort }
        val probe = ConnectionDiagnostics.probeTcp(HostAddress("127.0.0.1", port), 2_000)
        assertTrue(
            "expected refused or timed out, got $probe",
            probe is ConnectionDiagnostics.Probe.Refused || probe is ConnectionDiagnostics.Probe.TimedOut,
        )
    }
}
