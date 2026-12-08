package app.pinnace.android.ui.remote

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box as LayoutBox
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.pinnace.android.session.DockMenuInfo
import app.pinnace.android.session.LauncherProblem
import app.pinnace.android.session.LauncherSnapshot
import app.pinnace.android.session.LauncherWindowInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The host's launcher as a drawer over the live picture. Swiping up on the remote bar opens it at
 * [LauncherStage.Compact] (one row of windows and the Dock); dragging it further, or swiping up on
 * it, expands it to [LauncherStage.Expanded] (two rows, search, every app). Dragging it down snaps
 * back to compact and then closes it, and Back does the same.
 *
 * The drawer is drawn over the remote view rather than replacing it, and the session viewport is
 * reported by the picture alone, so opening and closing it never resizes the host's display.
 */
@Composable
internal fun LauncherDrawer(
    open: Boolean,
    hostName: String,
    isController: Boolean,
    snapshot: LauncherSnapshot?,
    icons: Map<String, ByteArray>,
    thumbnails: Map<Long, ByteArray>,
    problem: LauncherProblem?,
    isBusy: Boolean,
    dockMenu: DockMenuInfo?,
    onOpenApp: (path: String, name: String) -> Unit,
    onShowWindow: (LauncherWindowInfo) -> Unit,
    onCloseWindow: (LauncherWindowInfo) -> Unit,
    onFetchDockMenu: (String) -> Unit,
    onPressDockMenuItem: (String, List<Int>) -> Unit,
    onDismissDockMenu: () -> Unit,
    onRetry: () -> Unit,
    onTakeControl: () -> Unit,
    onStats: () -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var windowActions by remember { mutableStateOf<LauncherWindowInfo?>(null) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val scope = rememberCoroutineScope()
        val bottomInset = with(density) {
            WindowInsets.navigationBars.getBottom(this).toDp()
        }
        val cardHeight = launcherCardHeight(maxWidth)
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val compactPx = with(density) {
            launcherCompactHeight(cardHeight, bottomInset).toPx()
        }.coerceAtMost(maxHeightPx * 0.62f)
        // Leave a strip of the picture visible above the expanded drawer.
        val expandedPx = (maxHeightPx * 0.94f).coerceAtLeast(
            compactPx + with(density) { 120.dp.toPx() },
        ).coerceAtMost(maxHeightPx)
        // The drawer's height in pixels. Drags update it synchronously so no delta is dropped;
        // settling and opening animate it from wherever it currently is.
        var heightPx by remember { mutableFloatStateOf(0f) }
        var settleJob by remember { mutableStateOf<Job?>(null) }
        val springSpec = spring<Float>(
            dampingRatio = 0.85f,
            stiffness = Spring.StiffnessMediumLow,
        )
        fun settleTo(target: Float, spec: AnimationSpec<Float> = springSpec) {
            settleJob?.cancel()
            settleJob = scope.launch {
                animate(heightPx, target, animationSpec = spec) { value, _ ->
                    heightPx = value
                }
            }
        }
        val flingThreshold = with(density) { 700.dp.toPx() }
        // A drag may not shrink the surface out from under the finger; closing is decided on release.
        val minDragPx = with(density) { DRAG_HANDLE_HEIGHT.toPx() }

        fun dragTo(newHeight: Float) {
            settleJob?.cancel()
            heightPx = newHeight.coerceIn(minDragPx, expandedPx)
        }

        fun settleAfterDrag(velocity: Float) {
            val target = when {
                velocity <= -flingThreshold -> expandedPx
                velocity >= flingThreshold -> if (heightPx > compactPx) compactPx else 0f
                heightPx > (compactPx + expandedPx) / 2f -> expandedPx
                heightPx > compactPx * 0.65f -> compactPx
                else -> 0f
            }
            if (target == 0f) onDismiss() else settleTo(target)
        }

        // The app library scrolls on its own. When it cannot scroll further (it is at the top and
        // the finger pulls down) the leftover movement drags the drawer instead, so the same
        // downward swipe that scrolls the grid also collapses the drawer at the top.
        val drawerNestedScroll = object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
                val before = heightPx
                dragTo(heightPx - available.y)
                // Report the part of the movement the drawer took, in the same direction as the
                // scrollable's request, so the list's own overscroll effect stays out of it.
                return Offset(0f, before - heightPx)
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (heightPx < expandedPx - 0.5f) settleAfterDrag(available.y)
                return Velocity.Zero
            }
        }

        LaunchedEffect(open, compactPx, expandedPx) {
            if (open) {
                settleTo(compactPx)
            } else {
                settleTo(0f, tween(durationMillis = 220))
            }
        }

        if (heightPx > 0f) {
            val expanded = heightPx > compactPx + (expandedPx - compactPx) * 0.30f
            val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .nestedScroll(drawerNestedScroll)
                    .fillMaxWidth()
                    .height(with(density) { heightPx.toDp() })
                    .testTag("launcher-drawer")
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta ->
                            // A finger on the drawer wins over any animation still running.
                            dragTo(heightPx - delta)
                        },
                        onDragStopped = { velocity -> settleAfterDrag(velocity) },
                    ),
                shape = shape,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                shadowElevation = 16.dp,
            ) {
                Column(modifier = Modifier.fillMaxSize().clip(shape)) {
                    DragHandle()
                    Crossfade(
                        targetState = expanded,
                        animationSpec = tween(durationMillis = 220),
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    ) { isExpanded ->
                        LauncherContent(
                            stage = if (isExpanded) {
                                LauncherStage.Expanded
                            } else {
                                LauncherStage.Compact
                            },
                            cardHeight = cardHeight,
                            query = query,
                            onQueryChange = { query = it },
                            hostName = hostName,
                            isController = isController,
                            snapshot = snapshot,
                            icons = icons,
                            thumbnails = thumbnails,
                            problem = problem,
                            isBusy = isBusy,
                            onOpenApp = { app -> onOpenApp(app.path, app.name) },
                            onShowWindow = onShowWindow,
                            onWindowLongPress = { windowActions = it },
                            onAppLongPress = onFetchDockMenu,
                            onRetry = onRetry,
                            onTakeControl = onTakeControl,
                            onStats = onStats,
                            onDisconnect = onDisconnect,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = bottomInset),
                        )
                    }
                }
            }
        }
    }

    windowActions?.let { window ->
        WindowActionsSheet(
            window = window,
            onDismiss = { windowActions = null },
            onOpen = {
                windowActions = null
                onShowWindow(window)
            },
            onClose = {
                windowActions = null
                onCloseWindow(window)
            },
        )
    }

    dockMenu?.let { menu ->
        DockMenuSheet(
            menu = menu,
            onPress = { item ->
                onPressDockMenuItem(menu.path, item.path)
                onDismissDockMenu()
            },
            onDismiss = onDismissDockMenu,
        )
    }
}

@Composable
private fun DragHandle() {
    LayoutBox(
        modifier = Modifier
            .fillMaxWidth()
            .height(DRAG_HANDLE_HEIGHT),
        contentAlignment = Alignment.Center,
    ) {
        LayoutBox(
            modifier = Modifier
                .width(40.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)),
        )
    }
}
