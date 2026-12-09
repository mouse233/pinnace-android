package app.pinnace.android.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchRevealTest {
    private val reveal = LaunchReveal()

    @Test
    fun waitsForHostAndAPostConfirmationKeyframeToReachTheSurface() {
        reveal.hold(1)
        reveal.onKeyframe(10)
        assertFalse(reveal.canSubmit(10))
        reveal.confirm(1, 11)
        assertFalse(reveal.canSubmit(12))
        assertNull(reveal.onPresented(10))
        assertTrue(reveal.holdsPreviousPicture(1))

        reveal.onKeyframe(13)
        assertFalse(reveal.canSubmit(12))
        assertTrue(reveal.canSubmit(13))
        assertFalse(reveal.holdsPreviousPicture(1))
        assertNull(reveal.onPresented(12))
        assertEquals(1L, reveal.onPresented(13))
        assertNull(reveal.onPresented(14))
        assertTrue(reveal.finish(1))
        assertFalse(reveal.isHolding)
        assertTrue(reveal.canSubmit(14))
    }

    @Test
    fun acceptsTheFirstValidOutputWhenTheBoundaryPictureIsDropped() {
        reveal.hold(1)
        reveal.confirm(1, 1)
        reveal.onKeyframe(2)
        reveal.onKeyframe(3)
        assertTrue(reveal.canSubmit(3))
        assertEquals(1L, reveal.onPresented(3))
    }

    @Test
    fun waitsForTheReplacementSurfaceWhenThePreviousOutputIsRetired() {
        reveal.hold(1)
        reveal.confirm(1, 1)
        reveal.onKeyframe(2)
        assertTrue(reveal.canSubmit(2))
        assertEquals(1L, reveal.onPresented(2))

        assertTrue(reveal.retryPresentation(1))
        assertFalse(reveal.finish(1))
        assertTrue(reveal.canSubmit(3))
        assertEquals(1L, reveal.onPresented(3))
        assertTrue(reveal.finish(1))
    }

    @Test
    fun aCancelledAttemptCannotRevealTheNextSelection() {
        reveal.hold(1)
        reveal.confirm(1, 10)
        reveal.onKeyframe(11)
        assertTrue(reveal.canSubmit(11))
        reveal.cancel()
        assertTrue(reveal.canSubmit(12))

        reveal.hold(2)
        reveal.confirm(1, 13)
        reveal.onKeyframe(14)
        assertFalse(reveal.canSubmit(14))
        assertNull(reveal.onPresented(11))

        reveal.confirm(2, 15)
        reveal.onKeyframe(16)
        assertTrue(reveal.canSubmit(16))
        assertEquals(2L, reveal.onPresented(16))
    }
}
