package app.pinnace.android.ui.remote

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items as rowItems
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
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
import app.pinnace.core.ffi.Controller

/**
 * The launcher the host sends after a session starts: its open windows, its Dock, and every app it
 * can open. The client draws this with Material 3 Expressive; the host supplies all content.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LauncherScreen(
    hostName: String,
    isController: Boolean,
    controller: Controller?,
    snapshot: LauncherSnapshot?,
    icons: Map<String, ByteArray>,
    thumbnails: Map<Long, ByteArray>,
    launching: Launching?,
    problem: LauncherProblem?,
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
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var windowActions by remember { mutableStateOf<LauncherWindowInfo?>(null) }
    var overflowOpen by remember { mutableStateOf(false) }
    // While a launch is in flight every item is disabled, so a second request cannot race it.
    val busy = launching != null
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = {
                    Column {
                        Text(
                            text = hostName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when {
                                isController -> stringResource(R.string.operating)
                                controller is Controller.Other ->
                                    stringResource(R.string.watching_hint)

                                else -> stringResource(R.string.watching)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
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
                        DropdownMenu(
                            expanded = overflowOpen,
                            onDismissRequest = { overflowOpen = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.remote_disconnect)) },
                                onClick = {
                                    overflowOpen = false
                                    onDisconnect()
                                },
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { insets ->
        Box(modifier = Modifier.fillMaxSize().padding(insets)) {
            if (snapshot == null) {
                LauncherLoading(problem = problem, onRetry = onRetry)
            } else {
                LauncherGrid(
                    snapshot = snapshot,
                    query = query,
                    onQueryChange = { query = it },
                    icons = icons,
                    thumbnails = thumbnails,
                    isController = isController,
                    problem = problem,
                    launching = launching,
                    onOpenApp = { app ->
                        if (isController && !busy) {
                            onOpenApp(app.path, app.name)
                        }
                    },
                    onShowWindow = { window ->
                        if (isController && !busy) onShowWindow(window)
                    },
                    onWindowLongPress = { windowActions = it },
                    onAppLongPress = onFetchDockMenu,
                    onRetry = onRetry,
                )
            }
        }
    }

    if (launching != null) {
        LaunchingOverlay(launching = launching)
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
private fun LauncherLoading(problem: LauncherProblem?, onRetry: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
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

@Composable
private fun LauncherGrid(
    snapshot: LauncherSnapshot,
    query: String,
    onQueryChange: (String) -> Unit,
    icons: Map<String, ByteArray>,
    thumbnails: Map<Long, ByteArray>,
    isController: Boolean,
    problem: LauncherProblem?,
    launching: Launching?,
    onOpenApp: (LauncherAppInfo) -> Unit,
    onShowWindow: (LauncherWindowInfo) -> Unit,
    onWindowLongPress: (LauncherWindowInfo) -> Unit,
    onAppLongPress: (String) -> Unit,
    onRetry: () -> Unit,
) {
    val filtered = remember(snapshot, query) { snapshot.filtered(query) }
    val itemsEnabled = isController && launching == null

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(88.dp),
            modifier = Modifier.fillMaxSize().widthIn(max = 1100.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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

            snapshot.notice?.let {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    NoticeCard(notice = it)
                }
            }

            if (snapshot.windows.isNotEmpty() || query.isBlank()) {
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
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 4.dp),
                        ) {
                            rowItems(filtered.windows, key = { it.id }) { window ->
                                WindowCard(
                                    window = window,
                                    thumbnail = thumbnails[window.id],
                                    icon = window.appPath?.let { icons[it] },
                                    enabled = itemsEnabled,
                                    onClick = { onShowWindow(window) },
                                    onLongClick = { onWindowLongPress(window) },
                                )
                            }
                        }
                    }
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
                        enabled = itemsEnabled,
                        onClick = { onOpenApp(LauncherAppInfo(it.path, it.name, it.name)) },
                        onLongClick = onAppLongPress,
                    )
                }
            }

            if (snapshot.apps.isNotEmpty() || query.isBlank()) {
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
                        enabled = itemsEnabled,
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
}

@Composable
private fun SectionHeader(title: String, count: Int? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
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
    thumbnail: ByteArray?,
    icon: ByteArray?,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val aspect = window.aspect?.takeIf { it.isFinite() }?.coerceIn(0.7f, 2.0f) ?: 1.6f
    val width = 260.dp
    val previewHeight = (width.value / aspect).coerceIn(140f, 210f).dp
    Card(
        modifier = Modifier
            .width(width)
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(previewHeight)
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
                AppAvatar(
                    icon = icon,
                    name = window.appName,
                    size = 44.dp,
                )
            }
        }
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                text = window.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = window.appName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            rowItems(apps, key = { it.path }) { app ->
                Column(
                    modifier = Modifier
                        .width(64.dp)
                        .combinedClickable(
                            enabled = enabled,
                            onClick = { onClick(app) },
                            onLongClick = { onLongClick(app.path) },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(modifier = Modifier.size(52.dp)) {
                        AppAvatar(icon = icons[app.path], name = app.name, size = 52.dp)
                        if (app.isRunning) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .offset(y = 5.dp)
                                    .size(5.dp)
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
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = app.name,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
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
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppAvatar(icon = icon, name = app.name, size = 56.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            text = app.name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.heightIn(min = 32.dp),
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
private fun LaunchingOverlay(launching: Launching) {
    val interaction = remember { MutableInteractionSource() }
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
private fun WindowActionsSheet(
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
private fun DockMenuSheet(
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
