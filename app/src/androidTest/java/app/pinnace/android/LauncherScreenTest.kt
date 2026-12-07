package app.pinnace.android

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pinnace.android.session.LauncherAppInfo
import app.pinnace.android.session.LauncherDockInfo
import app.pinnace.android.session.LauncherSnapshot
import app.pinnace.android.session.LauncherWindowInfo
import app.pinnace.android.ui.remote.LauncherScreen
import app.pinnace.android.ui.theme.PinnaceTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The launcher is drawn from a snapshot, so its sections and search can be exercised without a
 * host. The real host's blobs and messages are covered by the session tests and manual checks.
 */
@RunWith(AndroidJUnit4::class)
class LauncherScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun show(snapshot: LauncherSnapshot) {
        compose.setContent {
            PinnaceTheme {
                LauncherScreen(
                    hostName = "Test Mac",
                    isController = true,
                    controller = null,
                    snapshot = snapshot,
                    icons = emptyMap(),
                    thumbnails = emptyMap(),
                    launching = null,
                    problem = null,
                    dockMenu = null,
                    onOpenApp = { _, _ -> },
                    onShowWindow = {},
                    onCloseWindow = {},
                    onFetchDockMenu = {},
                    onPressDockMenuItem = { _, _ -> },
                    onDismissDockMenu = {},
                    onRetry = {},
                    onTakeControl = {},
                    onStats = {},
                    onDisconnect = {},
                )
            }
        }
    }

    @Test
    fun windowsAndDockSectionsRender() {
        show(
            LauncherSnapshot(
                windows = listOf(
                    LauncherWindowInfo(
                        id = 1,
                        pid = 10,
                        title = "Notes — Test",
                        appName = "Notes",
                        appPath = "/Applications/Notes.app",
                        width = 800.0,
                        height = 600.0,
                    ),
                ),
                dock = listOf(
                    LauncherDockInfo("/Applications/Notes.app", "Notes", true, null),
                ),
                apps = emptyList(),
            ),
        )

        compose.onNodeWithText("Windows").assertIsDisplayed()
        compose.onNodeWithText("Dock").assertIsDisplayed()
        compose.onNodeWithText("Notes — Test").assertIsDisplayed()
    }

    @Test
    fun searchFiltersTheAppGrid() {
        show(
            LauncherSnapshot(
                windows = emptyList(),
                dock = emptyList(),
                apps = listOf(
                    LauncherAppInfo("/Applications/Notes.app", "Notes", "notes"),
                    LauncherAppInfo("/Applications/Mail.app", "Mail", "mail"),
                ),
            ),
        )

        compose.onNodeWithText("All apps").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("notes")

        compose.onNodeWithText("Notes").assertIsDisplayed()
        compose.onAllNodesWithText("Mail").assertCountEquals(0)
    }
}
