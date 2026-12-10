package app.pinnace.android.ui.remote

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.zIndex
import app.pinnace.android.R
import app.pinnace.android.session.DockMenuInfo
import app.pinnace.android.session.LauncherAppInfo
import app.pinnace.android.session.LauncherDockInfo
import app.pinnace.android.session.LauncherNotice
import app.pinnace.android.session.LauncherProblem
import app.pinnace.android.session.LauncherSnapshot
import app.pinnace.android.session.LauncherWindowInfo
import app.pinnace.android.session.MenuItemInfo
import app.pinnace.android.session.filtered
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val DefaultWindowAspect = 1.6f
private const val MinWindowAspect = 0.5f
private const val MaxWindowAspect = 2.2f

/**
 * The height of one window card. It is derived from the drawer's width so the cards keep a
 * readable size from a small phone to a tablet: roughly 22% of the width, never under 88 dp.
 * The cards sit beside their captions, so this stays the picture's own height. Both stages share
 * it, so the two-row strip does not consume the better part of the expanded launcher.
 */
internal fun launcherCardHeight(width: Dp): Dp = (width * 0.22f).coerceIn(88.dp, 144.dp)

/**
 * The width of a window card whose height is [cardHeight]. The host gives each window its own
 * width and height, so a tall window stays tall and a wide one stays wide instead of every card
 * being forced into the same rectangle.
 */
internal fun launcherCardWidth(cardHeight: Dp, aspect: Float?): Dp {
    val ratio = aspect?.takeIf { it.isFinite() && it > 0f } ?: DefaultWindowAspect
    return cardHeight * ratio.coerceIn(MinWindowAspect, MaxWindowAspect)
}

/** The size of one window card, before the card's own padding and chrome. */
internal data class LauncherCardSize(val width: Dp, val height: Dp)

/**
 * Splits the windows into up to [rows] rows of roughly equal length, in list order. Each row is
 * laid out on its own, so a narrow card in one row never reserves space for a wide card above or
 * below it: only the gap between neighbours inside a row is fixed.
 */
internal fun windowRows(
    windows: List<LauncherWindowInfo>,
    rows: Int,
): List<List<LauncherWindowInfo>> {
    if (windows.isEmpty()) return emptyList()
    val count = rows.coerceAtLeast(1)
    val perRow = (windows.size + count - 1) / count
    return windows.chunked(perRow)
}

/** The fixed app icon + name row above the preview. */
internal val WINDOW_APP_NAME_HEIGHT = 22.dp

/** The fixed single-line window title below the preview. */
internal val WINDOW_TITLE_HEIGHT = 16.dp

/** The gap between the app name, the preview and the title. */
internal val WINDOW_INFO_GAP = 6.dp

/** All of one card's content except the preview itself. */
internal val WINDOW_INFO_HEIGHT =
    WINDOW_APP_NAME_HEIGHT + WINDOW_INFO_GAP * 2 + WINDOW_TITLE_HEIGHT

/** The horizontal gap between neighbouring window cards in one row. */
internal val WINDOW_COLUMN_GAP = 22.dp

/** The vertical gap between the two window rows. */
internal val WINDOW_ROW_GAP = 26.dp

internal val DRAG_HANDLE_HEIGHT = 30.dp

/** One row of a section title; fixed so the compact detent can be sized without measuring. */
internal val SECTION_HEADER_HEIGHT = 32.dp

/** The Dock's tray: 44 dp icons with 8 dp of padding above and below. */
internal val DOCK_ROW_HEIGHT = 60.dp

private val GRID_VERTICAL_PADDING = 8.dp
private val GRID_ITEM_GAP = 10.dp

/** How many app icons past the last visible tile are decoded before the finger reaches them. */
private const val PREFETCH_AHEAD = 48

/** The air between the window strip and the Dock's tray. */
private val DOCK_TOP_GAP = 8.dp

/**
 * The two things the launcher can show. The stage is frozen for the whole drag and only changes
 * when the sheet is released; the drag itself just moves the surface.
 */
internal enum class LauncherStage { Compact, Expanded }

internal val LauncherStage.fraction: Float
    get() = if (this == LauncherStage.Compact) 0f else 1f

/**
 * The height of the compact launcher's content: one row of windows and the Dock, with the same
 * grid padding and gaps the expanded layout uses. It is fixed so the lower detent can end exactly
 * below the Dock; the top group (host header, search, banners) is collapsed to nothing there.
 */
internal fun launcherCompactContentHeight(cardHeight: Dp): Dp =
    GRID_VERTICAL_PADDING +
        GRID_ITEM_GAP +
        SECTION_HEADER_HEIGHT +
        GRID_ITEM_GAP +
        (cardHeight + WINDOW_INFO_HEIGHT) +
        GRID_ITEM_GAP +
        DOCK_TOP_GAP +
        GRID_ITEM_GAP +
        SECTION_HEADER_HEIGHT +
        GRID_ITEM_GAP +
        DOCK_ROW_HEIGHT +
        GRID_VERTICAL_PADDING

/** The surface height that shows the compact content, its handle and the navigation inset. */
internal fun launcherCompactHeight(cardHeight: Dp, bottomInset: Dp = 0.dp): Dp =
    DRAG_HANDLE_HEIGHT + launcherCompactContentHeight(cardHeight) + bottomInset

/**
 * The launcher the host sends after a session starts: its open windows, its Dock, and every app it
 * can open. The drawer lays this one layout out once at its open size; the lower detent clips it
 * below the Dock. [stageFraction] is 0 for the compact content and 1 for the expanded one. It is
 * frozen for the whole drag and animated only after the finger is released, so the window rows and
 * the app library change in one short crossfade while the Dock travels between its two places.
 * The search text and the list it filters survive every gesture.
 *
 * [stageFraction] is a lambda, not a Float, on purpose: the release animation changes it every
 * frame, and reading it while composing would recompose this whole grid (and every visible app
 * tile) at 60 Hz. It is read only in the draw and layout phases; composition depends on the
 * discrete [warmExpanded]/stage booleans instead.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun LauncherContent(
    cardHeight: Dp,
    query: String,
    onQueryChange: (String) -> Unit,
    hostName: String,
    isController: Boolean,
    snapshot: LauncherSnapshot?,
    icons: Map<String, ByteArray>,
    thumbnails: Map<Long, ByteArray>,
    problem: LauncherProblem?,
    isBusy: Boolean,
    stageFraction: () -> Float,
    warmExpanded: Boolean,
    scrollEnabled: Boolean,
    onOpenApp: (LauncherAppInfo) -> Unit,
    onShowWindow: (LauncherWindowInfo) -> Unit,
    onWindowLongPress: (LauncherWindowInfo) -> Unit,
    onAppLongPress: (String) -> Unit,
    onRetry: () -> Unit,
    onTakeControl: () -> Unit,
    onStats: () -> Unit,
    onMore: () -> Unit,
    moreExpanded: Boolean,
    moreMenu: @Composable (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (snapshot == null) {
        LauncherLoading(problem = problem, onRetry = onRetry, modifier = modifier)
        return
    }
    val filtered = remember(snapshot, query) { snapshot.filtered(query) }
    // A derived boolean only invalidates this scope when it actually flips, not every frame of
    // the release animation.
    val expanded by remember(stageFraction) { derivedStateOf { stageFraction() >= 1f } }
    LauncherBody(
        filtered = filtered,
        query = query,
        onQueryChange = onQueryChange,
        hostName = hostName,
        isController = isController,
        cardHeight = cardHeight,
        icons = icons,
        thumbnails = thumbnails,
        problem = problem,
        enabled = isController && !isBusy,
        stageFraction = stageFraction,
        expanded = expanded,
        warmExpanded = warmExpanded,
        scrollEnabled = scrollEnabled,
        onOpenApp = onOpenApp,
        onShowWindow = onShowWindow,
        onWindowLongPress = onWindowLongPress,
        onAppLongPress = onAppLongPress,
        onRetry = onRetry,
        onTakeControl = onTakeControl,
        onStats = onStats,
        onMore = onMore,
        moreExpanded = moreExpanded,
        moreMenu = moreMenu,
        modifier = modifier,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LauncherBody(
    filtered: LauncherSnapshot,
    query: String,
    onQueryChange: (String) -> Unit,
    hostName: String,
    isController: Boolean,
    cardHeight: Dp,
    icons: Map<String, ByteArray>,
    thumbnails: Map<Long, ByteArray>,
    problem: LauncherProblem?,
    enabled: Boolean,
    stageFraction: () -> Float,
    expanded: Boolean,
    warmExpanded: Boolean,
    scrollEnabled: Boolean,
    onOpenApp: (LauncherAppInfo) -> Unit,
    onShowWindow: (LauncherWindowInfo) -> Unit,
    onWindowLongPress: (LauncherWindowInfo) -> Unit,
    onAppLongPress: (String) -> Unit,
    onRetry: () -> Unit,
    onTakeControl: () -> Unit,
    onStats: () -> Unit,
    onMore: () -> Unit,
    moreExpanded: Boolean,
    moreMenu: @Composable (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState()
    // Decode a couple of screens of icons ahead of the viewport. A fling otherwise starts a decode
    // for every icon the frame brings in; the placeholder flicker and the main-thread churn are
    // what makes a long app list stutter. Loads share the cache's in-flight map, so prefetching a
    // range the tiles then compose from costs nothing extra.
    val blobCache = LocalBlobImages.current
    val iconTargetPx = with(LocalDensity.current) { ICON_TARGET_DP.dp.toPx() }.roundToInt()
    // Grid item index of the first app: header, "Windows", the window section, the Dock's three
    // items if present, and the "All apps" header.
    val appStartIndex = 4 + if (filtered.dock.isNotEmpty()) 3 else 0
    val apps = filtered.apps
    var prefetchedTo by remember(apps, iconTargetPx) { mutableIntStateOf(0) }
    LaunchedEffect(gridState, apps, icons, expanded, appStartIndex, iconTargetPx) {
        if (!expanded) return@LaunchedEffect
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { last ->
                if (last < appStartIndex) return@collect
                val visibleApp = last - appStartIndex
                val to = (visibleApp + PREFETCH_AHEAD).coerceAtMost(apps.size)
                if (to <= prefetchedTo) return@collect
                // Stop at the first icon that has not arrived yet instead of marking its slot
                // done: when the icon blobs finish streaming in, the effect restarts and picks
                // the range up from there.
                var next = maxOf(prefetchedTo, visibleApp)
                while (next < to) {
                    val blob = icons[apps[next].path] ?: break
                    launch { blobCache.load(blob, iconTargetPx) }
                    next++
                }
                prefetchedTo = next
            }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(80.dp),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = GRID_VERTICAL_PADDING),
        verticalArrangement = Arrangement.spacedBy(GRID_ITEM_GAP),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        userScrollEnabled = scrollEnabled,
    ) {
        // Host header, search and any banner: expanded-only. The item stays in the grid even at
        // compact so the spacing after it never changes; its content is measured at full size and
        // collapsed to zero height while the stage is compact. Once the sheet has warmed the
        // expanded stage it is kept composed (and measured) while invisible, so the release does
        // not pay for its first composition.
        item(span = { GridItemSpan(maxLineSpan) }) {
            if (warmExpanded) {
                Column(
                    modifier = Modifier
                        .clipToBounds()
                        // The animated values are read in the layout and draw phases, never while
                        // composing the header (and its search field).
                        .then(
                            if (expanded) {
                                Modifier
                            } else {
                                Modifier
                                    .collapseVertically { stageFraction() }
                                    .graphicsLayer { alpha = stageFraction().coerceIn(0f, 1f) }
                            },
                        )
                        // Fully transparent content is not part of the screen for accessibility
                        // until the stage has actually arrived.
                        .then(if (expanded) Modifier else Modifier.clearAndSetSemantics {}),
                    verticalArrangement = Arrangement.spacedBy(GRID_ITEM_GAP),
                ) {
                    LauncherHeader(
                        hostName = hostName,
                        isController = isController,
                        enabled = expanded,
                        onTakeControl = onTakeControl,
                        onStats = onStats,
                        onMore = onMore,
                        moreExpanded = moreExpanded,
                        moreMenu = moreMenu,
                    )
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = expanded,
                        placeholder = { Text(stringResource(R.string.launcher_search_hint)) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = if (query.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { onQueryChange("") },
                                    enabled = expanded,
                                ) {
                                    Icon(
                                        Icons.Default.Clear,
                                        contentDescription = stringResource(R.string.clear_search),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                    )
                    problem?.takeIf { it != LauncherProblem.UNAVAILABLE }?.let {
                        ProblemBanner(problem = it, onRetry = onRetry)
                    }
                    filtered.notice?.let {
                        NoticeCard(notice = it)
                    }
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            SectionHeader(
                title = stringResource(R.string.launcher_windows),
                count = filtered.windows.size,
            )
        }
        if (filtered.windows.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyHint(stringResource(R.string.launcher_no_windows))
            }
        } else {
            item(span = { GridItemSpan(maxLineSpan) }) {
                WindowSection(
                    windows = filtered.windows,
                    cardHeight = cardHeight,
                    stageFraction = stageFraction,
                    warmExpanded = warmExpanded,
                    icons = icons,
                    thumbnails = thumbnails,
                    enabled = enabled,
                    onShowWindow = onShowWindow,
                    onWindowLongPress = onWindowLongPress,
                )
            }
        }

        if (filtered.dock.isNotEmpty()) {
            // A little air between the window cards and the Dock, on top of the grid's own gap.
            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.height(DOCK_TOP_GAP))
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionHeader(title = stringResource(R.string.launcher_dock))
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                DockRow(
                    apps = filtered.dock,
                    icons = icons,
                    enabled = enabled,
                    onClick = { onOpenApp(LauncherAppInfo(it.path, it.name, it.name)) },
                    onLongClick = onAppLongPress,
                )
            }
        }

        // The library is composed as soon as the expanded stage is warmed, while the sheet is still
        // on the compact detent: its items sit below the Dock, outside the compact surface, and
        // stay fully transparent. Its icons therefore decode while the user is still at level 1
        // instead of in the frame that swaps stages.
        val hideExpanded = !expanded
        // While the stage is not fully expanded, the fade lives in a layer whose alpha is read in
        // the draw phase. Once it is expanded, no wrapper is left behind: steady-state scrolling
        // must not pay for a layer or a state read per tile.
        fun Modifier.stageFade(): Modifier = if (expanded) {
            this
        } else {
            graphicsLayer { alpha = stageFraction().coerceIn(0f, 1f) }
        }
        if (warmExpanded && (filtered.apps.isNotEmpty() || query.isBlank())) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .stageFade()
                        .testTag("launcher-all-apps")
                        .then(if (hideExpanded) Modifier.clearAndSetSemantics {} else Modifier),
                ) {
                    SectionHeader(
                        title = stringResource(R.string.launcher_all_apps),
                        count = filtered.apps.size,
                    )
                }
            }
            gridItems(filtered.apps, key = { it.path }) { app ->
                Box(
                    modifier = Modifier
                        .stageFade()
                        .then(if (hideExpanded) Modifier.clearAndSetSemantics {} else Modifier),
                ) {
                    AppTile(
                        app = app,
                        icon = icons[app.path],
                        enabled = enabled && expanded,
                        onClick = { onOpenApp(app) },
                        onLongClick = { onAppLongPress(app.path) },
                    )
                }
            }
        }

        if (warmExpanded && filtered.isEmpty && query.isNotBlank()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .stageFade()
                        .then(if (hideExpanded) Modifier.clearAndSetSemantics {} else Modifier),
                ) {
                    EmptyHint(stringResource(R.string.launcher_no_matches))
                }
            }
        }
    }
}

/**
 * The window area. Both stages are laid out once at their own row count: the compact one in a
 * single row, the expanded one in two. Once the expanded stage is warm, the incoming strip has
 * already been composed and decoded, so the release only fades one over the other while the
 * container's height follows the fraction. The hidden strip is kept out of the semantics tree.
 */
@Composable
private fun WindowSection(
    windows: List<LauncherWindowInfo>,
    cardHeight: Dp,
    stageFraction: () -> Float,
    warmExpanded: Boolean,
    icons: Map<String, ByteArray>,
    thumbnails: Map<Long, ByteArray>,
    enabled: Boolean,
    onShowWindow: (LauncherWindowInfo) -> Unit,
    onWindowLongPress: (LauncherWindowInfo) -> Unit,
) {
    val compactScroll = rememberScrollState()
    val expandedScroll = rememberScrollState()
    val compactRows = remember(windows) { windowRows(windows, rows = 1) }
    val expandedRows = remember(windows) { windowRows(windows, rows = 2) }
    val compactHeight = windowStripHeight(compactRows, cardHeight)
    val expandedHeight = windowStripHeight(expandedRows, cardHeight)
    // Composition only depends on which strip is in front; the fraction itself is consumed by the
    // height (layout) and the alphas (draw), so the release animation does not recompose the
    // strip's cards every frame.
    val compactInFront by remember(stageFraction) { derivedStateOf { stageFraction() < 0.5f } }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .fractionalHeight(compactHeight, expandedHeight, stageFraction)
            .clipToBounds(),
    ) {
        if (warmExpanded) {
            WindowStrip(
                rowsOfWindows = compactRows,
                cardHeight = cardHeight,
                icons = icons,
                thumbnails = thumbnails,
                enabled = enabled,
                // Only the visible stage may take the finger: the hidden strip is still composed
                // (so the release only fades), and an invisible sibling would otherwise win the
                // hit test for horizontal drags and taps over the one below it.
                active = compactInFront,
                tagPrefix = "compact-window",
                scrollState = compactScroll,
                modifier = Modifier
                    .graphicsLayer { alpha = (1f - stageFraction()).coerceIn(0f, 1f) }
                    // The visible stage must be above the hidden one for hit testing too: the
                    // hidden strip is still composed and would otherwise take the finger.
                    .zIndex(if (compactInFront) 1f else 0f)
                    .then(
                        if (compactInFront) {
                            Modifier
                        } else {
                            Modifier.clearAndSetSemantics {}
                        },
                    ),
                onShowWindow = onShowWindow,
                onWindowLongPress = onWindowLongPress,
            )
            WindowStrip(
                rowsOfWindows = expandedRows,
                cardHeight = cardHeight,
                icons = icons,
                thumbnails = thumbnails,
                enabled = enabled,
                active = !compactInFront,
                tagPrefix = "window",
                scrollState = expandedScroll,
                modifier = Modifier
                    .graphicsLayer { alpha = stageFraction().coerceIn(0f, 1f) }
                    .zIndex(if (compactInFront) 0f else 1f)
                    .then(
                        if (compactInFront) {
                            Modifier.clearAndSetSemantics {}
                        } else {
                            Modifier
                        },
                    ),
                onShowWindow = onShowWindow,
                onWindowLongPress = onWindowLongPress,
            )
        }
    }
}

private fun windowStripHeight(
    rowsOfWindows: List<List<LauncherWindowInfo>>,
    cardHeight: Dp,
): Dp {
    // Only as many rows as the windows actually fill, so two windows don't leave an empty second
    // row in the expanded stage.
    val usedRows = rowsOfWindows.size.coerceAtLeast(1)
    return (cardHeight + WINDOW_INFO_HEIGHT) * usedRows + WINDOW_ROW_GAP * (usedRows - 1)
}

/**
 * Collapses a measured child to [progress] of its height. The child is always measured at its full
 * size, so the content inside keeps its layout while the height shrinks; pair it with
 * `clipToBounds()` and an alpha to hide the outgoing stage. [progress] is read in the layout
 * phase, so a state-backed lambda animates without recomposing the child.
 */
private fun Modifier.collapseVertically(progress: () -> Float): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = 0))
        val height = (placeable.height * progress().coerceIn(0f, 1f)).roundToInt()
        layout(constraints.maxWidth, height) {
            placeable.place(0, 0)
        }
    }

/**
 * Lays the child out at a height that travels from [compact] to [expanded] as [progress] goes from
 * 0 to 1. Reading the progress in the layout phase keeps the release animation out of composition;
 * only the affected grid item is remeasured.
 */
private fun Modifier.fractionalHeight(
    compact: Dp,
    expanded: Dp,
    progress: () -> Float,
): Modifier = layout { measurable, constraints ->
    val height = lerp(compact, expanded, progress().coerceIn(0f, 1f)).roundToPx()
    val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
    layout(constraints.maxWidth, height) {
        placeable.place(0, 0)
    }
}

@Composable
private fun LauncherHeader(
    hostName: String,
    isController: Boolean,
    enabled: Boolean,
    onTakeControl: () -> Unit,
    onStats: () -> Unit,
    onMore: () -> Unit,
    moreExpanded: Boolean,
    moreMenu: @Composable (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = hostName,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!isController) {
            IconButton(onClick = onTakeControl, enabled = enabled) {
                Icon(
                    Icons.Default.TouchApp,
                    contentDescription = stringResource(R.string.take_control),
                )
            }
        }
        IconButton(onClick = onStats, enabled = enabled) {
            Icon(
                Icons.Default.Info,
                contentDescription = stringResource(R.string.show_stats),
            )
        }
        // The same panel the remote bar's More button opens, anchored here so the official
        // DropdownMenu grows out of this button.
        Box {
            IconButton(onClick = onMore, enabled = enabled) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.more_actions),
                )
            }
            moreMenu(moreExpanded)
        }
    }
}

@Composable
private fun LauncherLoading(
    problem: LauncherProblem?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (problem == LauncherProblem.UNAVAILABLE) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
                Text(
                    text = stringResource(R.string.launcher_unavailable),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = onRetry) {
                    Text(stringResource(R.string.retry))
                }
            } else {
                CircularProgressIndicator()
                Text(
                    text = stringResource(R.string.launcher_loading),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

/**
 * The host's windows as a horizontally scrolling strip. Every card keeps its window's own width
 * at [cardHeight], so a wide window stays wide and a portrait one narrow. Rows are independent —
 * only the gap between neighbours inside a row is fixed — so cards never line up in strict
 * columns. Both stages compose their own strip and cross-fade them on release; [tagPrefix] keeps
 * their semantics tags apart while both are on screen.
 */
@Composable
private fun WindowStrip(
    rowsOfWindows: List<List<LauncherWindowInfo>>,
    cardHeight: Dp,
    icons: Map<String, ByteArray>,
    thumbnails: Map<Long, ByteArray>,
    enabled: Boolean,
    active: Boolean,
    tagPrefix: String,
    scrollState: ScrollState,
    onShowWindow: (LauncherWindowInfo) -> Unit,
    onWindowLongPress: (LauncherWindowInfo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sizes = remember(rowsOfWindows, cardHeight) {
        rowsOfWindows.flatten().associate {
            it.id to LauncherCardSize(launcherCardWidth(cardHeight, it.aspect), cardHeight)
        }
    }
    val stripHeight = windowStripHeight(rowsOfWindows, cardHeight)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(stripHeight)
            // The stage that is faded out keeps its cards composed but takes no gestures, so a
            // horizontal swipe at level 1 scrolls the one-row strip the user can see.
            .then(if (active) Modifier.horizontalScroll(scrollState) else Modifier),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(WINDOW_ROW_GAP)) {
            rowsOfWindows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(WINDOW_COLUMN_GAP)) {
                    row.forEach { window ->
                        val size = sizes.getValue(window.id)
                        WindowCard(
                            window = window,
                            size = size,
                            thumbnail = thumbnails[window.id],
                            icon = window.appPath?.let { icons[it] },
                            enabled = enabled,
                            active = active,
                            tagPrefix = tagPrefix,
                            onClick = { onShowWindow(window) },
                            onLongClick = { onWindowLongPress(window) },
                            modifier = Modifier
                                .width(size.width)
                                .testTag("$tagPrefix-${window.id}"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(SECTION_HEADER_HEIGHT)
            .padding(top = 2.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        if (count != null) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WindowCard(
    window: LauncherWindowInfo,
    size: LauncherCardSize,
    thumbnail: ByteArray?,
    icon: ByteArray?,
    enabled: Boolean,
    active: Boolean,
    tagPrefix: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The card is the window's picture alone, at the window's own shape, so it fills without the
    // side bars a header and title used to force. The name and title sit underneath instead.
    // A card on the hidden stage installs no pointer handler at all: a disabled clickable is
    // still hit-testable and would swallow taps and horizontal drags meant for the visible strip.
    Column(
        modifier = modifier.then(
            if (active) {
                Modifier.combinedClickable(
                    enabled = enabled,
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
            } else {
                Modifier
            },
        ),
    ) {
        // App icon and name, then the preview, then the window title. Every row has the same
        // fixed heights, so a long app name or title ellipsizes instead of resizing the card
        // or pushing its neighbours around.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(WINDOW_APP_NAME_HEIGHT)
                .testTag("$tagPrefix-app-${window.id}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppAvatar(icon = icon, name = window.appName, size = 18.dp)
            Spacer(Modifier.width(WINDOW_INFO_GAP))
            Text(
                text = window.appName,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(WINDOW_INFO_GAP))
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(size.height)
                .testTag("$tagPrefix-preview-${window.id}"),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                // The picture fills the card, so its height is the size to decode to. Both strips
                // ask for the same bucket and share one decode.
                val targetPx = with(LocalDensity.current) { size.height.toPx() }.roundToInt()
                val image = rememberBlobImage(thumbnail, targetPx)
                if (image != null) {
                    Image(
                        bitmap = image,
                        contentDescription = window.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    AppAvatar(icon = icon, name = window.appName, size = 28.dp)
                }
            }
        }
        Spacer(Modifier.height(WINDOW_INFO_GAP))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(WINDOW_TITLE_HEIGHT)
                .testTag("$tagPrefix-title-${window.id}"),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = window.title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DockRow(
    apps: List<LauncherDockInfo>,
    icons: Map<String, ByteArray>,
    enabled: Boolean,
    onClick: (LauncherDockInfo) -> Unit,
    onLongClick: (String) -> Unit,
) {
    // One step further from the sheet's surface, plus a hairline, so the Dock reads as its own
    // tray instead of blending into the launcher behind it.
    Surface(
        modifier = Modifier.fillMaxWidth().height(DOCK_ROW_HEIGHT),
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            rowItems(apps, key = { it.path }) { app ->
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .combinedClickable(
                            enabled = enabled,
                            onClick = { onClick(app) },
                            onLongClick = { onLongClick(app.path) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    AppAvatar(icon = icons[app.path], name = app.name, size = 44.dp)
                    if (app.isRunning) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .offset(y = 3.dp)
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                    app.badge?.takeIf { it.isNotBlank() }?.let { badge ->
                        Badge(modifier = Modifier.align(Alignment.TopEnd)) {
                            Text(badge, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(
    app: LauncherAppInfo,
    icon: ByteArray?,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppAvatar(icon = icon, name = app.name, size = 48.dp)
        Spacer(Modifier.height(4.dp))
        Text(
            text = app.name,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun AppAvatar(icon: ByteArray?, name: String, size: Dp) {
    // One bucket for every icon use, so the Dock, a window card and the app grid share a decode
    // instead of asking for 18/28/44/48 dp variants of the same picture.
    val targetPx = with(LocalDensity.current) { ICON_TARGET_DP.dp.toPx() }.roundToInt()
    val image = rememberBlobImage(icon, targetPx)
    val shape = RoundedCornerShape(size * 0.24f)
    Box(
        modifier = Modifier.size(size).clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun NoticeCard(notice: LauncherNotice) {
    val text = when (notice) {
        LauncherNotice.ACCESSIBILITY -> stringResource(R.string.launcher_notice_accessibility)
        LauncherNotice.SCREEN_RECORDING -> stringResource(R.string.launcher_notice_screen_recording)
        LauncherNotice.OTHER -> stringResource(R.string.launcher_notice_other)
    }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun ProblemBanner(problem: LauncherProblem, onRetry: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = problemText(problem),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.retry))
            }
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WindowActionsSheet(
    window: LauncherWindowInfo,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onClose: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            ListItem(
                headlineContent = {
                    Text(window.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                supportingContent = { Text(window.appName) },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.launcher_open)) },
                modifier = Modifier.clickable(onClick = onOpen),
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.launcher_close_window)) },
                modifier = Modifier.clickable(onClick = onClose),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DockMenuSheet(
    menu: DockMenuInfo,
    onPress: (MenuItemInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.launcher_dock_menu),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            if (menu.items.isEmpty()) {
                EmptyHint(stringResource(R.string.launcher_no_menu))
            } else {
                MenuItems(items = menu.items, onPress = onPress)
            }
        }
    }
}

@Composable
internal fun MenuItems(
    items: List<MenuItemInfo>,
    depth: Int = 0,
    onPress: (MenuItemInfo) -> Unit,
) {
    items.forEach { item ->
        if (item.isSeparator) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            return@forEach
        }
        var expanded by remember(item.path) { mutableStateOf(false) }
        ListItem(
            headlineContent = { Text(item.title) },
            supportingContent = item.shortcut?.let { shortcut -> { Text(shortcut) } },
            leadingContent = item.mark?.let { mark -> { Text(mark) } },
            trailingContent = if (item.submenu != null) {
                {
                    Icon(
                        Icons.Default.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.rotate(if (expanded) 90f else 0f),
                    )
                }
            } else {
                null
            },
            modifier = Modifier
                .padding(start = (depth * 12).dp)
                .clickable(enabled = item.enabled) {
                    if (item.submenu != null) expanded = !expanded else onPress(item)
                },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
        if (expanded) {
            item.submenu?.let { MenuItems(items = it, depth = depth + 1, onPress = onPress) }
        }
    }
}

@Composable
private fun problemText(problem: LauncherProblem): String = when (problem) {
    LauncherProblem.UNAVAILABLE -> stringResource(R.string.launcher_unavailable)
    LauncherProblem.NO_WINDOW_OPENED -> stringResource(R.string.launcher_no_window)
    LauncherProblem.LAUNCH_FAILED -> stringResource(R.string.launcher_launch_failed)
    LauncherProblem.LAUNCH_TIMEOUT -> stringResource(R.string.launcher_launch_timeout)
    LauncherProblem.CLOSE_FAILED -> stringResource(R.string.launcher_close_failed)
}
