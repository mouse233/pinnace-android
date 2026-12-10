package app.pinnace.android

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pinnace.android.session.LauncherAppInfo
import app.pinnace.android.session.LauncherDockInfo
import app.pinnace.android.session.LauncherSnapshot
import app.pinnace.android.session.LauncherWindowInfo
import app.pinnace.android.ui.remote.LauncherContent
import app.pinnace.android.ui.remote.LauncherDrawer
import app.pinnace.android.ui.theme.PinnaceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The launcher is drawn from a snapshot, so its sections, search and window shapes can be
 * exercised without a host. The real host's blobs and messages are covered by the session tests
 * and manual checks.
 */
@RunWith(AndroidJUnit4::class)
class LauncherContentTest {

    @get:Rule
    val compose = createComposeRule()

    private fun show(
        snapshot: LauncherSnapshot,
        onMore: () -> Unit = {},
    ) {
        compose.setContent {
            PinnaceTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    var query by remember { mutableStateOf("") }
                    LauncherContent(
                        cardHeight = 150.dp,
                        query = query,
                        onQueryChange = { query = it },
                        hostName = "Test Mac",
                        isController = true,
                        snapshot = snapshot,
                        icons = emptyMap(),
                        thumbnails = emptyMap(),
                        problem = null,
                        isBusy = false,
                        stageFraction = { 1f },
                        warmExpanded = true,
                        scrollEnabled = true,
                        onOpenApp = {},
                        onShowWindow = {},
                        onWindowLongPress = {},
                        onAppLongPress = {},
                        onRetry = {},
                        onTakeControl = {},
                        onStats = {},
                        onMore = onMore,
                        moreExpanded = false,
                        moreMenu = {},
                    )
                }
            }
        }
    }

    @Test
    fun windowCardInfoIsAppPreviewTitle() {
        show(
            LauncherSnapshot(
                windows = listOf(
                    window(id = 1, title = "One", aspect = 16f / 10f),
                    window(id = 2, title = "Two", aspect = 16f / 10f),
                    window(id = 3, title = "Three", aspect = 16f / 10f),
                ),
                dock = emptyList(),
                apps = emptyList(),
            ),
        )

        val app1 = compose.onNodeWithTag("window-app-1", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val preview1 = compose.onNodeWithTag("window-preview-1", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val title1 = compose.onNodeWithTag("window-title-1", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertEquals(
            "the app name sits above the preview with one gap",
            6f,
            preview1.top.value - app1.bottom.value,
            0.6f,
        )
        assertEquals(
            "the title sits below the preview with one gap",
            6f,
            title1.top.value - preview1.bottom.value,
            0.6f,
        )
        assertEquals("app row and preview share a left edge", app1.left.value, preview1.left.value, 0.5f)
        assertEquals("preview and title share a left edge", preview1.left.value, title1.left.value, 0.5f)

        val app2 = compose.onNodeWithTag("window-app-2", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val preview2 = compose.onNodeWithTag("window-preview-2", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val title2 = compose.onNodeWithTag("window-title-2", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertEquals("app name rows share a top", app1.top.value, app2.top.value, 0.5f)
        assertEquals("previews share a top", preview1.top.value, preview2.top.value, 0.5f)
        assertEquals("titles share a top", title1.top.value, title2.top.value, 0.5f)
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

    @Test
    fun launcherMoreOpensTheSharedMenu() {
        var morePressed = false
        show(
            LauncherSnapshot(
                windows = emptyList(),
                dock = emptyList(),
                apps = emptyList(),
            ),
            onMore = { morePressed = true },
        )

        compose.onNodeWithContentDescription("More actions").performClick()
        assertTrue(morePressed)
    }

    @Test
    fun launcherMoreOpensAnAnchoredDropdownMenu() {
        compose.setContent {
            PinnaceTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    var menuOpen by remember { mutableStateOf(false) }
                    LauncherContent(
                        cardHeight = 150.dp,
                        query = "",
                        onQueryChange = {},
                        hostName = "Test Mac",
                        isController = true,
                        snapshot = LauncherSnapshot(
                            windows = emptyList(),
                            dock = emptyList(),
                            apps = emptyList(),
                        ),
                        icons = emptyMap(),
                        thumbnails = emptyMap(),
                        problem = null,
                        isBusy = false,
                        stageFraction = { 1f },
                        warmExpanded = true,
                        scrollEnabled = true,
                        onOpenApp = {},
                        onShowWindow = {},
                        onWindowLongPress = {},
                        onAppLongPress = {},
                        onRetry = {},
                        onTakeControl = {},
                        onStats = {},
                        onMore = { menuOpen = true },
                        moreExpanded = menuOpen,
                        moreMenu = { expanded ->
                            DropdownMenu(
                                expanded = expanded,
                                onDismissRequest = { menuOpen = false },
                            ) {
                                Text("menu content")
                            }
                        },
                    )
                }
            }
        }

        compose.onNodeWithContentDescription("More actions").performClick()
        compose.onNodeWithText("menu content").assertIsDisplayed()
    }

    @Test
    fun windowCardsKeepEachWindowsShape() {
        show(
            LauncherSnapshot(
                windows = listOf(
                    window(id = 1, title = "Wide", aspect = 16f / 10f),
                    window(id = 2, title = "Tall", aspect = 3f / 4f),
                ),
                dock = emptyList(),
                apps = emptyList(),
            ),
        )

        val wide = compose.onNodeWithTag("window-1").getUnclippedBoundsInRoot()
        val tall = compose.onNodeWithTag("window-2").getUnclippedBoundsInRoot()
        assertTrue(
            "a 16:10 window must be wider than a 3:4 one",
            wide.width.value > tall.width.value,
        )
        assertEquals(
            "the two rows share one card height",
            wide.height.value,
            tall.height.value,
            0.5f,
        )
    }

    @Test
    fun windowsFillTwoRowsWithoutStrictColumns() {
        show(
            LauncherSnapshot(
                windows = listOf(
                    window(id = 1, title = "One", aspect = 16f / 10f),
                    window(id = 2, title = "Two", aspect = 3f / 4f),
                    window(id = 3, title = "Three", aspect = 16f / 10f),
                ),
                dock = emptyList(),
                apps = emptyList(),
            ),
        )

        val first = compose.onNodeWithTag("window-1").getUnclippedBoundsInRoot()
        val second = compose.onNodeWithTag("window-2").getUnclippedBoundsInRoot()
        val third = compose.onNodeWithTag("window-3").getUnclippedBoundsInRoot()

        // The first row is laid left to right with one equal gap between neighbours.
        assertEquals("the first row shares a top", first.top.value, second.top.value, 0.5f)
        assertTrue("the second window is to the right", second.left.value > first.right.value)
        assertEquals(
            "neighbours in a row keep one gap",
            22f,
            second.left.value - first.right.value,
            0.5f,
        )

        // The second row starts at the same left edge; it is not aligned in a column with row 1.
        assertEquals("the second row starts at the strip's edge", first.left.value, third.left.value, 0.5f)
        assertTrue("the third window is below the first row", third.top.value > first.bottom.value)
    }

    @Test
    fun drawerWalksFromTheWholeLauncherToTheOneRowLevel() {
        var dismissed = false
        compose.setContent {
            PinnaceTheme {
                var open by remember { mutableStateOf(true) }
                LauncherDrawer(
                    open = open,
                    hostName = "Test Mac",
                    isController = true,
                    snapshot = LauncherSnapshot(
                        windows = listOf(window(id = 1, title = "Terminal", aspect = 1.6f)),
                        dock = listOf(
                            LauncherDockInfo("/Applications/Terminal.app", "Terminal", true, null),
                        ),
                        apps = listOf(LauncherAppInfo("/Applications/Mail.app", "Mail", "mail")),
                    ),
                    icons = emptyMap(),
                    thumbnails = emptyMap(),
                    problem = null,
                    isBusy = false,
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
                    onMore = {},
                    onOpen = { open = true },
                    onDismiss = {
                        open = false
                        dismissed = true
                    },
                )
            }
        }

        // Entering the session shows the whole launcher: two rows, search and every app.
        compose.onNodeWithText("Windows").assertIsDisplayed()
        compose.onNodeWithText("Dock").assertIsDisplayed()
        compose.onNodeWithText("All apps").assertIsDisplayed()
        compose.onNodeWithText("Search apps and windows").assertIsDisplayed()
        compose.onNodeWithTag("window-1").assertExists()

        val expandedDrawer = compose.onNodeWithTag("launcher-drawer").getUnclippedBoundsInRoot()
        val expandedCard = compose.onNodeWithTag("window-1").getUnclippedBoundsInRoot()

        // Releasing above the closed detent switches to the compact stage: one row of windows
        // and the Dock, with the header, search and app library gone.
        compose.onNodeWithTag("launcher-drawer").performTouchInput {
            swipeDown(startY = height * 0.10f, endY = height * 0.50f)
        }
        val compactDrawer = compose.onNodeWithTag("launcher-drawer").getUnclippedBoundsInRoot()
        assertTrue(
            "the sheet itself got shorter",
            compactDrawer.height.value < expandedDrawer.height.value - 1f,
        )
        compose.onNodeWithText("Windows").assertIsDisplayed()
        compose.onNodeWithText("Dock").assertIsDisplayed()
        compose.onNodeWithText("All apps").assertDoesNotExist()
        compose.onNodeWithText("Search apps and windows").assertDoesNotExist()
        compose.onNodeWithTag("compact-window-1").assertExists()
        compose.onNodeWithTag("window-1").assertDoesNotExist()

        val compactCard = compose.onNodeWithTag("compact-window-1").getUnclippedBoundsInRoot()
        assertEquals(
            "the window card keeps its width while the stage changes",
            expandedCard.width.value,
            compactCard.width.value,
            0.5f,
        )
        assertEquals(
            "the window card keeps its height while the stage changes",
            expandedCard.height.value,
            compactCard.height.value,
            0.5f,
        )

        // A downward flick from the compact sheet closes it.
        compose.onNodeWithTag("launcher-drawer").performTouchInput {
            swipeDown(startY = height * 0.20f, endY = height * 0.90f)
        }
        compose.onNodeWithText("Windows").assertDoesNotExist()
        assertTrue(dismissed)

        // A light swipe up from the closed bar reaches only the compact level.
        compose.onNodeWithTag("launcher-drawer").performTouchInput {
            swipeUp(startY = height * 0.85f, endY = height * 0.10f)
        }
        val reopenedDrawer = compose.onNodeWithTag("launcher-drawer").getUnclippedBoundsInRoot()
        assertTrue(
            "the light swipe opened the sheet (height=${reopenedDrawer.height.value}) " +
                "but stopped below the full launcher",
            reopenedDrawer.height.value < expandedDrawer.height.value - 1f &&
                reopenedDrawer.height.value > 300f,
        )
        compose.onNodeWithText("Windows").assertIsDisplayed()
        compose.onNodeWithText("Dock").assertIsDisplayed()
        compose.onNodeWithText("All apps").assertDoesNotExist()
        compose.onNodeWithTag("compact-window-1").assertExists()
    }

    @Test
    fun draggingUpKeepsTheCompactContentUntilRelease() {
        compose.setContent {
            PinnaceTheme {
                var open by remember { mutableStateOf(true) }
                LauncherDrawer(
                    open = open,
                    hostName = "Test Mac",
                    isController = true,
                    snapshot = LauncherSnapshot(
                        windows = listOf(window(id = 1, title = "Terminal", aspect = 1.6f)),
                        dock = listOf(
                            LauncherDockInfo("/Applications/Terminal.app", "Terminal", true, null),
                        ),
                        apps = listOf(LauncherAppInfo("/Applications/Mail.app", "Mail", "mail")),
                    ),
                    icons = emptyMap(),
                    thumbnails = emptyMap(),
                    problem = null,
                    isBusy = false,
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
                    onMore = {},
                    onOpen = { open = true },
                    onDismiss = { open = false },
                )
            }
        }

        // Walk down to the compact level first.
        compose.onNodeWithTag("launcher-drawer").performTouchInput {
            swipeDown(startY = height * 0.10f, endY = height * 0.50f)
        }
        compose.onNodeWithTag("compact-window-1").assertExists()

        // Drag the sheet all the way to the expanded detent without lifting the finger. The sheet
        // moves to the top, but the content must stay on the compact stage.
        compose.onNodeWithTag("launcher-drawer").performTouchInput {
            down(center)
            moveBy(Offset(0f, -height * 1.5f))
        }
        compose.onNodeWithTag("compact-window-1").assertExists()
        compose.onNodeWithTag("window-1").assertDoesNotExist()
        compose.onNodeWithText("All apps").assertDoesNotExist()

        // The release is what swaps the layout.
        compose.onNodeWithTag("launcher-drawer").performTouchInput { up() }
        compose.onNodeWithTag("window-1").assertExists()
        compose.onNodeWithText("All apps").assertIsDisplayed()
        compose.onNodeWithTag("compact-window-1").assertDoesNotExist()
    }

    @Test
    fun theOneRowLevelTakesTapsAndSidewaysSwipes() {
        var shown: LauncherWindowInfo? = null
        compose.setContent {
            PinnaceTheme {
                LauncherDrawer(
                    open = true,
                    hostName = "Test Mac",
                    isController = true,
                    snapshot = LauncherSnapshot(
                        windows = (1L..5L).map {
                            window(id = it, title = "Window $it", aspect = 1.6f)
                        },
                        dock = listOf(
                            LauncherDockInfo("/Applications/Terminal.app", "Terminal", true, null),
                        ),
                        apps = listOf(LauncherAppInfo("/Applications/Mail.app", "Mail", "mail")),
                    ),
                    icons = emptyMap(),
                    thumbnails = emptyMap(),
                    problem = null,
                    isBusy = false,
                    dockMenu = null,
                    onOpenApp = { _, _ -> },
                    onShowWindow = { shown = it },
                    onCloseWindow = {},
                    onFetchDockMenu = {},
                    onPressDockMenuItem = { _, _ -> },
                    onDismissDockMenu = {},
                    onRetry = {},
                    onTakeControl = {},
                    onStats = {},
                    onMore = {},
                    onOpen = {},
                    onDismiss = {},
                )
            }
        }

        // Drop to the one-row level: the expanded strip is still composed behind it, but must
        // not take the pointer.
        compose.onNodeWithTag("launcher-drawer").performTouchInput {
            swipeDown(startY = height * 0.10f, endY = height * 0.50f)
        }
        val compactCard = compose.onNodeWithTag("compact-window-1")
        compactCard.assertExists()
        compactCard.assertIsDisplayed()

        // A tap reaches the visible card.
        compactCard.performClick()
        assertEquals("the compact card received the tap", 1L, shown?.id)

        // The one-row strip scrolls horizontally, so the first card moves left.
        val before = compactCard.getUnclippedBoundsInRoot()
        compactCard.performTouchInput {
            swipeLeft(startX = right - 10f, endX = left + 10f)
        }
        val after = compactCard.getUnclippedBoundsInRoot()
        assertTrue(
            "the visible strip scrolled (left ${before.left.value} -> ${after.left.value})",
            after.left.value < before.left.value - 20f,
        )
    }

    @Test
    fun partialDragAfterASelectionKeepsTheBarAtTheBottom() {
        val open = mutableStateOf(true)
        val selecting = mutableStateOf(false)
        compose.setContent {
            PinnaceTheme {
                LauncherDrawer(
                    open = open.value,
                    hostName = "Test Mac",
                    isController = true,
                    snapshot = LauncherSnapshot(emptyList(), emptyList(), emptyList()),
                    icons = emptyMap(),
                    thumbnails = emptyMap(),
                    problem = null,
                    isBusy = selecting.value,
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
                    onMore = {},
                    onDismiss = {},
                    bar = { Text("Remote controls") },
                )
            }
        }

        val drawer = compose.onNodeWithTag("launcher-drawer")
        compose.runOnIdle {
            selecting.value = true
            open.value = false
        }
        val closed = drawer.getUnclippedBoundsInRoot()
        compose.runOnIdle { selecting.value = false }
        val bar = compose.onNodeWithText("Remote controls")
        val restingBottom = bar.getUnclippedBoundsInRoot().bottom.value

        drawer.performTouchInput {
            down(center)
            moveBy(Offset(0f, -height * 0.8f))
        }
        val draggedHeight = drawer.getUnclippedBoundsInRoot().height
        val draggedBottom = bar.getUnclippedBoundsInRoot().bottom.value
        drawer.performTouchInput { up() }

        assertTrue("drag moved the sheet", draggedHeight > closed.height + 8.dp)
        assertEquals("the normal gesture keeps the bar anchored", restingBottom, draggedBottom, 1f)
    }

    private fun window(id: Long, title: String, aspect: Float) = LauncherWindowInfo(
        id = id,
        pid = id.toInt(),
        title = title,
        appName = title,
        appPath = null,
        width = aspect * 1000.0,
        height = 1000.0,
    )
}
