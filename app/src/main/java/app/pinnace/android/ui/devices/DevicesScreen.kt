package app.pinnace.android.ui.devices

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.ui.remote.rememberBlobImage
import app.pinnace.android.connection.Addresses
import app.pinnace.android.connection.ConnectionDiagnostics
import app.pinnace.android.connection.LocalNetworkPermission
import app.pinnace.android.data.HostProfile
import java.text.DateFormat
import java.util.Date
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.launch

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
    var grid by remember { mutableStateOf(true) }
    var deleting by remember { mutableStateOf<HostProfile?>(null) }
    var pendingTest by remember { mutableStateOf<HostProfile?>(null) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    fun runTest(profile: HostProfile) {
        val address = profile.addresses.firstOrNull()
        if (address == null) {
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.test_no_address)) }
            return
        }
        scope.launch {
            val text = when (val probe = ConnectionDiagnostics.probeTcp(address)) {
                is ConnectionDiagnostics.Probe.Reachable ->
                    resources.getString(R.string.test_reachable, Addresses.display(address), probe.millis)

                is ConnectionDiagnostics.Probe.Refused ->
                    resources.getString(R.string.test_refused, Addresses.display(address))

                is ConnectionDiagnostics.Probe.TimedOut ->
                    resources.getString(R.string.test_timeout, Addresses.display(address))

                is ConnectionDiagnostics.Probe.Failed ->
                    resources.getString(R.string.test_failed, Addresses.display(address), probe.detail)
            }
            snackbar.showSnackbar(text)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val profile = pendingTest
        pendingTest = null
        when {
            granted && profile != null -> runTest(profile)
            !granted -> scope.launch {
                snackbar.showSnackbar(resources.getString(R.string.local_network_denied))
            }
        }
    }

    fun test(profile: HostProfile) {
        if (!LocalNetworkPermission.isGranted(context)) {
            pendingTest = profile
            permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            return
        }
        runTest(profile)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.devices_title)) },
                actions = {
                    TextButton(onClick = { grid = !grid }) {
                        Text(stringResource(if (grid) R.string.layout_list else R.string.layout_grid))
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
        if (grid) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(180.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(insets),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(hosts, key = { it.id }) { profile ->
                    HostCard(
                        profile = profile,
                        preview = previews[profile.id],
                        grid = true,
                        onClick = { onOpen(profile.id) },
                        onEdit = { onEdit(profile.id) },
                        onTest = { test(profile) },
                        onDelete = { deleting = profile },
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(insets),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(hosts, key = { it.id }) { profile ->
                    HostCard(
                        profile = profile,
                        preview = previews[profile.id],
                        grid = false,
                        onClick = { onOpen(profile.id) },
                        onEdit = { onEdit(profile.id) },
                        onTest = { test(profile) },
                        onDelete = { deleting = profile },
                    )
                }
            }
        }
    }

    deleting?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_title, profile.displayName)) },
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

@Composable
private fun HostCard(
    profile: HostProfile,
    preview: ByteArray?,
    grid: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HostPreview(
                bytes = preview,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (grid) Modifier.aspectRatio(1.6f) else Modifier.height(72.dp))
                    .clip(RoundedCornerShape(12.dp)),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = profile.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = if (grid) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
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
            Text(
                text = profile.addresses.joinToString("\n") { Addresses.display(it) },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (grid) 2 else 3,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(
                            color = if (profile.isPaired) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                            shape = CircleShape,
                        ),
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    text = stringResource(
                        if (profile.isPaired) R.string.status_paired else R.string.status_not_paired,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            profile.lastSeenEpochMs?.let { seen ->
                Text(
                    text = stringResource(
                        R.string.status_last_seen,
                        DateFormat.getDateTimeInstance().format(Date(seen)),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
