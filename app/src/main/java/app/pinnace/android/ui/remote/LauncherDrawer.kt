package app.pinnace.android.ui.remote

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import app.pinnace.android.session.DockMenuInfo
import app.pinnace.android.session.LauncherProblem
import app.pinnace.android.session.LauncherSnapshot
import app.pinnace.android.session.LauncherWindowInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The bottom surface: the remote bar at rest, which grows into the host's launcher as it is dragged
 * up. There is no separate bar behind it and no second sheet: the same rounded surface moves from
 * the bar's height to [LauncherStage.Compact] (one row of windows and the Dock) and on to
 * [LauncherStage.Expanded] (two rows, search, every app). The drag moves the surface from the first
 * pixel, so the pill under the thumb is the one that becomes the launcher's handle.
 *
 * [bar] is the bar's content, supplied by the caller because it names the frontmost app and opens
 * its menus. [barHeight] is the height that content occupies at rest, measured by the caller in the
 * remote view's own layout so the picture's viewport does not move when this sheet is added.
 *
 * The sheet is drawn over the remote view rather than replacing it, and the session viewport is
 * reported by the picture alone, so opening and closing it never resizes the host's display.
 *
 * Opening is a fade through, not a container transform: the bar and the launcher are each laid
 * out at their final size and only their opacity follows the drag. The surface around them grows
 * with the finger and reveals more of the launcher, but the cards, icons and text inside never
 * rescale or reflow. Closing runs the same motion backwards.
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
    onMore: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    launcherEnabled: Boolean = true,
    onOpen: () -> Unit = {},
    barHeight: Dp = BAR_REST_HEIGHT,
    bar: @Composable () -> Unit = {},
) {
    var query by remember { mutableStateOf("") }
    var windowActions by remember { mutableStateOf<LauncherWindowInfo?>(null) }
    // A drag that opens the sheet must stay at the stage it settled on; only a programmatic open
    // (entering a session, or Back to the launcher) brings up the whole launcher.
    var openedByGesture by remember { mutableStateOf(false) }
    val latestOpen by rememberUpdatedState(open)
    val latestOnOpen by rememberUpdatedState(onOpen)
    val latestOnDismiss by rememberUpdatedState(onDismiss)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            // The bar lives inside the remote view's safe area; match its width when the phone is
            // in landscape and a camera cutout takes a side.
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
            ),
    ) {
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
        // Leave a strip of the picture visible above the expanded sheet.
        val expandedPx = (maxHeightPx * 0.94f).coerceAtLeast(
            compactPx + with(density) { 120.dp.toPx() },
        ).coerceAtMost(maxHeightPx)

        // At rest the surface is the bar: its content, the handle, the 8 dp gap below it and the
        // navigation inset. Its bottom padding moves to zero as it opens, so the compact and
        // expanded stages reach the bottom of the screen and only their content stays inset.
        val gapPx = with(density) { BAR_BOTTOM_GAP.toPx() }
        val insetPx = with(density) { bottomInset.toPx() }
        val closedPx = with(density) { barHeight.toPx() } + gapPx + insetPx

        // The surface's height in pixels. Drags update it synchronously so no delta is dropped;
        // settling and opening animate it from wherever it currently is.
        var heightPx by remember { mutableFloatStateOf(closedPx) }
        var settleJob by remember { mutableStateOf<Job?>(null) }
        val settleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

        fun settleTo(target: Float, spec: AnimationSpec<Float> = settleSpec) {
            settleJob?.cancel()
            settleJob = scope.launch {
                animate(heightPx, target, animationSpec = spec) { value, _ ->
                    heightPx = value
                }
            }
        }

        val flingThreshold = with(density) { 700.dp.toPx() }

        fun dragTo(newHeight: Float) {
            settleJob?.cancel()
            heightPx = newHeight.coerceIn(closedPx, expandedPx)
        }

        fun settleAfterDrag(velocity: Float) {
            val target = launcherSettleTarget(
                heightPx = heightPx,
                velocity = velocity,
                closedPx = closedPx,
                compactPx = compactPx,
                expandedPx = expandedPx,
                flingThreshold = flingThreshold,
            )
            if (target <= closedPx + 0.5f) {
                openedByGesture = false
                if (latestOpen) latestOnDismiss()
            } else if (!latestOpen) {
                openedByGesture = true
                latestOnOpen()
            }
            settleTo(target)
        }

        // The app library scrolls on its own. When it cannot scroll further (it is at the top and
        // the finger pulls down) the leftover movement drags the sheet instead, so the same
        // downward swipe that scrolls the grid also collapses the sheet at the top.
        val sheetNestedScroll = object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
                val before = heightPx
                dragTo(heightPx - available.y)
                // Report the part of the movement the sheet took, in the same direction as the
                // scrollable's request, so the list's own overscroll effect stays out of it.
                return Offset(0f, before - heightPx)
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (heightPx < expandedPx - 0.5f) settleAfterDrag(available.y)
                return Velocity.Zero
            }
        }

        LaunchedEffect(open, closedPx, compactPx, expandedPx) {
            when {
                // A programmatic open (entering a session, or Back to the launcher) shows the
                // whole launcher. A gesture settles on the stage it chose and is left alone.
                open && heightPx <= closedPx + 1f && !openedByGesture ->
                    settleTo(expandedPx)

                !open -> settleTo(closedPx)
            }
        }
        LaunchedEffect(open) {
            if (!open) openedByGesture = false
        }

        // Closing the sheet once the animation brings it back to the bar keeps the bar visible
        // underneath, with no separate view taking over.
        val openFraction = ((heightPx - closedPx) / (compactPx - closedPx).coerceAtLeast(1f))
            .coerceIn(0f, 1f)
        val expanded = heightPx > compactPx + (expandedPx - compactPx) * 0.30f
        val fade = openFraction
        val shape = RoundedCornerShape(
            topStart = SHEET_CORNER,
            topEnd = SHEET_CORNER,
            bottomStart = SHEET_CORNER * (1f - fade),
            bottomEnd = SHEET_CORNER * (1f - fade),
        )
        val handleHeight = BAR_HANDLE_HEIGHT + (DRAG_HANDLE_HEIGHT - BAR_HANDLE_HEIGHT) * fade
        val horizontalInset = BAR_SIDE_INSET * (1f - fade)

        val showLauncher = open || heightPx > closedPx + 1f

        // The two launcher stages laid out at the size they have when the sheet is fully open.
        // The sheet only reveals more of them as it grows; requiredHeight keeps the content at
        // that final size even while the surface around it is still short, so nothing inside is
        // remeasured or reflowed by the finger.
        val openHandlePx = with(density) { DRAG_HANDLE_HEIGHT.toPx() }
        val compactContentHeight = with(density) {
            (compactPx - openHandlePx).coerceAtLeast(0f).toDp()
        }
        val expandedContentHeight = with(density) {
            (expandedPx - openHandlePx).coerceAtLeast(0f).toDp()
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .nestedScroll(sheetNestedScroll)
                .fillMaxWidth()
                .height(with(density) { heightPx.toDp() })
                .padding(
                    start = horizontalInset,
                    end = horizontalInset,
                    bottom = (BAR_BOTTOM_GAP + bottomInset) * (1f - fade),
                )
                .testTag("launcher-drawer")
                .draggable(
                    orientation = Orientation.Vertical,
                    enabled = launcherEnabled,
                    state = rememberDraggableState { delta ->
                        // A finger on the sheet wins over any animation still running.
                        dragTo(heightPx - delta)
                    },
                    onDragStarted = { settleJob?.cancel() },
                    onDragStopped = { velocity -> settleAfterDrag(velocity) },
                ),
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            shadowElevation = 8.dp + 8.dp * fade,
        ) {
            Column(modifier = Modifier.fillMaxSize().clip(shape)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(handleHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp + 4.dp * fade)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            ),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        // The fixed-size content is taller than this area while the sheet is
                        // part-way open; clip it at the content edge so it never paints over
                        // the handle above.
                        .clipToBounds(),
                ) {
                    // The bar keeps its size and its place at the bottom of the surface while it
                    // fades out, so the crossfade moves nothing but opacity.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(1f - fade),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        // The surface around the bar grows wider and taller as it opens. These
                        // insets cancel that growth, so the bar keeps the exact size and place
                        // it had at rest and only its opacity changes.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = BAR_SIDE_INSET * fade,
                                    end = BAR_SIDE_INSET * fade,
                                    bottom = (BAR_BOTTOM_GAP + bottomInset) * fade,
                                ),
                        ) {
                            bar()
                        }
                    }
                    if (showLauncher) {
                        Crossfade(
                            targetState = expanded,
                            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                            modifier = Modifier.fillMaxSize().alpha(fade),
                        ) { isExpanded ->
                            // Each stage is composed once at its final size and bottom-aligned
                            // in the surface. The surface grows to reveal it; the content is
                            // never squeezed, scaled, or re-laid out by the drag.
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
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
                                    onMore = onMore,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .requiredHeight(
                                            if (isExpanded) {
                                                expandedContentHeight
                                            } else {
                                                compactContentHeight
                                            },
                                        )
                                        .padding(bottom = bottomInset),
                                )
                            }
                        }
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

/**
 * Where a released drag settles. A flick moves exactly one stage in its direction, so a light
 * swipe up from the bar reaches the compact launcher instead of jumping to the expanded one; only
 * a second flick (or dragging past the midpoint) opens the whole launcher. Without a flick the
 * nearest stage wins.
 */
internal fun launcherSettleTarget(
    heightPx: Float,
    velocity: Float,
    closedPx: Float,
    compactPx: Float,
    expandedPx: Float,
    flingThreshold: Float,
): Float = when {
    velocity <= -flingThreshold ->
        if (heightPx >= compactPx - 0.5f) expandedPx else compactPx

    velocity >= flingThreshold ->
        if (heightPx > compactPx + 0.5f) compactPx else closedPx

    heightPx > (compactPx + expandedPx) / 2f -> expandedPx
    heightPx > (closedPx + compactPx) / 2f -> compactPx
    else -> closedPx
}

/** The pill's height while the surface is at rest; it grows to [DRAG_HANDLE_HEIGHT]. */
internal val BAR_HANDLE_HEIGHT = 10.dp

/** The gap the bar leaves under itself; the launcher drops it as it opens. */
private val BAR_BOTTOM_GAP = 8.dp

/** The bar floats in from the edges; the launcher reaches them. */
private val BAR_SIDE_INSET = 12.dp

private val SHEET_CORNER = 28.dp

/** The bar's height before the caller has measured it; its real height replaces this. */
internal val BAR_REST_HEIGHT = BAR_HANDLE_HEIGHT + 44.dp
