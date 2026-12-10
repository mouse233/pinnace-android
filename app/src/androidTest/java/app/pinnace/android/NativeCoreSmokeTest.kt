package app.pinnace.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pinnace.core.ffi.ControlRequest
import app.pinnace.core.ffi.ControlResponse
import app.pinnace.core.ffi.Identity
import app.pinnace.core.ffi.InputEvent
import app.pinnace.core.ffi.UnlockTarget
import app.pinnace.core.ffi.decodeInput
import app.pinnace.core.ffi.decodeRequest
import app.pinnace.core.ffi.decodeResponse
import app.pinnace.core.ffi.deviceName
import app.pinnace.core.ffi.encodeInput
import app.pinnace.core.ffi.encodeRequest
import app.pinnace.core.ffi.encodeResponse
import app.pinnace.core.ffi.passkeyBit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * M0/M1 smoke test: proves the pinned Rust core loads through JNA on Android and that the
 * UniFFI surface matches the protocol vectors for a few unambiguous cases.
 */
@RunWith(AndroidJUnit4::class)
class NativeCoreSmokeTest {

    @Test
    fun rustLibraryLoadsAndGeneratesIdentity() {
        val identity = Identity.generate()
        assertEquals(64, identity.key().length)
        assertTrue(identity.certificate().isNotEmpty())
        assertTrue(identity.privateKey().isNotEmpty())
    }

    @Test
    fun controlCodecMatchesProtocolBytes() {
        val bytes = encodeRequest(ControlRequest.TakeControl)
        assertArrayEquals(byteArrayOf(0xA1.toByte(), 0x07, 0xA0.toByte()), bytes)
        assertTrue(decodeRequest(bytes) is ControlRequest.TakeControl)

        val leaveBytes = encodeRequest(ControlRequest.Leave)
        assertArrayEquals(byteArrayOf(0xA1.toByte(), 0x18, 0x2C, 0xA0.toByte()), leaveBytes)
        assertTrue(decodeRequest(leaveBytes) is ControlRequest.Leave)

        val unlockPrompt = ControlRequest.Unlock("hunter2", UnlockTarget.PROMPT)
        assertEquals(unlockPrompt, decodeRequest(encodeRequest(unlockPrompt)))

        val authPrompt = ControlResponse.AuthPrompt("Allow Safari?")
        assertEquals(authPrompt, decodeResponse(encodeResponse(authPrompt)))
        val authPromptCleared = ControlResponse.AuthPrompt(null)
        assertEquals(authPromptCleared, decodeResponse(encodeResponse(authPromptCleared)))

        val focus = ControlResponse.TextInputFocus(null)
        assertEquals(focus, decodeResponse(encodeResponse(focus)))
    }

    @Test
    fun inputCodecMatchesProtocolBytes() {
        val event = InputEvent.Pointer(0.5, 1.0, 0b101u)
        val bytes = encodeInput(event)
        assertArrayEquals(
            byteArrayOf(
                0x01, 0x3F, 0x00, 0x00, 0x00,
                0x3F, 0x80.toByte(), 0x00, 0x00,
                0x05,
            ),
            bytes,
        )
        assertEquals(event, decodeInput(bytes))
    }

    @Test
    fun pairingArithmeticAndDeviceName() {
        assertEquals(1, passkeyBit(0u, "000005")?.toInt())
        assertEquals(0, passkeyBit(1u, "000005")?.toInt())
        assertEquals(1, passkeyBit(2u, "000005")?.toInt())
        assertEquals("abc", deviceName("a\u0000b\nc"))
    }
}
