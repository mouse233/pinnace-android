package app.pinnace.android.ui.remote

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class PictureCornersTest {

    @Test
    fun `an unscaled stage shows the window's full corner`() {
        // 393 pt of stage across 393 dp of picture: one point is one dp.
        assertEquals(26f, pictureCornerRadius(393.dp, encodedWidthPx = 786, tierScale = 1.0).value, 0.01f)
    }

    @Test
    fun `a stage grown for a large window shrinks the corner with the picture`() {
        // 540 pt of stage across 393 dp: the 26 pt corner appears 18.9 dp wide.
        assertEquals(18.92f, pictureCornerRadius(393.dp, encodedWidthPx = 1080, tierScale = 1.0).value, 0.01f)
    }

    @Test
    fun `a resolution tier does not change the corner`() {
        // The tier scales the encoded size and the scale together.
        assertEquals(
            pictureCornerRadius(393.dp, encodedWidthPx = 1080, tierScale = 1.0),
            pictureCornerRadius(393.dp, encodedWidthPx = 810, tierScale = 0.75),
        )
    }

    @Test
    fun `a small phone maps the same stage to a narrow picture`() {
        assertEquals(26f, pictureCornerRadius(320.dp, encodedWidthPx = 640, tierScale = 1.0).value, 0.01f)
    }

    @Test
    fun `a tablet maps the same stage to a wider picture`() {
        assertEquals(26f, pictureCornerRadius(800.dp, encodedWidthPx = 1600, tierScale = 1.0).value, 0.01f)
    }

    @Test
    fun `a landscape phone maps the same stage to a wider picture`() {
        assertEquals(26f, pictureCornerRadius(873.dp, encodedWidthPx = 1746, tierScale = 1.0).value, 0.01f)
    }

    @Test
    fun `a narrow picture with a grown stage still scales the corner`() {
        // 500 pt of stage across 320 dp: the 26 pt corner appears 16.6 dp wide.
        assertEquals(16.64f, pictureCornerRadius(320.dp, encodedWidthPx = 1000, tierScale = 1.0).value, 0.01f)
    }

    @Test
    fun `a heavily scaled stage gives a small corner`() {
        assertEquals(4.73f, pictureCornerRadius(393.dp, encodedWidthPx = 4320, tierScale = 1.0).value, 0.01f)
    }

    @Test
    fun `a tiny picture keeps a proportional corner`() {
        assertEquals(0.48f, pictureCornerRadius(10.dp, encodedWidthPx = 1080, tierScale = 1.0).value, 0.01f)
    }

    @Test
    fun `a 1x host cannot cut more than the cap`() {
        // The host's 1x mode makes the stage look half its point width, doubling the estimate.
        assertEquals(LARGEST_PICTURE_CORNER, pictureCornerRadius(393.dp, encodedWidthPx = 393, tierScale = 1.0))
    }

    @Test
    fun `a missing tier is taken as full resolution`() {
        assertEquals(
            pictureCornerRadius(393.dp, encodedWidthPx = 1080, tierScale = 1.0),
            pictureCornerRadius(393.dp, encodedWidthPx = 1080, tierScale = null),
        )
    }

    @Test
    fun `unknown stream geometry uses the largest corner`() {
        assertEquals(LARGEST_PICTURE_CORNER, pictureCornerRadius(393.dp, encodedWidthPx = null, tierScale = null))
        assertEquals(LARGEST_PICTURE_CORNER, pictureCornerRadius(0.dp, encodedWidthPx = 1080, tierScale = 1.0))
        assertEquals(LARGEST_PICTURE_CORNER, pictureCornerRadius(393.dp, encodedWidthPx = 0, tierScale = 1.0))
        assertEquals(LARGEST_PICTURE_CORNER, pictureCornerRadius(393.dp, encodedWidthPx = 1080, tierScale = 0.0))
        assertEquals(LARGEST_PICTURE_CORNER, pictureCornerRadius(393.dp, encodedWidthPx = 1080, tierScale = Double.NaN))
    }

    @Test
    fun `the continuous corner follows figma's published geometry`() {
        val corner = continuousCorner(radius = 20f, smoothing = 0.6f)
        assertEquals(32f, corner.extent, 0.001f)          // (1 + 0.6) * 20
        assertEquals(36f, corner.arcSweep, 0.001f)        // 90 * (1 - 0.6)
        assertEquals(207f, corner.arcStartAngle, 0.001f)  // 180 + 45 * 0.6
        assertEquals(8.7403f, corner.arcSection, 0.001f)  // sin(18°) * 20 * sqrt(2)
        assertEquals(11.2011f, corner.a, 0.001f)
        assertEquals(5.6005f, corner.b, 0.001f)
        assertEquals(4.2782f, corner.c, 0.001f)
        assertEquals(2.1799f, corner.d, 0.001f)
    }

    @Test
    fun `no smoothing gives a plain circular corner`() {
        val corner = continuousCorner(radius = 20f, smoothing = 0f)
        assertEquals(20f, corner.extent, 0.001f)
        assertEquals(90f, corner.arcSweep, 0.001f)
        assertEquals(180f, corner.arcStartAngle, 0.001f)
        assertEquals(0f, corner.a, 0.001f)
        assertEquals(0f, corner.b, 0.001f)
        assertEquals(0f, corner.c, 0.001f)
        assertEquals(0f, corner.d, 0.001f)
    }
}
