package app.pinnace.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pinnace.core.ffi.AudioCodec
import app.pinnace.core.ffi.ControlRequest
import app.pinnace.core.ffi.ControlResponse
import app.pinnace.core.ffi.DisplaySize
import app.pinnace.core.ffi.HostFeature
import app.pinnace.core.ffi.Identity
import app.pinnace.core.ffi.InputEvent
import app.pinnace.core.ffi.MenuSource
import app.pinnace.core.ffi.SessionOptions
import app.pinnace.core.ffi.SessionRole
import app.pinnace.core.ffi.UnlockTarget
import app.pinnace.core.ffi.VideoCodec
import app.pinnace.core.ffi.decodeInput
import app.pinnace.core.ffi.decodeRequest
import app.pinnace.core.ffi.decodeResponse
import app.pinnace.core.ffi.deviceName
import app.pinnace.core.ffi.passkeyBit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        val bytes = ControlRequest.TakeControl.encode()
        assertArrayEquals(byteArrayOf(0xA1.toByte(), 0x07, 0xA0.toByte()), bytes)
        assertTrue(decodeRequest(bytes) is ControlRequest.TakeControl)

        // `leave` is request 31 since PinnaceHost v0.1.7 renumbered the requests; v0.1.6 had it at 44.
        val leaveBytes = ControlRequest.Leave.encode()
        assertArrayEquals(byteArrayOf(0xA1.toByte(), 0x18, 0x1F, 0xA0.toByte()), leaveBytes)
        assertTrue(decodeRequest(leaveBytes) is ControlRequest.Leave)

        val unlockPrompt = ControlRequest.Unlock("hunter2", UnlockTarget.PROMPT)
        assertEquals(unlockPrompt, decodeRequest(unlockPrompt.encode()))

        val authPrompt = ControlResponse.AuthPrompt("Allow Safari?")
        assertEquals(authPrompt, decodeResponse(authPrompt.encode()))
        val authPromptCleared = ControlResponse.AuthPrompt(null)
        assertEquals(authPromptCleared, decodeResponse(authPromptCleared.encode()))

        val focus = ControlResponse.TextInputFocus(null)
        assertEquals(focus, decodeResponse(focus.encode()))
    }

    /**
     * v0.1.7 reshaped the messages this app sends: one `fetchMenu` for the menu bar and the Dock,
     * `frameSpread` in the bitrate and session options, and `screenLock` for both lock states. The
     * bytes are upstream's (`Protocol/vectors/v1.json` and `Core/ffi` codec tests).
     */
    @Test
    fun reshapedMessagesMatchProtocolBytes() {
        val dockMenu = ControlRequest.FetchMenu(MenuSource.Dock("/A"))
        assertArrayEquals(
            byteArrayOf(0xA1.toByte(), 0x0F, 0xA1.toByte(), 0x00, 0xA1.toByte(), 0x01, 0xA1.toByte(), 0x00, 0x62, 0x2F, 0x41),
            dockMenu.encode(),
        )
        assertEquals(dockMenu, decodeRequest(dockMenu.encode()))

        val unlocked = ControlResponse.ScreenLock(null)
        assertArrayEquals(byteArrayOf(0xA1.toByte(), 0x18, 0x1C, 0xA0.toByte()), unlocked.encode())
        assertEquals(unlocked, decodeResponse(unlocked.encode()))

        val bitrate = ControlRequest.SetMaxBitrate(20_000_000L, null, 1L)
        assertArrayEquals(
            byteArrayOf(0xA1.toByte(), 0x0A, 0xA2.toByte(), 0x00, 0x1A, 0x01, 0x31, 0x2D, 0x00, 0x02, 0x01),
            bitrate.encode(),
        )

        val options = SessionOptions(
            display = DisplaySize(1180L, 2556L),
            maxBitrate = 20_000_000L,
            fullChroma = true,
            hdr = false,
            maxFps = null,
            fitsContent = true,
            videoCodecs = listOf(VideoCodec.HEVC, VideoCodec.H264),
            audioCodecs = listOf(AudioCodec.AAC_ELD, AudioCodec.OPUS),
            audio = true,
            frameSpread = 1L,
        )
        val begin = ControlRequest.BeginSession(options, SessionRole.CONTROL)
        assertArrayEquals(
            hex("a106a200a900a20019049c011909fc011a01312d0002f503f405f5068200010782000108f509010100"),
            begin.encode(),
        )
    }

    /**
     * v0.1.7 moved `agentProviders` ahead of the optional fields and added the host app's `version`,
     * still under protocol version 1. A v0.1.6 host's `hello` therefore does not decode at all,
     * which is how an outdated Mac shows up: as a message this app cannot read.
     */
    @Test
    fun helloCarriesTheHostAppVersion() {
        val host = (decodeResponse(
            hex("a100a100a6006653747564696f01000265302e312e3703820001048006a20063416e6e026653747564696f"),
        ) as ControlResponse.Hello).host
        assertEquals("Studio", host.computerName)
        assertEquals("0.1.7", host.version)
        assertEquals(listOf(HostFeature.LAUNCHER, HostFeature.MENU_BAR), host.features)
        assertEquals(emptyList<String>(), host.agentProviders)
        assertEquals("Ann", host.locked?.name)

        assertNull(
            decodeResponse(
                hex("a100a100a4006653747564696f01000282000104a20063416e6e026653747564696f"),
            ),
        )
    }

    private fun hex(text: String): ByteArray =
        text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun inputCodecMatchesProtocolBytes() {
        val event = InputEvent.Pointer(0.5, 1.0, 0b101u)
        val bytes = event.encode()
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
