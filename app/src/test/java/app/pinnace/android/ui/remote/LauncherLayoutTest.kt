package app.pinnace.android.ui.remote

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherLayoutTest {

    @Test
    fun `a phone keeps cards large enough to read`() {
        // 426 dp wide: a third of it would be 145 dp, below the readable floor.
        assertEquals(148f, launcherCardHeight(426.dp).value, 0.01f)
    }

    @Test
    fun `a tablet grows the cards with the drawer width`() {
        assertEquals(220f, launcherCardHeight(900.dp).value, 0.01f)
    }

    @Test
    fun `a wide window is wide and a tall window is narrow at the same height`() {
        val height = 150.dp
        val wide = launcherCardWidth(height, 16f / 10f)
        val tall = launcherCardWidth(height, 3f / 4f)
        assertTrue(wide > tall)
        assertEquals(240f, wide.value, 0.01f)
        assertEquals(112.5f, tall.value, 0.01f)
    }

    @Test
    fun `a missing or absurd aspect falls back to a landscape window`() {
        assertEquals(
            launcherCardWidth(150.dp, null).value,
            launcherCardWidth(150.dp, Float.NaN).value,
            0.01f,
        )
        assertEquals(330f, launcherCardWidth(150.dp, 50f).value, 0.01f)
        assertEquals(75f, launcherCardWidth(150.dp, 0.01f).value, 0.01f)
    }

    @Test
    fun `the compact drawer is the card plus its chrome and insets`() {
        val withoutInset = launcherCompactHeight(150.dp)
        val withInset = launcherCompactHeight(150.dp, bottomInset = 24.dp)
        assertEquals(EXPECTED_COMPACT_HEIGHT, withoutInset.value, 0.01f)
        assertEquals(EXPECTED_COMPACT_HEIGHT + 24f, withInset.value, 0.01f)
    }

    private companion object {
        // 150 dp card + 160 dp chrome + 30 dp handle.
        const val EXPECTED_COMPACT_HEIGHT = 340f
    }
}
