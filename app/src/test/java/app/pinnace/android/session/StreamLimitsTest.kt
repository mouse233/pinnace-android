package app.pinnace.android.session

import java.util.Locale
import org.junit.Assert.assertEquals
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
            metered = false,
        )
        assertEquals(MAX_MAX_BITRATE_BPS, limits.maxBitrateBps)
        assertNull(limits.maxFps)
    }

    @Test
    fun `automatic mode lowers the limits on a metered network`() {
        val limits = streamLimits(
            automatic = true,
            customMaxBitrateBps = null,
            customMaxFps = null,
            metered = true,
        )
        assertTrue(limits.maxBitrateBps < MAX_MAX_BITRATE_BPS)
        assertEquals(30L, limits.maxFps)
    }

    @Test
    fun `custom mode keeps the chosen limits whether or not the network is metered`() {
        val limits = streamLimits(
            automatic = false,
            customMaxBitrateBps = 10_000_000,
            customMaxFps = 60,
            metered = true,
        )
        assertEquals(10_000_000L, limits.maxBitrateBps)
        assertEquals(60L, limits.maxFps)
    }

    @Test
    fun `custom mode leaves frame rate open when unset`() {
        val limits = streamLimits(
            automatic = false,
            customMaxBitrateBps = 20_000_000,
            customMaxFps = null,
            metered = false,
        )
        assertNull(limits.maxFps)
    }

    @Test
    fun `custom bitrate is clamped into the range the host accepts`() {
        val below = streamLimits(
            automatic = false,
            customMaxBitrateBps = 1,
            customMaxFps = null,
            metered = false,
        )
        assertEquals(MIN_MAX_BITRATE_BPS, below.maxBitrateBps)
        val above = streamLimits(
            automatic = false,
            customMaxBitrateBps = Int.MAX_VALUE,
            customMaxFps = null,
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
            metered = false,
        )
        assertEquals(DEFAULT_MAX_BITRATE_BPS, limits.maxBitrateBps)
        assertNull(limits.maxFps)
    }

    @Test
    fun `traffic estimate uses Android limits and adds audio when enabled`() {
        val metered = streamLimits(
            automatic = true,
            customMaxBitrateBps = null,
            customMaxFps = null,
            metered = true,
        )
        val videoOnly = estimateStreamTraffic(metered, audioEnabled = false)
        assertEquals(5_000_000L, videoOnly.totalBitrateBps)
        assertEquals(37_500_000L, videoOnly.bytesPerMinute)
        assertEquals("37.5 MB", formatTrafficVolume(videoOnly.bytesPerMinute, Locale.US))

        val withAudio = estimateStreamTraffic(metered, audioEnabled = true)
        assertEquals(5_128_000L, withAudio.totalBitrateBps)
        assertEquals(38_460_000L, withAudio.bytesPerMinute)
        assertEquals("38.5 MB", formatTrafficVolume(withAudio.bytesPerMinute, Locale.US))
    }

    @Test
    fun `traffic estimate in custom mode reflects selected bitrate ceiling`() {
        val custom = streamLimits(
            automatic = false,
            customMaxBitrateBps = 20_000_000,
            customMaxFps = 60,
            metered = true,
        )
        val withAudio = estimateStreamTraffic(custom, audioEnabled = true)
        assertEquals(150_960_000L, withAudio.bytesPerMinute)
        assertEquals("151 MB", formatTrafficVolume(withAudio.bytesPerMinute, Locale.US))
        assertEquals("9.1 GB", formatTrafficVolume(withAudio.bytesPerHour, Locale.US))
    }
}
