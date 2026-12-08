package app.pinnace.android.ui.remote

import androidx.compose.ui.unit.dp
import app.pinnace.android.session.LauncherWindowInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherLayoutTest {

    @Test
    fun `a phone keeps cards large enough to read`() {
        // 426 dp wide: 30% of it would be 128 dp, the readable floor.
        assertEquals(128f, launcherCardHeight(426.dp).value, 0.01f)
    }

    @Test
    fun `a tablet grows the cards with the drawer width`() {
        assertEquals(190f, launcherCardHeight(900.dp).value, 0.01f)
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

    private companion object {
        // 150 dp preview + 36 dp caption + 160 dp chrome + 30 dp handle.
        const val EXPECTED_COMPACT_HEIGHT = 376f
    }
}
