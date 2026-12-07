package app.pinnace.android.session

import app.pinnace.core.ffi.AuthenticationFailure
import app.pinnace.core.ffi.CodeRejection
import app.pinnace.core.ffi.ControlRequest
import app.pinnace.core.ffi.ControlResponse
import app.pinnace.core.ffi.PasskeyRole
import app.pinnace.core.ffi.passkeyBit
import app.pinnace.core.ffi.passkeyCommitment
import app.pinnace.core.ffi.passkeyOpens
import java.security.SecureRandom
import kotlinx.coroutines.delay

/** The result of one attempt at the code on screen. */
internal sealed interface PairingOutcome {
    /** Every one of the code's bits was proven the same at both ends. */
    data object Passed : PairingOutcome

    /** The host did not use this code up (wrong bit, or a new attempt started too soon). */
    data class Rejected(val reason: CodeRejection) : PairingOutcome

    /** What the person typed is not six digits. Nothing was sent. */
    data object InvalidCode : PairingOutcome

    /** The proof failed in a way that means the two ends disagree about the host's key. */
    data class Failed(val failure: SessionFailure) : PairingOutcome
}

/**
 * Drives one attempt of the passkey exchange from the phone's side (protocol v1, section 6). For each of
 * the code's 20 bits, lowest first: the phone commits, the host commits, the phone reveals and the host
 * checks, then the host reveals and the phone checks. Neither end reveals before the other committed.
 */
internal class PairingClient(
    private val channel: AdmissionChannel,
    private val ownKey: String,
    private val hostKey: String,
    private val random: SecureRandom = SecureRandom(),
    private val onRound: suspend (Int) -> Unit = {},
) {

    suspend fun attempt(code: String): PairingOutcome {
        val bits = ByteArray(ROUNDS) { round ->
            passkeyBit(round.toUByte(), code)?.toByte() ?: return PairingOutcome.InvalidCode
        }
        var round = 0
        var nonce = ByteArray(NONCE_LENGTH)
        var hostCommitment: ByteArray? = null

        while (round < ROUNDS) {
            val bit = bits[round]
            val roundByte = round.toUByte()

            if (hostCommitment == null) {
                random.nextBytes(nonce)
                val commitment = passkeyCommitment(
                    PasskeyRole.PHONE, ownKey, hostKey, roundByte, nonce, bit.toUByte(),
                )
                channel.send(ControlRequest.PasskeyCommit(round.toLong(), commitment))
                when (val response = channel.receive()) {
                    is ControlResponse.PasskeyCommit -> {
                        requireRound(response.round, round)
                        hostCommitment = response.commitment
                    }

                    is ControlResponse.CodeRejected -> {
                        // Round 0 was refused because the previous attempt began less than a second
                        // ago; nothing was used up, so the same code is retried after the pause.
                        if (response.reason == CodeRejection.TOO_SOON && round == 0) {
                            delay(TOO_SOON_PAUSE_MS)
                            continue
                        }
                        return PairingOutcome.Rejected(response.reason)
                    }

                    is ControlResponse.AuthenticationFailed -> throw refused(response.reason)
                    else -> throw protocol("expected the host's commitment, got $response")
                }
            }

            channel.send(ControlRequest.PasskeyReveal(round.toLong(), nonce))
            when (val response = channel.receive()) {
                is ControlResponse.PasskeyReveal -> {
                    requireRound(response.round, round)
                    val opens = passkeyOpens(
                        commitment = hostCommitment,
                        by = PasskeyRole.HOST,
                        ownKey = ownKey,
                        peerKey = hostKey,
                        round = roundByte,
                        nonce = response.nonce,
                        bit = bit.toUByte(),
                    )
                    if (!opens) {
                        // The host accepted our bit and then failed to open its own. Either the host's
                        // key is not the one we pinned, or the connection is not the one it appears.
                        return PairingOutcome.Failed(
                            SessionFailure.ProtocolError(
                                "the host's commitment for round $round did not open",
                            ),
                        )
                    }
                    round += 1
                    hostCommitment = null
                    onRound(round)
                }

                is ControlResponse.CodeRejected -> return PairingOutcome.Rejected(response.reason)
                is ControlResponse.AuthenticationFailed -> throw refused(response.reason)
                else -> throw protocol("expected the host's reveal, got $response")
            }
        }
        return PairingOutcome.Passed
    }

    private fun requireRound(actual: Long, expected: Int) {
        if (actual != expected.toLong()) throw protocol("expected round $expected, got $actual")
    }

    private fun refused(reason: AuthenticationFailure) =
        SessionException(SessionFailure.HostRefused(reason))

    private fun protocol(detail: String) = SessionException(SessionFailure.ProtocolError(detail))

    private companion object {
        const val ROUNDS = 20
        const val NONCE_LENGTH = 16
        const val TOO_SOON_PAUSE_MS = 1_100L
    }
}
