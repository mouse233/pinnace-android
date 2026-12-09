package app.pinnace.android.session

import app.pinnace.core.ffi.DockApp
import app.pinnace.core.ffi.Failure
import app.pinnace.core.ffi.LauncherApp
import app.pinnace.core.ffi.LauncherContents
import app.pinnace.core.ffi.LauncherWindow
import app.pinnace.core.ffi.MenuBar
import app.pinnace.core.ffi.MenuItem
import java.util.Locale

/** Which surface a ready session shows: the host's launcher, or the remote display. */
enum class RemoteMode { LAUNCHER, REMOTE }

/**
 * One host's launcher as the client draws it. This is a snapshot of `LauncherContents`; icons and
 * window pictures arrive separately on the blob channel and are keyed by bundle path and window ID.
 */
data class LauncherSnapshot(
    val windows: List<LauncherWindowInfo>,
    val dock: List<LauncherDockInfo>,
    val apps: List<LauncherAppInfo>,
    val notice: LauncherNotice? = null,
) {
    val isEmpty: Boolean
        get() = windows.isEmpty() && dock.isEmpty() && apps.isEmpty()
}

data class LauncherWindowInfo(
    val id: Long,
    val pid: Int,
    val title: String,
    val appName: String,
    val appPath: String?,
    val width: Double,
    val height: Double,
) {
    /** The window's own shape, used for its card before the preview arrives. */
    val aspect: Float?
        get() = if (width > 0.0 && height > 0.0) (width / height).toFloat() else null
}

data class LauncherDockInfo(
    val path: String,
    val name: String,
    val isRunning: Boolean,
    val badge: String?,
)

data class LauncherAppInfo(
    val path: String,
    val name: String,
    val fileName: String,
)

/** Why the host's launcher is incomplete. `OTHER` is shown without guessing at the cause. */
enum class LauncherNotice { ACCESSIBILITY, SCREEN_RECORDING, OTHER }

/** A launch the client asked for and is waiting to see on the display. */
data class Launching(
    val title: String,
    val appName: String,
    val appPath: String?,
    val windowId: Long?,
    val awaitingWindow: Boolean = false,
    val id: Long = 0,
    val hasPreviousPicture: Boolean = false,
    val revealing: Boolean = false,
)

/** The window the session's display currently shows, as far as the client knows. */
data class ActiveWindow(
    val windowId: Long?,
    val title: String,
    val appName: String,
    val appPath: String?,
)

data class MenuBarInfo(
    val pid: Int,
    val appName: String?,
    val titles: List<String>,
)

data class MenuInfo(
    val pid: Int,
    val index: Int,
    val items: List<MenuItemInfo>,
)

data class MenuItemInfo(
    val title: String,
    val enabled: Boolean,
    val mark: String?,
    val shortcut: String?,
    val path: List<Int>,
    val submenu: List<MenuItemInfo>?,
) {
    val isSeparator: Boolean
        get() = title.isBlank() || title == "-"
}

data class DockMenuInfo(
    val path: String,
    val items: List<MenuItemInfo>,
)

/** A failure the launcher UI can word itself, instead of showing the host's raw text. */
enum class LauncherProblem {
    UNAVAILABLE,
    NO_WINDOW_OPENED,
    LAUNCH_FAILED,
    LAUNCH_TIMEOUT,
    CLOSE_FAILED,
}

fun LauncherContents.toSnapshot(): LauncherSnapshot = LauncherSnapshot(
    windows = windows.map { it.toInfo() },
    dock = dock.map { it.toInfo() },
    apps = apps.map { it.toInfo() },
    notice = notice?.toNotice(),
)

fun LauncherWindow.toInfo(): LauncherWindowInfo = LauncherWindowInfo(
    id = id.toLong(),
    pid = pid,
    title = title,
    appName = appName,
    appPath = appPath,
    width = width,
    height = height,
)

fun DockApp.toInfo(): LauncherDockInfo = LauncherDockInfo(
    path = path,
    name = name,
    isRunning = isRunning,
    badge = badge,
)

fun LauncherApp.toInfo(): LauncherAppInfo = LauncherAppInfo(
    path = path,
    name = name,
    fileName = fileName,
)

fun Failure.toNotice(): LauncherNotice = when (this) {
    Failure.Accessibility -> LauncherNotice.ACCESSIBILITY
    Failure.ScreenRecording -> LauncherNotice.SCREEN_RECORDING
    else -> LauncherNotice.OTHER
}

fun MenuBar.toInfo(): MenuBarInfo = MenuBarInfo(
    pid = pid,
    appName = appName,
    titles = titles,
)

fun List<MenuItem>.toMenuItems(prefix: List<Int> = emptyList()): List<MenuItemInfo> =
    mapIndexed { index, item ->
        val path = prefix + index
        MenuItemInfo(
            title = item.title,
            enabled = item.isEnabled,
            mark = item.mark,
            shortcut = item.shortcut,
            path = path,
            submenu = item.submenu?.toMenuItems(path),
        )
    }

/**
 * Filters the launcher for the search field. The Mac's localized name and the bundle's English
 * file name are both searched, so "notes" and "备忘录" find the same app.
 */
fun LauncherSnapshot.filtered(query: String): LauncherSnapshot {
    val needle = query.trim().lowercase(Locale.ROOT)
    if (needle.isEmpty()) return this
    fun String.matches() = lowercase(Locale.ROOT).contains(needle)
    return copy(
        windows = windows.filter { it.title.matches() || it.appName.matches() },
        dock = dock.filter { it.name.matches() },
        apps = apps.filter { it.name.matches() || it.fileName.matches() },
    )
}
