package app.pinnace.android.ui.remote

import app.pinnace.core.ffi.WireRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CloseControlTest {

    @Test
    fun `no rect means no close control`() {
        assertNull(closeControlBounds(null, 1000f, 500f, 44f))
    }

    @Test
    fun `an empty container has nowhere to put the control`() {
        assertNull(closeControlBounds(rect(0.0, 0.0, 0.06, 0.04), 0f, 500f, 44f))
        assertNull(closeControlBounds(rect(0.0, 0.0, 0.06, 0.04), 1000f, 0f, 44f))
    }

    @Test
    fun `a degenerate rect is ignored`() {
        assertNull(closeControlBounds(rect(0.02, 0.02, 0.0, 0.04), 1000f, 500f, 44f))
        assertNull(closeControlBounds(rect(0.02, 0.02, -0.1, 0.04), 1000f, 500f, 44f))
        assertNull(closeControlBounds(rect(Double.NaN, 0.02, 0.06, 0.04), 1000f, 500f, 44f))
    }

    @Test
    fun `the cluster's fractions map onto the picture`() {
        // 6% x 4% of 1000 x 500 px, at (2%, 2%).
        val bounds = closeControlBounds(rect(0.02, 0.02, 0.06, 0.04), 1000f, 500f, 0f)!!
        assertEquals(20f, bounds.left, 0.001f)
        assertEquals(10f, bounds.top, 0.001f)
        assertEquals(60f, bounds.width, 0.001f)
        assertEquals(20f, bounds.height, 0.001f)
    }

    @Test
    fun `a small cluster grows around its centre to a usable touch target`() {
        val bounds = closeControlBounds(rect(0.02, 0.02, 0.01, 0.02), 1000f, 500f, 44f)!!
        assertEquals(44f, bounds.width, 0.001f)
        assertEquals(44f, bounds.height, 0.001f)
        // Centres stay at (25, 15) px; the picture's top edge clamps the target.
        assertEquals(3f, bounds.left, 0.001f)
        assertEquals(0f, bounds.top, 0.001f)
    }

    @Test
    fun `an enlarged cluster at the top-left stays inside the picture`() {
        val bounds = closeControlBounds(rect(0.0, 0.0, 0.01, 0.02), 1000f, 500f, 44f)!!
        assertEquals(0f, bounds.left, 0.001f)
        assertEquals(0f, bounds.top, 0.001f)
        assertEquals(44f, bounds.width, 0.001f)
        assertEquals(44f, bounds.height, 0.001f)
    }

    @Test
    fun `an enlarged cluster at the bottom-right stays inside the picture`() {
        val bounds = closeControlBounds(rect(0.99, 0.98, 0.01, 0.02), 1000f, 500f, 44f)!!
        assertEquals(956f, bounds.left, 0.001f)
        assertEquals(456f, bounds.top, 0.001f)
    }

    @Test
    fun `a touch target larger than the picture takes the picture`() {
        val bounds = closeControlBounds(rect(0.02, 0.02, 0.01, 0.02), 30f, 20f, 44f)!!
        assertEquals(30f, bounds.width, 0.001f)
        assertEquals(20f, bounds.height, 0.001f)
        assertEquals(0f, bounds.left, 0.001f)
        assertEquals(0f, bounds.top, 0.001f)
    }

    private fun rect(x: Double, y: Double, width: Double, height: Double) =
        WireRect(x = x, y = y, width = width, height = height)
}
