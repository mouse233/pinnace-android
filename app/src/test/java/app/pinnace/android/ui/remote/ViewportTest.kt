package app.pinnace.android.ui.remote

import app.pinnace.android.data.DesktopSizeMode
import app.pinnace.core.ffi.DisplayMode
import org.junit.Assert.assertEquals
import org.junit.Test

class ViewportTest {

    @Test
    fun `a 3x viewport is reported in points, not pixels`() {
        // 1320 x 2490 px above the bar at @3x.
        val viewport = viewportOf(1320, 2490, 3f)
        assertEquals(440, viewport.width)
        assertEquals(830, viewport.height)
    }

    @Test
    fun `a 440 dp phone viewport is reported once`() {
        val viewport = viewportOf(1080, 2280, 2.75f)
        assertEquals(393, viewport.width)
        assertEquals(829, viewport.height)
    }

    @Test
    fun `a degenerate density leaves the pixels as points`() {
        assertEquals(1080, viewportOf(1080, 2400, 0f).width)
        assertEquals(2400, viewportOf(1080, 2400, Float.NaN).height)
    }

    @Test
    fun `an empty viewport never reaches the host as zero`() {
        val viewport = viewportOf(0, 0, 3f)
        assertEquals(1, viewport.width)
        assertEquals(1, viewport.height)
    }

    @Test
    fun `the sharp tier reports half the picture pixels`() {
        // 1080 x 2010 px at 2.625x: the stream is 2 px per point, so 540 x 1005 pt is 1:1.
        val viewport = viewportOf(1080, 2010, 2.625f, DesktopSizeMode.PixelPerfect)
        assertEquals(540, viewport.width)
        assertEquals(1005, viewport.height)
    }

    @Test
    fun `the sharp tier is native on a 2x screen`() {
        val viewport = viewportOf(1080, 2000, 2f, DesktopSizeMode.PixelPerfect)
        assertEquals(540, viewport.width)
        assertEquals(1000, viewport.height)
    }

    @Test
    fun `the sharp tier never shrinks below native`() {
        val viewport = viewportOf(1080, 2000, 1.5f, DesktopSizeMode.PixelPerfect)
        assertEquals(720, viewport.width)
        assertEquals(1333, viewport.height)
    }

    @Test
    fun `the large tier asks for a 660 point wide desktop`() {
        val viewport = viewportOf(1080, 2010, 2.625f, DesktopSizeMode.Large)
        assertEquals(660, viewport.width)
        assertEquals(1228, viewport.height)
    }

    @Test
    fun `the large tier leaves a wider desktop alone`() {
        val viewport = viewportOf(2000, 1400, 2f, DesktopSizeMode.Large)
        assertEquals(1000, viewport.width)
        assertEquals(700, viewport.height)
    }

    @Test
    fun `every tier keeps an empty picture at one point`() {
        for (mode in DesktopSizeMode.entries) {
            val viewport = viewportOf(0, 0, 3f, mode)
            assertEquals(1, viewport.width)
            assertEquals(1, viewport.height)
        }
    }

    @Test
    fun `display requests stay windowed and report actual pixels per point`() {
        val sharp = displayRequestOf(1080, 2010, 2.625f, DesktopSizeMode.PixelPerfect)
        assertEquals(DisplayMode.WINDOWED, sharp.mode)
        assertEquals(540, sharp.size.width)
        assertEquals(1005, sharp.size.height)
        assertEquals(2.0, sharp.scale, 1e-6)

        val empty = displayRequestOf(0, 0, 3f)
        assertEquals(DisplayMode.WINDOWED, empty.mode)
        assertEquals(1, empty.size.width)
        assertEquals(3.0, empty.scale, 1e-6)
    }
}
