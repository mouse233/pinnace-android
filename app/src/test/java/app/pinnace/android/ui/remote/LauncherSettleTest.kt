package app.pinnace.android.ui.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherSettleTest {

    private val closed = 200f
    private val compact = 600f
    private val expanded = 1200f
    private val threshold = 100f

    private fun settle(height: Float, velocity: Float): Float = launcherSettleTarget(
        heightPx = height,
        velocity = velocity,
        closedPx = closed,
        compactPx = compact,
        expandedPx = expanded,
        flingThreshold = threshold,
    )

    @Test
    fun `a light swipe up from the bar stops at the compact launcher`() {
        assertEquals(compact, settle(height = closed, velocity = -1_500f), 0.01f)
    }

    @Test
    fun `a second swipe up opens the whole launcher`() {
        assertEquals(expanded, settle(height = compact, velocity = -1_500f), 0.01f)
    }

    @Test
    fun `a swipe down from the whole launcher stops at the compact one`() {
        assertEquals(compact, settle(height = expanded, velocity = 1_500f), 0.01f)
    }

    @Test
    fun `a swipe down from the compact launcher closes it`() {
        assertEquals(closed, settle(height = compact, velocity = 1_500f), 0.01f)
    }

    @Test
    fun `a slow lift opens the lower detent and a tiny one closes`() {
        assertEquals(closed, settle(height = 220f, velocity = 0f), 0.01f)
        assertEquals(compact, settle(height = 300f, velocity = 0f), 0.01f)
        assertEquals(compact, settle(height = 500f, velocity = 0f), 0.01f)
        assertEquals(compact, settle(height = 700f, velocity = 0f), 0.01f)
        assertEquals(expanded, settle(height = 1_100f, velocity = 0f), 0.01f)
    }

    @Test
    fun `content progress runs from the compact detent to the expanded one`() {
        assertEquals(0f, launcherContentProgress(closed, compact, expanded), 0.01f)
        assertEquals(0f, launcherContentProgress(compact, compact, expanded), 0.01f)
        assertEquals(0.5f, launcherContentProgress(900f, compact, expanded), 0.01f)
        assertEquals(1f, launcherContentProgress(expanded, compact, expanded), 0.01f)
    }

    @Test
    fun `a window too short for two detents keeps the expanded content reachable`() {
        // In a short window compactPx is clamped to the available height, so expandedPx collapses
        // onto it; the single stage must be the expanded one, not level 1.
        assertEquals(true, launcherHasSingleStage(compactPx = 900f, expandedPx = 900f))
        assertEquals(1f, launcherContentProgress(heightPx = 200f, 900f, 900f), 0.01f)
        assertEquals(1f, launcherContentProgress(heightPx = 900f, 900f, 900f), 0.01f)
        assertEquals(false, launcherHasSingleStage(compactPx = 600f, expandedPx = 1_200f))
    }
}
