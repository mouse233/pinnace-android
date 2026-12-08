package app.pinnace.android.media

import org.junit.Assert.assertEquals
import org.junit.Test

class ReceiverStatsTest {

    @Test
    fun `bytes over an interval become bits per second`() {
        // 1 MB over a quarter second is 32 Mbps.
        assertEquals(
            32_000_000L,
            reportedBitsPerSecond(bytes = 1_000_000L, milliseconds = 250L),
        )
    }

    @Test
    fun `a zero-length interval does not divide by zero`() {
        assertEquals(0L, reportedBitsPerSecond(bytes = 0L, milliseconds = 0L))
        assertEquals(
            8_000_000L,
            reportedBitsPerSecond(bytes = 1_000L, milliseconds = 1L),
        )
    }
}
