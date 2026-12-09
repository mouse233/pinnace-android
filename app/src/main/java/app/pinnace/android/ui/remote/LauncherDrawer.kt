package app.pinnace.android.ui.remote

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
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalAbsoluteTonalElevation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import app.pinnace.android.session.DockMenuInfo
import app.pinnace.android.session.LauncherProblem
import app.pinnace.android.session.LauncherSnapshot
import app.pinnace.android.session.LauncherWindowInfo
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The bottom surface: the remote bar at rest, which grows into the host's launcher as it is dragged
 * up. There is no separate bar behind it and no second sheet: the same rounded surface moves from
 * the bar's height to the compact stage (one row of windows and the Dock) and on to the expanded
 * one (two rows, search, every app). The drag moves the surface from the first
 * pixel, so the pill under the thumb is the one that becomes the launcher's handle.
 *
 * [bar] is the bar's content, supplied by the caller because it names the frontmost app and opens
 * its menus. [barHeight] is the height that content occupies at rest, measured by the caller in the
 * remote view's own layout so the picture's viewport does not move when this sheet is added.
 *
 * The sheet is drawn over the remote view rather than replacing it, and the session viewport is
 * reported by the picture alone, so opening and closing it never resizes the host's display.
 *
 * Opening is a fade through, not a container transform. The launcher is laid out once at its open
 * size and attached to the sheet's top edge, so the surface and everything in it move as one
 * piece. The bar is the only thing that stays put; it fades out as the launcher, and the picture
 * behind it, follow the same finger-driven progress.
 *
 * The content follows the finger. The compact and expanded layouts are composed side by side and
 * cross-faded by the sheet's own height, so the window rows, the app library and the Dock arrive
 * as the surface uncovers them instead of jumping at the release. Both layers are static while the
 * finger moves; only their layer alphas change. Selecting a window fades the launcher over the
 * full closing travel and brings the control bar down with the handle.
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
    moreExpanded: Boolean = false,
    moreMenu: @Composable (Boolean) -> Unit = {},
    onProgressChange: (Float) -> Unit = {},
    onTopChange: (Float) -> Unit = {},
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
    val latestOnProgress by rememberUpdatedState(onProgressChange)
    val latestOnTopChange by rememberUpdatedState(onTopChange)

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
        // The lower detent is sized to the compact content itself: one row of windows and the
        // Dock, with no host header, search or app library. The expanded detent leaves a strip of
        // the picture visible above it.
        val compactPx = with(density) {
            launcherCompactHeight(cardHeight, bottomInset).toPx()
        }.coerceAtMost(maxHeightPx)
        val expandedPx = (maxHeightPx * 0.94f)
            .coerceAtLeast(compactPx + with(density) { 120.dp.toPx() })
            .coerceAtMost(maxHeightPx)

        // At rest the surface is the bar: its content, the handle, the 8 dp gap below it and the
        // navigation inset. Its bottom padding moves to zero as it opens, so the compact and
        // expanded stages reach the bottom of the screen and only their content stays inset.
        val gapPx = with(density) { BAR_BOTTOM_GAP.toPx() }
        val insetPx = with(density) { bottomInset.toPx() }
        val closedPx = with(density) { barHeight.toPx() } + gapPx + insetPx

        // The surface's height in pixels. Drags update it synchronously so no delta is dropped;
        // settling and opening animate it from wherever it currently is.
        var heightPx by remember { mutableFloatStateOf(closedPx) }
        var launchCloseStart by remember { mutableFloatStateOf(0f) }
        var settleJob by remember { mutableStateOf<Job?>(null) }
        val settleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

        // The content cross-fades with the finger: 0 at the compact detent, 1 at the expanded one.
        // It is a State rather than a Float so the launcher's two stage layers read it inside
        // graphicsLayer and a drag never recomposes or remeasures their card lists. When the window
        // is too short for two detents, the compact one is clamped onto the expanded one and only
        // the expanded stage is reachable, so the content is expanded throughout.
        val contentProgress = remember(compactPx, expandedPx) {
            derivedStateOf { launcherContentProgress(heightPx, compactPx, expandedPx) }
        }

        fun settleTo(target: Float, selectionStart: Float = 0f) {
            settleJob?.cancel()
            launchCloseStart = selectionStart
            settleJob = scope.launch {
                animate(heightPx, target, animationSpec = settleSpec) { value, _ ->
                    heightPx = value
                }
                launchCloseStart = 0f
            }
        }

        val flingThreshold = with(density) { 700.dp.toPx() }

        fun dragTo(newHeight: Float) {
            settleJob?.cancel()
            launchCloseStart = 0f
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
            // The content already followed the finger; the release only settles the sheet.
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
                if (!launcherEnabled || source != NestedScrollSource.UserInput || available.y == 0f) {
                    return Offset.Zero
                }
                val before = heightPx
                dragTo(heightPx - available.y)
                // Report the part of the movement the sheet took, in the same direction as the
                // scrollable's request, so the list's own overscroll effect stays out of it.
                return Offset(0f, before - heightPx)
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (launcherEnabled && heightPx < expandedPx - 0.5f) settleAfterDrag(available.y)
                return Velocity.Zero
            }
        }

        LaunchedEffect(open, closedPx, compactPx, expandedPx) {
            if (open) launchCloseStart = 0f
            when {
                // A programmatic open (entering a session, or Back to the launcher) shows the
                // whole launcher. A gesture settles on the detent it chose and is left alone.
                open && !openedByGesture -> {
                    settleTo(expandedPx)
                }

                !open -> {
                    openedByGesture = false
                    val start = if (isBusy && launchCloseStart == 0f) heightPx else launchCloseStart
                    settleTo(closedPx, selectionStart = start)
                }
            }
        }
        // The one progress value every part of the transition reads: the bar's opacity, the
        // launcher's opacity, the handle, the surface insets and the picture behind. It is the
        // drag itself, not a second animation that has to catch up.
        val openFraction = ((heightPx - closedPx) / (compactPx - closedPx).coerceAtLeast(1f))
            .coerceIn(0f, 1f)
        LaunchedEffect(closedPx, compactPx) {
            val span = (compactPx - closedPx).coerceAtLeast(1f)
            snapshotFlow { ((heightPx - closedPx) / span).coerceIn(0f, 1f) }
                .collect { latestOnProgress(it) }
        }
        val fade = openFraction
        val selecting = !open && launchCloseStart > closedPx + 1f
        val contentOpacity = if (selecting) {
            ((heightPx - closedPx) / (launchCloseStart - closedPx)).coerceIn(0f, 1f)
        } else {
            fade
        }
        val shape = RoundedCornerShape(
            topStart = SHEET_CORNER,
            topEnd = SHEET_CORNER,
            bottomStart = SHEET_CORNER * (1f - fade),
            bottomEnd = SHEET_CORNER * (1f - fade),
        )
        val handleHeight = BAR_HANDLE_HEIGHT + (DRAG_HANDLE_HEIGHT - BAR_HANDLE_HEIGHT) * fade
        val horizontalInset = BAR_SIDE_INSET * (1f - fade)
        val surfaceColor = MaterialTheme.colorScheme.surface
        val drawerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(
            LocalAbsoluteTonalElevation.current + 3.dp,
        )

        val showLauncher = open || heightPx > closedPx + 1f

        // The launcher is laid out once at the size it has when the sheet is fully open. It is
        // measured at that size even while the surface around it is still short, and placed at
        // the surface's top edge; the sheet's clip reveals it. Nothing inside is remeasured or
        // reflowed by the finger.
        val openHandlePx = with(density) { DRAG_HANDLE_HEIGHT.toPx() }
        val expandedContentHeightPx = (expandedPx - openHandlePx)
            .coerceAtLeast(0f)
            .roundToInt()
        // Remembered so a frame of the drag does not hand LauncherContent a fresh Modifier and
        // force it (and both stage layers) to recompose. Only the layers' graphicsLayer alphas
        // change while the sheet moves.
        val contentModifier = remember(expandedContentHeightPx, bottomInset) {
            Modifier
                .fillMaxWidth()
                .fixedHeightFromTop(expandedContentHeightPx)
                .padding(bottom = bottomInset)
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
                    onDragStarted = {
                        settleJob?.cancel()
                        launchCloseStart = 0f
                    },
                    onDragStopped = { velocity -> settleAfterDrag(velocity) },
                ),
            shape = shape,
            color = if (selecting) Color.Transparent else surfaceColor,
            contentColor = contentColorFor(surfaceColor),
            tonalElevation = 3.dp,
            shadowElevation = 8.dp + 8.dp * fade,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { latestOnTopChange(it.boundsInRoot().top) }
                    .clip(shape)
                    .drawBehind {
                        if (selecting) {
                            // The bar travels just below the handle. Keep its background solid
                            // and fade the rest of the panel along with the launcher content.
                            val barBottom = (barHeight - BAR_HANDLE_HEIGHT + handleHeight).toPx()
                                .coerceIn(0f, size.height)
                            drawRect(drawerColor, size = Size(size.width, barBottom))
                            drawRect(
                                drawerColor.copy(alpha = contentOpacity),
                                topLeft = Offset(0f, barBottom),
                                size = Size(size.width, size.height - barBottom),
                            )
                        }
                    },
            ) {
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
                    // Following a selection, the bar travels with the handle as the sheet
                    // lowers. The regular drag keeps the bar anchored at the bottom.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(1f - contentOpacity),
                        contentAlignment = if (selecting) Alignment.TopCenter else Alignment.BottomCenter,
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
                        // The launcher is attached to the sheet's top edge and measured at its
                        // open size. The two stage layers cross-fade with the sheet's own height,
                        // so the content arrives as the surface uncovers it and the release only
                        // settles the sheet.
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(contentOpacity),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            LauncherContent(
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
                                progress = contentProgress,
                                onOpenApp = { app -> onOpenApp(app.path, app.name) },
                                onShowWindow = onShowWindow,
                                onWindowLongPress = { windowActions = it },
                                onAppLongPress = onFetchDockMenu,
                                onRetry = onRetry,
                                onTakeControl = onTakeControl,
                                onStats = onStats,
                                onMore = onMore,
                                moreExpanded = moreExpanded,
                                moreMenu = moreMenu,
                                modifier = contentModifier,
                            )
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
 * swipe up from the bar reaches the lower detent instead of jumping to the whole launcher; only a
 * second flick (or dragging past the midpoint) opens the whole launcher. A slow lift also stops at
 * the lower detent once it clears a short threshold, because the bar is small and a light swipe
 * barely moves before the finger lifts.
 */
/**
 * True when the window is too short for two detents: the compact content clamps to the available
 * height, so [expandedPx] collapses onto [compactPx]. There is only one stage then, and the
 * expanded layout (which scrolls) is the useful one; otherwise the header, search and app library
 * could never be reached.
 */
internal fun launcherHasSingleStage(compactPx: Float, expandedPx: Float): Boolean =
    expandedPx <= compactPx + 0.5f

/** The content cross-fade: 0 at the compact detent, 1 at the expanded one (and when only one fits). */
internal fun launcherContentProgress(
    heightPx: Float,
    compactPx: Float,
    expandedPx: Float,
): Float = if (launcherHasSingleStage(compactPx, expandedPx)) {
    1f
} else {
    ((heightPx - compactPx) / (expandedPx - compactPx).coerceAtLeast(1f)).coerceIn(0f, 1f)
}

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
    // A short, slow lift is still a deliberate swipe up: the bar is small, so most of a light
    // swipe stays below the midpoint of the closed-to-lower-detent range. Without this a light
    // swipe would snap back closed even though the finger clearly lifted the sheet.
    heightPx > closedPx + (compactPx - closedPx) * 0.05f -> compactPx
    else -> closedPx
}

/**
 * Measures the content at exactly [heightPx] and anchors it to the top of the incoming box, even
 * when it is taller than that box. `requiredHeight` is not usable here: when its child is taller
 * than the parent it centres it, which would slide the launcher halfway down the sheet as the
 * sheet moves. This lays it out at its final size and lets the surface's clip reveal it from the
 * bottom.
 */
private fun Modifier.fixedHeightFromTop(heightPx: Int): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(
        constraints.copy(minHeight = heightPx, maxHeight = heightPx),
    )
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.place(0, 0)
    }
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
