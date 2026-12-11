package app.pinnace.android.ui.remote

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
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
import app.pinnace.android.ui.theme.remoteControlIconButtonColors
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

/** One row of a section title; fixed so the compact detent can be sized without measuring. */
internal val SECTION_HEADER_HEIGHT = 28.dp

/** The Dock's tray: 44 dp icons with 8 dp of padding above and below. */
internal val DOCK_ROW_HEIGHT = 60.dp

private val GRID_TOP_PADDING = 12.dp
private val GRID_BOTTOM_PADDING = 8.dp
private val GRID_ITEM_GAP = 8.dp

/** How many app icons past the last visible tile are decoded before the finger reaches them. */
private const val PREFETCH_AHEAD = 48

/** The air between the window strip and the Dock's tray. */
private val DOCK_TOP_GAP = 4.dp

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
    GRID_TOP_PADDING +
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
        GRID_BOTTOM_PADDING

/** The surface height that shows the compact content and the navigation inset. */
internal fun launcherCompactHeight(cardHeight: Dp, bottomInset: Dp = 0.dp): Dp =
    launcherCompactContentHeight(cardHeight) + bottomInset

private val WindowPreviewShape = RoundedCornerShape(16.dp)
private const val AVATAR_CORNER_RATIO = 0.24f

@Immutable
private data class AvatarDefaults(
    val targetPx: Int,
    val bgColor: Color,
    val textColor: Color,
    val titleMedium: TextStyle,
    val labelLarge: TextStyle,
    val labelSmall: TextStyle,
    val textMeasurer: TextMeasurer,
    val cache: BlobImageCache,
)

/** Shared style, density, text layout cache and blob cache for all visible launcher avatars. */
private val LocalAvatarDefaults = staticCompositionLocalOf<AvatarDefaults?> { null }

/**
 * The Dock tray's fill for a skin that wants its own tray (the always-black remote skin takes the
 * iOS tray tint from the reference screenshot). Null keeps the app theme's container colour.
 */
internal val LocalLauncherDockColor = staticCompositionLocalOf<Color?> { null }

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
    onMore: () -> Unit,
    moreExpanded: Boolean,
    moreMenu: @Composable (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    // The device-name row is gone, but a viewer still may not launch anything on the Mac.
    isController: Boolean = true,
    iconLookup: BlobLookup<String> = remember(icons) { BlobLookup { icons[it] } },
    thumbnailLookup: BlobLookup<Long> = remember(thumbnails) { BlobLookup { thumbnails[it] } },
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
        cardHeight = cardHeight,
        iconLookup = iconLookup,
        thumbnailLookup = thumbnailLookup,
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
    cardHeight: Dp,
    iconLookup: BlobLookup<String>,
    thumbnailLookup: BlobLookup<Long>,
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
    onMore: () -> Unit,
    moreExpanded: Boolean,
    moreMenu: @Composable (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState()
    val textMeasurer = rememberTextMeasurer(cacheSize = 64)
    val density = LocalDensity.current
    val iconTargetPx = with(density) { ICON_TARGET_DP.dp.toPx() }.roundToInt()
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val blobCache = LocalBlobImages.current
    // Grid item index of the first app: the banners slot, "Windows", the window section, the
    // Dock's three items if present, and the spacer plus "All apps" header.
    val appStartIndex = 5 + if (filtered.dock.isNotEmpty()) 3 else 0
    val apps = filtered.apps
    var prefetchedTo by remember(apps, iconTargetPx) { mutableIntStateOf(0) }
    // Decode a couple of screens of icons ahead of the viewport so a fast fling hits warm LruCache
    // entries synchronously instead of flashing placeholders on first composition.
    LaunchedEffect(gridState, apps, iconLookup, expanded, appStartIndex, iconTargetPx, blobCache) {
        if (!expanded) return@LaunchedEffect
        snapshotFlow {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            if (last < appStartIndex) return@snapshotFlow emptyList<Pair<Int, ByteArray>>()
            val visibleApp = last - appStartIndex
            val to = (visibleApp + PREFETCH_AHEAD).coerceAtMost(apps.size)
            if (to <= prefetchedTo) return@snapshotFlow emptyList()
            var next = maxOf(prefetchedTo, visibleApp)
            val pending = ArrayList<Pair<Int, ByteArray>>()
            while (next < to) {
                val blob = iconLookup[apps[next].path] ?: break
                pending.add(next to blob)
                next++
            }
            pending
        }
            .distinctUntilChanged()
            .collect { pending ->
                if (pending.isEmpty()) return@collect
                for ((index, blob) in pending) {
                    if (blobCache.getCached(blob, iconTargetPx) == null) {
                        launch { blobCache.load(blob, iconTargetPx) }
                    }
                    prefetchedTo = index + 1
                }
            }
    }
    val avatarDefaults = remember(
        iconTargetPx,
        colorScheme.surfaceVariant,
        colorScheme.onSurfaceVariant,
        typography.titleMedium,
        typography.labelLarge,
        typography.labelSmall,
        textMeasurer,
        blobCache,
    ) {
        AvatarDefaults(
            targetPx = iconTargetPx,
            bgColor = colorScheme.surfaceVariant,
            textColor = colorScheme.onSurfaceVariant,
            titleMedium = typography.titleMedium,
            labelLarge = typography.labelLarge,
            labelSmall = typography.labelSmall,
            textMeasurer = textMeasurer,
            cache = blobCache,
        )
    }
    val labelSmall = typography.labelSmall
    val onSurface = colorScheme.onSurface
    val appLabelStyle = remember(labelSmall, onSurface) {
        labelSmall.copy(color = onSurface, textAlign = TextAlign.Center)
    }
    CompositionLocalProvider(LocalAvatarDefaults provides avatarDefaults) {
        Column(modifier = modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(80.dp),
                state = gridState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = GRID_TOP_PADDING,
                    end = 16.dp,
                    bottom = GRID_BOTTOM_PADDING,
                ),
                verticalArrangement = Arrangement.spacedBy(GRID_ITEM_GAP),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                userScrollEnabled = scrollEnabled,
            ) {
                // Any banner stays at the top of the expanded content. The item is always present,
                // even when empty, so the compact detent's fixed height never depends on whether a
                // problem or a notice happened to arrive.
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "banners") {
                    if (warmExpanded) {
                        Column(
                            modifier = Modifier
                                .clipToBounds()
                                .then(
                                    if (expanded) {
                                        Modifier
                                    } else {
                                        Modifier
                                            .collapseVertically(stageFraction)
                                            .graphicsLayer { alpha = stageFraction().coerceIn(0f, 1f) }
                                            .clearAndSetSemantics {}
                                    },
                                ),
                            verticalArrangement = Arrangement.spacedBy(GRID_ITEM_GAP),
                        ) {
                            problem?.takeIf { it != LauncherProblem.UNAVAILABLE }?.let {
                                ProblemBanner(problem = it, onRetry = onRetry)
                            }
                            filtered.notice?.let {
                                NoticeCard(notice = it)
                            }
                        }
                    }
                }

            item(span = { GridItemSpan(maxLineSpan) }, contentType = "section_header") {
                SectionHeader(
                    title = stringResource(R.string.launcher_windows),
                    count = filtered.windows.size,
                )
            }
            if (filtered.windows.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
                    EmptyHint(stringResource(R.string.launcher_no_windows))
                }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "windows") {
                    WindowSection(
                        windows = filtered.windows,
                        cardHeight = cardHeight,
                        expanded = expanded,
                        stageFraction = stageFraction,
                        warmExpanded = warmExpanded,
                        iconLookup = iconLookup,
                        thumbnailLookup = thumbnailLookup,
                        enabled = enabled,
                        onShowWindow = onShowWindow,
                        onWindowLongPress = onWindowLongPress,
                    )
                }
            }

            if (filtered.dock.isNotEmpty()) {
                // A little air between the window cards and the Dock, on top of the grid's own gap.
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "spacer") {
                    Spacer(Modifier.height(DOCK_TOP_GAP))
                }
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "section_header") {
                    SectionHeader(title = stringResource(R.string.launcher_dock))
                }
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "dock") {
                    DockRow(
                        apps = filtered.dock,
                        iconLookup = iconLookup,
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
            if (warmExpanded && (filtered.apps.isNotEmpty() || query.isBlank())) {
                // The same air the Dock gets above it, so the gap under the Dock matches the gap
                // above it instead of the library sitting right on the tray.
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "spacer") {
                    Spacer(Modifier.height(DOCK_TOP_GAP))
                }
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "section_header") {
                    Box(
                        modifier = Modifier
                            .then(
                                if (!expanded) {
                                    Modifier
                                        .graphicsLayer { alpha = stageFraction().coerceIn(0f, 1f) }
                                        .clearAndSetSemantics {}
                                } else {
                                    Modifier
                                },
                            )
                            .testTag("launcher-all-apps"),
                    ) {
                        SectionHeader(
                            title = stringResource(R.string.launcher_all_apps),
                            count = filtered.apps.size,
                        )
                    }
                }
                gridItems(
                    filtered.apps,
                    key = { it.path },
                    contentType = { "app" },
                ) { app ->
                    val tileModifier = if (!expanded) {
                        Modifier
                            .graphicsLayer { alpha = stageFraction().coerceIn(0f, 1f) }
                            .clearAndSetSemantics {}
                    } else {
                        Modifier
                    }
                    AppTile(
                        app = app,
                        iconLookup = iconLookup,
                        enabled = enabled && expanded,
                        labelStyle = appLabelStyle,
                        onClick = { onOpenApp(app) },
                        onLongClick = { onAppLongPress(app.path) },
                        modifier = tileModifier,
                    )
                }
            }

            if (warmExpanded && filtered.isEmpty && query.isNotBlank()) {
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
                    Box(
                        modifier = if (!expanded) {
                            Modifier
                                .graphicsLayer { alpha = stageFraction().coerceIn(0f, 1f) }
                                .clearAndSetSemantics {}
                        } else {
                            Modifier
                        },
                    ) {
                        EmptyHint(stringResource(R.string.launcher_no_matches))
                    }
                }
            }
            }

            // Pinned below the grid, like the iOS launcher: the search field is the launcher's
            // last row and the More button sits beside it. It lives outside the scrolling grid,
            // so the field never travels with the app library.
            if (warmExpanded) {
                LauncherSearchBar(
                    query = query,
                    onQueryChange = onQueryChange,
                    expanded = expanded,
                    stageFraction = stageFraction,
                    onMore = onMore,
                    moreExpanded = moreExpanded,
                    moreMenu = moreMenu,
                )
            }
        }
    }
}

@Composable
private fun LauncherSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    expanded: Boolean,
    stageFraction: () -> Float,
    onMore: () -> Unit,
    moreExpanded: Boolean,
    moreMenu: @Composable (Boolean) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val hintColor = MaterialTheme.colorScheme.onSurfaceVariant
    val textStyle = MaterialTheme.typography.bodyLarge
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp)
            .then(
                if (expanded) {
                    Modifier
                } else {
                    Modifier
                        .graphicsLayer { alpha = stageFraction().coerceIn(0f, 1f) }
                        .clearAndSetSemantics {}
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // An outlined 48 dp pill instead of the Material text field, whose 56 dp minimum height
        // made the launcher's last row taller than the Dock above it. The outline and the
        // transparent fill keep the field's original look; only its height is smaller. The whole
        // pill focuses the field, not just the text area.
        Surface(
            modifier = Modifier
                .weight(1f)
                .height(48.dp),
            shape = RoundedCornerShape(24.dp),
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(expanded) {
                        if (expanded) {
                            detectTapGestures { focusRequester.requestFocus() }
                        }
                    }
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.symbol_search),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = hintColor,
                )
                Spacer(Modifier.width(12.dp))
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
                    enabled = expanded,
                    singleLine = true,
                    textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.launcher_search_hint),
                                    style = textStyle,
                                    color = hintColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = { onQueryChange("") },
                        enabled = expanded,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_close),
                            contentDescription = stringResource(R.string.clear_search),
                        )
                    }
                }
            }
        }
        Box {
            FilledTonalIconButton(
                onClick = onMore,
                enabled = expanded,
                modifier = Modifier.size(48.dp),
                colors = remoteControlIconButtonColors(),
            ) {
                Icon(
                    painter = painterResource(R.drawable.symbol_more_vert),
                    contentDescription = stringResource(R.string.more_actions),
                )
            }
            moreMenu(moreExpanded && expanded)
        }
    }
}

/**
 * The window area. Both stages are laid out once at their own row count: the compact one in a
 * single row, the expanded one in two. Once the expanded stage is warm, the incoming strip has
 * already been composed and decoded, so the release only fades one over the other while the
 * container's height follows [stageFraction] in the layout phase without recomposing. The compact
 * strip is omitted once settled at expanded.
 */
@Composable
private fun WindowSection(
    windows: List<LauncherWindowInfo>,
    cardHeight: Dp,
    expanded: Boolean,
    stageFraction: () -> Float,
    warmExpanded: Boolean,
    iconLookup: BlobLookup<String>,
    thumbnailLookup: BlobLookup<Long>,
    enabled: Boolean,
    onShowWindow: (LauncherWindowInfo) -> Unit,
    onWindowLongPress: (LauncherWindowInfo) -> Unit,
) {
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
            if (!expanded) {
                WindowStrip(
                    rowsOfWindows = compactRows,
                    cardHeight = cardHeight,
                    iconLookup = iconLookup,
                    thumbnailLookup = thumbnailLookup,
                    enabled = enabled,
                    // Only the visible stage may take the finger: the hidden strip is still
                    // composed (so the release only fades), and an invisible sibling would
                    // otherwise win the hit test for horizontal drags and taps over the one below it.
                    active = compactInFront,
                    tagPrefix = "compact-window",
                    modifier = Modifier
                        .graphicsLayer { alpha = (1f - stageFraction()).coerceIn(0f, 1f) }
                        .zIndex(if (compactInFront) 1f else 0f)
                        .then(if (compactInFront) Modifier else Modifier.clearAndSetSemantics {}),
                    onShowWindow = onShowWindow,
                    onWindowLongPress = onWindowLongPress,
                )
            }
            WindowStrip(
                rowsOfWindows = expandedRows,
                cardHeight = cardHeight,
                iconLookup = iconLookup,
                thumbnailLookup = thumbnailLookup,
                enabled = enabled,
                active = !compactInFront,
                tagPrefix = "window",
                modifier = Modifier
                    .then(
                        if (!expanded) {
                            Modifier.graphicsLayer { alpha = stageFraction().coerceIn(0f, 1f) }
                        } else {
                            Modifier
                        },
                    )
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
                    painter = painterResource(R.drawable.symbol_info),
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
    iconLookup: BlobLookup<String>,
    thumbnailLookup: BlobLookup<Long>,
    enabled: Boolean,
    active: Boolean,
    tagPrefix: String,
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
    var scrollOffsetPx by remember { mutableFloatStateOf(0f) }
    val maxScrollPx = remember { mutableFloatStateOf(0f) }
    val scrollableState = rememberScrollableState { delta ->
        val previous = scrollOffsetPx
        val next = (previous - delta).coerceIn(0f, maxScrollPx.floatValue)
        scrollOffsetPx = next
        previous - next
    }
    SubcomposeLayout(
        modifier = modifier
            .fillMaxWidth()
            .height(stripHeight)
            .clipToBounds()
            // The stage that is faded out keeps its cards composed but takes no gestures, so a
            // horizontal swipe at level 1 scrolls the one-row strip the user can see.
            .then(
                if (active) {
                    Modifier.scrollable(
                        state = scrollableState,
                        orientation = Orientation.Horizontal,
                    )
                } else {
                    Modifier
                },
            ),
    ) { constraints ->
        val gapPx = WINDOW_COLUMN_GAP.roundToPx()
        val rowGapPx = WINDOW_ROW_GAP.roundToPx()
        val rowHeightPx = (cardHeight + WINDOW_INFO_HEIGHT).roundToPx()
        val prefetchPx = 120.dp.roundToPx()

        var maxRowWidthPx = 0
        for (row in rowsOfWindows) {
            var widthPx = 0
            for (i in row.indices) {
                if (i > 0) widthPx += gapPx
                widthPx += sizes.getValue(row[i].id).width.roundToPx()
            }
            if (widthPx > maxRowWidthPx) maxRowWidthPx = widthPx
        }
        val viewportWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else maxRowWidthPx
        val maxScroll = (maxRowWidthPx - viewportWidth).coerceAtLeast(0).toFloat()
        maxScrollPx.floatValue = maxScroll
        val offset = scrollOffsetPx.coerceIn(0f, maxScroll).roundToInt()
        val visibleStart = offset - prefetchPx
        val visibleEnd = offset + viewportWidth + prefetchPx

        val placements = ArrayList<Triple<Placeable, Int, Int>>()
        for (rowIndex in rowsOfWindows.indices) {
            val row = rowsOfWindows[rowIndex]
            val y = rowIndex * (rowHeightPx + rowGapPx)
            var x = 0
            for (window in row) {
                val size = sizes.getValue(window.id)
                val wPx = size.width.roundToPx()
                if (x + wPx >= visibleStart && x <= visibleEnd) {
                    val measurables = subcompose(window.id) {
                        WindowCard(
                            window = window,
                            size = size,
                            iconLookup = iconLookup,
                            thumbnailLookup = thumbnailLookup,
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
                    val cardConstraints = Constraints.fixed(wPx, rowHeightPx)
                    for (m in measurables) {
                        placements.add(Triple(m.measure(cardConstraints), x - offset, y))
                    }
                }
                x += wPx + gapPx
            }
        }
        layout(viewportWidth, stripHeight.roundToPx()) {
            for (item in placements) {
                item.first.placeRelative(item.second, item.third)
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
            // Quiet labels: the previews and icons are the subject of the launcher, not its
            // section names.
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (count != null) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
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
    iconLookup: BlobLookup<String>,
    thumbnailLookup: BlobLookup<Long>,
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
            KeyedAppAvatar(
                key = window.appPath,
                lookup = iconLookup,
                name = window.appName,
                size = 18.dp,
                contentDescription = null,
            )
            Spacer(Modifier.width(WINDOW_INFO_GAP))
            Text(
                text = window.appName,
                // Same size as the window title underneath, so the caption above and below the
                // preview form one quiet pair.
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(WINDOW_INFO_GAP))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(size.height)
                .clip(WindowPreviewShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .testTag("$tagPrefix-preview-${window.id}"),
            contentAlignment = Alignment.Center,
        ) {
            val targetPx = with(LocalDensity.current) { size.height.toPx() }.roundToInt()
            WindowPreview(
                window = window,
                targetPx = targetPx,
                thumbnailLookup = thumbnailLookup,
                iconLookup = iconLookup,
            )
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

@Composable
private fun WindowPreview(
    window: LauncherWindowInfo,
    targetPx: Int,
    thumbnailLookup: BlobLookup<Long>,
    iconLookup: BlobLookup<String>,
) {
    // Both strips ask for the same bucket and share one decode; reading the lookup here limits
    // thumbnail arrival recompositions to this preview box alone.
    val image = rememberBlobImage(thumbnailLookup[window.id], targetPx)
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = window.title,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    } else {
        KeyedAppAvatar(
            key = window.appPath,
            lookup = iconLookup,
            name = window.appName,
            size = 28.dp,
            contentDescription = null,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DockRow(
    apps: List<LauncherDockInfo>,
    iconLookup: BlobLookup<String>,
    enabled: Boolean,
    onClick: (LauncherDockInfo) -> Unit,
    onLongClick: (String) -> Unit,
) {
    // One step further from the sheet's surface, plus a hairline, so the Dock reads as its own
    // tray instead of blending into the launcher behind it. A skin may supply its own tray tint,
    // which then stands alone without the hairline.
    val skinTray = LocalLauncherDockColor.current
    Surface(
        modifier = Modifier.fillMaxWidth().height(DOCK_ROW_HEIGHT),
        shape = RoundedCornerShape(32.dp),
        color = skinTray ?: MaterialTheme.colorScheme.surfaceContainerHighest,
        border = if (skinTray == null) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        } else {
            null
        },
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
                    KeyedAppAvatar(
                        key = app.path,
                        lookup = iconLookup,
                        name = app.name,
                        size = 44.dp,
                        contentDescription = app.name,
                    )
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
    iconLookup: BlobLookup<String>,
    enabled: Boolean,
    labelStyle: TextStyle,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        KeyedAppAvatar(
            key = app.path,
            lookup = iconLookup,
            name = app.name,
            size = 56.dp,
            contentDescription = null,
        )
        BasicText(
            text = app.name,
            style = labelStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun KeyedAppAvatar(
    key: String?,
    lookup: BlobLookup<String>,
    name: String,
    size: Dp,
    contentDescription: String? = name,
) {
    AppAvatar(
        icon = key?.let(lookup::get),
        name = name,
        size = size,
        contentDescription = contentDescription,
    )
}

@Composable
internal fun AppAvatar(
    icon: ByteArray?,
    name: String,
    size: Dp,
    contentDescription: String? = name,
) {
    // One bucket for every icon use, so the Dock, a window card and the app grid share a decode
    // instead of asking for 18/28/44/48 dp variants of the same picture.
    val defaults = LocalAvatarDefaults.current
    val targetPx = defaults?.targetPx
        ?: with(LocalDensity.current) { ICON_TARGET_DP.dp.toPx() }.roundToInt()
    val imageState = rememberBlobImageState(icon, targetPx)
    AppAvatarCanvas(
        imageState = imageState,
        name = name,
        size = size,
        contentDescription = contentDescription,
        defaults = defaults,
    )
}

@Composable
private fun AppAvatarCanvas(
    imageState: State<ImageBitmap?>,
    name: String,
    size: Dp,
    contentDescription: String?,
    defaults: AvatarDefaults?,
) {
    // Always emit a single Spacer node whether the icon is decoded or still a placeholder. Reading
    // imageState.value inside graphicsLayer and drawWithCache updates in the draw/render phase
    // without replacing nodes, changing semantics, or breaking LazyVerticalGrid slot reuse.
    val bgColor = defaults?.bgColor ?: MaterialTheme.colorScheme.surfaceVariant
    val textColor = defaults?.textColor ?: MaterialTheme.colorScheme.onSurfaceVariant
    val textStyle = when {
        size >= 36.dp -> defaults?.titleMedium ?: MaterialTheme.typography.titleMedium
        size >= 24.dp -> defaults?.labelLarge ?: MaterialTheme.typography.labelLarge
        else -> defaults?.labelSmall ?: MaterialTheme.typography.labelSmall
    }
    val textMeasurer = defaults?.textMeasurer ?: rememberTextMeasurer(cacheSize = 16)
    val initial = remember(name) {
        name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    }
    val avatarShape: Shape = remember(size) { RoundedCornerShape(size * AVATAR_CORNER_RATIO) }
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    Spacer(
        modifier = Modifier
            .size(size)
            .then(semanticsModifier)
            .graphicsLayer {
                val hasImage = imageState.value != null
                clip = hasImage
                if (hasImage) shape = avatarShape
            }
            .drawWithCache {
                val cornerPx = this.size.minDimension * AVATAR_CORNER_RATIO
                val radius = CornerRadius(cornerPx, cornerPx)
                val image = imageState.value
                if (image != null) {
                    val scale = minOf(
                        this.size.width / image.width.coerceAtLeast(1),
                        this.size.height / image.height.coerceAtLeast(1),
                    )
                    val dstW = (image.width * scale).roundToInt().coerceAtLeast(1)
                    val dstH = (image.height * scale).roundToInt().coerceAtLeast(1)
                    val dstOffset = IntOffset(
                        x = ((this.size.width - dstW) / 2f).roundToInt(),
                        y = ((this.size.height - dstH) / 2f).roundToInt(),
                    )
                    val dstSize = IntSize(dstW, dstH)
                    onDrawBehind {
                        drawImage(
                            image = image,
                            dstOffset = dstOffset,
                            dstSize = dstSize,
                            filterQuality = FilterQuality.Medium,
                        )
                    }
                } else {
                    val measured = textMeasurer.measure(
                        text = initial,
                        style = textStyle.copy(color = textColor),
                    )
                    val textOffset = Offset(
                        x = (this.size.width - measured.size.width) / 2f,
                        y = (this.size.height - measured.size.height) / 2f,
                    )
                    onDrawBehind {
                        drawRoundRect(color = bgColor, cornerRadius = radius)
                        drawText(measured, topLeft = textOffset)
                    }
                }
            },
    )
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
                painter = painterResource(R.drawable.symbol_info),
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
                        painter = painterResource(R.drawable.symbol_keyboard_arrow_right),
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
