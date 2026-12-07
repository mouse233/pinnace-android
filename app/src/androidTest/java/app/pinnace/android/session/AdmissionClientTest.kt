package app.pinnace.android.session

import app.pinnace.core.ffi.CodeRejection
import app.pinnace.core.ffi.ControlRequest
import app.pinnace.core.ffi.ControlResponse
import app.pinnace.core.ffi.HostFeature
import app.pinnace.core.ffi.HostInfo
import app.pinnace.core.ffi.HostPlatform
import app.pinnace.core.ffi.Identity
import app.pinnace.core.ffi.MacUser
import app.pinnace.core.ffi.PasskeyRole
import app.pinnace.core.ffi.deviceName
import app.pinnace.core.ffi.decodeRequest
import app.pinnace.core.ffi.decodeResponse
import app.pinnace.core.ffi.encodeRequest
import app.pinnace.core.ffi.encodeResponse
import app.pinnace.core.ffi.passkeyBit
import app.pinnace.core.ffi.passkeyCommitment
import app.pinnace.core.ffi.passkeyOpens
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Drives the admission state machine against a fake host built from the reference passkey functions and
 * the real control-message codec. This proves the wire ordering and the trust rules without a Mac; TLS and
 * the path group are covered by the transport itself, not here.
 */
class AdmissionClientTest {

    @Test
    fun pairsThenGivesThePassword() = runBlocking {
        val clientId = Identity.generate()
        val hostId = Identity.generate()
        val hostKey = hostId.key()
        val hostInfo = hostInfo()
        val wire = FakeWire()
        val host = FakeHost(
            wire = wire,
            hostKey = hostKey,
            phoneKey = clientId.key(),
            code = "042519",
            password = "hunter2",
            hostInfo = hostInfo,
            greeting = ControlResponse.PairingRequired,
        )
        val prompts = Prompts(codes = listOf("042519"), passwords = listOf("hunter2"))
        val hostJob = launch(Dispatchers.Default) { host.run() }
        try {
            val outcome = AdmissionClient(
                channel = FakeChannel(wire, hostKey),
                hostName = "Ann's Mac",
                clientName = "Pixel 9\u0000\u0001\n",
                ownKey = clientId.key(),
                trustedKey = null,
                prompts = prompts,
            ).admit()

            assertTrue(outcome.pairedNow)
            assertTrue(outcome.authenticatedWithPassword)
            assertEquals(hostKey, outcome.hostKey)
            assertEquals("Ann's Mac", outcome.host.computerName)
            val sentName = deviceName("Pixel 9\u0000\u0001\n")
            assertTrue(host.clientNames.isNotEmpty())
            assertTrue("client names: ${host.clientNames}", host.clientNames.all { it == sentName })
            assertEquals(listOf(null), prompts.codeReasons)
            assertEquals(listOf(false), prompts.passwordRejections)
        } finally {
            hostJob.cancel()
            clientId.destroy()
            hostId.destroy()
        }
    }

    @Test
    fun aWrongCodeAndPasswordAreRetried() = runBlocking {
        val clientId = Identity.generate()
        val hostId = Identity.generate()
        val hostKey = hostId.key()
        val wire = FakeWire()
        val host = FakeHost(
            wire = wire,
            hostKey = hostKey,
            phoneKey = clientId.key(),
            code = "042519",
            password = "hunter2",
            hostInfo = hostInfo(),
            greeting = ControlResponse.PairingRequired,
        )
        val prompts = Prompts(
            codes = listOf("000000", "042519"),
            passwords = listOf("wrong", "hunter2"),
        )
        val hostJob = launch(Dispatchers.Default) { host.run() }
        try {
            val outcome = AdmissionClient(
                channel = FakeChannel(wire, hostKey),
                hostName = "Ann's Mac",
                clientName = "Phone",
                ownKey = clientId.key(),
                trustedKey = null,
                prompts = prompts,
            ).admit()

            assertTrue(outcome.pairedNow)
            assertEquals(listOf(null, CodeRejection.WRONG), prompts.codeReasons)
            assertEquals(listOf(false, true), prompts.passwordRejections)
        } finally {
            hostJob.cancel()
            clientId.destroy()
            hostId.destroy()
        }
    }

    @Test
    fun anUnpinnedHelloStillPairsBeforeTrusting() = runBlocking {
        val clientId = Identity.generate()
        val hostId = Identity.generate()
        val hostKey = hostId.key()
        val wire = FakeWire()
        val host = FakeHost(
            wire = wire,
            hostKey = hostKey,
            phoneKey = clientId.key(),
            code = "123456",
            password = "pass",
            hostInfo = hostInfo(),
            greeting = ControlResponse.Hello(hostInfo()),
        )
        val prompts = Prompts(codes = listOf("123456"), passwords = listOf("pass"))
        val hostJob = launch(Dispatchers.Default) { host.run() }
        try {
            val outcome = AdmissionClient(
                channel = FakeChannel(wire, hostKey),
                hostName = "Ann's Mac",
                clientName = "Phone",
                ownKey = clientId.key(),
                trustedKey = null,
                prompts = prompts,
            ).admit()

            assertTrue(outcome.pairedNow)
            assertEquals(hostKey, outcome.hostKey)
        } finally {
            hostJob.cancel()
            clientId.destroy()
            hostId.destroy()
        }
    }

    @Test
    fun aPinnedKeyIsNotReplacedByAnotherHost() = runBlocking {
        val clientId = Identity.generate()
        val hostId = Identity.generate()
        val otherId = Identity.generate()
        val wire = FakeWire()
        val hostInfo = hostInfo()
        val host = FakeHost(
            wire = wire,
            hostKey = otherId.key(),
            phoneKey = clientId.key(),
            code = "042519",
            password = "hunter2",
            hostInfo = hostInfo,
            greeting = ControlResponse.Hello(hostInfo),
        )
        val hostJob = launch(Dispatchers.Default) { host.run() }
        try {
            val error = runCatching {
                AdmissionClient(
                    channel = FakeChannel(wire, otherId.key()),
                    hostName = "Ann's Mac",
                    clientName = "Phone",
                    ownKey = clientId.key(),
                    trustedKey = hostId.key(),
                    prompts = Prompts(emptyList(), emptyList()),
                ).admit()
            }.exceptionOrNull()

            assertTrue("expected a session failure, got $error", error is SessionException)
            assertEquals(SessionFailure.HostIdentityMismatch, (error as SessionException).failure)
        } finally {
            hostJob.cancel()
            clientId.destroy()
            hostId.destroy()
            otherId.destroy()
        }
    }

    private fun hostInfo() = HostInfo(
        computerName = "Ann's Mac",
        platform = HostPlatform.MACOS,
        features = listOf(HostFeature.TEXT_INPUT),
        controller = null,
        locked = null,
    )
}

private class Prompts(
    private val codes: List<String>,
    private val passwords: List<String>,
) : AdmissionPrompts {
    val codeReasons = mutableListOf<CodeRejection?>()
    val passwordRejections = mutableListOf<Boolean>()
    private var codeIndex = 0
    private var passwordIndex = 0

    override suspend fun enterCode(hostName: String, previous: CodeRejection?): String {
        codeReasons += previous
        return codes.getOrElse(codeIndex++) { codes.last() }
    }

    override suspend fun enterPassword(user: MacUser, rejected: Boolean): String {
        passwordRejections += rejected
        return passwords.getOrElse(passwordIndex++) { passwords.last() }
    }
}

private class FakeWire {
    val fromClient = Channel<ControlRequest>(Channel.UNLIMITED)
    val toClient = Channel<ControlResponse>(Channel.UNLIMITED)
}

private class FakeChannel(
    private val wire: FakeWire,
    private val hostKey: String,
) : AdmissionChannel {
    override fun peerKey(): String = hostKey

    // Round-trip through the real codec so a change in either encoding side fails the test.
    override suspend fun send(request: ControlRequest) {
        val decoded = decodeRequest(encodeRequest(request))
            ?: throw AssertionError("request did not decode: $request")
        wire.fromClient.send(decoded)
    }

    override suspend fun receive(): ControlResponse {
        val response = wire.toClient.receive()
        return decodeResponse(encodeResponse(response))
            ?: throw AssertionError("response did not decode: $response")
    }

    override fun close() {
        wire.fromClient.close()
        wire.toClient.close()
    }
}

/** The host half of admission, following `RelaySession.swift`'s ordering. */
private class FakeHost(
    private val wire: FakeWire,
    private val hostKey: String,
    private val phoneKey: String,
    private val code: String,
    private val password: String,
    private val hostInfo: HostInfo,
    private val greeting: ControlResponse,
) {
    val clientNames = mutableListOf<String>()
    private val random = SecureRandom()
    private var round = 0
    private var phoneCommitment: ByteArray? = null
    private var hostNonce = ByteArray(16)
    private var awaitingCode = false
    private var sentHello = false

    suspend fun run() {
        wire.toClient.send(greeting)
        while (!sentHello) {
            val request = wire.fromClient.receiveCatching().getOrNull() ?: return
            when (request) {
                is ControlRequest.RequestPairing -> {
                    wire.toClient.send(ControlResponse.PairingRequired)
                }

                is ControlRequest.RequestCode -> {
                    clientNames += request.client.name
                    round = 0
                    phoneCommitment = null
                    awaitingCode = true
                    wire.toClient.send(ControlResponse.EnterCode)
                }

                is ControlRequest.PasskeyCommit -> onCommit(request)
                is ControlRequest.PasskeyReveal -> onReveal(request)
                is ControlRequest.Authenticate -> onAuthenticate(request)
                else -> throw AssertionError("unexpected request: $request")
            }
        }
    }

    private suspend fun onCommit(request: ControlRequest.PasskeyCommit) {
        check(awaitingCode && phoneCommitment == null) { "commit out of order" }
        assertEquals(round.toLong(), request.round)
        phoneCommitment = request.commitment
        hostNonce = ByteArray(16).also(random::nextBytes)
        val bit = requireNotNull(passkeyBit(round.toUByte(), code))
        wire.toClient.send(
            ControlResponse.PasskeyCommit(
                round = round.toLong(),
                commitment = passkeyCommitment(
                    PasskeyRole.HOST, hostKey, phoneKey, round.toUByte(), hostNonce, bit,
                ),
            ),
        )
    }

    private suspend fun onReveal(request: ControlRequest.PasskeyReveal) {
        check(awaitingCode) { "reveal while not pairing" }
        assertEquals(round.toLong(), request.round)
        val commitment = requireNotNull(phoneCommitment) { "reveal before commit" }
        val bit = requireNotNull(passkeyBit(round.toUByte(), code))
        val opens = passkeyOpens(
            commitment, PasskeyRole.PHONE, hostKey, phoneKey, round.toUByte(), request.nonce, bit,
        )
        if (!opens) {
            round = 0
            phoneCommitment = null
            wire.toClient.send(ControlResponse.CodeRejected(CodeRejection.WRONG))
            return
        }
        wire.toClient.send(ControlResponse.PasskeyReveal(round.toLong(), hostNonce))
        phoneCommitment = null
        if (round + 1 == ROUNDS) {
            awaitingCode = false
            wire.toClient.send(
                ControlResponse.PasswordRequired(MacUser("Ann", null, hostInfo.computerName)),
            )
        } else {
            round += 1
        }
    }

    private suspend fun onAuthenticate(request: ControlRequest.Authenticate) {
        clientNames += request.client.name
        if (request.password == password) {
            sentHello = true
            wire.toClient.send(ControlResponse.Hello(hostInfo))
        } else {
            wire.toClient.send(ControlResponse.PasswordRejected)
        }
    }

    private companion object {
        const val ROUNDS = 20
    }
}
