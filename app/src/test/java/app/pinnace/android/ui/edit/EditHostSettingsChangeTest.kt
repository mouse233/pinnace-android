package app.pinnace.android.ui.edit

import app.pinnace.android.connection.HostReachability
import app.pinnace.android.connection.RemoteRouteStatus
import app.pinnace.android.data.DEFAULT_HOST_PORT
import app.pinnace.android.data.DesktopSizeMode
import app.pinnace.android.data.HostAddress
import app.pinnace.android.data.HostProfile
import app.pinnace.android.data.WireGuardBinding
import app.pinnace.core.ffi.PathKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun `address summary formats ip and port pairs when collapsed`() {
        assertNull(formatAddressSummaryPairs(emptyList()))
        assertNull(formatAddressSummaryPairs(listOf(" " to "", "" to "48823")))
        assertEquals(
            "192.168.1.20:$DEFAULT_HOST_PORT",
            formatAddressSummaryPairs(listOf("192.168.1.20" to "")),
        )
        assertEquals(
            "192.168.1.20:49000, [fd00::1]:48823",
            formatAddressSummaryPairs(listOf("192.168.1.20" to "49000", "fd00::1" to "48823")),
        )
        assertEquals(
            "[::1]:48823",
            formatAddressSummaryPairs(listOf("[::1]" to "48823")),
        )
    }

    @Test
    fun `direct probe reachability maps only successful states to route status`() {
        assertEquals(
            RemoteRouteStatus(PathKind.LAN, 4L),
            HostReachability.Online(4L, PathKind.LAN, "192.168.1.20:48823").asRemoteRouteStatus(),
        )
        assertEquals(
            RemoteRouteStatus(null, 9L),
            HostReachability.Reachable(9L, "192.168.1.20:48823").asRemoteRouteStatus(),
        )
        assertNull(HostReachability.TimedOut(3000, "192.168.1.20:48823").asRemoteRouteStatus())
        assertNull(HostReachability.Refused("closed").asRemoteRouteStatus())
        assertNull(HostReachability.Unreachable.asRemoteRouteStatus())
        assertNull(HostReachability.IdentityChanged.asRemoteRouteStatus())
        assertNull(HostReachability.VersionMismatch(2u, 1u).asRemoteRouteStatus())
        assertNull(HostReachability.Failed("error").asRemoteRouteStatus())
    }
}
