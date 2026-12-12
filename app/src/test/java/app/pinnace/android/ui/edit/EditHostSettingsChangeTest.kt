package app.pinnace.android.ui.edit

import app.pinnace.android.data.ConnectionMode
import app.pinnace.android.data.DesktopSizeMode
import app.pinnace.android.data.HostAddress
import app.pinnace.android.data.HostProfile
import app.pinnace.android.data.WireGuardBinding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditHostSettingsChangeTest {

    private val base = HostProfile(
        id = "host-1",
        name = "Mac Studio",
        addresses = listOf(HostAddress("192.168.1.10")),
    )

    @Test
    fun `new profiles default HDR to off and desktop size to native`() {
        assertFalse(base.hdrEnabled)
        assertEquals(DesktopSizeMode.Native, base.desktopSize)
    }

    @Test
    fun `renaming alone or materializing default bitrate in automatic mode does not trigger change`() {
        val updated = base.copy(
            name = "Desk Mac",
            maxBitrate = 20_000_000,
        )
        assertFalse(hasSessionChanges(base, updated))
    }

    @Test
    fun `changing desktop size, HDR, or other session options triggers next-connection notice`() {
        assertTrue(hasSessionChanges(base, base.copy(desktopSize = DesktopSizeMode.Large)))
        assertTrue(hasSessionChanges(base, base.copy(hdrEnabled = true)))
        assertTrue(hasSessionChanges(base, base.copy(fitsContent = false)))
        assertTrue(hasSessionChanges(base, base.copy(observeOnly = true)))
        assertTrue(hasSessionChanges(base, base.copy(audioEnabled = false)))
        assertTrue(hasSessionChanges(base, base.copy(automaticPerformance = false)))
        assertTrue(
            hasSessionChanges(
                base,
                base.copy(
                    wireGuard = WireGuardBinding("wg-1", "10.0.0.2"),
                    wireGuardOnly = false,
                ),
            ),
        )
        assertTrue(
            hasSessionChanges(
                base.copy(wireGuard = WireGuardBinding("wg-1", "10.0.0.2"), wireGuardOnly = false),
                base.copy(wireGuard = WireGuardBinding("wg-1", "10.0.0.2"), wireGuardOnly = true),
            ),
        )
    }
}
