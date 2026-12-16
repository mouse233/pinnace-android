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

    @Test
    fun `the recent window keeps the newest samples when full`() {
        val stats = ReceiverStats()
        stats.reset(0L)
        stats.onFrame(bytes = 10, tookUs = 1_000u, sentAt = 0uL, arrivalUs = 0L)
        stats.report(nowUs = 0L)

        for (i in 1..512) {
            stats.onFrame(
                bytes = 10,
                tookUs = 1_000u,
                sentAt = 900_000uL,
                arrivalUs = 1_000_000L + i * 1_000L,
            )
        }

        val report = stats.report(nowUs = 2_000_000L)
        assertEquals(0L, report.queueDelay)
    }

    @Test
    fun `samples older than two seconds leave the recent window`() {
        val stats = ReceiverStats()
        stats.reset(0L)
        stats.onFrame(bytes = 10, tookUs = 1_000u, sentAt = 0uL, arrivalUs = 0L)
        stats.report(nowUs = 0L)

        stats.onFrame(bytes = 10, tookUs = 1_000u, sentAt = 2_500_000uL, arrivalUs = 3_000_000L)

        val report = stats.report(nowUs = 3_000_000L)
        assertEquals(0L, report.queueDelay)
    }
}
