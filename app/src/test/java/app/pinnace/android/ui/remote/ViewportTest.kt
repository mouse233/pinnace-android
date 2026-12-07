package app.pinnace.android.ui.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class ViewportTest {

    @Test
    fun `a 3x viewport is reported in points, not pixels`() {
        // 1320 x 2490 px above the bar at @3x.
        val viewport = viewportOf(1320, 2490, 3f)
        assertEquals(440L, viewport.width)
        assertEquals(830L, viewport.height)
    }

    @Test
    fun `a 440 dp phone viewport is reported once`() {
        val viewport = viewportOf(1080, 2280, 2.75f)
        assertEquals(393L, viewport.width)
        assertEquals(829L, viewport.height)
    }

    @Test
    fun `a degenerate density leaves the pixels as points`() {
        assertEquals(1080L, viewportOf(1080, 2400, 0f).width)
        assertEquals(2400L, viewportOf(1080, 2400, Float.NaN).height)
    }

    @Test
    fun `an empty viewport never reaches the host as zero`() {
        val viewport = viewportOf(0, 0, 3f)
        assertEquals(1L, viewport.width)
        assertEquals(1L, viewport.height)
    }
}
