package app.pinnace.android.ui.remote

import app.pinnace.core.ffi.CgRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImePlacementTest {

    private fun rect(x: Double, y: Double, width: Double, height: Double) =
        CgRect(x = x, y = y, width = width, height = height)

    @Test
    fun `the row sits below a field with room under it`() {
        val placement = imeRowPlacement(
            frame = rect(0.25, 0.25, 0.5, 0.1),
            caret = null,
            videoLeft = 0f,
            videoTop = 0f,
            videoWidth = 1000f,
            videoHeight = 1000f,
            rootWidth = 1000f,
            rootHeight = 2000f,
            imeBottom = 600f,
            rowWidth = 400f,
            rowHeight = 72f,
            margin = 8f,
            safeTop = 24f,
        )
        // Field bottom at 350; the row starts one margin below it, centered on the field.
        assertEquals(358f, placement!!.y, 0.01f)
        assertEquals(300f, placement!!.x, 0.01f)
        assertEquals(400f, placement!!.width, 0.01f)
    }

    @Test
    fun `the row moves above a field when the keyboard covers the space below`() {
        val placement = imeRowPlacement(
            frame = rect(0.25, 0.8, 0.5, 0.1),
            caret = null,
            videoLeft = 0f,
            videoTop = 0f,
            videoWidth = 1000f,
            videoHeight = 1000f,
            rootWidth = 1000f,
            rootHeight = 1200f,
            imeBottom = 400f,
            rowWidth = 400f,
            rowHeight = 72f,
            margin = 8f,
            safeTop = 24f,
        )
        // Below the field would start at 908, past the 792 limit; above it starts at 720.
        assertEquals(720f, placement!!.y, 0.01f)
    }

    @Test
    fun `the row follows the caret sideways and stays inside the window`() {
        val placement = imeRowPlacement(
            frame = rect(0.0, 0.2, 0.2, 0.1),
            caret = rect(0.99, 0.25, 0.002, 0.02),
            videoLeft = 0f,
            videoTop = 0f,
            videoWidth = 1000f,
            videoHeight = 1000f,
            rootWidth = 1000f,
            rootHeight = 2000f,
            imeBottom = 600f,
            rowWidth = 400f,
            rowHeight = 72f,
            margin = 8f,
            safeTop = 24f,
        )
        // Centered on the caret at x=990 would leave the window; it clamps to the right margin.
        assertEquals(592f, placement!!.x, 0.01f)
    }

    @Test
    fun `the video offset moves the field into window coordinates`() {
        val placement = imeRowPlacement(
            frame = rect(0.5, 0.5, 0.1, 0.1),
            caret = null,
            videoLeft = 100f,
            videoTop = 200f,
            videoWidth = 400f,
            videoHeight = 400f,
            rootWidth = 1000f,
            rootHeight = 2000f,
            imeBottom = 0f,
            rowWidth = 300f,
            rowHeight = 72f,
            margin = 8f,
            safeTop = 24f,
        )
        // Field bottom at 440, so the row starts at 448, centered on x = 100 + 0.55 * 400 = 320.
        assertEquals(448f, placement!!.y, 0.01f)
        assertEquals(170f, placement!!.x, 0.01f)
    }

    @Test
    fun `no field sits centered just above the keyboard`() {
        val placement = imeRowPlacement(
            frame = null,
            caret = null,
            videoLeft = 0f,
            videoTop = 0f,
            videoWidth = 1000f,
            videoHeight = 1000f,
            rootWidth = 1000f,
            rootHeight = 2000f,
            imeBottom = 600f,
            rowWidth = 400f,
            rowHeight = 72f,
            margin = 8f,
            safeTop = 24f,
        )
        assertEquals(300f, placement!!.x, 0.01f)
        assertEquals(1320f, placement!!.y, 0.01f)
    }

    @Test
    fun `a row wider than the window shrinks to the margins`() {
        val placement = imeRowPlacement(
            frame = null,
            caret = null,
            videoLeft = 0f,
            videoTop = 0f,
            videoWidth = 1000f,
            videoHeight = 1000f,
            rootWidth = 320f,
            rootHeight = 800f,
            imeBottom = 300f,
            rowWidth = 420f,
            rowHeight = 72f,
            margin = 8f,
            safeTop = 24f,
        )
        assertEquals(304f, placement!!.width, 0.01f)
        assertEquals(8f, placement!!.x, 0.01f)
    }

    @Test
    fun `no room above the keyboard means no row`() {
        assertNull(
            imeRowPlacement(
                frame = rect(0.1, 0.1, 0.2, 0.1),
                caret = null,
                videoLeft = 0f,
                videoTop = 0f,
                videoWidth = 1000f,
                videoHeight = 1000f,
                rootWidth = 1000f,
                rootHeight = 200f,
                imeBottom = 150f,
                rowWidth = 400f,
                rowHeight = 72f,
                margin = 8f,
                safeTop = 24f,
            ),
        )
    }

    @Test
    fun `a field under the toolbar is clamped below it`() {
        val placement = imeRowPlacement(
            frame = rect(0.1, 0.02, 0.2, 0.05),
            caret = null,
            videoLeft = 0f,
            videoTop = 0f,
            videoWidth = 1000f,
            videoHeight = 1000f,
            rootWidth = 1000f,
            rootHeight = 2000f,
            imeBottom = 600f,
            rowWidth = 400f,
            rowHeight = 72f,
            margin = 8f,
            safeTop = 300f,
        )
        assertEquals(300f, placement!!.y, 0.01f)
    }
}
