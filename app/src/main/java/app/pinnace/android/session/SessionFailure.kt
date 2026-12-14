package app.pinnace.android.session

import app.pinnace.core.ffi.AuthenticationFailure
import app.pinnace.core.ffi.CodeRejection
import app.pinnace.core.ffi.Failure

/**
 * Why an admission could not finish. These are the causes the app can name; the FFI types carry the
 * protocol's own reasons so the UI does not have to guess.
 */
sealed interface SessionFailure {
    /** The profile has no address yet. */
    data object NoAddresses : SessionFailure

    /** The available addresses require Android's local-network permission. */
    data object LocalNetworkPermissionRequired : SessionFailure

    /** No route to the host was confirmed within the timeout. */
    data class Unreachable(val detail: String) : SessionFailure

    /** The chosen WireGuard tunnel is missing, misconfigured or could not start. */
    data class WireGuardUnavailable(val detail: String) : SessionFailure

    /** Tailscale or Cloudflare could not start or name the host. */
    data class RemoteRouteUnavailable(val detail: String) : SessionFailure

    /** A device with a different key answered where the saved address points. */
    data object HostIdentityMismatch : SessionFailure

    /** The host refused pairing or the password. */
    data class HostRefused(val reason: AuthenticationFailure) : SessionFailure

    /** The host could not start the session, for example without Screen Recording permission. */
    data class HostFailed(val failure: Failure) : SessionFailure

    /** No codec this device supports is one the host can send, or the decoder kept failing. */
    data class VideoUnavailable(val detail: String) : SessionFailure

    /** The host asked for a password and the person cancelled it. */
    data object Cancelled : SessionFailure

    /** The saved identity can't be decrypted. The person must reset it and pair again. */
    data class IdentityUnavailable(val detail: String) : SessionFailure

    /**
     * The host's preamble names another protocol version than this app speaks. [peer] and [own]
     * are the two version numbers; the older end is the one to update.
     */
    data class ProtocolVersion(val peer: UByte, val own: UByte) : SessionFailure

    /** A control message of the wrong kind, or bytes the codec rejected, arrived. */
    data class ProtocolError(val detail: String) : SessionFailure

    /** The transport failed after a route was confirmed. */
    data class Network(val detail: String) : SessionFailure

    /** Either end closed the connection. */
    data object Closed : SessionFailure

    /** The connection dropped and every reconnect attempt failed. */
    data class ReconnectFailed(val cause: SessionFailure) : SessionFailure

    data class Unknown(val detail: String) : SessionFailure
}

class SessionException(
    val failure: SessionFailure,
    cause: Throwable? = null,
) : Exception(failure.toString(), cause)

/** Progress through admission, for a connecting screen or a diagnostics sheet. */
sealed interface AdmissionState {
    data object Connecting : AdmissionState
    data object WaitingForHost : AdmissionState

    /** The host shows a six-digit code; the person is typing it. */
    data object AwaitingCode : AdmissionState

    /** The code is being checked bit by bit; [round] is zero-based. */
    data class CheckingCode(val round: Int) : AdmissionState

    /** The attempt's code was wrong or too soon; another code can be typed. */
    data class CodeRejected(val reason: CodeRejection) : AdmissionState

    /** The host asks for its login password, named by [user]. */
    data class AwaitingPassword(val user: app.pinnace.core.ffi.MacUser, val rejected: Boolean) : AdmissionState

    /** The host admitted the client. */
    data class Admitted(val host: app.pinnace.core.ffi.HostInfo) : AdmissionState
}

/** Prompts the person for the two secrets admission may need. Returning null cancels. */
interface AdmissionPrompts {
    /** Called after the host shows a code. Return the six digits, or null to give up. */
    suspend fun enterCode(hostName: String, previous: CodeRejection?): String?

    /** Called when the host asks for its login password. Return it, or null to give up. */
    suspend fun enterPassword(user: app.pinnace.core.ffi.MacUser, rejected: Boolean): String?
}
