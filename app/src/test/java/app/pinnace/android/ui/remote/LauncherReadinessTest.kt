package app.pinnace.android.ui.remote

import app.pinnace.android.session.LauncherAppInfo
import app.pinnace.android.session.LauncherDockInfo
import app.pinnace.android.session.LauncherSnapshot
import app.pinnace.android.session.LauncherWindowInfo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LauncherReadinessTest {

    private fun window(id: Long, appPath: String?) = LauncherWindowInfo(
        id = id,
        pid = 1,
        title = "Window $id",
        appName = "App",
        appPath = appPath,
        width = 800.0,
        height = 600.0,
    )

    @Test
    fun `assets cover window apps, the Dock and the app library`() {
        val snapshot = LauncherSnapshot(
            windows = listOf(window(1, "/Applications/Notes.app"), window(2, null)),
            dock = listOf(LauncherDockInfo("/Applications/Mail.app", "Mail", false, null)),
            apps = listOf(LauncherAppInfo("/Applications/Maps.app", "Maps", "maps")),
        )

        val assets = launcherAssets(snapshot)

        assertEquals(
            setOf("/Applications/Notes.app", "/Applications/Mail.app", "/Applications/Maps.app"),
            assets.iconPaths,
        )
        assertEquals(setOf(1L, 2L), assets.windowIds)
    }

    @Test
    fun `everything present returns at once`() = runTest {
        val icons = MutableStateFlow(mapOf("/Applications/Notes.app" to byteArrayOf(1)))
        val thumbnails = MutableStateFlow(mapOf(7L to byteArrayOf(2)))
        val assets = LauncherAssets(setOf("/Applications/Notes.app"), setOf(7L))

        assertTrue(
            awaitLauncherAssets(
                icons = icons,
                thumbnails = thumbnails,
                assets = assets,
                now = { testScheduler.currentTime },
            ),
        )
    }

    @Test
    fun `a picture that never arrives stops the wait after the idle gap`() = runTest {
        val icons = MutableStateFlow(emptyMap<String, ByteArray>())
        val thumbnails = MutableStateFlow(emptyMap<Long, ByteArray>())
        val assets = LauncherAssets(setOf("/Applications/Notes.app"), setOf(7L))

        val complete = awaitLauncherAssets(
            icons = icons,
            thumbnails = thumbnails,
            assets = assets,
            idleMillis = 100,
            capMillis = 5_000,
            pollMillis = 10,
            now = { testScheduler.currentTime },
        )

        assertFalse(complete)
        assertEquals(100L, testScheduler.currentTime)
    }

    @Test
    fun `arrivals keep resetting the idle gap`() = runTest {
        val icons = MutableStateFlow(emptyMap<String, ByteArray>())
        val thumbnails = MutableStateFlow(emptyMap<Long, ByteArray>())
        val assets = LauncherAssets(setOf("a", "b"), setOf(7L))

        icons.value = mapOf("a" to byteArrayOf(1))
        launch {
            kotlinx.coroutines.delay(80)
            icons.value = mapOf("a" to byteArrayOf(1), "b" to byteArrayOf(2))
        }
        launch {
            kotlinx.coroutines.delay(160)
            thumbnails.value = mapOf(7L to byteArrayOf(3))
        }

        val complete = awaitLauncherAssets(
            icons = icons,
            thumbnails = thumbnails,
            assets = assets,
            idleMillis = 100,
            capMillis = 5_000,
            pollMillis = 10,
            now = { testScheduler.currentTime },
        )

        assertTrue("progress at 80 ms and 160 ms restarted the idle gap", complete)
    }

    @Test
    fun `progress reports icons and previews as each half completes`() = runTest {
        val icons = MutableStateFlow(emptyMap<String, ByteArray>())
        val thumbnails = MutableStateFlow(emptyMap<Long, ByteArray>())
        val assets = LauncherAssets(setOf("a"), setOf(7L))
        val stages = mutableListOf<Pair<Boolean, Boolean>>()

        launch {
            kotlinx.coroutines.delay(50)
            icons.value = mapOf("a" to byteArrayOf(1))
        }
        launch {
            kotlinx.coroutines.delay(100)
            thumbnails.value = mapOf(7L to byteArrayOf(2))
        }

        val complete = awaitLauncherAssets(
            icons = icons,
            thumbnails = thumbnails,
            assets = assets,
            idleMillis = 500,
            capMillis = 2_000,
            pollMillis = 10,
            now = { testScheduler.currentTime },
            onProgress = { iconsReady, previewsReady ->
                stages += iconsReady to previewsReady
            },
        )

        assertTrue(complete)
        assertEquals(
            listOf(false to false, true to false, true to true),
            stages,
        )
    }

    @Test
    fun `the hard cap ends the wait even while pictures trickle in`() = runTest {
        val icons = MutableStateFlow(emptyMap<String, ByteArray>())
        val thumbnails = MutableStateFlow(emptyMap<Long, ByteArray>())
        val assets = LauncherAssets(setOf("a", "b", "c"), setOf(7L))

        launch {
            repeat(20) { index ->
                kotlinx.coroutines.delay(50)
                icons.value = icons.value + ("k$index" to byteArrayOf(1))
            }
        }

        val complete = awaitLauncherAssets(
            icons = icons,
            thumbnails = thumbnails,
            assets = assets,
            idleMillis = 200,
            capMillis = 300,
            pollMillis = 10,
            now = { testScheduler.currentTime },
        )

        assertFalse(complete)
        assertEquals(300L, testScheduler.currentTime)
    }
}
