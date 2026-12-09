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
    fun `the release picks the stage the sheet settled on`() {
        // The stage is swapped only on release: a drag frozen at level 1 that settles on the lower
        // detent keeps level 1, and one that settles on the expanded detent shows level 2.
        assertEquals(LauncherStage.Compact, launcherStageFor(compact, compact, expanded))
        assertEquals(LauncherStage.Expanded, launcherStageFor(expanded, compact, expanded))
    }

    @Test
    fun `a window too short for two detents still reaches level 2`() {
        // In landscape, split-screen or freeform the compact height clamps onto the expanded one.
        // The single detent must show the expanded stage, or the app library could never open.
        assertEquals(LauncherStage.Expanded, launcherStageFor(compact, compact, compact))
        assertEquals(LauncherStage.Expanded, launcherStageFor(expanded, compact, compact))
    }
}
