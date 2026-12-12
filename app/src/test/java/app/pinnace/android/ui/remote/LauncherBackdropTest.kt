package app.pinnace.android.ui.remote

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherBackdropTest {

    @Test
    fun `a closed launcher leaves the picture alone`() {
        assertEquals(NoLauncherBackdrop, launcherBackdrop(0f))
    }

    @Test
    fun `an open launcher shrinks and dims the picture`() {
        val backdrop = launcherBackdrop(1f)
        assertEquals(LAUNCHER_BACKDROP_SCALE, backdrop.scale, 0.0001f)
        assertEquals(LAUNCHER_BACKDROP_DIM, backdrop.dim, 0.0001f)
    }

    @Test
    fun `progress outside the sheet is clamped`() {
        assertEquals(NoLauncherBackdrop, launcherBackdrop(-1f))
        assertEquals(launcherBackdrop(1f), launcherBackdrop(2f))
    }

    @Test
    fun `the PiP source follows the size of the picture around the same center`() {
        val fitted = Rect(10f, 20f, 2010f, 1020f)
        assertEquals(fitted, launcherBackdrop(0f).pictureBounds(fitted))

        val source = launcherBackdrop(1f).pictureBounds(fitted)
        assertEquals(90f, source.left, 0.001f)
        assertEquals(60f, source.top, 0.001f)
        assertEquals(1930f, source.right, 0.001f)
        assertEquals(980f, source.bottom, 0.001f)
    }

    @Test
    fun `the picture recedes monotonically and never disappears`() {
        var previous = launcherBackdrop(0f)
        var progress = 0.05f
        while (progress <= 1f) {
            val next = launcherBackdrop(progress)
            assertTrue("scale must not grow", next.scale <= previous.scale + 0.0001f)
            assertTrue("dim must not shrink", next.dim >= previous.dim - 0.0001f)
            assertTrue("scale must stay positive", next.scale > 0f)
            previous = next
            progress += 0.05f
        }
    }
}
