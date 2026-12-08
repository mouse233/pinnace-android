package app.pinnace.android.ui.remote

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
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

/**
 * The launcher the host sends after a session starts: its open windows, its Dock, and every app it
 * can open. The drawer lays this one layout out once at its open size; a lower detent simply shows
 * less of it. There is no second layout to switch to mid-drag, so the search text and the list it
 * filters survive every gesture.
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
    ExpandedLauncher(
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
    onMore: () -> Unit,
    moreExpanded: Boolean,
    moreMenu: @Composable (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(80.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            LauncherHeader(
                hostName = hostName,
                isController = isController,
                onTakeControl = onTakeControl,
                onStats = onStats,
                onMore = onMore,
                moreExpanded = moreExpanded,
                moreMenu = moreMenu,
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
            // A little air between the window cards and the Dock, on top of the grid's own gap.
            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.height(8.dp))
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
        // The same panel the remote bar's More button opens, anchored here so the official
        // DropdownMenu grows out of this button.
        Box {
            IconButton(onClick = onMore) {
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
 * The host's windows as a horizontally scrolling strip: one row in the compact stage, up to two
 * in the expanded one. Every card keeps its window's own width at [cardHeight], so a wide window
 * stays wide and a portrait one narrow. Rows are independent — only the gap between neighbours
 * inside a row is fixed — so cards never line up in strict columns.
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
    val rowsOfWindows = remember(windows, rows) { windowRows(windows, rows) }
    val sizes = remember(windows, cardHeight) {
        windows.associate {
            it.id to LauncherCardSize(launcherCardWidth(cardHeight, it.aspect), cardHeight)
        }
    }
    val stripHeight = remember(rowsOfWindows, cardHeight) {
        // Only as many rows as the windows actually fill, so two windows don't leave an empty
        // second row in the expanded stage.
        val usedRows = rowsOfWindows.size.coerceAtLeast(1)
        (cardHeight + WINDOW_INFO_HEIGHT) * usedRows + WINDOW_ROW_GAP * (usedRows - 1)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(stripHeight)
            .horizontalScroll(rememberScrollState()),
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
        // App icon and name, then the preview, then the window title. Every row has the same
        // fixed heights, so a long app name or title ellipsizes instead of resizing the card
        // or pushing its neighbours around.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(WINDOW_APP_NAME_HEIGHT)
                .testTag("window-app-${window.id}"),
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
                .testTag("window-preview-${window.id}"),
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
        Spacer(Modifier.height(WINDOW_INFO_GAP))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(WINDOW_TITLE_HEIGHT)
                .testTag("window-title-${window.id}"),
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
