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
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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

private const val DefaultWindowAspect = 1.6f
private const val MinWindowAspect = 0.5f
private const val MaxWindowAspect = 2.2f

/**
 * The height of one window card. It is derived from the drawer's width so the cards keep a
 * readable size from a small phone to a tablet: roughly 28% of the width, never under 112 dp.
 * The cards sit beside their captions, so this stays the picture's own height.
 */
internal fun launcherCardHeight(width: Dp): Dp = (width * 0.28f).coerceIn(112.dp, 176.dp)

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

/** The air between the window strip and the Dock's tray. */
private val DOCK_TOP_GAP = 8.dp

/**
 * The height of the compact launcher's content: one row of windows and the Dock, with the same
 * grid padding and gaps the expanded layout uses. It is fixed so the lower detent can end exactly
 * below the Dock; the top group (host header, search, banners) is absent there.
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

private val DOCK_SECTION_HEIGHT = SECTION_HEADER_HEIGHT + GRID_ITEM_GAP + DOCK_ROW_HEIGHT

/**
 * The launcher the host sends after a session starts: its open windows, its Dock, and every app it
 * can open.
 *
 * The compact and expanded stages are two static layouts composed side by side. [progress] is 0 at
 * the compact detent and 1 at the expanded one and follows the drawer height, so the finger moves
 * both surfaces together: the layers only change alpha, and nothing is recomposed, measured or
 * decoded while the sheet travels. The Dock is drawn once between them and slides from its compact
 * place to its expanded place with the same value. The search text and the list it filters survive
 * every gesture.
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
    progress: State<Float>,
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
    LauncherLayers(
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
        progress = progress,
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

/**
 * Both stages, the shared Dock and the two thresholds that decide interaction and semantics.
 *
 * The layers are never re-laid out as the sheet moves: their alphas read [progress] inside
 * `graphicsLayer`, which updates a RenderNode property without recomposing anything. The booleans
 * only flip at the half-way point and at the expanded detent, so a drag does not invalidate the
 * window cards or the app grid at all.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LauncherLayers(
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
    progress: State<Float>,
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
    val compactActive = remember(progress) { derivedStateOf { progress.value < 0.5f } }
    val expandedActive = remember(progress) { derivedStateOf { progress.value >= 0.5f } }
    val atRestExpanded = remember(progress) { derivedStateOf { progress.value >= 1f } }

    // The app grid only scrolls at the expanded detent, and it must not switch that off mid-drag:
    // a downward pull at the top of the list hands the gesture to the sheet, and the grid has to
    // stay scrollable until the finger lifts and the sheet settles or closes.
    val scrollExpanded = remember { mutableStateOf(false) }
    LaunchedEffect(progress) {
        snapshotFlow { progress.value }.collect { value ->
            val next = when {
                value >= 1f -> true
                value <= 0f -> false
                else -> scrollExpanded.value
            }
            if (next != scrollExpanded.value) scrollExpanded.value = next
        }
    }
    // The Dock placeholders report where the section would sit in each stage. The shared Dock is
    // drawn at their interpolation, so the tray exists once and travels with the sheet.
    val compactDockTop = remember { mutableFloatStateOf(Float.NaN) }
    val expandedDockTop = remember { mutableFloatStateOf(Float.NaN) }
    val showDock = filtered.dock.isNotEmpty()

    Box(modifier = modifier.fillMaxSize()) {
        CompactLayer(
            windows = filtered.windows,
            showDock = showDock,
            cardHeight = cardHeight,
            icons = icons,
            thumbnails = thumbnails,
            enabled = enabled && compactActive.value,
            onDockTop = { compactDockTop.floatValue = it },
            onShowWindow = onShowWindow,
            onWindowLongPress = onWindowLongPress,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = (1f - progress.value).coerceIn(0f, 1f) }
                .zIndex(if (compactActive.value) 2f else 1f)
                .then(if (compactActive.value) Modifier else Modifier.clearAndSetSemantics {}),
        )
        ExpandedLayer(
            filtered = filtered,
            query = query,
            onQueryChange = onQueryChange,
            hostName = hostName,
            isController = isController,
            cardHeight = cardHeight,
            icons = icons,
            thumbnails = thumbnails,
            problem = problem,
            controlsEnabled = enabled && atRestExpanded.value,
            windowsEnabled = enabled && expandedActive.value,
            scrollEnabled = scrollExpanded.value,
            showDock = showDock,
            onDockTop = { expandedDockTop.floatValue = it },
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
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                .zIndex(if (expandedActive.value) 2f else 1f)
                .then(if (expandedActive.value) Modifier else Modifier.clearAndSetSemantics {}),
        )
        // A measured place is required before the tray is drawn. The compact placeholder is always
        // composed, but the expanded one is a LazyGrid item and can sit below the grid's viewport
        // in a short window; the Dock then follows the compact stage and fades with it instead of
        // disappearing or waiting at y = 0 as an invisible hit target. The booleans are derived so
        // a scroll that moves the expanded placeholder (and changes its y every frame) does not
        // recompose the layers; only the graphicsLayer that reads the y does.
        val hasCompactDock by remember(compactDockTop) {
            derivedStateOf { !compactDockTop.floatValue.isNaN() }
        }
        val hasExpandedDock by remember(expandedDockTop) {
            derivedStateOf { !expandedDockTop.floatValue.isNaN() }
        }
        val compactDockGone by remember(progress) {
            derivedStateOf { progress.value >= 1f }
        }
        if (
            showDock &&
            (hasCompactDock || hasExpandedDock) &&
            (hasExpandedDock || !compactDockGone)
        ) {
            DockSection(
                apps = filtered.dock,
                icons = icons,
                enabled = enabled,
                progress = progress,
                compactTop = compactDockTop,
                expandedTop = expandedDockTop,
                hasCompact = hasCompactDock,
                hasExpanded = hasExpandedDock,
                interactiveForCompact = compactActive.value,
                onOpenApp = onOpenApp,
                onLongClick = onAppLongPress,
            )
        }
    }
}

/**
 * Level 1: one row of windows and the Dock. It has no header, search field or app library; the
 * Dock itself is drawn by [DockSection], and this layer only reserves its place.
 */
@Composable
private fun CompactLayer(
    windows: List<LauncherWindowInfo>,
    showDock: Boolean,
    cardHeight: Dp,
    icons: Map<String, ByteArray>,
    thumbnails: Map<Long, ByteArray>,
    enabled: Boolean,
    onDockTop: (Float) -> Unit,
    onShowWindow: (LauncherWindowInfo) -> Unit,
    onWindowLongPress: (LauncherWindowInfo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember(windows) { windowRows(windows, rows = 1) }
    val scrollState = rememberScrollState()
    Column(
        modifier = modifier
            .padding(horizontal = 16.dp)
            // The compact detent budgets one grid gap above the window section (the old collapsed
            // header item left it); the layer keeps the same leading air so the Dock ends where
            // the detent says it does.
            .padding(
                top = GRID_VERTICAL_PADDING + GRID_ITEM_GAP,
                bottom = GRID_VERTICAL_PADDING,
            ),
        verticalArrangement = Arrangement.spacedBy(GRID_ITEM_GAP),
    ) {
        SectionHeader(
            title = stringResource(R.string.launcher_windows),
            count = windows.size,
        )
        if (windows.isEmpty()) {
            EmptyHint(stringResource(R.string.launcher_no_windows))
        } else {
            WindowStrip(
                rowsOfWindows = rows,
                cardHeight = cardHeight,
                icons = icons,
                thumbnails = thumbnails,
                enabled = enabled,
                tagPrefix = "compact-window",
                scrollState = scrollState,
                onShowWindow = onShowWindow,
                onWindowLongPress = onWindowLongPress,
            )
        }
        if (showDock) {
            // The Dock's own air, then its place. Both stage layers reserve the same section.
            Spacer(Modifier.height(DOCK_TOP_GAP))
            DockPlaceholder(onDockTop)
        }
    }
}

/**
 * Level 2: the host header, search, the two-row window strip, the Dock's place and the adaptive
 * app library. It is composed while level 1 is shown as well, below the compact surface, so the
 * first expansion does not compose or measure anything.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExpandedLayer(
    filtered: LauncherSnapshot,
    query: String,
    onQueryChange: (String) -> Unit,
    hostName: String,
    isController: Boolean,
    cardHeight: Dp,
    icons: Map<String, ByteArray>,
    thumbnails: Map<Long, ByteArray>,
    problem: LauncherProblem?,
    controlsEnabled: Boolean,
    windowsEnabled: Boolean,
    scrollEnabled: Boolean,
    showDock: Boolean,
    onDockTop: (Float) -> Unit,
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
    val rows = remember(filtered.windows) { windowRows(filtered.windows, rows = 2) }
    val scrollState = rememberScrollState()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(80.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = GRID_VERTICAL_PADDING),
        verticalArrangement = Arrangement.spacedBy(GRID_ITEM_GAP),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        userScrollEnabled = scrollEnabled,
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(GRID_ITEM_GAP)) {
                LauncherHeader(
                    hostName = hostName,
                    isController = isController,
                    enabled = controlsEnabled,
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
                    enabled = controlsEnabled,
                    placeholder = { Text(stringResource(R.string.launcher_search_hint)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(
                                onClick = { onQueryChange("") },
                                enabled = controlsEnabled,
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
                WindowStrip(
                    rowsOfWindows = rows,
                    cardHeight = cardHeight,
                    icons = icons,
                    thumbnails = thumbnails,
                    enabled = windowsEnabled,
                    tagPrefix = "window",
                    scrollState = scrollState,
                    onShowWindow = onShowWindow,
                    onWindowLongPress = onWindowLongPress,
                )
            }
        }

        if (showDock) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.height(DOCK_TOP_GAP))
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                DockPlaceholder(onDockTop)
            }
        }

        if (filtered.apps.isNotEmpty() || query.isBlank()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(modifier = Modifier.testTag("launcher-all-apps")) {
                    SectionHeader(
                        title = stringResource(R.string.launcher_all_apps),
                        count = filtered.apps.size,
                    )
                }
            }
            gridItems(filtered.apps, key = { it.path }, contentType = { "app" }) { app ->
                AppTile(
                    app = app,
                    icon = icons[app.path],
                    enabled = controlsEnabled,
                    onClick = { onOpenApp(app) },
                    onLongClick = { onAppLongPress(app.path) },
                )
            }
        }

        if (filtered.isEmpty && query.isNotBlank()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyHint(stringResource(R.string.launcher_no_matches))
            }
        }
    }
}

/** Reserves the Dock's section in a stage layout and reports where its top landed. */
@Composable
private fun DockPlaceholder(onDockTop: (Float) -> Unit) {
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .height(DOCK_SECTION_HEIGHT)
            .onGloballyPositioned { onDockTop(it.positionInParent().y) },
    )
}

/**
 * The one Dock both stages share. It is laid out at the top of the content and translated to the
 * interpolated placeholder position, so the tray is never drawn twice during the crossfade. When
 * only the compact place is known (the expanded one is a grid item below the viewport in a short
 * window), the Dock accompanies the compact layer and fades out with it; once that layer is gone
 * the section is not composed at all, so it cannot linger as an invisible hit target.
 */
@Composable
private fun DockSection(
    apps: List<LauncherDockInfo>,
    icons: Map<String, ByteArray>,
    enabled: Boolean,
    progress: State<Float>,
    compactTop: FloatState,
    expandedTop: FloatState,
    hasCompact: Boolean,
    hasExpanded: Boolean,
    interactiveForCompact: Boolean,
    onOpenApp: (LauncherAppInfo) -> Unit,
    onLongClick: (String) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .zIndex(3f)
            .graphicsLayer {
                val from = compactTop.floatValue
                val to = expandedTop.floatValue
                translationY = when {
                    hasCompact && hasExpanded -> from + (to - from) * progress.value
                    hasCompact -> from
                    hasExpanded -> to
                    else -> 0f
                }
                alpha = when {
                    hasCompact && hasExpanded -> 1f
                    hasCompact -> (1f - progress.value).coerceIn(0f, 1f)
                    hasExpanded -> progress.value.coerceIn(0f, 1f)
                    else -> 0f
                }
            },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(GRID_ITEM_GAP)) {
            SectionHeader(title = stringResource(R.string.launcher_dock))
            DockRow(
                apps = apps,
                icons = icons,
                enabled = enabled && (hasExpanded || interactiveForCompact),
                onClick = { onOpenApp(LauncherAppInfo(it.path, it.name, it.name)) },
                onLongClick = onLongClick,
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
            // The stage that is not on screen must not scroll under the finger: `enabled` is the
            // same threshold that owns clicks and semantics for this layer.
            .horizontalScroll(scrollState, enabled = enabled),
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
    tagPrefix: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The card is the window's picture alone, at the window's own shape, so it fills without the
    // side bars a header and title used to force. The name and title sit underneath instead.
    Column(
        modifier = modifier.combinedClickable(
            enabled = enabled,
            onClick = onClick,
            onLongClick = onLongClick,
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
