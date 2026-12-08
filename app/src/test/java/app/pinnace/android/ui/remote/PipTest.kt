package app.pinnace.android.ui.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class PipTest {

    @Test
    fun `a landscape picture keeps its shape`() {
        assertEquals(1_778 to 1_000, pipAspect(1_600f, 900f))
    }

    @Test
    fun `a portrait picture flips the fraction`() {
        assertEquals(1_000 to 1_778, pipAspect(900f, 1_600f))
    }

    @Test
    fun `an extremely wide picture is capped at 2_39 to 1`() {
        assertEquals(2_390 to 1_000, pipAspect(4_000f, 1_000f))
    }

    @Test
    fun `an extremely tall picture is capped at 1 to 2_39`() {
        assertEquals(1_000 to 2_390, pipAspect(1_000f, 4_000f))
    }

    @Test
    fun `a square picture stays square`() {
        assertEquals(1_000 to 1_000, pipAspect(800f, 800f))
    }

    @Test
    fun `an empty rectangle falls back to square`() {
        assertEquals(1_000 to 1_000, pipAspect(0f, 0f))
    }
}
