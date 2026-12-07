package app.pinnace.android.session

import app.pinnace.core.ffi.AuthenticationFailure
import app.pinnace.core.ffi.ClientInfo
import app.pinnace.core.ffi.CodeRejection
import app.pinnace.core.ffi.ControlRequest
import app.pinnace.core.ffi.ControlResponse
import app.pinnace.core.ffi.DeviceKind
import app.pinnace.core.ffi.HostInfo
import app.pinnace.core.ffi.MacUser
import app.pinnace.core.ffi.deviceName

data class AdmissionOutcome(
    val host: HostInfo,
    /** The key from the host's certificate; saved as the profile's trusted key. */
    val hostKey: String,
    /** Whether this connection proved the host's key with the code on its screen. */
    val pairedNow: Boolean,
    /** Whether the host asked for its login password and one was given. */
    val authenticatedWithPassword: Boolean,
)

/**
 * The client half of admission (protocol v1, section 6): greet, pair with the code on the host's screen
 * when needed, give the login password when asked, and finish at `hello`.
 *
 * A host whose key the profile has not pinned is never trusted on its word: even when it greets with
 * `hello`, the client asks to pair so the code proves the key before anything is saved.
 */
class AdmissionClient(
    private val channel: AdmissionChannel,
    private val hostName: String,
    private val clientName: String,
    private val ownKey: String,
    private val trustedKey: String?,
    private val prompts: AdmissionPrompts,
    private val listener: suspend (AdmissionState) -> Unit = {},
) {

    suspend fun admit(): AdmissionOutcome {
        listener(AdmissionState.WaitingForHost)
        var response = channel.receive()

        // Without a pinned key, a `hello` or `passwordRequired` only says the host knows us; it does not
        // prove who the host is. Pairing does, so ask for it before trusting anything it says.
        if (trustedKey == null && response !is ControlResponse.PairingRequired &&
            response !is ControlResponse.AuthenticationFailed
        ) {
            channel.send(ControlRequest.RequestPairing)
            response = channel.receive()
        }

        when (response) {
            is ControlResponse.Hello -> return finish(
                host = response.host,
                pairedNow = false,
                authenticatedWithPassword = false,
            )

            is ControlResponse.PasswordRequired -> return answerPassword(response.user, pairedNow = false)

            is ControlResponse.PairingRequired -> Unit

            is ControlResponse.AuthenticationFailed -> throw refused(response.reason)

            else -> throw protocol("unexpected greeting: $response")
        }

        return pairThenFinish()
    }

    private suspend fun pairThenFinish(): AdmissionOutcome {
        listener(AdmissionState.AwaitingCode)
        channel.send(ControlRequest.RequestCode(clientInfo()))
        when (val response = channel.receive()) {
            is ControlResponse.EnterCode -> Unit
            is ControlResponse.AuthenticationFailed -> throw refused(response.reason)
            else -> throw protocol("expected enterCode, got $response")
        }

        // The host's key is in its certificate from the TLS handshake on, so the commitment can be bound
        // to it before `hello` names the host.
        val hostKey = channel.peerKey()
        var previous: CodeRejection? = null
        while (true) {
            val code = prompts.enterCode(hostName, previous)
                ?: throw SessionException(SessionFailure.Cancelled)
            listener(AdmissionState.CheckingCode(0))
            val pairing = PairingClient(
                channel = channel,
                ownKey = ownKey,
                hostKey = hostKey,
                onRound = { round -> listener(AdmissionState.CheckingCode(round)) },
            )
            when (val outcome = pairing.attempt(code)) {
                PairingOutcome.Passed -> break
                PairingOutcome.InvalidCode -> previous = null
                is PairingOutcome.Rejected -> {
                    previous = outcome.reason
                    listener(AdmissionState.CodeRejected(outcome.reason))
                }
                is PairingOutcome.Failed -> throw SessionException(outcome.failure)
            }
        }

        // After the last round the host reveals its nonce and asks for its login password.
        return answerPasswordAfterPairing()
    }

    private suspend fun answerPasswordAfterPairing(): AdmissionOutcome {
        val first = channel.receive()
        return when (first) {
            is ControlResponse.PasswordRequired -> answerPassword(first.user, pairedNow = true)
            // Not expected after pairing, but a host with no password to ask for may let us in directly.
            is ControlResponse.Hello -> finish(first.host, pairedNow = true, authenticatedWithPassword = false)
            is ControlResponse.AuthenticationFailed -> throw refused(first.reason)
            else -> throw protocol("expected passwordRequired, got $first")
        }
    }

    private suspend fun answerPassword(user: MacUser, pairedNow: Boolean): AdmissionOutcome {
        var rejected = false
        while (true) {
            listener(AdmissionState.AwaitingPassword(user, rejected))
            val password = prompts.enterPassword(user, rejected)
                ?: throw SessionException(SessionFailure.Cancelled)
            channel.send(ControlRequest.Authenticate(password, clientInfo()))
            when (val response = channel.receive()) {
                is ControlResponse.Hello ->
                    return finish(response.host, pairedNow, authenticatedWithPassword = true)

                is ControlResponse.PasswordRejected -> rejected = true
                is ControlResponse.AuthenticationFailed -> throw refused(response.reason)
                else -> throw protocol("expected hello or passwordRejected, got $response")
            }
        }
    }

    private suspend fun finish(
        host: HostInfo,
        pairedNow: Boolean,
        authenticatedWithPassword: Boolean,
    ): AdmissionOutcome {
        val hostKey = channel.peerKey()
        if (trustedKey != null && hostKey != trustedKey) {
            throw SessionException(SessionFailure.HostIdentityMismatch)
        }
        listener(AdmissionState.Admitted(host))
        return AdmissionOutcome(
            host = host,
            hostKey = hostKey,
            pairedNow = pairedNow,
            authenticatedWithPassword = authenticatedWithPassword,
        )
    }

    private fun clientInfo(): ClientInfo {
        val name = deviceName(clientName).ifBlank { "Android" }
        return ClientInfo(name = name, kind = DeviceKind.ANDROID)
    }

    private fun refused(reason: AuthenticationFailure) =
        SessionException(SessionFailure.HostRefused(reason))

    private fun protocol(detail: String) =
        SessionException(SessionFailure.ProtocolError(detail))
}
