package app.pinnace.android.ui.devices

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.ui.protocolVersionText
import app.pinnace.android.ui.remote.pathLabel
import app.pinnace.android.ui.remote.rememberBlobImage
import app.pinnace.android.ui.theme.pinnaceCardBackground
import app.pinnace.android.ui.theme.pinnaceNestedSurface
import app.pinnace.android.ui.theme.pinnacePageBackground
import app.pinnace.android.ui.theme.pinnaceTopAppBarColors
import app.pinnace.android.connection.HostReachability
import app.pinnace.android.connection.LocalNetworkPermission
import app.pinnace.android.data.HostProfile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DevicesScreen(
    container: AppContainer,
    onAdd: () -> Unit,
    onOpen: (String, String) -> Unit,
    onEdit: (String) -> Unit,
    onSettings: () -> Unit,
) {
    val hosts by container.hosts.hosts.collectAsStateWithLifecycle(emptyList())
    val previews by container.previews.previews.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val context = LocalContext.current
    var grid by rememberSaveable { mutableStateOf(true) }
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    var deleting by remember { mutableStateOf<HostProfile?>(null) }
    var pendingTest by remember { mutableStateOf<HostProfile?>(null) }
    // Reachability outlives this composition so a return to the list can keep showing the last
    // result while the new foreground probe runs, instead of flashing "Checking…".
    val statusModel: DevicesStatusViewModel = viewModel()
    val statuses = statusModel.statuses
    var statusTick by remember { mutableStateOf(0) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    fun runTest(profile: HostProfile) {
        if (!profile.usesWireGuardOnly &&
            profile.addresses.isEmpty() &&
            profile.wireGuard == null &&
            profile.tailnetIp == null &&
            profile.cloudflareTargetKey == null &&
            profile.hostKey == null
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

                is HostReachability.VersionMismatch ->
                    protocolVersionText(resources, probe.peer, probe.own)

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
            statusModel.clear()
            return@LaunchedEffect
        }
        val canReachLan = LocalNetworkPermission.isGranted(context)
        val tailnetSignedIn = container.tailnet.state.value.signedIn
        val plans = hosts.map { profile ->
            val hasWireGuard = profile.wireGuard != null
            val tailscaleEligible = !profile.usesWireGuardOnly &&
                tailnetSignedIn &&
                (profile.hostKey != null || profile.tailnetIp != null)
            val directEligible = !profile.usesWireGuardOnly &&
                profile.addresses.isNotEmpty() &&
                canReachLan
            // Foreground list never polls Cloudflare D1; only Direct/WireGuard/Tailscale run.
            ProbePlan(
                profile = profile,
                eligible = directEligible || hasWireGuard || tailscaleEligible,
                // A cold WireGuard or Tailscale handshake may need longer than a LAN one;
                // the timeout must not mark a reachable host offline.
                slowRoute = hasWireGuard || tailscaleEligible,
            )
        }
        statusModel.beginProbe(
            present = plans.mapTo(mutableSetOf()) { it.profile.id },
            probed = plans.filter { it.eligible }.mapTo(mutableSetOf()) { it.profile.id },
        )
        val results = coroutineScope {
            plans.mapNotNull { plan ->
                if (!plan.eligible) return@mapNotNull null
                async {
                    val budget = if (plan.slowRoute) 15_000L else 8_000L
                    plan.profile.id to withTimeoutOrNull(budget) {
                        container.probe.probe(plan.profile, allowCloudflare = false)
                    }
                }
            }.awaitAll()
        }
        statusModel.publish(
            present = plans.mapTo(mutableSetOf()) { it.profile.id },
            results = results.mapNotNull { (id, result) -> result?.let { id to it } }.toMap(),
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val profile = pendingTest
        pendingTest = null
        if (granted && profile != null) {
            runTest(profile)
        } else if (!granted) {
            scope.launch {
                snackbar.showSnackbar(resources.getString(R.string.local_network_denied))
            }
        }
    }

    fun test(profile: HostProfile) {
        if (!profile.usesWireGuardOnly &&
            profile.addresses.isNotEmpty() &&
            profile.wireGuard == null &&
            profile.tailnetIp == null &&
            profile.cloudflareTargetKey == null &&
            profile.hostKey == null &&
            !LocalNetworkPermission.isGranted(context)
        ) {
            pendingTest = profile
            permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            return
        }
        runTest(profile)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = pinnacePageBackground(),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.devices_title)) },
                subtitle = if (hosts.isNotEmpty()) {
                    {
                        Text(
                            pluralStringResource(
                                R.plurals.devices_count,
                                hosts.size,
                                hosts.size,
                            ),
                        )
                    }
                } else {
                    null
                },
                actions = {
                    // The icon shows the layout the tap switches to, not the one on screen.
                    IconButton(
                        onClick = { grid = !grid },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        val layoutIcon = if (grid) R.drawable.symbol_view_list else R.drawable.symbol_grid_view
                        Icon(
                            painter = painterResource(layoutIcon),
                            contentDescription = stringResource(
                                if (grid) R.string.switch_to_list else R.string.switch_to_grid,
                            ),
                        )
                    }
                    IconButton(
                        onClick = onSettings,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_settings_rounded),
                            contentDescription = stringResource(R.string.settings_title),
                        )
                    }
                },
                colors = pinnaceTopAppBarColors(),
                scrollBehavior = scroll,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.symbol_add),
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
        SharedTransitionLayout(
            modifier = Modifier
                .fillMaxSize()
                .padding(insets)
                .clipToBounds(),
        ) {
            AnimatedContent(
                targetState = grid,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    fadeIn(animationSpec = motion.defaultEffectsSpec())
                        .togetherWith(fadeOut(animationSpec = motion.fastEffectsSpec()))
                },
                label = "devices-layout",
            ) { isGrid ->
                val layoutScope = this
                if (isGrid) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(150.dp),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(hosts, key = { _, profile -> profile.id }) { index, profile ->
                            GridHostCard(
                                profile = profile,
                                preview = previews[profile.id],
                                status = statuses[profile.id],
                                layoutScope = layoutScope,
                                cardIndex = index,
                                onClick = { onOpen(profile.id, profile.displayName) },
                                onEdit = { onEdit(profile.id) },
                                onTest = { test(profile) },
                                onDelete = { deleting = profile },
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(hosts, key = { _, profile -> profile.id }) { index, profile ->
                            ListHostCard(
                                profile = profile,
                                preview = previews[profile.id],
                                status = statuses[profile.id],
                                layoutScope = layoutScope,
                                cardIndex = index,
                                onClick = { onOpen(profile.id, profile.displayName) },
                                onEdit = { onEdit(profile.id) },
                                onTest = { test(profile) },
                                onDelete = { deleting = profile },
                            )
                        }
                    }
                }
            }
        }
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

/** What one saved host contributes to a foreground probe round. */
private data class ProbePlan(
    val profile: HostProfile,
    val eligible: Boolean,
    val slowRoute: Boolean,
)

private enum class HostCardPart { Card, Preview, Details, Menu }

/** Move the surface, preview, text and menu together between the two layouts. */
@Composable
private fun SharedTransitionScope.hostCardElement(
    hostId: String,
    part: HostCardPart,
    layoutScope: AnimatedVisibilityScope,
    cardIndex: Int,
): Modifier {
    val motion = MaterialTheme.motionScheme
    val sharedState = rememberSharedContentState(key = hostId to part)
    val bounds = BoundsTransform { _, _ -> motion.defaultSpatialSpec() }
    // Keep each card's contents above its own surface and together when cards pass each other.
    val layer = cardIndex * 2f + if (part == HostCardPart.Card) 0f else 1f
    return Modifier.sharedElement(
        sharedContentState = sharedState,
        animatedVisibilityScope = layoutScope,
        boundsTransform = bounds,
        zIndexInOverlay = layer,
    )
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
        modifier = modifier.background(pinnaceNestedSurface()),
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
                painter = painterResource(R.drawable.symbol_computer),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.size(40.dp),
            )
        }
    }
}

/** A portrait card: preview on top, then the name and status beside the overflow menu. */
@Composable
private fun SharedTransitionScope.GridHostCard(
    profile: HostProfile,
    preview: ByteArray?,
    status: HostReachability?,
    layoutScope: AnimatedVisibilityScope,
    cardIndex: Int,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = hostCardElement(profile.id, HostCardPart.Card, layoutScope, cardIndex).fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = pinnaceCardBackground()),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HostPreview(
                bytes = preview,
                modifier = hostCardElement(profile.id, HostCardPart.Preview, layoutScope, cardIndex)
                    .fillMaxWidth()
                    .aspectRatio(1.6f)
                    .clip(MaterialTheme.shapes.medium),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .then(hostCardElement(profile.id, HostCardPart.Details, layoutScope, cardIndex)),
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
                HostMenu(
                    modifier = hostCardElement(profile.id, HostCardPart.Menu, layoutScope, cardIndex),
                    onEdit = onEdit,
                    onTest = onTest,
                    onDelete = onDelete,
                )
            }
        }
    }
}

/** A horizontal card: preview at the left, name, status and address in the middle, menu at the end. */
@Composable
private fun SharedTransitionScope.ListHostCard(
    profile: HostProfile,
    preview: ByteArray?,
    status: HostReachability?,
    layoutScope: AnimatedVisibilityScope,
    cardIndex: Int,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = hostCardElement(profile.id, HostCardPart.Card, layoutScope, cardIndex).fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = pinnaceCardBackground()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HostPreview(
                bytes = preview,
                modifier = hostCardElement(profile.id, HostCardPart.Preview, layoutScope, cardIndex)
                    .fillMaxWidth(0.38f)
                    .aspectRatio(1.6f)
                    .clip(MaterialTheme.shapes.medium),
            )
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .then(hostCardElement(profile.id, HostCardPart.Details, layoutScope, cardIndex)),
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
                (profile.addresses.firstOrNull()?.host ?: profile.remoteRouteLabel)?.let { subtitle ->
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HostMenu(
                modifier = hostCardElement(profile.id, HostCardPart.Menu, layoutScope, cardIndex),
                onEdit = onEdit,
                onTest = onTest,
                onDelete = onDelete,
            )
        }
    }
}

@Composable
private fun HostMenu(
    modifier: Modifier,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { menu = true }) {
            Icon(
                painter = painterResource(R.drawable.symbol_more_vert),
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

/**
 * The single status marker on a device card. Pairing, transport and latency stay in the device
 * details, so one dot and one label describe the host's current reachability.
 *
 * Only [HostReachability.Online] is "Online": the pinned key proved itself in a handshake. An
 * unpaired host can get no further than a TCP answer, which a proxy or a different service on the
 * same network may also produce, so [HostReachability.Reachable] says exactly that instead of
 * claiming the device is online.
 */
@Composable
private fun HostStatus(
    status: HostReachability?,
    style: TextStyle = MaterialTheme.typography.bodySmall,
) {
    val label: String
    val color: Color
    val darkCard = pinnaceCardBackground().luminance() < 0.5f
    val neutralColor = if (darkCard) {
        Color(0xFF9E9E9E) // Material Gray 500
    } else {
        Color(0xFF757575) // Material Gray 600
    }
    val errorColor = if (darkCard) {
        Color(0xFFE57373) // Material Red 300
    } else {
        Color(0xFFD32F2F) // Material Red 700
    }
    when (status) {
        null, HostReachability.Unknown -> {
            label = stringResource(R.string.status_unknown)
            color = neutralColor
        }

        HostReachability.Checking -> {
            label = stringResource(R.string.status_checking)
            color = neutralColor
        }

        is HostReachability.Online -> {
            label = stringResource(R.string.status_online)
            // Keep the success indicator green across dynamic wallpaper palettes.
            color = if (darkCard) {
                Color(0xFF81C784) // Material Green 300
            } else {
                Color(0xFF388E3C) // Material Green 700
            }
        }

        is HostReachability.Reachable -> {
            label = stringResource(R.string.status_unverified)
            color = if (darkCard) {
                Color(0xFFFFB74D) // Material Orange 300
            } else {
                Color(0xFFE65100) // Material Orange 900
            }
        }

        HostReachability.Unreachable,
        is HostReachability.Refused,
        is HostReachability.TimedOut -> {
            label = stringResource(R.string.status_offline)
            color = errorColor
        }

        HostReachability.IdentityChanged -> {
            label = stringResource(R.string.status_identity_changed)
            color = errorColor
        }

        is HostReachability.VersionMismatch,
        is HostReachability.Failed -> {
            label = stringResource(R.string.status_check_failed)
            color = errorColor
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
