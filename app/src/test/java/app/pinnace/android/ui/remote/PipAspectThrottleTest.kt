package app.pinnace.android.ui.remote

import app.pinnace.android.ui.remote.PipAspectThrottle.Decision
import org.junit.Assert.assertEquals
import org.junit.Test

class PipAspectThrottleTest {

    private val wide = 1_778 to 1_000
    private val square = 1_000 to 1_000

    @Test
    fun `the same params are not pushed again`() {
        val throttle = PipAspectThrottle()
        assertEquals(Decision.ApplyNow, throttle.request(true, wide, now = 10_000))
        assertEquals(Decision.Unchanged, throttle.request(true, wide, now = 10_200))
    }

    @Test
    fun `a later ratio change waits and keeps the latest`() {
        val throttle = PipAspectThrottle(minIntervalMs = 1_500)
        assertEquals(Decision.ApplyNow, throttle.request(true, wide, now = 10_000))
        assertEquals(
            Decision.ApplyAfter(1_400),
            throttle.request(true, square, now = 10_100),
        )
        // The newest change replaces the pending one instead of queueing behind it.
        assertEquals(
            Decision.ApplyAfter(1_200),
            throttle.request(true, 1_000 to 1_500, now = 10_300),
        )
    }

    @Test
    fun `an applied deferred change restarts the interval`() {
        val throttle = PipAspectThrottle(minIntervalMs = 1_500)
        throttle.request(true, wide, now = 10_000)
        throttle.request(true, square, now = 10_100)
        throttle.applied(square, now = 11_500)

        assertEquals(Decision.Unchanged, throttle.request(true, square, now = 11_600))
        assertEquals(
            Decision.ApplyAfter(1_400),
            throttle.request(true, wide, now = 11_600),
        )
    }

    @Test
    fun `turning auto-entry off is never delayed`() {
        val throttle = PipAspectThrottle(minIntervalMs = 1_500)
        throttle.request(true, wide, now = 10_000)
        throttle.request(true, square, now = 10_100)

        assertEquals(Decision.ApplyNow, throttle.request(false, null, now = 10_200))
    }

    @Test
    fun `the first ratio is free`() {
        val throttle = PipAspectThrottle(minIntervalMs = 1_500)
        assertEquals(Decision.ApplyNow, throttle.request(true, null, now = 10_000))
        assertEquals(Decision.ApplyNow, throttle.request(true, wide, now = 10_100))
        assertEquals(Decision.ApplyNow, throttle.request(false, null, now = 10_200))
        // Enabling again after the ratio was dropped is free at the same instant.
        assertEquals(Decision.ApplyNow, throttle.request(true, square, now = 10_200))
    }
}
