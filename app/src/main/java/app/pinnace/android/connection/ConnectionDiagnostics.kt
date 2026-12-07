package app.pinnace.android.connection

import app.pinnace.android.data.HostAddress
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reachability checks for the "Test connection" action. This only proves that something answers on the
 * host's TCP port; it says nothing about pairing or whether the device is the one expected. Admission
 * itself is the only proof of identity.
 */
object ConnectionDiagnostics {

    sealed interface Probe {
        /** A TCP connection was accepted in [millis]. */
        data class Reachable(val millis: Long) : Probe

        /** The address was reachable but the port refused the connection. */
        data class Refused(val detail: String) : Probe

        /** Nothing answered before [timeoutMs]. */
        data class TimedOut(val timeoutMs: Int) : Probe

        data class Failed(val detail: String) : Probe
    }

    suspend fun probeTcp(
        address: HostAddress,
        timeoutMs: Int = 2_500,
    ): Probe = withContext(Dispatchers.IO) {
        val started = System.nanoTime()
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(address.host, address.port), timeoutMs)
            }
            Probe.Reachable((System.nanoTime() - started) / 1_000_000)
        } catch (_: java.net.SocketTimeoutException) {
            Probe.TimedOut(timeoutMs)
        } catch (error: java.net.ConnectException) {
            Probe.Refused(error.message ?: "Connection refused")
        } catch (error: IOException) {
            Probe.Failed(error.message ?: "Connection failed")
        }
    }
}
