package app.pinnace.android.session

import app.pinnace.core.ffi.DisplaySize
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchRevealTest {

    private val phone = DisplaySize(400, 800)
    private val filled = DisplaySize(520, 800)

    @Test
    fun `a picture that never changed is still held for the minimum wait`() {
        val reveal = LaunchReveal()
        assertFalse(reveal.observe(0, phone))
        assertFalse(reveal.observe(499, phone))
        assertTrue(reveal.observe(900, phone))
    }

    @Test
    fun `a size change restarts the quiet period`() {
        val reveal = LaunchReveal()
        assertFalse(reveal.observe(0, phone))
        // The host makes room for a wide window shortly after `launched`.
        assertFalse(reveal.observe(500, filled))
        assertFalse(reveal.observe(899, filled))
        assertTrue(reveal.observe(900, filled))
    }

    @Test
    fun `a late first frame counts as a change`() {
        val reveal = LaunchReveal()
        assertFalse(reveal.observe(0, null))
        assertFalse(reveal.observe(600, phone))
        assertTrue(reveal.observe(1_000, phone))
    }

    @Test
    fun `a window that keeps resizing is revealed at the cap`() {
        val reveal = LaunchReveal()
        var now = 0L
        var size = phone
        var revealed = false
        while (now <= LaunchReveal.MAX_WAIT_MS) {
            revealed = reveal.observe(now, size)
            size = DisplaySize(size.width + 1, size.height)
            now += 300
        }
        assertTrue(revealed)
    }
}
