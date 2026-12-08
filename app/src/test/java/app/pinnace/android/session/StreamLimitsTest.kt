package app.pinnace.android.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamLimitsTest {

    @Test
    fun `automatic mode asks for the full ceiling on an unmetered network`() {
        val limits = streamLimits(
            automatic = true,
            customMaxBitrateBps = 10_000_000,
            customMaxFps = 60,
            hdrPreferred = true,
            metered = false,
        )
        assertEquals(MAX_MAX_BITRATE_BPS, limits.maxBitrateBps)
        assertNull(limits.maxFps)
        assertTrue(limits.hdrAllowed)
    }

    @Test
    fun `automatic mode lowers the limits and drops HDR on a metered network`() {
        val limits = streamLimits(
            automatic = true,
            customMaxBitrateBps = null,
            customMaxFps = null,
            hdrPreferred = true,
            metered = true,
        )
        assertTrue(limits.maxBitrateBps < MAX_MAX_BITRATE_BPS)
        assertEquals(30L, limits.maxFps)
        assertFalse(limits.hdrAllowed)
    }

    @Test
    fun `custom mode keeps the chosen limits whether or not the network is metered`() {
        val limits = streamLimits(
            automatic = false,
            customMaxBitrateBps = 10_000_000,
            customMaxFps = 60,
            hdrPreferred = true,
            metered = true,
        )
        assertEquals(10_000_000L, limits.maxBitrateBps)
        assertEquals(60L, limits.maxFps)
        assertTrue(limits.hdrAllowed)
    }

    @Test
    fun `custom mode honors the HDR preference`() {
        val limits = streamLimits(
            automatic = false,
            customMaxBitrateBps = 20_000_000,
            customMaxFps = null,
            hdrPreferred = false,
            metered = false,
        )
        assertFalse(limits.hdrAllowed)
        assertNull(limits.maxFps)
    }

    @Test
    fun `custom bitrate is clamped into the range the host accepts`() {
        val below = streamLimits(
            automatic = false,
            customMaxBitrateBps = 1,
            customMaxFps = null,
            hdrPreferred = true,
            metered = false,
        )
        assertEquals(MIN_MAX_BITRATE_BPS, below.maxBitrateBps)
        val above = streamLimits(
            automatic = false,
            customMaxBitrateBps = Int.MAX_VALUE,
            customMaxFps = null,
            hdrPreferred = true,
            metered = false,
        )
        assertEquals(MAX_MAX_BITRATE_BPS, above.maxBitrateBps)
    }

    @Test
    fun `custom mode without a bitrate falls back to the default ceiling`() {
        val limits = streamLimits(
            automatic = false,
            customMaxBitrateBps = null,
            customMaxFps = 0,
            hdrPreferred = true,
            metered = false,
        )
        assertEquals(DEFAULT_MAX_BITRATE_BPS, limits.maxBitrateBps)
        assertNull(limits.maxFps)
    }
}
