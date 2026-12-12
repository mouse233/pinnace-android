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
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import app.pinnace.android.session.DockMenuInfo
import app.pinnace.android.session.LauncherProblem
import app.pinnace.android.session.LauncherSnapshot
import app.pinnace.android.session.LauncherWindowInfo
import app.pinnace.android.ui.theme.LocalRemoteBlackSkin
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The bottom surface: the remote bar at rest, which grows into the host's launcher as it is dragged
 * up. There is no separate bar behind it and no second sheet: the same rounded surface moves from
 * the bar's height to [LauncherStage.Compact] (one row of windows and the Dock) and on to
 * [LauncherStage.Expanded] (two rows, search, every app). At rest the drag pill floats in the air
 * above the bar's own container; the whole sheet, not just the pill, takes the gesture, and the
 * pill fades away as the launcher opens, leaving no handle (and no space for one) in the sheet.
 *
 * [bar] is the bar's content, supplied by the caller because it names the frontmost app and opens
 * its menus. [barHeight] is the height the bar reserves at rest — the floating pill's gap plus the
 * content — measured by the caller in the remote view's own layout so the picture's viewport does
 * not move when this sheet is added.
 *
 * The sheet is drawn over the remote view rather than replacing it, and the session viewport is
 * reported by the picture alone, so opening and closing it never resizes the host's display.
 *
 * Opening is a fade through, not a container transform. The launcher is laid out once at its open
 * size and attached to the sheet's top edge, so the surface and everything in it move as one
 * piece. The bar is the only thing that stays put; it fades out as the launcher, and the picture
 * behind it, follow the same finger-driven progress.
 *
 * The content stage is frozen for the whole drag. A compact sheet can travel all the way to the
 * expanded detent while still showing one row of windows and the Dock; only the release
 * cross-fades to the two rows and the app library, and the reverse happens when dragging down.
 * Selecting a window fades the launcher over the full closing travel and brings the control bar
 * down with the sheet's top edge.
 */
@Composable
internal fun LauncherDrawer(
    open: Boolean,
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
    onMore: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isController: Boolean = true,
    launcherEnabled: Boolean = true,
    onOpen: () -> Unit = {},
    barHeight: Dp = BAR_REST_HEIGHT,
    moreExpanded: Boolean = false,
    moreMenu: @Composable (Boolean) -> Unit = {},
    onProgressChange: (Float) -> Unit = {},
    onTopChange: (Float) -> Unit = {},
    iconLookup: BlobLookup<String> = remember(icons) { BlobLookup { icons[it] } },
    thumbnailLookup: BlobLookup<Long> = remember(thumbnails) { BlobLookup { thumbnails[it] } },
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
        // settling and opening animate it from wherever it currently is. When the drawer starts
        // open (after ConnectScreen finishes preparing the launcher), begin at the expanded height
        // so entering RemoteScreen shows the launcher in place without popping up mid-transition.
        val heightState = remember { mutableFloatStateOf(if (open) expandedPx else closedPx) }
        // Read through [heightState] in layout/layer/draw; the delegate is for the drag, settle
        // and effect code below, none of which runs during composition.
        var heightPx by heightState
        var launchCloseStart by remember { mutableFloatStateOf(0f) }
        var settleJob by remember { mutableStateOf<Job?>(null) }
        val settleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

        // The stage the launcher last settled on. It is frozen while a finger is dragging and only
        // changes when the sheet is released, matching the iOS client: the sheet can travel all
        // the way to the other detent while still showing this stage's content. The fraction is
        // animated after release, so the rows, the app library and the Dock change once per level
        // change instead of following the drag. It is kept as a state object and handed down as a
        // lambda, so the animation invalidates draw/layout instead of recomposing the launcher.
        var stage by remember {
            mutableStateOf(if (open) LauncherStage.Expanded else LauncherStage.Compact)
        }
        val stageFraction = remember {
            mutableFloatStateOf(if (open) LauncherStage.Expanded.fraction else 0f)
        }
        var stageJob by remember { mutableStateOf<Job?>(null) }
        val stageSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

        // The one progress value every part of the transition reads: the bar's opacity, the
        // launcher's opacity, the handle, the surface insets and the picture behind. It is the
        // drag itself, not a second animation that has to catch up. Every write to [heightPx]
        // reports it in the same call, so the picture behind recedes in the frame the sheet
        // moves; collecting a snapshot flow in another coroutine instead conflates values and
        // lets a fast drag visibly trail and then jump.
        val progressSpan = (compactPx - closedPx).coerceAtLeast(1f)
        fun progressFor(height: Float): Float =
            ((height - closedPx) / progressSpan).coerceIn(0f, 1f)
        fun reportProgress(height: Float) = latestOnProgress(progressFor(height))
        // A detent can change (rotation, inset) without the sheet moving.
        LaunchedEffect(closedPx, compactPx) { reportProgress(heightPx) }

        // The expanded content (header, app library, the two-row window strip) is composed as soon
        // as the sheet reaches the compact detent, while it is still clipped and transparent. The
        // release then only cross-fades pictures that already exist, instead of composing several
        // dozen cards in the first frame after the finger lifts. A drag from the bar pays this
        // cost once, at the moment the compact sheet is first fully visible, not at the swap.
        var warmExpanded by remember { mutableStateOf(open) }
        // Derived, not read directly: the drag changes the height on every frame, and only the
        // moment the compact detent is reached may recompose (to warm the expanded content).
        val compactReached by remember(open) {
            derivedStateOf { open || heightState.floatValue >= compactPx - 0.5f }
        }
        LaunchedEffect(compactReached) {
            if (compactReached) warmExpanded = true
        }

        fun switchStage(target: LauncherStage, animate: Boolean = true) {
            val goal = target.fraction
            if (stage == target && stageFraction.floatValue == goal) return
            stage = target
            stageJob?.cancel()
            if (!animate) {
                stageFraction.floatValue = goal
                return
            }
            stageJob = scope.launch {
                animate(stageFraction.floatValue, goal, animationSpec = stageSpec) { value, _ ->
                    stageFraction.floatValue = value
                }
            }
        }

        fun settleTo(target: Float, selectionStart: Float = 0f) {
            settleJob?.cancel()
            launchCloseStart = selectionStart
            settleJob = scope.launch {
                animate(heightPx, target, animationSpec = settleSpec) { value, _ ->
                    heightPx = value
                    reportProgress(value)
                }
                launchCloseStart = 0f
            }
        }

        val flingThreshold = with(density) { 700.dp.toPx() }

        fun dragTo(newHeight: Float) {
            settleJob?.cancel()
            launchCloseStart = 0f
            heightPx = newHeight.coerceIn(closedPx, expandedPx)
            reportProgress(heightPx)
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
            // Only the release decides the level. The finger may have dragged the sheet to the
            // other end, but the content stayed on the stage it started from until now.
            switchStage(launcherStageFor(target, compactPx, expandedPx))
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
                // whole launcher. A gesture settles on the stage it chose and is left alone.
                open && !openedByGesture -> {
                    switchStage(LauncherStage.Expanded, animate = false)
                    settleTo(expandedPx)
                }

                !open -> {
                    openedByGesture = false
                    val start = if (isBusy && launchCloseStart == 0f) heightPx else launchCloseStart
                    settleTo(closedPx, selectionStart = start)
                }
            }
        }
        // A programmatic close keeps the stage it was showing until the sheet is gone; reset it
        // only once the bar is back, so the next swipe from the bar starts at the compact level.
        // Derived, not keyed on the height itself: keying an effect on the moving height made
        // every drag frame recompose the drawer and its whole launcher subtree.
        val fullyClosed by remember(open, closedPx) {
            derivedStateOf { !open && heightState.floatValue <= closedPx + 0.5f }
        }
        LaunchedEffect(fullyClosed) {
            if (fullyClosed) {
                switchStage(LauncherStage.Compact, animate = false)
                warmExpanded = false
            }
        }
        // The only composition-time dependency on the fraction: the grid may scroll only once the
        // expanded stage has fully arrived. deriving it keeps the per-frame animation from
        // recomposing the launcher.
        val expanded by remember { derivedStateOf { stageFraction.floatValue >= 1f } }
        val fraction = remember { { stageFraction.floatValue } }
        val selecting = !open && launchCloseStart > closedPx + 1f
        val surfaceColor = MaterialTheme.colorScheme.surface
        val oled = LocalRemoteBlackSkin.current
        // Material 3 tints an elevated surface with the primary colour. Under the OLED skin that
        // turns black into a dark blue, so the sheet stays at zero tonal elevation and any
        // elevation-coloured panel uses the plain surface instead.
        val drawerColor = if (oled) {
            surfaceColor
        } else {
            MaterialTheme.colorScheme.surfaceColorAtElevation(
                LocalAbsoluteTonalElevation.current + 3.dp,
            )
        }
        val sheetContentColor = contentColorFor(surfaceColor)

        // Everything below that follows the finger is read in the layout, layer or draw phase,
        // never here: a drag must not recompose this composable, or the launcher's hundreds of
        // nodes (and their semantics) are rebuilt on every frame and a fast swipe drops frames.
        val currentFade = { progressFor(heightState.floatValue) }
        val currentContentOpacity = {
            val height = heightState.floatValue
            if (selecting) {
                ((height - closedPx) / (launchCloseStart - closedPx)).coerceIn(0f, 1f)
            } else {
                progressFor(height)
            }
        }
        fun sheetShape(fade: Float) = RoundedCornerShape(
            topStart = SHEET_CORNER,
            topEnd = SHEET_CORNER,
            bottomStart = SHEET_CORNER * (1f - fade),
            bottomEnd = SHEET_CORNER * (1f - fade),
        )
        // The pill rides in the gap between the picture and the bar's container and disappears as
        // the drawer opens. The container itself starts below the pill at rest and grows to the
        // sheet's top edge, so an open launcher reserves no space for a handle.
        val handleAreaPx = with(density) { HANDLE_GAP_HEIGHT.toPx() }
        val sideInsetPx = with(density) { BAR_SIDE_INSET.toPx() }
        val bottomGapPx = with(density) { (BAR_BOTTOM_GAP + bottomInset).toPx() }
        fun handleArea() = (handleAreaPx * (1f - currentFade())).roundToInt()
        fun horizontalInset() = (sideInsetPx * (1f - currentFade())).roundToInt()
        fun bottomInsetPx() = (bottomGapPx * (1f - currentFade())).roundToInt()
        fun barBottomInset() = (bottomGapPx * currentFade()).roundToInt()

        // Only leaving the closed state composes the launcher; the rest of the drag just clips it.
        val showLauncher by remember(open) {
            derivedStateOf { open || heightState.floatValue > closedPx + 1f }
        }

        // The launcher is laid out once at the size it has when the sheet is fully open. It is
        // measured at that size even while the surface around it is still short, and placed at
        // the surface's top edge; the sheet's clip reveals it. Nothing inside is remeasured or
        // reflowed by the finger.
        val expandedContentHeightPx = expandedPx.coerceAtLeast(0f).roundToInt()

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightFromState { heightState.floatValue.roundToInt() }
                .nestedScroll(sheetNestedScroll)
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
        ) {
            // The sheet: its rounded outline, shadow, insets and background. The shape and the
            // shadow elevation are applied in the layer phase and the insets are read while
            // measuring, so the finger moves and fades the sheet without recomposing it.
            Box(
                modifier = Modifier
                    .sheetInset(
                        start = { horizontalInset() },
                        end = { horizontalInset() },
                        top = { handleArea() },
                        bottom = { bottomInsetPx() },
                    )
                    .graphicsLayer {
                        val fade = currentFade()
                        shape = sheetShape(fade)
                        shadowElevation = (8.dp + 8.dp * fade).toPx()
                    }
                    .graphicsLayer {
                        shape = sheetShape(currentFade())
                        clip = true
                    }
                    .background(if (selecting) Color.Transparent else drawerColor),
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides sheetContentColor,
                    LocalAbsoluteTonalElevation provides LocalAbsoluteTonalElevation.current +
                        (if (oled) 0.dp else 3.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { latestOnTopChange(it.boundsInRoot().top) }
                            .drawBehind {
                                if (selecting) {
                                    // The bar travels with the sheet's top edge. Keep its
                                    // background solid and fade the rest of the panel along with
                                    // the launcher.
                                    val barBottom = (barHeight - HANDLE_GAP_HEIGHT).toPx()
                                        .coerceIn(0f, size.height)
                                    drawRect(drawerColor, size = Size(size.width, barBottom))
                                    drawRect(
                                        drawerColor.copy(alpha = currentContentOpacity()),
                                        topLeft = Offset(0f, barBottom),
                                        size = Size(size.width, size.height - barBottom),
                                    )
                                }
                            },
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                // The fixed-size content is taller than this area while the
                                // sheet is part-way open; clip it at the content edge so it never
                                // paints over the container's top edge.
                                .clipToBounds(),
                        ) {
                            // Following a selection, the bar travels with the sheet's top edge
                            // as it lowers. The regular drag keeps the bar anchored at the
                            // bottom.
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = 1f - currentContentOpacity() },
                                contentAlignment = if (selecting) {
                                    Alignment.TopCenter
                                } else {
                                    Alignment.BottomCenter
                                },
                            ) {
                                // The surface around the bar grows wider and taller as it opens.
                                // These insets cancel that growth, so the bar keeps the exact
                                // size and place it had at rest and only its opacity changes.
                                Box(
                                    modifier = Modifier.barInset(
                                        start = { (sideInsetPx * currentFade()).roundToInt() },
                                        end = { (sideInsetPx * currentFade()).roundToInt() },
                                        bottom = { barBottomInset() },
                                    ),
                                ) {
                                    bar()
                                }
                            }
                            if (showLauncher) {
                                // The launcher is attached to the sheet's top edge. While the
                                // finger drags, the content stays on its stage and the surface
                                // only reveals more of it from below; the release swaps the
                                // stage.
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { alpha = currentContentOpacity() },
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    LauncherContent(
                                        cardHeight = cardHeight,
                                        query = query,
                                        onQueryChange = { query = it },
                                        isController = isController,
                                        snapshot = snapshot,
                                        icons = icons,
                                        thumbnails = thumbnails,
                                        iconLookup = iconLookup,
                                        thumbnailLookup = thumbnailLookup,
                                        problem = problem,
                                        isBusy = isBusy,
                                        stageFraction = fraction,
                                        warmExpanded = warmExpanded,
                                        scrollEnabled = expanded,
                                        onOpenApp = { app -> onOpenApp(app.path, app.name) },
                                        onShowWindow = onShowWindow,
                                        onWindowLongPress = { windowActions = it },
                                        onAppLongPress = onFetchDockMenu,
                                        onRetry = onRetry,
                                        onMore = onMore,
                                        moreExpanded = moreExpanded,
                                        moreMenu = moreMenu,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .fixedHeightFromTop(expandedContentHeightPx)
                                            .padding(bottom = bottomInset),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // The pill floats in the air between the picture's lower edge and the bar's own
            // container, centred with equal space above and below. It is drawn outside the
            // container on purpose: the container keeps Android's full-width bar, while the
            // handle stays a quiet gesture hint. The parent Box takes the drag across its whole
            // width, so the gesture area is far larger than the 32 x 4 dp pill.
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .heightFromState { handleArea() }
                    .graphicsLayer { alpha = 1f - currentFade() },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(HANDLE_WIDTH)
                        .height(HANDLE_THICKNESS)
                        .clip(CircleShape)
                        // The pill now floats over the remote picture (and the black backing
                        // behind it), not over the themed bar surface, so it stays a light
                        // neutral in every theme instead of following onSurfaceVariant.
                        .background(Color.White.copy(alpha = 0.45f)),
                )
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
 * The stage a release shows. A window too short for two detents clamps the compact one onto the
 * expanded one, so the only reachable stage there is the expanded one; otherwise level 2 (header,
 * search, app library) could never be opened in landscape, split-screen or freeform.
 */
internal fun launcherStageFor(
    targetPx: Float,
    compactPx: Float,
    expandedPx: Float,
): LauncherStage = when {
    expandedPx <= compactPx + 0.5f -> LauncherStage.Expanded
    targetPx > compactPx + 0.5f -> LauncherStage.Expanded
    else -> LauncherStage.Compact
}

/**
 * Where a released drag settles. A flick moves exactly one stage in its direction, so a light
 * swipe up from the bar reaches the lower detent instead of jumping to the whole launcher; only a
 * second flick (or dragging past the midpoint) opens the whole launcher. A slow lift also stops at
 * the lower detent once it clears a short threshold, because the bar is small and a light swipe
 * barely moves before the finger lifts.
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

/**
 * Sizes the node from [height] while measuring. The value is read in the layout phase, so the
 * finger can resize the sheet without recomposing anything.
 */
private fun Modifier.heightFromState(height: () -> Int): Modifier = layout { measurable, constraints ->
    val px = height().coerceIn(0, constraints.maxHeight)
    val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, px))
    layout(constraints.maxWidth, px) {
        placeable.place(0, 0)
    }
}

/**
 * Insets the child while measuring. The node still reports the parent's bounds, so the sheet's
 * alignment stays put while its own edges move with the drag.
 */
private fun Modifier.sheetInset(
    start: () -> Int,
    end: () -> Int,
    top: () -> Int,
    bottom: () -> Int,
): Modifier = layout { measurable, constraints ->
    val left = start().coerceAtLeast(0)
    val right = end().coerceAtLeast(0)
    val topPx = top().coerceAtLeast(0)
    val bottomPx = bottom().coerceAtLeast(0)
    val width = (constraints.maxWidth - left - right).coerceAtLeast(0)
    val height = (constraints.maxHeight - topPx - bottomPx).coerceAtLeast(0)
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.place(left, topPx)
    }
}

/**
 * Insets a wrapping child horizontally and adds space below it, read while measuring. The node
 * reports the parent's width plus that space, so its bottom alignment does the rest.
 */
private fun Modifier.barInset(
    start: () -> Int,
    end: () -> Int,
    bottom: () -> Int,
): Modifier = layout { measurable, constraints ->
    val left = start().coerceAtLeast(0)
    val right = end().coerceAtLeast(0)
    val bottomPx = bottom().coerceAtLeast(0)
    val placeable = measurable.measure(
        constraints.copy(
            minWidth = 0,
            maxWidth = (constraints.maxWidth - left - right).coerceAtLeast(0),
            minHeight = 0,
        ),
    )
    layout(constraints.maxWidth, placeable.height + bottomPx) {
        placeable.place(left, 0)
    }
}

/**
 * The air between the picture's lower edge and the bar's outer container. The drag pill sits in
 * the middle of it with equal space above and below; the launcher closes the gap as it opens.
 */
internal val HANDLE_GAP_HEIGHT = 16.dp

/** The drag pill's visible size. The whole sheet, not the pill, is the gesture target. */
private val HANDLE_WIDTH = 32.dp
private val HANDLE_THICKNESS = 4.dp

/** The gap the bar leaves under itself; the launcher drops it as it opens. */
private val BAR_BOTTOM_GAP = 8.dp

/** The bar floats in from the edges; the launcher reaches them. */
private val BAR_SIDE_INSET = 12.dp

private val SHEET_CORNER = 28.dp

/** The bar's height before the caller has measured it; its real height replaces this. */
internal val BAR_REST_HEIGHT = HANDLE_GAP_HEIGHT + 44.dp
