package app.pinnace.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pinnace.core.ffi.AudioCodec
import app.pinnace.core.ffi.Blob
import app.pinnace.core.ffi.CaptureFailure
import app.pinnace.core.ffi.CaptureSource
import app.pinnace.core.ffi.ControlRequest
import app.pinnace.core.ffi.ControlResponse
import app.pinnace.core.ffi.DisplayMode
import app.pinnace.core.ffi.DisplayRequest
import app.pinnace.core.ffi.DisplaySize
import app.pinnace.core.ffi.HostFeature
import app.pinnace.core.ffi.Identity
import app.pinnace.core.ffi.InputEvent
import app.pinnace.core.ffi.MenuSource
import app.pinnace.core.ffi.SessionOptions
import app.pinnace.core.ffi.SessionRole
import app.pinnace.core.ffi.StreamOptions
import app.pinnace.core.ffi.TouchBarAction
import app.pinnace.core.ffi.UnlockTarget
import app.pinnace.core.ffi.VideoCodec
import app.pinnace.core.ffi.decodeBlob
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

        // `leave` is request 28 at PinnaceHost 30ab51e (31 in v0.1.7, 44 in v0.1.6).
        val leaveBytes = ControlRequest.Leave.encode()
        assertArrayEquals(byteArrayOf(0xA1.toByte(), 0x18, 0x1C, 0xA0.toByte()), leaveBytes)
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
     * Checks the reshaped request/response layouts against upstream's `Protocol/vectors/v1.json`:
     * `DisplayRequest` (mode + scale), `StreamOptions` (`setStream`), `TouchBarItem`,
     * `CaptureFailed`/`CaptureWanted` with microphone support, `FetchMenu`, `ScreenLock`,
     * and `Blob.Cursor`.
     */
    @Test
    fun reshapedMessagesMatchProtocolBytes() {
        val dockMenu = ControlRequest.FetchMenu(MenuSource.Dock("/A"))
        assertArrayEquals(
            hex("a10ea100a101a100622f41"),
            dockMenu.encode(),
        )
        assertEquals(dockMenu, decodeRequest(dockMenu.encode()))

        val unlocked = ControlResponse.ScreenLock(null)
        assertArrayEquals(hex("a1181ca0"), unlocked.encode())
        assertEquals(unlocked, decodeResponse(unlocked.encode()))

        val resize = ControlRequest.ResizeDisplay(
            DisplayRequest(DisplaySize(1180, 2556), DisplayMode.FULL_SCREEN, 2.0),
        )
        assertArrayEquals(
            hex("a108a100a300a20019049c011909fc010102fa40000000"),
            resize.encode(),
        )
        assertEquals(resize, decodeRequest(resize.encode()))

        val stream = StreamOptions(
            maxBitrate = 20_000_000,
            maxFps = null,
            frameSpread = 1,
            fitsContent = true,
            audio = true,
        )
        val setStream = ControlRequest.SetStream(stream)
        assertArrayEquals(
            hex("a10aa100a4001a01312d00020103f504f5"),
            setStream.encode(),
        )
        assertEquals(setStream, decodeRequest(setStream.encode()))

        val slide = ControlRequest.TouchBarItem(501, listOf(0, 2), TouchBarAction.SetValue(0.5))
        assertArrayEquals(
            hex("a111a3001901f50182000202a101a100fa3f000000"),
            slide.encode(),
        )
        assertEquals(slide, decodeRequest(slide.encode()))

        val micFailed = ControlRequest.CaptureFailed(CaptureSource.MICROPHONE, CaptureFailure.BUSY)
        assertArrayEquals(hex("a117a200010102"), micFailed.encode())
        assertEquals(micFailed, decodeRequest(micFailed.encode()))

        val micWanted = ControlResponse.CaptureWanted(camera = null, microphone = true)
        assertArrayEquals(hex("a1181ea101f5"), micWanted.encode())
        assertEquals(micWanted, decodeResponse(micWanted.encode()))

        val cursor = Blob.Cursor(byteArrayOf(0x89.toByte(), 0x50))
        assertArrayEquals(hex("0600008950"), cursor.encode())
        val decodedCursor = decodeBlob(cursor.encode()) as Blob.Cursor
        assertArrayEquals(cursor.png, decodedCursor.png)

        val options = SessionOptions(
            display = DisplayRequest(DisplaySize(1180, 2556), DisplayMode.WINDOWED, 2.0),
            stream = stream,
            fullChroma = true,
            hdr = false,
            videoCodecs = listOf(VideoCodec.HEVC, VideoCodec.H264),
            audioCodecs = listOf(AudioCodec.AAC_ELD, AudioCodec.OPUS),
        )
        val begin = ControlRequest.BeginSession(options, SessionRole.CONTROL)
        assertArrayEquals(
            hex("a106a200a600a300a20019049c011909fc010002fa4000000001a4001a01312d00020103f504f502f503f404820001058200010100"),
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
