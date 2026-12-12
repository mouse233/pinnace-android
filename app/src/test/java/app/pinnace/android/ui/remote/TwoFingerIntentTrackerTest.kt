package app.pinnace.android.ui.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class TwoFingerIntentTrackerTest {

    private val slop = 24f

    @Test
    fun `a spread change past the threshold is a pinch`() {
        val tracker = TwoFingerIntentTracker(pinchThreshold = 0.08f)
        assertEquals(TwoFingerIntent.Pending, tracker.observe(1.02f, 0f, slop))
        assertEquals(TwoFingerIntent.Pending, tracker.observe(1.03f, 0f, slop))
        assertEquals(TwoFingerIntent.Pinch, tracker.observe(1.04f, 0f, slop))
        assertEquals(0.09f, tracker.pendingZoom, 0.0001f)
    }

    @Test
    fun `centroid travel past the slop is a pan`() {
        val tracker = TwoFingerIntentTracker(pinchThreshold = 0.08f)
        assertEquals(TwoFingerIntent.Pending, tracker.observe(1.001f, 10f, slop))
        assertEquals(TwoFingerIntent.Pan, tracker.observe(1.001f, 15f, slop))
        assertEquals(25f, tracker.pendingPan, 0.0001f)
    }

    @Test
    fun `a pinch wins when both cross in one event`() {
        val tracker = TwoFingerIntentTracker(pinchThreshold = 0.08f)
        assertEquals(TwoFingerIntent.Pinch, tracker.observe(1.10f, 100f, slop))
    }

    @Test
    fun `the gesture keeps its first clear intent`() {
        val tracker = TwoFingerIntentTracker(pinchThreshold = 0.08f)
        tracker.observe(1.10f, 0f, slop)
        assertEquals(TwoFingerIntent.Pinch, tracker.observe(1f, 500f, slop))
    }

    @Test
    fun `jitter below the slop stays undecided`() {
        val tracker = TwoFingerIntentTracker(pinchThreshold = 0.08f)
        repeat(10) {
            assertEquals(TwoFingerIntent.Pending, tracker.observe(1.001f, 2f, slop))
        }
    }

    @Test
    fun `asymmetric pinch resolves as pinch before expanded pan slop`() {
        val tracker = TwoFingerIntentTracker()
        val expandedPanSlop = slop * 2.5f
        assertEquals(TwoFingerIntent.Pending, tracker.observe(1.02f, 15f, expandedPanSlop))
        assertEquals(TwoFingerIntent.Pinch, tracker.observe(1.03f, 15f, expandedPanSlop))
    }

    @Test
    fun `wide-finger pinch-in resolves as pinch by pixel spread even before ratio threshold`() {
        val tracker = TwoFingerIntentTracker()
        val expandedPanSlop = slop * 2.5f
        // Fingers 800px apart pinching inward by 26px: ratio is only -3.25% (< 4.5%),
        // yet pixel spread change exceeds touch slop while centroid moved less.
        assertEquals(
            TwoFingerIntent.Pending,
            tracker.observe(
                zoom = 0.985f,
                centroidTravel = 6f,
                slop = expandedPanSlop,
                spreadDelta = -12f,
                spreadSlop = slop,
            ),
        )
        assertEquals(
            TwoFingerIntent.Pinch,
            tracker.observe(
                zoom = 0.982f,
                centroidTravel = 7f,
                slop = expandedPanSlop,
                spreadDelta = -14f,
                spreadSlop = slop,
            ),
        )
    }
}
