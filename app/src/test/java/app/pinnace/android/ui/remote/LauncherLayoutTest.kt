package app.pinnace.android.ui.remote

import androidx.compose.ui.unit.dp
import app.pinnace.android.session.LauncherWindowInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherLayoutTest {

    @Test
    fun `window cards have room to breathe`() {
        assertTrue(
            "horizontal gap is 20-24 dp",
            WINDOW_COLUMN_GAP.value in 20f..24f,
        )
        assertTrue(
            "row gap is 24-28 dp",
            WINDOW_ROW_GAP.value in 24f..28f,
        )
    }

    @Test
    fun `a phone keeps cards large enough to read`() {
        // 426 dp wide: 22% of it is 93.7 dp, above the 88 dp floor.
        assertEquals(93.72f, launcherCardHeight(426.dp).value, 0.01f)
    }

    @Test
    fun `a tablet grows the cards with the drawer width`() {
        assertEquals(144f, launcherCardHeight(900.dp).value, 0.01f)
    }

    @Test
    fun `the compact launcher is one card row plus the dock`() {
        // One row of cards (150 dp + 50 dp of captions), the fixed section and Dock chrome,
        // the grid gaps and the top/bottom margins. No handle is reserved in the sheet.
        assertEquals(380f, launcherCompactContentHeight(150.dp).value, 0.01f)
        assertEquals(404f, launcherCompactHeight(150.dp, 24.dp).value, 0.01f)
        assertEquals(
            launcherCompactContentHeight(150.dp) + 24.dp,
            launcherCompactHeight(150.dp, 24.dp),
        )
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
    fun `the expanded strip balances the windows across two rows`() {
        val windows = (1L..5L).map { window(id = it, aspect = 1.6f) }
        val rows = windowRows(windows, rows = 2)
        assertEquals(
            listOf(listOf(1L, 2L, 3L), listOf(4L, 5L)),
            rows.map { row -> row.map { it.id } },
        )
    }

    @Test
    fun `the compact strip is one row`() {
        val windows = (1L..3L).map { window(id = it, aspect = 1.6f) }
        val rows = windowRows(windows, rows = 1)
        assertEquals(
            listOf(listOf(1L, 2L, 3L)),
            rows.map { row -> row.map { it.id } },
        )
    }

    @Test
    fun `an empty strip has no rows`() {
        assertTrue(windowRows(emptyList(), rows = 2).isEmpty())
    }

    private fun window(id: Long, aspect: Float) = LauncherWindowInfo(
        id = id,
        pid = id.toInt(),
        title = "Window $id",
        appName = "App",
        appPath = null,
        width = aspect * 1000.0,
        height = 1000.0,
    )
}
