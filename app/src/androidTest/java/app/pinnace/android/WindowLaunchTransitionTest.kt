package app.pinnace.android

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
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

    @Test
    fun presentsTheSelectedAppUntilVideoReadinessAndThenRemovesTheOverlay() {
        val launch = mutableStateOf<Launching?>(target(1, "Terminal"))
        val finished = mutableListOf<Long>()
        val drawerTop = mutableFloatStateOf(0f)
        compose.setContent {
            PinnaceTheme {
                launch.value?.let { current ->
                    WindowLaunchTransition(
                        launch = current,
                        icon = null,
                        surfaceView = null,
                        pictureScale = 1f,
                        canCapture = { false },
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
        compose.onNodeWithText("Opening Terminal…").assertDoesNotExist()
        compose.runOnIdle { drawerTop.floatValue = Float.POSITIVE_INFINITY }
        compose.onNodeWithText("Opening Terminal…").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(finished.isEmpty())
            launch.value = target(2, "Notes")
        }
        compose.onNodeWithText("Opening Terminal…").assertDoesNotExist()
        compose.onNodeWithText("Opening Notes…").assertIsDisplayed()
        compose.runOnIdle { launch.value = requireNotNull(launch.value).copy(revealing = true) }
        compose.onNodeWithTag("window-launch-transition").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(2L), finished) }
    }

    @Test
    fun completesAnAlreadyReadyWarmSwitchWithoutWaitingForAnInvisibleFade() {
        val finished = mutableListOf<Long>()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PinnaceTheme {
                WindowLaunchTransition(
                    launch = target(1, "Terminal").copy(hasPreviousPicture = true, revealing = true),
                    icon = null,
                    surfaceView = null,
                    pictureScale = 1f,
                    canCapture = { false },
                    onFinished = { finished.add(it) },
                    modifier = Modifier.fillMaxSize(),
                    drawerTopInRoot = 0f,
                )
            }
        }

        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { assertEquals(listOf(1L), finished) }
        compose.onNodeWithText("Opening Terminal…").assertDoesNotExist()
    }

    private fun target(id: Long, name: String) = Launching(
        id = id, title = name, appName = name, appPath = null, windowId = id,
    )
}
