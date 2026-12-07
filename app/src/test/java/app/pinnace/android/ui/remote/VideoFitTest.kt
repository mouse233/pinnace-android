package app.pinnace.android.ui.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoFitTest {

    @Test
    fun `a matching picture fills the container`() {
        val fit = fitAspect(400f, 800f, 0.5f)
        assertEquals(400f, fit.width, 0.01f)
        assertEquals(800f, fit.height, 0.01f)
    }

    @Test
    fun `a wide picture is letterboxed above and below`() {
        val fit = fitAspect(400f, 800f, 16f / 9f)
        assertEquals(400f, fit.width, 0.01f)
        assertEquals(225f, fit.height, 0.01f)
    }

    @Test
    fun `a tall picture is pillarboxed left and right`() {
        val fit = fitAspect(800f, 400f, 9f / 16f)
        assertEquals(225f, fit.width, 0.01f)
        assertEquals(400f, fit.height, 0.01f)
    }

    @Test
    fun `no known aspect fills the container`() {
        val fit = fitAspect(500f, 700f, null)
        assertEquals(500f, fit.width, 0.01f)
        assertEquals(700f, fit.height, 0.01f)
    }

    @Test
    fun `a degenerate aspect falls back to the container`() {
        val fit = fitAspect(500f, 700f, 0f)
        assertEquals(500f, fit.width, 0.01f)
        assertEquals(700f, fit.height, 0.01f)
    }

    @Test
    fun `zero sized containers do not divide by zero`() {
        val fit = fitAspect(0f, 0f, 16f / 9f)
        assertEquals(1f, fit.width, 0.01f)
        assertEquals(0.5625f, fit.height, 0.01f)
    }
}
