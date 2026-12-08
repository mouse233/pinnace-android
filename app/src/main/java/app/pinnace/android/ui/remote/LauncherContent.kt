package app.pinnace.android.ui.remote

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.itemsIndexed as rowItemsIndexed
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pinnace.android.R
import app.pinnace.android.session.DockMenuInfo
import app.pinnace.android.session.Launching
import app.pinnace.android.session.LauncherAppInfo
import app.pinnace.android.session.LauncherDockInfo
import app.pinnace.android.session.LauncherNotice
import app.pinnace.android.session.LauncherProblem
import app.pinnace.android.session.LauncherSnapshot
import app.pinnace.android.session.LauncherWindowInfo
import app.pinnace.android.session.MenuItemInfo
import app.pinnace.android.session.filtered
import kotlin.math.sqrt

/** The three states the launcher drawer moves between. */
internal enum class LauncherStage { Compact, Expanded }

private const val DefaultWindowAspect = 1.6f
private const val MinWindowAspect = 0.5f
private const val MaxWindowAspect = 2.2f

/**
 * The height of one window card. It is derived from the drawer's width so the cards keep a
 * readable size from a small phone to a tablet: roughly a third of the width, never under 148 dp.
 */
internal fun launcherCardHeight(width: Dp): Dp = (width * 0.34f).coerceIn(148.dp, 220.dp)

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

/** How much shorter the widest window may be than [launcherCardHeight]'s card. */
private const val MinStaggeredHeightFactor = 0.78f

/** How much taller a portrait window may be than [launcherCardHeight]'s card. */
private const val MaxStaggeredHeightFactor = 1.16f

/**
 * The size of a window's card. The compact stage keeps one height for every card; the expanded
 * stage gives each card its window's shape at a similar area, so a wide window is short and wide
 * and a portrait one is tall and narrow. That is what lets the columns end at different heights
 * instead of every window being forced into the same rectangle.
 */
internal fun launcherCardSize(
    cardHeight: Dp,
    aspect: Float?,
    staggered: Boolean,
): LauncherCardSize {
    if (!staggered) {
        return LauncherCardSize(launcherCardWidth(cardHeight, aspect), cardHeight)
    }
    val ratio = (aspect?.takeIf { it.isFinite() && it > 0f } ?: DefaultWindowAspect)
        .coerceIn(MinWindowAspect, MaxWindowAspect)
    val height = cardHeight * sqrt(DefaultWindowAspect / ratio)
        .coerceIn(MinStaggeredHeightFactor, MaxStaggeredHeightFactor)
    return LauncherCardSize(height * ratio, height)
}

/**
 * Packs the windows into two columns in list order, each going to the shorter column so far. No
 * column is filled in pairs first, so the windows keep their order and the columns do not line up
 * at the same heights.
 */
internal fun staggeredWindowColumns(
    windows: List<LauncherWindowInfo>,
    cardHeight: Dp,
    gap: Dp = 8.dp,
    captionHeight: Dp = 0.dp,
): List<List<LauncherWindowInfo>> {
    if (windows.isEmpty()) return emptyList()
    val columns: List<MutableList<LauncherWindowInfo>> =
        listOf(mutableListOf(), mutableListOf())
    val heights = mutableListOf(0.dp, 0.dp)
    windows.forEach { window ->
        val target = if (heights[0] <= heights[1]) 0 else 1
        val size = launcherCardSize(cardHeight, window.aspect, staggered = true)
        columns[target].add(window)
        heights[target] = heights[target] + size.height + captionHeight +
            (if (columns[target].size > 1) gap else 0.dp)
    }
    return columns.filter { it.isNotEmpty() }
}

/** The app name and window title under each preview, outside the card's frame. */
internal val WINDOW_CAPTION_HEIGHT = 40.dp

/** Height of the compact drawer's content, without the drag handle or the navigation bar. */
internal fun launcherCompactContentHeight(cardHeight: Dp): Dp =
    cardHeight + WINDOW_CAPTION_HEIGHT + COMPACT_CHROME

/** Height of the compact drawer including its drag handle and the bottom inset. */
internal fun launcherCompactHeight(cardHeight: Dp, bottomInset: Dp = 0.dp): Dp =
    launcherCompactContentHeight(cardHeight) + DRAG_HANDLE_HEIGHT + bottomInset

internal val DRAG_HANDLE_HEIGHT = 30.dp

// Section headers, the Dock row and the padding around them.
private val COMPACT_CHROME = 160.dp

/**
 * The launcher the host sends after a session starts: its open windows, its Dock, and every app it
 * can open. The host supplies all content; the drawer draws the compact stage (one row of windows
 * and the Dock) and the expanded stage (two rows, the Dock, search and every app).
 *
 * The two stages share this composable, so opening the drawer never loses the search text or the
 * list it is filtering.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun LauncherContent(
    stage: LauncherStage,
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
    onOpenApp: (LauncherAppInfo) -> Unit,
    onShowWindow: (LauncherWindowInfo) -> Unit,
    onWindowLongPress: (LauncherWindowInfo) -> Unit,
    onAppLongPress: (String) -> Unit,
    onRetry: () -> Unit,
    onTakeControl: () -> Unit,
    onStats: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (snapshot == null) {
        LauncherLoading(problem = problem, onRetry = onRetry, modifier = modifier)
        return
    }
    val filtered = remember(snapshot, query) { snapshot.filtered(query) }
    val itemsEnabled = isController && !isBusy
    when (stage) {
        LauncherStage.Compact -> CompactLauncher(
            filtered = filtered,
            query = query,
            cardHeight = cardHeight,
            icons = icons,
            thumbnails = thumbnails,
            problem = problem,
            enabled = itemsEnabled,
            onOpenApp = { onOpenApp(it) },
            onShowWindow = onShowWindow,
            onWindowLongPress = onWindowLongPress,
            onAppLongPress = onAppLongPress,
            onRetry = onRetry,
            modifier = modifier,
        )

        LauncherStage.Expanded -> ExpandedLauncher(
            filtered = filtered,
            query = query,
            onQueryChange = onQueryChange,
            hostName = hostName,
            isController = isController,
            cardHeight = cardHeight,
            icons = icons,
            thumbnails = thumbnails,
            problem = problem,
            enabled = itemsEnabled,
            onOpenApp = onOpenApp,
            onShowWindow = onShowWindow,
            onWindowLongPress = onWindowLongPress,
            onAppLongPress = onAppLongPress,
            onRetry = onRetry,
            onTakeControl = onTakeControl,
            onStats = onStats,
            onDisconnect = onDisconnect,
            modifier = modifier,
        )
    }
}

@Composable
private fun CompactLauncher(
    filtered: LauncherSnapshot,
    query: String,
    cardHeight: Dp,
    icons: Map<String, ByteArray>,
    thumbnails: Map<Long, ByteArray>,
    problem: LauncherProblem?,
    enabled: Boolean,
    onOpenApp: (LauncherAppInfo) -> Unit,
    onShowWindow: (LauncherWindowInfo) -> Unit,
    onWindowLongPress: (LauncherWindowInfo) -> Unit,
    onAppLongPress: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        problem?.takeIf { it != LauncherProblem.UNAVAILABLE }?.let {
            ProblemBanner(problem = it, onRetry = onRetry)
            Spacer(Modifier.height(6.dp))
        }
        SectionHeader(
            title = stringResource(R.string.launcher_windows),
            count = filtered.windows.size,
        )
        if (filtered.windows.isEmpty()) {
            EmptyHint(stringResource(R.string.launcher_no_windows))
        } else {
            // The row takes whatever the sheet has left, up to the size the drawer was sized for,
            // so a problem banner above it never pushes the Dock out of the sheet.
            BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
                WindowStrip(
                    windows = filtered.windows,
                    rows = 1,
                    // The strip also shows the caption under each preview.
                    cardHeight = (maxHeight - WINDOW_CAPTION_HEIGHT)
                        .coerceIn(0.dp, cardHeight),
                    icons = icons,
                    thumbnails = thumbnails,
                    enabled = enabled,
                    onShowWindow = onShowWindow,
                    onWindowLongPress = onWindowLongPress,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        SectionHeader(title = stringResource(R.string.launcher_dock))
        DockRow(
            apps = filtered.dock,
            icons = icons,
            enabled = enabled,
            onClick = { onOpenApp(LauncherAppInfo(it.path, it.name, it.name)) },
            onLongClick = onAppLongPress,
        )
        if (filtered.windows.isEmpty() && query.isNotBlank()) {
            EmptyHint(stringResource(R.string.launcher_no_matches))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExpandedLauncher(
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
    onOpenApp: (LauncherAppInfo) -> Unit,
    onShowWindow: (LauncherWindowInfo) -> Unit,
    onWindowLongPress: (LauncherWindowInfo) -> Unit,
    onAppLongPress: (String) -> Unit,
    onRetry: () -> Unit,
    onTakeControl: () -> Unit,
    onStats: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(80.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            LauncherHeader(
                hostName = hostName,
                isController = isController,
                onTakeControl = onTakeControl,
                onStats = onStats,
                onDisconnect = onDisconnect,
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.launcher_search_hint)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { onQueryChange("") }) {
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
        }

        problem?.takeIf { it != LauncherProblem.UNAVAILABLE }?.let {
            item(span = { GridItemSpan(maxLineSpan) }) {
                ProblemBanner(problem = it, onRetry = onRetry)
            }
        }

        filtered.notice?.let {
            item(span = { GridItemSpan(maxLineSpan) }) {
                NoticeCard(notice = it)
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
                    windows = filtered.windows,
                    rows = 2,
                    cardHeight = cardHeight,
                    icons = icons,
                    thumbnails = thumbnails,
                    enabled = enabled,
                    onShowWindow = onShowWindow,
                    onWindowLongPress = onWindowLongPress,
                )
            }
        }

        if (filtered.dock.isNotEmpty()) {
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

        if (filtered.apps.isNotEmpty() || query.isBlank()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionHeader(
                    title = stringResource(R.string.launcher_all_apps),
                    count = filtered.apps.size,
                )
            }
            gridItems(filtered.apps, key = { it.path }) { app ->
                AppTile(
                    app = app,
                    icon = icons[app.path],
                    enabled = enabled,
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

@Composable
private fun LauncherHeader(
    hostName: String,
    isController: Boolean,
    onTakeControl: () -> Unit,
    onStats: () -> Unit,
    onDisconnect: () -> Unit,
) {
    var overflowOpen by remember { mutableStateOf(false) }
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
            IconButton(onClick = onTakeControl) {
                Icon(
                    Icons.Default.TouchApp,
                    contentDescription = stringResource(R.string.take_control),
                )
            }
        }
        IconButton(onClick = onStats) {
            Icon(
                Icons.Default.Info,
                contentDescription = stringResource(R.string.show_stats),
            )
        }
        Box {
            IconButton(onClick = { overflowOpen = true }) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.more_actions),
                )
            }
            DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.remote_disconnect)) },
                    onClick = {
                        overflowOpen = false
                        onDisconnect()
                    },
                )
            }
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
 * The host's windows as a horizontally scrolling strip. The compact stage keeps one row at a
 * single height. The expanded stage gives each card its window's shape and packs the cards into
 * two columns by the shorter one, with alternate columns starting a little lower, so a wide
 * window and a portrait one differ in size and the strip ends at uneven heights rather than in a
 * rigid grid.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WindowStrip(
    windows: List<LauncherWindowInfo>,
    rows: Int,
    cardHeight: Dp,
    icons: Map<String, ByteArray>,
    thumbnails: Map<Long, ByteArray>,
    enabled: Boolean,
    onShowWindow: (LauncherWindowInfo) -> Unit,
    onWindowLongPress: (LauncherWindowInfo) -> Unit,
) {
    val gap = 8.dp
    val staggered = rows > 1
    val columns = remember(windows, rows, cardHeight) {
        if (staggered) {
            staggeredWindowColumns(windows, cardHeight, gap, WINDOW_CAPTION_HEIGHT)
        } else {
            windows.map { listOf(it) }
        }
    }
    val sizes = remember(windows, cardHeight, staggered) {
        windows.associate { it.id to launcherCardSize(cardHeight, it.aspect, staggered) }
    }
    val stripHeight = remember(columns, sizes, gap, staggered) {
        if (!staggered) {
            cardHeight + WINDOW_CAPTION_HEIGHT
        } else {
            val tallest = columns.maxOfOrNull { column ->
                column.fold(0.dp) { sum, window ->
                    sum + sizes.getValue(window.id).height + WINDOW_CAPTION_HEIGHT
                } + gap * (column.size - 1).coerceAtLeast(0).toFloat()
            } ?: cardHeight
            // The extra gap is the alternate columns' lower start.
            tallest + gap
        }
    }
    LazyRow(
        modifier = Modifier.fillMaxWidth().height(stripHeight),
        horizontalArrangement = Arrangement.spacedBy(gap),
        contentPadding = PaddingValues(end = 4.dp),
    ) {
        rowItemsIndexed(columns, key = { _, column -> column.first().id }) { index, column ->
            val widest = column.maxOf { window -> sizes.getValue(window.id).width }
            Column(
                modifier = Modifier
                    .width(widest)
                    .fillMaxHeight()
                    .padding(top = if (staggered && index % 2 == 1) gap else 0.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                column.forEach { window ->
                    val size = sizes.getValue(window.id)
                    WindowCard(
                        window = window,
                        size = size,
                        thumbnail = thumbnails[window.id],
                        icon = window.appPath?.let { icons[it] },
                        enabled = enabled,
                        onClick = { onShowWindow(window) },
                        onLongClick = { onWindowLongPress(window) },
                        modifier = Modifier
                            .width(size.width)
                            .testTag("window-${window.id}"),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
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
        Card(
            modifier = Modifier.fillMaxWidth().height(size.height),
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
                val image = rememberBlobImage(thumbnail)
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(WINDOW_CAPTION_HEIGHT)
                .padding(top = 4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppAvatar(icon = icon, name = window.appName, size = 12.dp)
                Spacer(Modifier.width(4.dp))
                Text(
                    text = window.appName,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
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
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
    val image = rememberBlobImage(icon)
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

@Composable
internal fun LaunchingOverlay(launching: Launching) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            // Consume every tap so the items under the scrim cannot start a second launch.
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {},
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            tonalElevation = 6.dp,
            shadowElevation = 8.dp,
            modifier = Modifier.padding(24.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                Text(
                    text = if (launching.awaitingWindow) {
                        stringResource(R.string.launcher_waiting_window, launching.appName)
                    } else {
                        stringResource(R.string.launcher_opening, launching.appName)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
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
    LauncherProblem.CLOSE_FAILED -> stringResource(R.string.launcher_close_failed)
}
