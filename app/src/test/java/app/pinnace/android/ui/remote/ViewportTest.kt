package app.pinnace.android.ui.remote

import app.pinnace.android.data.DesktopSizeMode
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

    @Test
    fun `the sharp tier reports half the picture pixels`() {
        // 1080 x 2010 px at 2.625x: the stream is 2 px per point, so 540 x 1005 pt is 1:1.
        val viewport = viewportOf(1080, 2010, 2.625f, DesktopSizeMode.PixelPerfect)
        assertEquals(540L, viewport.width)
        assertEquals(1005L, viewport.height)
    }

    @Test
    fun `the sharp tier is native on a 2x screen`() {
        val viewport = viewportOf(1080, 2000, 2f, DesktopSizeMode.PixelPerfect)
        assertEquals(540L, viewport.width)
        assertEquals(1000L, viewport.height)
    }

    @Test
    fun `the sharp tier never shrinks below native`() {
        val viewport = viewportOf(1080, 2000, 1.5f, DesktopSizeMode.PixelPerfect)
        assertEquals(720L, viewport.width)
        assertEquals(1333L, viewport.height)
    }

    @Test
    fun `the large tier asks for a 660 point wide desktop`() {
        val viewport = viewportOf(1080, 2010, 2.625f, DesktopSizeMode.Large)
        assertEquals(660L, viewport.width)
        assertEquals(1228L, viewport.height)
    }

    @Test
    fun `the large tier leaves a wider desktop alone`() {
        val viewport = viewportOf(2000, 1400, 2f, DesktopSizeMode.Large)
        assertEquals(1000L, viewport.width)
        assertEquals(700L, viewport.height)
    }

    @Test
    fun `every tier keeps an empty picture at one point`() {
        for (mode in DesktopSizeMode.entries) {
            val viewport = viewportOf(0, 0, 3f, mode)
            assertEquals(1L, viewport.width)
            assertEquals(1L, viewport.height)
        }
    }
}
