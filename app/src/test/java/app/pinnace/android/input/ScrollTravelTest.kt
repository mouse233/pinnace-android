package app.pinnace.android.input

import app.pinnace.core.ffi.ScrollGesturePhase
import org.junit.Assert.assertEquals
import org.junit.Test

class ScrollTravelTest {
    @Test
    fun changedCarriesTheDistanceSinceBegan() {
        val travel = ScrollTravel()

        assertEquals(0.0 to 0.0, travel.sinceBegan(0.0, 0.0, ScrollGesturePhase.BEGAN))
        assertEquals(0.25 to -0.5, travel.sinceBegan(0.25, -0.5, ScrollGesturePhase.CHANGED))
        assertEquals(0.75 to -0.5, travel.sinceBegan(0.5, 0.0, ScrollGesturePhase.CHANGED))
        assertEquals(0.75 to 0.125, travel.sinceBegan(0.0, 0.625, ScrollGesturePhase.CHANGED))
    }

    @Test
    fun theHostAppliesWhatTheFingerMoved() {
        // How PinnaceHost reads a scroll since v0.1.7: an event's step is its distance less the
        // one before it, and `ended` moves by what is left before it ends the scroll.
        val travel = ScrollTravel()
        var applied = 0.0
        var previous = 0.0
        val finger = listOf(0.25, 0.5, -0.125, 0.0, 0.125)
        val phases = listOf(
            ScrollGesturePhase.BEGAN,
            ScrollGesturePhase.CHANGED,
            ScrollGesturePhase.CHANGED,
            ScrollGesturePhase.CHANGED,
            ScrollGesturePhase.ENDED,
        )
        for ((own, phase) in finger.zip(phases)) {
            val sent = travel.sinceBegan(own, 0.0, phase).first
            applied += sent - previous
            previous = sent
        }

        assertEquals(0.75, applied, 0.0)
    }

    @Test
    fun beganStartsAnotherScroll() {
        val travel = ScrollTravel()
        travel.sinceBegan(0.0, 0.0, ScrollGesturePhase.BEGAN)
        travel.sinceBegan(0.5, 0.5, ScrollGesturePhase.CHANGED)
        travel.sinceBegan(0.0, 0.0, ScrollGesturePhase.ENDED)

        assertEquals(0.0 to 0.0, travel.sinceBegan(0.0, 0.0, ScrollGesturePhase.BEGAN))
        assertEquals(0.125 to 0.0, travel.sinceBegan(0.125, 0.0, ScrollGesturePhase.CHANGED))
    }

    @Test
    fun momentumIsSentAsItIs() {
        val travel = ScrollTravel()
        travel.sinceBegan(0.0, 0.0, ScrollGesturePhase.BEGAN)
        travel.sinceBegan(0.5, -0.25, ScrollGesturePhase.CHANGED)
        travel.sinceBegan(0.0, 0.0, ScrollGesturePhase.ENDED)

        // A flick hands the host a velocity per second, which glides the scroll on itself.
        assertEquals(4.0 to -2.0, travel.sinceBegan(4.0, -2.0, ScrollGesturePhase.MOMENTUM_BEGAN))
        assertEquals(0.5 to 0.5, travel.sinceBegan(0.5, 0.5, ScrollGesturePhase.MOMENTUM))
        assertEquals(0.0 to 0.0, travel.sinceBegan(0.0, 0.0, ScrollGesturePhase.MOMENTUM_ENDED))
    }
}
