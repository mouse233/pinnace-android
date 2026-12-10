package app.pinnace.android.ui.devices

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.ui.remote.pathLabel
import app.pinnace.android.ui.remote.rememberBlobImage
import app.pinnace.android.connection.Addresses
import app.pinnace.android.connection.HostReachability
import app.pinnace.android.connection.LocalNetworkPermission
import app.pinnace.android.connection.NearbyDiscovery
import app.pinnace.android.data.HostAddress
import app.pinnace.android.data.HostProfile
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesScreen(
    container: AppContainer,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
    onEdit: (String) -> Unit,
    onSettings: () -> Unit,
) {
    val hosts by container.hosts.hosts.collectAsState(emptyList())
    val previews by container.previews.previews.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val context = LocalContext.current
    var grid by rememberSaveable { mutableStateOf(true) }
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    var deleting by remember { mutableStateOf<HostProfile?>(null) }
    var pendingTest by remember { mutableStateOf<HostProfile?>(null) }
    var pendingNearby by remember { mutableStateOf(false) }
    var nearbyOpen by remember { mutableStateOf(false) }
    var statuses by remember { mutableStateOf<Map<String, HostReachability>>(emptyMap()) }
    var statusTick by remember { mutableStateOf(0) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    fun runTest(profile: HostProfile) {
        if (profile.connectionMode == app.pinnace.android.data.ConnectionMode.Direct &&
            profile.addresses.isEmpty()
        ) {
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.test_no_address)) }
            return
        }
        scope.launch {
            val text = when (val probe = container.probe.probe(profile)) {
                is HostReachability.Online -> resources.getString(
                    R.string.test_online,
                    probe.label
                        ?: probe.kind?.let(::pathLabel)
                        ?: resources.getString(R.string.status_online),
                    probe.millis,
                )

                is HostReachability.Reachable -> resources.getString(
                    R.string.test_reachable_unpaired,
                    probe.label,
                    probe.millis,
                )

                is HostReachability.Refused -> resources.getString(
                    R.string.test_refused,
                    probe.label ?: profile.displayName,
                )

                is HostReachability.TimedOut -> resources.getString(
                    R.string.test_timeout,
                    probe.label ?: profile.displayName,
                )

                HostReachability.IdentityChanged ->
                    resources.getString(R.string.test_identity_changed)

                HostReachability.Unreachable ->
                    resources.getString(R.string.test_unreachable)

                is HostReachability.Failed ->
                    resources.getString(R.string.test_probe_failed, probe.detail)

                HostReachability.Checking, HostReachability.Unknown ->
                    resources.getString(R.string.test_probe_failed, "unexpected state")
            }
            snackbar.showSnackbar(text)
        }
    }

    // Only foreground visits probe, as the whitepaper requires: on entry and on every resume
    // (including returning from a session), never in the background.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) statusTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(hosts, statusTick) {
        if (hosts.isEmpty()) {
            statuses = emptyMap()
            return@LaunchedEffect
        }
        val canReachLan = LocalNetworkPermission.isGranted(context)
        statuses = hosts.associate { profile ->
            val blocked = !canReachLan &&
                profile.connectionMode == app.pinnace.android.data.ConnectionMode.Direct
            profile.id to if (blocked) HostReachability.Unknown else HostReachability.Checking
        }
        val results = coroutineScope {
            hosts.map { profile ->
                async {
                    // A cold WireGuard handshake may need longer than a LAN one;
                    // the timeout must not mark a reachable host offline.
                    val budget = if (
                        profile.connectionMode == app.pinnace.android.data.ConnectionMode.WireGuard
                    ) {
                        12_000L
                    } else {
                        // HostProbe's authenticated connect includes the TCP
                        // fallback window; keep the outer guard above it.
                        8_000L
                    }
                    profile.id to withTimeoutOrNull(budget) {
                        container.probe.probe(profile)
                    }
                }
            }.awaitAll()
        }
        statuses = results.mapNotNull { (id, result) -> result?.let { id to it } }.toMap()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val profile = pendingTest
        val wantsNearby = pendingNearby
        pendingTest = null
        pendingNearby = false
        when {
            granted && profile != null -> runTest(profile)
            granted && wantsNearby -> nearbyOpen = true
            !granted -> scope.launch {
                snackbar.showSnackbar(resources.getString(R.string.local_network_denied))
            }
        }
    }

    fun test(profile: HostProfile) {
        if (profile.connectionMode == app.pinnace.android.data.ConnectionMode.Direct &&
            !LocalNetworkPermission.isGranted(context)
        ) {
            pendingTest = profile
            permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            return
        }
        runTest(profile)
    }

    fun findNearby() {
        if (!LocalNetworkPermission.isGranted(context)) {
            pendingNearby = true
            permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            return
        }
        nearbyOpen = true
    }

    fun addFound(found: NearbyDiscovery.Found) {
        nearbyOpen = false
        val existing = hosts.firstOrNull { profile ->
            profile.addresses.any { it.host == found.host && it.port == found.port }
        }
        if (existing != null) {
            onOpen(existing.id)
            return
        }
        scope.launch {
            val added = container.hosts.add(
                name = found.name,
                addresses = listOf(HostAddress(found.host, found.port)),
            )
            snackbar.showSnackbar(resources.getString(R.string.nearby_added, added.displayName))
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.devices_title)) },
                actions = {
                    IconButton(onClick = { findNearby() }) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = stringResource(R.string.nearby_hosts),
                        )
                    }
                    // The icon shows the layout the tap switches to, not the one on screen.
                    IconButton(onClick = { grid = !grid }) {
                        Icon(
                            imageVector = if (grid) {
                                Icons.AutoMirrored.Filled.ViewList
                            } else {
                                Icons.Default.GridView
                            },
                            contentDescription = stringResource(
                                if (grid) R.string.switch_to_list else R.string.switch_to_grid,
                            ),
                        )
                    }
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                },
                scrollBehavior = scroll,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                icon = {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = stringResource(R.string.add_device),
                    )
                },
                text = { Text(stringResource(R.string.add_device)) },
            )
        },
    ) { insets ->
        if (hosts.isEmpty()) {
            EmptyDevices(Modifier.padding(insets), onAdd)
            return@Scaffold
        }
        val motion = MaterialTheme.motionScheme
        AnimatedContent(
            targetState = grid,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                fadeIn(animationSpec = motion.defaultEffectsSpec())
                    .togetherWith(fadeOut(animationSpec = motion.fastEffectsSpec()))
            },
            label = "devices-layout",
        ) { isGrid ->
            if (isGrid) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(150.dp),
                    state = gridState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(insets),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(hosts, key = { it.id }) { profile ->
                        GridHostCard(
                            profile = profile,
                            preview = previews[profile.id],
                            status = statuses[profile.id],
                            onClick = { onOpen(profile.id) },
                            onEdit = { onEdit(profile.id) },
                            onTest = { test(profile) },
                            onDelete = { deleting = profile },
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(insets),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(hosts, key = { it.id }) { profile ->
                        ListHostCard(
                            profile = profile,
                            preview = previews[profile.id],
                            status = statuses[profile.id],
                            onClick = { onOpen(profile.id) },
                            onEdit = { onEdit(profile.id) },
                            onTest = { test(profile) },
                            onDelete = { deleting = profile },
                        )
                    }
                }
            }
        }
    }

    if (nearbyOpen) {
        NearbyHostsSheet(
            discovery = container.nearby,
            onAdd = ::addFound,
            onDismiss = { nearbyOpen = false },
        )
    }

    deleting?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_title, profile.deviceName)) },
            text = { Text(stringResource(R.string.delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch {
                        container.hosts.delete(profile.id)
                        container.previews.remove(profile.id)
                        container.credentials.delete(profile.id)
                    }
                }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun EmptyDevices(modifier: Modifier, onAdd: () -> Unit) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.devices_empty_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.devices_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onAdd) { Text(stringResource(R.string.add_first_device)) }
    }
}

/**
 * The last screen the host sent with `fetchPreview`, or a neutral placeholder. The picture is kept
 * only in memory by [app.pinnace.android.data.PreviewCache], so it never survives the process.
 */
@Composable
private fun HostPreview(bytes: ByteArray?, modifier: Modifier = Modifier) {
    val image = rememberBlobImage(bytes)
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Icon(
                Icons.Default.Computer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.size(40.dp),
            )
        }
    }
}

/** A portrait card: preview on top, then the name and status beside the overflow menu. */
@Composable
private fun GridHostCard(
    profile: HostProfile,
    preview: ByteArray?,
    status: HostReachability?,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HostPreview(
                bytes = preview,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.6f)
                    .clip(MaterialTheme.shapes.medium),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = profile.deviceName,
                        // Smaller than a section title, but still at least the size of the
                        // online-status line beside it, so long Mac names fit.
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    HostStatus(status)
                }
                HostMenu(onEdit = onEdit, onTest = onTest, onDelete = onDelete)
            }
        }
    }
}

/** A horizontal card: preview at the left, name, status and address in the middle, menu at the end. */
@Composable
private fun ListHostCard(
    profile: HostProfile,
    preview: ByteArray?,
    status: HostReachability?,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HostPreview(
                bytes = preview,
                modifier = Modifier
                    .fillMaxWidth(0.38f)
                    .aspectRatio(1.6f)
                    .clip(MaterialTheme.shapes.medium),
            )
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = profile.deviceName,
                    // Same size as the grid card's name: above the status line's body text,
                    // below a section title.
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                HostStatus(status, style = MaterialTheme.typography.bodyMedium)
                profile.addresses.firstOrNull()?.let { address ->
                    Text(
                        text = address.host,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HostMenu(onEdit = onEdit, onTest = onTest, onDelete = onDelete)
        }
    }
}

@Composable
private fun HostMenu(
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) {
            Icon(
                Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.more_actions),
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_edit)) },
                onClick = { menu = false; onEdit() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_test)) },
                onClick = { menu = false; onTest() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_delete)) },
                onClick = { menu = false; onDelete() },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NearbyHostsSheet(
    discovery: NearbyDiscovery,
    onAdd: (NearbyDiscovery.Found) -> Unit,
    onDismiss: () -> Unit,
) {
    val flow = remember(discovery) { discovery.discover() }
    val results by flow.collectAsState(initial = emptyList())
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.nearby_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.nearby_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (results.isEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 16.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(12.dp))
                    Text(
                        text = stringResource(R.string.nearby_searching),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(results, key = { it.serviceName }) { found ->
                        ListItem(
                            headlineContent = { Text(found.name) },
                            supportingContent = {
                                Text(
                                    Addresses.display(HostAddress(found.host, found.port)),
                                )
                            },
                            trailingContent = {
                                TextButton(onClick = { onAdd(found) }) {
                                    Text(stringResource(R.string.nearby_add))
                                }
                            },
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.nearby_key_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The single status marker on a device card. Pairing, transport and latency stay in the device
 * details, so one dot and one label describe the host's current reachability.
 */
@Composable
private fun HostStatus(
    status: HostReachability?,
    style: TextStyle = MaterialTheme.typography.bodySmall,
) {
    val label: String
    val color: Color
    when (status) {
        null, HostReachability.Unknown -> {
            label = stringResource(R.string.status_unknown)
            color = MaterialTheme.colorScheme.outline
        }

        HostReachability.Checking -> {
            label = stringResource(R.string.status_checking)
            color = MaterialTheme.colorScheme.outline
        }

        is HostReachability.Online, is HostReachability.Reachable -> {
            label = stringResource(R.string.status_online)
            color = MaterialTheme.colorScheme.primary
        }

        HostReachability.Unreachable,
        is HostReachability.Refused,
        is HostReachability.TimedOut -> {
            label = stringResource(R.string.status_offline)
            color = MaterialTheme.colorScheme.error
        }

        HostReachability.IdentityChanged -> {
            label = stringResource(R.string.status_identity_changed)
            color = MaterialTheme.colorScheme.error
        }

        is HostReachability.Failed -> {
            label = stringResource(R.string.status_check_failed)
            color = MaterialTheme.colorScheme.error
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, CircleShape),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = style,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
