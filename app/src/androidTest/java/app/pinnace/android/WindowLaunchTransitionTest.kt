package app.pinnace.android

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pinnace.android.session.Launching
import app.pinnace.android.ui.remote.WindowLaunchTransition
import app.pinnace.android.ui.theme.PinnaceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WindowLaunchTransitionTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun opening(name: String) = context.getString(R.string.launcher_opening, name)

    @Test
    fun presentsTheSelectedAppUntilVideoReadinessAndThenRemovesTheOverlay() {
        val launch = mutableStateOf<Launching?>(target(1, "Terminal"))
        val finished = mutableListOf<Long>()
        val drawerTop = mutableFloatStateOf(0f)
        val terminal = opening("Terminal")
        val notes = opening("Notes")
        compose.setContent {
            PinnaceTheme {
                launch.value?.let { current ->
                    WindowLaunchTransition(
                        launch = current,
                        icon = null,
                        onFinished = { id ->
                            finished.add(id)
                            if (launch.value?.id == id) launch.value = null
                        },
                        modifier = Modifier.fillMaxSize(),
                        drawerTopInRoot = drawerTop.floatValue,
                    )
                }
            }
        }

        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText(terminal).assertDoesNotExist()
        compose.runOnIdle { drawerTop.floatValue = Float.POSITIVE_INFINITY }
        compose.waitUntil(2_000) {
            compose.onAllNodesWithText(terminal).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(terminal).assertExists()
        compose.runOnIdle {
            assertTrue(finished.isEmpty())
            launch.value = target(2, "Notes")
        }
        compose.waitUntil(2_000) {
            compose.onAllNodesWithText(notes).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(terminal).assertDoesNotExist()
        compose.onNodeWithText(notes).assertExists()
        compose.runOnIdle { launch.value = requireNotNull(launch.value).copy(revealing = true) }
        compose.waitUntil(2_000) { finished.isNotEmpty() }
        compose.onNodeWithTag("window-launch-transition").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(2L), finished) }
    }

    @Test
    fun aReadyPictureFadesTheBlackStageAwayBeforeFinishing() {
        val finished = mutableListOf<Long>()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PinnaceTheme {
                WindowLaunchTransition(
                    launch = target(1, "Terminal").copy(revealing = true),
                    icon = null,
                    onFinished = { finished.add(it) },
                    modifier = Modifier.fillMaxSize(),
                    drawerTopInRoot = 0f,
                )
            }
        }

        // The new picture is already on the display, but the black stage still has to fade.
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { assertTrue(finished.isEmpty()) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { assertEquals(listOf(1L), finished) }
        compose.onNodeWithText(opening("Terminal")).assertDoesNotExist()
    }

    private fun target(id: Long, name: String) = Launching(
        id = id, title = name, appName = name, appPath = null, windowId = id,
    )
}
