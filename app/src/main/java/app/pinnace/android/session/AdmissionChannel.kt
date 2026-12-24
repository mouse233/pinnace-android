package app.pinnace.android.session

import app.pinnace.core.ffi.Channel
import app.pinnace.core.ffi.ConnectionInterface
import app.pinnace.core.ffi.ControlRequest
import app.pinnace.core.ffi.ControlResponse
import app.pinnace.core.ffi.Frame
import app.pinnace.core.ffi.PinnaceException
import app.pinnace.core.ffi.decodeResponse

/**
 * The typed control conversation of admission, separate from the transport so the state machine can be
 * driven by a test host. Only control frames are surfaced; the bottle the host sends before its greeting
 * is skipped, as the core already answers pings itself.
 */
interface AdmissionChannel {
    /** The key in the peer's certificate, as the protocol names it. */
    fun peerKey(): String

    suspend fun send(request: ControlRequest)
    suspend fun receive(): ControlResponse
    fun close()
}

/** [AdmissionChannel] over a live [ConnectionInterface] whose TLS handshake has finished. */
class ConnectionAdmissionChannel(
    private val connection: ConnectionInterface,
) : AdmissionChannel {

    override fun peerKey(): String = connection.peerKey()

    override suspend fun send(request: ControlRequest) {
        connection.send(Frame(Channel.CONTROL, request.encode()))
    }

    override suspend fun receive(): ControlResponse {
        while (true) {
            val frame = connection.recv()
            when (frame.channel) {
                Channel.CONTROL -> return decodeResponse(frame.payload)
                    ?: throw SessionException(SessionFailure.ProtocolError("unreadable control message"))

                // The host's bottle arrives before the greeting, and possibly again later. Nothing in it
                // changes admission, so it is skipped rather than treated as a violation.
                Channel.BOTTLE -> Unit

                // Nothing else is valid before `hello`; the host never sends these there. Skipping them
                // keeps a misbehaving host from crashing the client, and the deadline still applies.
                else -> Unit
            }
        }
    }

    override fun close() {
        connection.shutdown()
    }
}

internal fun PinnaceException.asSessionFailure(): SessionFailure = when (this) {
    is PinnaceException.VersionMismatch -> SessionFailure.ProtocolVersion(peer, own)
    is PinnaceException.Closed -> SessionFailure.Closed
    is PinnaceException.Network -> SessionFailure.Network(detail)
    is PinnaceException.Dead -> SessionFailure.Unreachable(detail)
    is PinnaceException.Protocol -> SessionFailure.ProtocolError(detail)
    is PinnaceException.Identity -> SessionFailure.IdentityUnavailable(detail)
    is PinnaceException.Tailnet -> SessionFailure.Unknown("tailnet: $problem")
}
