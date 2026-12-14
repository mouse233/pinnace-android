package app.pinnace.android.ui.devices

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.connection.Addresses
import app.pinnace.android.connection.LocalNetworkPermission
import app.pinnace.android.connection.NearbyDiscovery
import app.pinnace.android.data.DiscoveredTailnetHost
import app.pinnace.android.ui.theme.pinnaceCardBackground
import app.pinnace.android.ui.theme.pinnaceNestedSurface
import app.pinnace.android.ui.theme.pinnacePageBackground
import app.pinnace.android.ui.theme.pinnaceTopAppBarColors
import app.pinnace.android.data.HostAddress
import app.pinnace.android.data.HostProfile
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The single entry point for nearby and Tailnet discovery, with manual entry always visible.
 *
 * Discovery is a collected flow, so leaving this screen cancels the collector and stops NSD in
 * [NearbyDiscovery]'s `awaitClose`; nothing keeps scanning in the background.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AddDeviceScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onConfigure: (NearbyDiscovery.Found) -> Unit,
    onOpenTailnetHost: (HostProfile) -> Unit,
    onManual: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val hosts by container.hosts.hosts.collectAsStateWithLifecycle(emptyList())
    val tailnet by container.tailnet.state.collectAsStateWithLifecycle()
    val tailnetPeers = remember(tailnet.signedIn, tailnet.peers) {
        if (!tailnet.signedIn) emptyList()
        else tailnet.peers
            .filter { it.isPinnace || it.os.equals("macos", ignoreCase = true) || it.os.equals("darwin", ignoreCase = true) }
            .distinctBy { it.ip }
    }
    var foundTailnet by remember(tailnetPeers) { mutableStateOf<List<DiscoveredTailnetHost>>(emptyList()) }
    var scanningTailnet by remember(tailnetPeers) { mutableStateOf(tailnetPeers.isNotEmpty()) }
    var openingTailnetHost by remember { mutableStateOf(false) }

    LaunchedEffect(tailnetPeers) {
        if (tailnetPeers.isEmpty()) return@LaunchedEffect
        try {
            container.probe.discoverTailnetHosts(tailnetPeers).collect { host ->
                if (foundTailnet.none { it.key == host.key }) foundTailnet = foundTailnet + host
            }
        } finally {
            scanningTailnet = false
        }
    }

    fun openTailnetHost(host: DiscoveredTailnetHost) {
        if (openingTailnetHost) return
        openingTailnetHost = true
        scope.launch {
            try {
                onOpenTailnetHost(container.hosts.saveDiscoveredTailnetHost(host))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                snackbar.showSnackbar(resources.getString(R.string.tailnet_save_failed))
            } finally {
                openingTailnetHost = false
            }
        }
    }

    var permissionGranted by remember { mutableStateOf(LocalNetworkPermission.isGranted(context)) }
    var scanGeneration by remember { mutableIntStateOf(0) }
    var found by remember { mutableStateOf<List<NearbyDiscovery.Found>>(emptyList()) }
    var scanFinished by remember { mutableStateOf(false) }
    var scanFailed by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionGranted = granted
        if (granted) scanGeneration++
    }

    // The page starts its own scan; the system prompt is the only thing the person may have to
    // answer first.
    LaunchedEffect(Unit) {
        if (!permissionGranted) permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }

    LaunchedEffect(scanGeneration, permissionGranted) {
        if (!permissionGranted) return@LaunchedEffect
        found = emptyList()
        scanFinished = false
        scanFailed = false
        val failed = AtomicBoolean(false)
        container.nearby.discover(onStartFailed = { failed.set(true) }).collect { results ->
            found = results
        }
        scanFailed = failed.get()
        scanFinished = true
    }

    // A device that is already saved is not offered again, and two services that resolve to the
    // same address collapse into one row.
    val visible = remember(found, hosts) {
        nearbyCandidates(
            found = found,
            known = hosts.flatMap { it.addresses }.map { it.host to it.port }.toSet(),
        )
    }
    val scanning = permissionGranted && !scanFinished

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = pinnacePageBackground(),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.add_device)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_arrow_back),
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                colors = pinnaceTopAppBarColors(),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { insets ->
        // The manual entry is fixed above the scrolling discovery list: it stays visible while
        // the phone scans, while the scan fails, and when nothing was found.
        Column(modifier = Modifier.fillMaxSize().padding(insets)) {
            AddManuallyItem(onClick = onManual)
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (tailnet.signedIn) {
                    item(key = "tailnet-header") {
                        DiscoverySectionHeader(stringResource(R.string.tailnet_devices), scanningTailnet)
                    }
                    items(foundTailnet, key = { "tailnet:${it.key}" }) { host ->
                        val saved = host.savedProfile(hosts)
                        val status = when {
                            saved?.isPaired == true -> stringResource(R.string.device_already_added)
                            saved != null -> stringResource(R.string.status_not_paired)
                            else -> null
                        }
                        DiscoveredDeviceRow(
                            name = saved?.deviceName ?: host.name,
                            address = host.ip,
                            icon = R.drawable.symbol_tailscale,
                            status = status,
                            onClick = { openTailnetHost(host) },
                        )
                    }
                    if (!scanningTailnet && foundTailnet.isEmpty()) {
                        item(key = "tailnet-empty") {
                            Text(
                                text = stringResource(R.string.tailnet_no_hosts),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                item(key = "nearby-header") {
                    DiscoverySectionHeader(stringResource(R.string.nearby_devices), scanning)
                }

                when {
                    !permissionGranted -> item(key = "nearby-permission") {
                        InfoCard(
                            title = stringResource(R.string.nearby_permission_title),
                            body = stringResource(R.string.nearby_permission_body),
                            action = stringResource(R.string.nearby_permission_action),
                            onAction = {
                                permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                            },
                        )
                    }

                    visible.isNotEmpty() -> {
                        items(visible, key = { "${it.host}:${it.port}" }) { foundHost ->
                            DiscoveredDeviceRow(
                                name = foundHost.name,
                                address = Addresses.display(HostAddress(foundHost.host, foundHost.port)),
                                onClick = { onConfigure(foundHost) },
                            )
                        }
                        if (scanning) {
                            item(key = "nearby-hint") {
                                Text(
                                    text = stringResource(R.string.nearby_key_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    scanning -> item(key = "nearby-searching") {
                        Text(
                            text = stringResource(R.string.nearby_searching),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }

                    scanFailed -> item(key = "nearby-failed") {
                        InfoCard(
                            title = stringResource(R.string.nearby_scan_failed_title),
                            body = stringResource(R.string.nearby_scan_failed_body),
                            action = stringResource(R.string.nearby_rescan),
                            onAction = { scanGeneration++ },
                        )
                    }

                    else -> item(key = "nearby-none") {
                        InfoCard(
                            title = stringResource(R.string.nearby_none_title),
                            body = stringResource(R.string.nearby_none_body),
                            action = stringResource(R.string.nearby_rescan),
                            onAction = { scanGeneration++ },
                        )
                    }
                }
            }
        }
    }
}

/**
 * The hosts this page may offer: what discovery found, minus addresses that are already saved and
 * minus repeated addresses (two advertised services may resolve to the same Mac). The first name
 * wins, which keeps the list stable across discovery updates.
 */
internal fun nearbyCandidates(
    found: List<NearbyDiscovery.Found>,
    known: Set<Pair<String, Int>>,
): List<NearbyDiscovery.Found> = found
    .filterNot { (it.host to it.port) in known }
    .distinctBy { it.host to it.port }

/**
 * The manual entry, pinned above the discovery list. It is a full-width rounded Surface wrapping
 * a native ListItem, so the whole row answers taps with the standard ripple and the Add icon sits
 * in a tonal circle instead of a floating button competing with the list.
 */
@Composable
private fun AddManuallyItem(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(16.dp),
        color = pinnaceCardBackground(),
    ) {
        ListItem(
            headlineContent = {
                Text(
                    text = stringResource(R.string.add_manually),
                    style = MaterialTheme.typography.titleMedium,
                )
            },
            supportingContent = { Text(stringResource(R.string.add_manually_body)) },
            leadingContent = {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(
                            MaterialTheme.colorScheme.secondaryContainer,
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.symbol_add),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            },
            trailingContent = {
                Icon(
                    painter = painterResource(R.drawable.symbol_keyboard_arrow_right_mirrored),
                    contentDescription = null,
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiscoverySectionHeader(title: String, scanning: Boolean) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (scanning) {
            LoadingIndicator(modifier = Modifier.size(28.dp), color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun DiscoveredDeviceRow(
    name: String,
    address: String,
    onClick: () -> Unit,
    icon: Int = R.drawable.symbol_computer,
    status: String? = null,
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = pinnaceCardBackground(),
        ),
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        pinnaceNestedSurface(),
                        RoundedCornerShape(14.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = address,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (status != null) {
                Text(
                    text = status,
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Icon(
                painter = painterResource(R.drawable.symbol_keyboard_arrow_right_mirrored),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A non-blocking explanation with one action, used for permission, failure and empty states. */
@Composable
private fun InfoCard(
    title: String,
    body: String,
    action: String,
    onAction: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = pinnaceCardBackground(),
        ),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            FilledTonalButton(onClick = onAction) {
                Text(action)
            }
        }
    }
}
