package app.pinnace.android.session

import app.pinnace.core.ffi.MenuItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherTest {

    private val snapshot = LauncherSnapshot(
        windows = listOf(
            LauncherWindowInfo(1, 10, "Notes", "Notes", "/Applications/Notes.app", 800.0, 600.0),
            LauncherWindowInfo(2, 20, "New Tab", "Google Chrome", "/Applications/Google Chrome.app", 1200.0, 800.0),
        ),
        dock = listOf(
            LauncherDockInfo("/Applications/Notes.app", "Notes", isRunning = true, badge = null),
            LauncherDockInfo("/Applications/Mail.app", "Mail", isRunning = false, badge = "2"),
        ),
        apps = listOf(
            LauncherAppInfo("/Applications/Notes.app", "备忘录", "notes"),
            LauncherAppInfo("/Applications/Mail.app", "邮件", "mail"),
        ),
        notice = LauncherNotice.ACCESSIBILITY,
    )

    @Test
    fun `blank query keeps everything`() {
        assertEquals(snapshot, snapshot.filtered("  "))
    }

    @Test
    fun `a localized name finds its app`() {
        val result = snapshot.filtered("备忘录")
        assertEquals(listOf("/Applications/Notes.app"), result.apps.map { it.path })
    }

    @Test
    fun `an English file name finds a localized app`() {
        val result = snapshot.filtered("notes")
        assertEquals(listOf("/Applications/Notes.app"), result.apps.map { it.path })
        assertEquals("Notes", result.windows.single().title)
    }

    @Test
    fun `window titles are searched too`() {
        val result = snapshot.filtered("tab")
        assertEquals(listOf(2L), result.windows.map { it.id })
        assertTrue(result.apps.isEmpty())
    }

    @Test
    fun `menu paths include separators in the index`() {
        val items = listOf(
            MenuItem("Open"),
            MenuItem("-"),
            MenuItem("Recent", submenu = listOf(MenuItem("A"), MenuItem("B"))),
        ).toMenuItems()

        assertEquals(listOf(0), items[0].path)
        assertTrue(items[1].isSeparator)
        assertEquals(listOf(2), items[2].path)
        assertEquals(listOf(2, 1), items[2].submenu?.get(1)?.path)
    }
}
