package app.pinnace.android.ui.edit

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.pinnace.android.R
import app.pinnace.android.connection.Addresses
import app.pinnace.android.connection.HostProbe
import app.pinnace.android.connection.HostReachability
import app.pinnace.android.connection.LocalNetworkPermission
import app.pinnace.android.connection.RemoteRouteStatus
import app.pinnace.android.connection.WireGuardRoutes
import app.pinnace.android.data.ConnectionMode
import app.pinnace.android.data.DEFAULT_HOST_PORT
import app.pinnace.android.data.DesktopSizeMode
import app.pinnace.android.data.HostAddress
import app.pinnace.android.data.HostProfile
import app.pinnace.android.data.HostRepository
import app.pinnace.android.data.WireGuardBinding
import app.pinnace.android.data.WireGuardRepository
import app.pinnace.android.remote.CloudflareManager
import app.pinnace.android.remote.TailnetManager
import app.pinnace.android.ui.components.ExpressiveGroupCard
import app.pinnace.android.ui.components.ExpressiveSingleChoiceGroup
import app.pinnace.android.ui.components.SectionHeader
import app.pinnace.android.ui.components.TonalCircleIcon
import app.pinnace.android.ui.components.expressiveSegmentedListColors
import app.pinnace.core.ffi.PathKind
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private class AddressField(host: String = "", port: String = "") {
    var host by mutableStateOf(host)
    var port by mutableStateOf(port)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditHostScreen(
    hosts: HostRepository,
    wireGuard: WireGuardRepository,
    probe: HostProbe,
    profileId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onSessionSettingsChanged: () -> Unit = {},
    /** Prefill for a new profile, used by a discovered host from the Add device page. */
    draftName: String? = null,
    draftHost: String? = null,
    draftPort: Int? = null,
    tailnet: TailnetManager? = null,
    cloudflare: CloudflareManager? = null,
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val motion = MaterialTheme.motionScheme

    var existing by remember { mutableStateOf<HostProfile?>(null) }
    var name by remember { mutableStateOf("") }
    var desktopSize by remember { mutableStateOf(DesktopSizeMode.Native) }
    var fitsContent by remember { mutableStateOf(true) }
    var observeOnly by remember { mutableStateOf(false) }
    var soundEnabled by remember { mutableStateOf(true) }
    var automaticPerformance by remember { mutableStateOf(true) }
    var maxFps by remember { mutableStateOf<Int?>(null) }
    var bitrateIndex by remember { mutableIntStateOf(BITRATE_PRESETS_MBPS.indexOf(20)) }
    var hdrEnabled by remember { mutableStateOf(false) }
    val addresses = remember { mutableStateListOf(AddressField()) }
    val tunnels by wireGuard.tunnels.collectAsState(emptyList())
    var connectionMode by remember { mutableStateOf(ConnectionMode.Direct) }
    var selectedTunnelId by remember { mutableStateOf<String?>(null) }
    var targetHost by remember { mutableStateOf("") }
    var targetPort by remember { mutableStateOf(DEFAULT_HOST_PORT.toString()) }
    var tunnelMenuOpen by remember { mutableStateOf(false) }
    var noTunnel by remember { mutableStateOf(false) }
    var invalidTarget by remember { mutableStateOf(false) }
    var targetOutsideTunnel by remember { mutableStateOf(false) }
    var invalidHost by remember { mutableStateOf(false) }
    var invalidPort by remember { mutableStateOf(false) }
    var noAddress by remember { mutableStateOf(false) }
    var forgetOpen by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var tailscaleStatus by remember { mutableStateOf<RemoteRouteStatus?>(null) }
    var tailscaleChecking by remember { mutableStateOf(false) }
    var cloudflareStatus by remember { mutableStateOf<RemoteRouteStatus?>(null) }
    var cloudflareChecking by remember { mutableStateOf(false) }
    val tailnetState = tailnet?.state?.collectAsState()
    val cloudflareState = cloudflare?.state?.collectAsState()
    var permissionRetry by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            permissionRetry = true
        } else {
            testResult = resources.getString(R.string.local_network_denied)
        }
    }

    LaunchedEffect(profileId, draftName, draftHost, draftPort) {
        if (profileId == null) {
            // A discovered host arrives with everything but its pairing already known.
            draftName?.takeIf { it.isNotBlank() }?.let { name = it }
            draftHost?.takeIf { it.isNotBlank() }?.let { address ->
                addresses.clear()
                addresses.add(
                    AddressField(address, (draftPort ?: DEFAULT_HOST_PORT).toString()),
                )
            }
            return@LaunchedEffect
        }
        val profile = hosts.get(profileId) ?: return@LaunchedEffect
        existing = profile
        name = profile.name
        desktopSize = profile.desktopSize
        fitsContent = profile.fitsContent
        observeOnly = profile.observeOnly
        soundEnabled = profile.audioEnabled
        automaticPerformance = profile.automaticPerformance
        maxFps = profile.maxFps
        bitrateIndex = nearestBitrateIndex(profile.maxBitrate)
        hdrEnabled = profile.hdrEnabled
        connectionMode = if (profile.usesWireGuardOnly) ConnectionMode.WireGuard else ConnectionMode.Direct
        selectedTunnelId = profile.wireGuard?.tunnelId
        targetHost = profile.wireGuard?.targetHost.orEmpty()
        targetPort = (profile.wireGuard?.targetPort ?: DEFAULT_HOST_PORT).toString()
        addresses.clear()
        if (profile.addresses.isEmpty()) {
            if (profile.hostKey == null && profile.tailnetIp == null && profile.cloudflareTargetKey == null) {
                addresses.add(AddressField())
            }
        } else {
            profile.addresses.forEach { addresses.add(AddressField(it.host, it.port.toString())) }
        }
    }

    // Automatically check Tailscale & Cloudflare reachability for existing hosts when signed in.
    LaunchedEffect(existing?.id, tailnetState?.value?.signedIn, connectionMode) {
        val profile = existing ?: return@LaunchedEffect
        if (connectionMode != ConnectionMode.Direct || tailnetState?.value?.signedIn != true) {
            tailscaleStatus = null
            tailscaleChecking = false
            return@LaunchedEffect
        }
        if (profile.hostKey == null && profile.tailnetIp == null) return@LaunchedEffect
        tailscaleChecking = true
        tailscaleStatus = probe.probeTailscale(profile)
        tailscaleChecking = false
    }

    LaunchedEffect(existing?.id, cloudflareState?.value?.signedIn, connectionMode) {
        val profile = existing ?: return@LaunchedEffect
        if (connectionMode != ConnectionMode.Direct || cloudflareState?.value?.signedIn != true) {
            cloudflareStatus = null
            cloudflareChecking = false
            return@LaunchedEffect
        }
        if (profile.hostKey == null && profile.cloudflareTargetKey == null) return@LaunchedEffect
        cloudflareChecking = true
        cloudflareStatus = probe.probeCloudflare(profile)
        cloudflareChecking = false
    }

    fun parseAddresses(): List<HostAddress> {
        val parsed = mutableListOf<HostAddress>()
        for (field in addresses) {
            if (field.host.isBlank() && field.port.isBlank()) continue
            when (val result = Addresses.validate(field.host, field.port)) {
                is Addresses.Validation.Valid -> parsed.add(result.address)
                is Addresses.Validation.Invalid -> {
                    if (Addresses.canonicalIp(field.host) == null) invalidHost = true else invalidPort = true
                }
            }
        }
        return parsed
    }

    /**
     * Resolves the editor's WireGuard fields, setting the matching error flag.
     * Returns null when the person must fix something first.
     */
    suspend fun resolveBinding(): WireGuardBinding? {
        val tunnelId = selectedTunnelId ?: run {
            noTunnel = true
            return null
        }
        val tunnel = wireGuard.get(tunnelId) ?: run {
            noTunnel = true
            return null
        }
        val target = when (val result = Addresses.validate(targetHost, targetPort)) {
            is Addresses.Validation.Invalid -> {
                invalidTarget = true
                return null
            }

            is Addresses.Validation.Valid -> result.address
        }
        if (!WireGuardRoutes.covers(tunnel.config, target.host)) {
            targetOutsideTunnel = true
            return null
        }
        return WireGuardBinding(tunnelId, target.host, target.port)
    }

    val hasRemoteIdentity = existing?.let {
        it.hostKey != null || it.tailnetIp != null || it.cloudflareTargetKey != null
    } == true

    fun save() {
        invalidHost = false
        invalidPort = false
        noAddress = false
        noTunnel = false
        invalidTarget = false
        targetOutsideTunnel = false
        // Direct addresses stay untouched while the WireGuard route is chosen;
        // they are not used and must not be validated as if they were.
        val parsed = if (connectionMode == ConnectionMode.Direct) {
            parseAddresses()
        } else {
            existing?.addresses ?: emptyList()
        }
        if (invalidHost || invalidPort) return
        if (connectionMode == ConnectionMode.Direct && parsed.isEmpty() && !hasRemoteIdentity) {
            if (addresses.isEmpty()) addresses.add(AddressField())
            noAddress = true
            return
        }
        scope.launch {
            val binding = if (connectionMode == ConnectionMode.WireGuard) resolveBinding() else null
            if (connectionMode == ConnectionMode.WireGuard && binding == null) return@launch
            val fallback = name.trim().ifBlank {
                parsed.firstOrNull()?.host
                    ?: existing?.tailnetIp
                    ?: binding?.targetHost
                    ?: "Pinnace host"
            }
            val current = existing
            if (current == null) {
                hosts.upsert(
                    HostProfile(
                        id = UUID.randomUUID().toString(),
                        name = fallback,
                        addresses = parsed,
                        connectionMode = connectionMode,
                        wireGuard = binding,
                        audioEnabled = soundEnabled,
                        automaticPerformance = automaticPerformance,
                        maxBitrate = BITRATE_PRESETS_MBPS[bitrateIndex] * 1_000_000,
                        maxFps = maxFps,
                        hdrEnabled = hdrEnabled,
                        desktopSize = desktopSize,
                        fitsContent = fitsContent,
                        observeOnly = observeOnly,
                    ),
                )
            } else {
                val updated = current.copy(
                    name = fallback,
                    addresses = parsed,
                    connectionMode = connectionMode,
                    wireGuard = binding,
                    hostName = current.hostName,
                    audioEnabled = soundEnabled,
                    automaticPerformance = automaticPerformance,
                    maxBitrate = BITRATE_PRESETS_MBPS[bitrateIndex] * 1_000_000,
                    maxFps = maxFps,
                    hdrEnabled = hdrEnabled,
                    desktopSize = desktopSize,
                    fitsContent = fitsContent,
                    observeOnly = observeOnly,
                )
                hosts.upsert(updated)
                if (hasSessionChanges(current, updated)) {
                    onSessionSettingsChanged()
                }
            }
            onSaved()
        }
    }

    fun test() {
        if (testing) return
        invalidHost = false
        invalidPort = false
        noAddress = false
        invalidTarget = false
        noTunnel = false
        targetOutsideTunnel = false
        val parsedNow = if (connectionMode == ConnectionMode.Direct) parseAddresses() else emptyList()
        if (connectionMode == ConnectionMode.Direct && parsedNow.isNotEmpty() && !LocalNetworkPermission.isGranted(context) && !hasRemoteIdentity) {
            permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            return
        }
        scope.launch {
            testing = true
            try {
                val parsed = if (connectionMode == ConnectionMode.Direct) {
                    parseAddresses()
                } else {
                    existing?.addresses ?: emptyList()
                }
                if (connectionMode == ConnectionMode.Direct && parsed.isEmpty() && !hasRemoteIdentity) {
                    testResult = resources.getString(R.string.test_no_address)
                    return@launch
                }
                val binding = if (connectionMode == ConnectionMode.WireGuard) resolveBinding() else null
                if (connectionMode == ConnectionMode.WireGuard && binding == null) {
                    testResult = resources.getString(R.string.test_no_tunnel)
                    return@launch
                }
                val profile = (existing ?: HostProfile(id = "draft", name = name)).copy(
                    name = name,
                    addresses = parsed,
                    connectionMode = connectionMode,
                    wireGuard = binding,
                )
                val overall = if (connectionMode == ConnectionMode.Direct) {
                    coroutineScope {
                        val directJob = async {
                            if (parsed.isNotEmpty() && LocalNetworkPermission.isGranted(context)) {
                                probe.probeDirect(parsed, profile.hostKey)
                            } else {
                                null
                            }
                        }
                        val tailJob = async {
                            if (tailnetState?.value?.signedIn == true &&
                                (profile.hostKey != null || profile.tailnetIp != null)
                            ) {
                                tailscaleChecking = true
                                try {
                                    probe.probeTailscale(profile).also { tailscaleStatus = it }
                                } finally {
                                    tailscaleChecking = false
                                }
                            } else {
                                null
                            }
                        }
                        val cfJob = async {
                            if (cloudflareState?.value?.signedIn == true &&
                                (profile.hostKey != null || profile.cloudflareTargetKey != null)
                            ) {
                                cloudflareChecking = true
                                try {
                                    probe.probeCloudflare(profile).also { cloudflareStatus = it }
                                } finally {
                                    cloudflareChecking = false
                                }
                            } else {
                                null
                            }
                        }
                        val directRes = directJob.await()
                        val tailRes = tailJob.await()
                        val cfRes = cfJob.await()
                        when {
                            directRes is HostReachability.Online -> directRes
                            directRes is HostReachability.Reachable -> directRes
                            tailRes != null -> HostReachability.Online(
                                millis = tailRes.millis,
                                kind = tailRes.kind,
                                label = "Tailscale",
                            )

                            cfRes != null -> HostReachability.Online(
                                millis = cfRes.millis,
                                kind = cfRes.kind,
                                label = "Cloudflare",
                            )

                            directRes != null -> directRes
                            else -> probe.probe(profile, allowCloudflare = true)
                        }
                    }
                } else {
                    probe.probe(profile)
                }
                testResult = when (overall) {
                    is HostReachability.Online -> resources.getString(
                        R.string.test_online,
                        overall.label ?: resources.getString(R.string.status_online),
                        overall.millis,
                    )

                    is HostReachability.Reachable ->
                        resources.getString(R.string.test_reachable_unpaired, overall.label, overall.millis)

                    is HostReachability.Refused -> resources.getString(
                        R.string.test_refused,
                        overall.label ?: profile.displayName,
                    )

                    is HostReachability.TimedOut -> resources.getString(
                        R.string.test_timeout,
                        overall.label ?: profile.displayName,
                    )

                    HostReachability.IdentityChanged ->
                        resources.getString(R.string.test_identity_changed)

                    HostReachability.Unreachable ->
                        resources.getString(R.string.test_unreachable)

                    is HostReachability.Failed ->
                        resources.getString(R.string.test_probe_failed, overall.detail)

                    HostReachability.Checking, HostReachability.Unknown ->
                        resources.getString(R.string.test_probe_failed, "unexpected state")
                }
            } finally {
                testing = false
            }
        }
    }

    LaunchedEffect(permissionRetry) {
        if (permissionRetry) {
            permissionRetry = false
            test()
        }
    }

    val headerSubtitle = existing?.hostName?.takeIf { it.isNotBlank() }
        ?: draftHost?.takeIf { it.isNotBlank() }
    val fieldShape = RoundedCornerShape(16.dp)
    val segmentedColors = expressiveSegmentedListColors()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (profileId == null) R.string.edit_add_title else R.string.edit_edit_title,
                        ),
                    )
                },
                subtitle = headerSubtitle?.let { { Text(it) } },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_arrow_back),
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = ::save,
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Text(stringResource(R.string.save))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = insets.calculateTopPadding())
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ExpressiveGroupCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TonalCircleIcon(R.drawable.symbol_computer)
                    Text(
                        text = stringResource(R.string.name_label),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.name_label)) },
                    placeholder = { Text(stringResource(R.string.name_hint)) },
                    singleLine = true,
                    shape = fieldShape,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.connection_route_title))
                ExpressiveGroupCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TonalCircleIcon(R.drawable.symbol_route)
                        Text(
                            text = stringResource(R.string.connection_route_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    val routeOptions = listOf(ConnectionMode.Direct, ConnectionMode.WireGuard)
                    ExpressiveSingleChoiceGroup(
                        options = routeOptions,
                        selected = connectionMode,
                        onSelect = { mode ->
                            connectionMode = mode
                            if (mode == ConnectionMode.Direct && addresses.isEmpty() && !hasRemoteIdentity) {
                                addresses.add(AddressField())
                            }
                        },
                        label = { mode ->
                            stringResource(
                                when (mode) {
                                    ConnectionMode.Direct -> R.string.route_direct
                                    ConnectionMode.WireGuard -> R.string.route_wireguard
                                    ConnectionMode.Tailscale, ConnectionMode.Cloudflare -> R.string.route_direct
                                },
                            )
                        },
                    )

                    AnimatedContent(
                        targetState = connectionMode,
                        transitionSpec = {
                            fadeIn(motion.defaultEffectsSpec())
                                .togetherWith(fadeOut(motion.fastEffectsSpec()))
                        },
                        label = "route-fields",
                    ) { mode ->
                        if (mode == ConnectionMode.Direct) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.edit_addresses_title),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    TextButton(onClick = { addresses.add(AddressField()) }) {
                                        Icon(
                                            painter = painterResource(R.drawable.symbol_add),
                                            contentDescription = null,
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.remote_add))
                                    }
                                }
                                if (addresses.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.edit_addresses_optional_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                addresses.forEachIndexed { index, field ->
                                    val hostError = invalidHost && Addresses.canonicalIp(field.host) == null
                                    val portError = invalidPort &&
                                        Addresses.parsePort(field.port.ifBlank { DEFAULT_HOST_PORT.toString() }) == null
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OutlinedTextField(
                                            value = field.host,
                                            onValueChange = {
                                                field.host = it
                                                invalidHost = false
                                                noAddress = false
                                            },
                                            label = { Text(stringResource(R.string.address_label)) },
                                            placeholder = { Text(stringResource(R.string.address_hint)) },
                                            singleLine = true,
                                            shape = fieldShape,
                                            isError = hostError || noAddress,
                                            supportingText = when {
                                                hostError -> {
                                                    { Text(stringResource(R.string.address_invalid)) }
                                                }
                                                noAddress && index == 0 -> {
                                                    { Text(stringResource(R.string.at_least_one_address)) }
                                                }
                                                else -> null
                                            },
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Ascii,
                                                imeAction = ImeAction.Next,
                                            ),
                                            modifier = Modifier.weight(1.6f),
                                        )
                                        OutlinedTextField(
                                            value = field.port,
                                            onValueChange = {
                                                field.port = it
                                                invalidPort = false
                                            },
                                            label = { Text(stringResource(R.string.port_label)) },
                                            placeholder = { Text(DEFAULT_HOST_PORT.toString()) },
                                            singleLine = true,
                                            shape = fieldShape,
                                            isError = portError,
                                            supportingText = if (portError) {
                                                { Text(stringResource(R.string.port_invalid)) }
                                            } else {
                                                null
                                            },
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Number,
                                                imeAction = ImeAction.Done,
                                            ),
                                            modifier = Modifier.weight(0.9f),
                                        )
                                        if (addresses.size > 1 || hasRemoteIdentity) {
                                            IconButton(
                                                onClick = { addresses.removeAt(index) },
                                                modifier = Modifier.padding(top = 6.dp),
                                            ) {
                                                Icon(
                                                    painter = painterResource(R.drawable.symbol_close),
                                                    contentDescription = stringResource(R.string.remove_address),
                                                )
                                            }
                                        }
                                    }
                                }
                                if (tailscaleStatus != null || (tailscaleChecking && existing?.tailnetIp != null)) {
                                    AutoRemoteRouteRow(
                                        icon = R.drawable.symbol_tailscale,
                                        title = stringResource(R.string.edit_tailscale_reachable),
                                        body = stringResource(R.string.edit_tailscale_reachable_body),
                                        status = tailscaleStatus,
                                        checking = tailscaleChecking,
                                    )
                                }
                                if (cloudflareStatus != null || (cloudflareChecking && existing?.cloudflareTargetKey != null)) {
                                    AutoRemoteRouteRow(
                                        icon = R.drawable.symbol_cloudflare,
                                        title = stringResource(R.string.edit_cloudflare_reachable),
                                        body = stringResource(R.string.edit_cloudflare_reachable_body),
                                        status = cloudflareStatus,
                                        checking = cloudflareChecking,
                                    )
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                val selectedName = tunnels
                                    .firstOrNull { it.id == selectedTunnelId }
                                    ?.name
                                    .orEmpty()
                                ExposedDropdownMenuBox(
                                    expanded = tunnelMenuOpen,
                                    onExpandedChange = {
                                        if (tunnels.isNotEmpty()) tunnelMenuOpen = !tunnelMenuOpen
                                    },
                                ) {
                                    OutlinedTextField(
                                        value = selectedName,
                                        onValueChange = {},
                                        readOnly = true,
                                        singleLine = true,
                                        shape = fieldShape,
                                        label = { Text(stringResource(R.string.tunnel_label)) },
                                        placeholder = { Text(stringResource(R.string.tunnel_none)) },
                                        trailingIcon = {
                                            ExposedDropdownMenuDefaults.TrailingIcon(
                                                expanded = tunnelMenuOpen,
                                            )
                                        },
                                        isError = noTunnel,
                                        supportingText = when {
                                            noTunnel -> {
                                                { Text(stringResource(R.string.tunnel_required)) }
                                            }
                                            tunnels.isEmpty() -> {
                                                { Text(stringResource(R.string.tunnel_none_hint)) }
                                            }
                                            else -> null
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                                    )
                                    ExposedDropdownMenu(
                                        expanded = tunnelMenuOpen,
                                        onDismissRequest = { tunnelMenuOpen = false },
                                    ) {
                                        tunnels.forEach { tunnel ->
                                            DropdownMenuItem(
                                                text = { Text(tunnel.name) },
                                                onClick = {
                                                    selectedTunnelId = tunnel.id
                                                    tunnelMenuOpen = false
                                                    noTunnel = false
                                                },
                                                contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    val hostErr = invalidTarget && Addresses.canonicalIp(targetHost) == null
                                    val portErr = invalidTarget && Addresses.parsePort(targetPort) == null
                                    OutlinedTextField(
                                        value = targetHost,
                                        onValueChange = {
                                            targetHost = it
                                            invalidTarget = false
                                            targetOutsideTunnel = false
                                        },
                                        label = { Text(stringResource(R.string.tunnel_target_label)) },
                                        placeholder = { Text(stringResource(R.string.tunnel_target_hint)) },
                                        singleLine = true,
                                        shape = fieldShape,
                                        isError = hostErr || targetOutsideTunnel,
                                        supportingText = when {
                                            hostErr -> {
                                                { Text(stringResource(R.string.tunnel_target_invalid)) }
                                            }
                                            targetOutsideTunnel -> {
                                                { Text(stringResource(R.string.tunnel_target_outside)) }
                                            }
                                            else -> {
                                                { Text(stringResource(R.string.tunnel_target_help)) }
                                            }
                                        },
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Ascii,
                                            imeAction = ImeAction.Next,
                                        ),
                                        modifier = Modifier.weight(1.6f),
                                    )
                                    OutlinedTextField(
                                        value = targetPort,
                                        onValueChange = {
                                            targetPort = it
                                            invalidTarget = false
                                        },
                                        label = { Text(stringResource(R.string.port_label)) },
                                        singleLine = true,
                                        shape = fieldShape,
                                        isError = portErr,
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Number,
                                            imeAction = ImeAction.Done,
                                        ),
                                        modifier = Modifier.weight(0.9f),
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        FilledTonalButton(
                            onClick = ::test,
                            enabled = !testing,
                        ) {
                            if (testing) {
                                LoadingIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.symbol_network_check),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.edit_test_connection))
                        }
                    }

                    AnimatedVisibility(
                        visible = testResult != null,
                        enter = expandVertically(motion.defaultSpatialSpec()) +
                            fadeIn(motion.defaultEffectsSpec()),
                        exit = shrinkVertically(motion.fastSpatialSpec()) +
                            fadeOut(motion.fastEffectsSpec()),
                    ) {
                        testResult?.let { feedback ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = feedback,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }
                    }
                }
                if (connectionMode == ConnectionMode.Direct) {
                    Text(
                        text = stringResource(R.string.edit_routes_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.connection_section))
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    ToggleableSettingItem(
                        title = stringResource(R.string.sound_default),
                        body = stringResource(R.string.sound_default_body),
                        icon = R.drawable.symbol_volume_up,
                        checked = soundEnabled,
                        onCheckedChange = { soundEnabled = it },
                        shapes = ListItemDefaults.segmentedShapes(0, 2),
                    )

                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(1, 2),
                        colors = segmentedColors,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                TonalCircleIcon(R.drawable.symbol_speed)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(stringResource(R.string.connection_performance))
                                    Text(
                                        text = stringResource(
                                            if (automaticPerformance) {
                                                R.string.performance_automatic_body
                                            } else {
                                                R.string.performance_custom_body
                                            },
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            ExpressiveSingleChoiceGroup(
                                options = listOf(true, false),
                                selected = automaticPerformance,
                                onSelect = { automaticPerformance = it },
                                label = { automatic ->
                                    stringResource(
                                        if (automatic) {
                                            R.string.performance_automatic
                                        } else {
                                            R.string.performance_custom
                                        },
                                    )
                                },
                            )

                            AnimatedVisibility(
                                visible = !automaticPerformance,
                                enter = expandVertically(motion.defaultSpatialSpec()) +
                                    fadeIn(motion.defaultEffectsSpec()),
                                exit = shrinkVertically(motion.fastSpatialSpec()) +
                                    fadeOut(motion.fastEffectsSpec()),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = stringResource(R.string.max_frame_rate),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        val frameRates = listOf<Int?>(null, 30, 60, 120)
                                        ExpressiveSingleChoiceGroup(
                                            options = frameRates,
                                            selected = maxFps,
                                            onSelect = { maxFps = it },
                                            label = { fps ->
                                                if (fps == null) {
                                                    stringResource(R.string.frame_rate_host)
                                                } else {
                                                    stringResource(R.string.fps_value, fps)
                                                }
                                            },
                                        )
                                    }

                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = stringResource(R.string.max_bitrate),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                text = stringResource(
                                                    R.string.mbps_value,
                                                    BITRATE_PRESETS_MBPS[bitrateIndex],
                                                ),
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        Slider(
                                            value = bitrateIndex.toFloat(),
                                            onValueChange = { bitrateIndex = it.roundToInt() },
                                            valueRange = 0f..BITRATE_PRESETS_MBPS.lastIndex.toFloat(),
                                            steps = BITRATE_PRESETS_MBPS.size - 2,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.session_section))
                ExpressiveGroupCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TonalCircleIcon(R.drawable.symbol_desktop_mac)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.desktop_size_title),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.desktop_size_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    ExpressiveSingleChoiceGroup(
                        options = DesktopSizeMode.entries,
                        selected = desktopSize,
                        onSelect = { desktopSize = it },
                        label = { size -> stringResource(desktopSizeLabel(size)) },
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    ToggleableSettingItem(
                        title = stringResource(R.string.fit_content),
                        body = stringResource(R.string.fit_content_body),
                        icon = R.drawable.symbol_fit_screen,
                        checked = fitsContent,
                        onCheckedChange = { fitsContent = it },
                        shapes = ListItemDefaults.segmentedShapes(0, 3),
                    )
                    ToggleableSettingItem(
                        title = stringResource(R.string.hdr),
                        body = stringResource(R.string.hdr_body),
                        icon = R.drawable.symbol_hdr_on,
                        checked = hdrEnabled,
                        onCheckedChange = { hdrEnabled = it },
                        shapes = ListItemDefaults.segmentedShapes(1, 3),
                    )
                    ToggleableSettingItem(
                        title = stringResource(R.string.observe_only),
                        body = stringResource(R.string.observe_only_body),
                        icon = R.drawable.symbol_visibility,
                        checked = observeOnly,
                        onCheckedChange = { observeOnly = it },
                        shapes = ListItemDefaults.segmentedShapes(2, 3),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.pairing_section))
                val current = existing
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(0, 1),
                    colors = segmentedColors,
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = {
                        TonalCircleIcon(
                            icon = if (current?.isPaired == true) {
                                R.drawable.symbol_verified_user
                            } else {
                                R.drawable.symbol_link_off
                            },
                            containerColor = if (current?.isPaired == true) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            contentColor = if (current?.isPaired == true) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    },
                    supportingContent = {
                        if (current?.isPaired == true) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = stringResource(
                                        R.string.paired_with,
                                        current.hostName ?: current.displayName,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                FilledTonalButton(
                                    onClick = { forgetOpen = true },
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    ),
                                ) {
                                    Text(stringResource(R.string.forget_pairing))
                                }
                            }
                        } else {
                            Text(stringResource(R.string.not_paired_yet))
                        }
                    },
                ) {
                    Text(
                        stringResource(
                            if (current?.isPaired == true) {
                                R.string.status_paired
                            } else {
                                R.string.status_not_paired
                            },
                        ),
                    )
                }
            }

            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }

    if (forgetOpen) {
        val current = existing
        AlertDialog(
            onDismissRequest = { forgetOpen = false },
            title = { Text(stringResource(R.string.forget_pairing)) },
            text = { Text(stringResource(R.string.forget_pairing_body)) },
            confirmButton = {
                FilledTonalButton(
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    onClick = {
                        forgetOpen = false
                        if (current != null) {
                            scope.launch {
                                hosts.forgetTrust(current.id)
                                existing = hosts.get(current.id)
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.forget_pairing))
                }
            },
            dismissButton = {
                TextButton(onClick = { forgetOpen = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ToggleableSettingItem(
    title: String,
    body: String,
    @DrawableRes icon: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    shapes: ListItemShapes,
) {
    SegmentedListItem(
        onClick = { onCheckedChange(!checked) },
        shapes = shapes,
        modifier = Modifier.semantics {
            role = Role.Switch
            toggleableState = ToggleableState(checked)
        },
        colors = expressiveSegmentedListColors(),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { TonalCircleIcon(icon) },
        supportingContent = { Text(body) },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
            )
        },
    ) {
        Text(title)
    }
}

/** The bitrate ceilings a person can pick in custom mode, in megabits per second. */
private val BITRATE_PRESETS_MBPS = listOf(3, 5, 10, 20, 50, 100)

/** The preset closest to a saved ceiling, so a slider position always exists for any profile. */
private fun nearestBitrateIndex(bps: Int?): Int {
    val target = (bps ?: 20_000_000) / 1_000_000.0
    return BITRATE_PRESETS_MBPS.indices.minBy { abs(BITRATE_PRESETS_MBPS[it] - target) }
}
internal fun hasSessionChanges(previous: HostProfile, updated: HostProfile): Boolean {
    if (previous.connectionMode != updated.connectionMode) return true
    if (updated.connectionMode == ConnectionMode.Direct && previous.addresses != updated.addresses) {
        return true
    }
    if (updated.connectionMode == ConnectionMode.WireGuard && previous.wireGuard != updated.wireGuard) {
        return true
    }
    if (previous.audioEnabled != updated.audioEnabled) return true
    if (previous.automaticPerformance != updated.automaticPerformance) return true
    if (!updated.automaticPerformance &&
        (previous.maxFps != updated.maxFps || previous.maxBitrate != updated.maxBitrate)
    ) {
        return true
    }
    if (previous.hdrEnabled != updated.hdrEnabled) return true
    if (previous.desktopSize != updated.desktopSize) return true
    if (previous.fitsContent != updated.fitsContent) return true
    if (previous.observeOnly != updated.observeOnly) return true
    return false
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AutoRemoteRouteRow(
    @DrawableRes icon: Int,
    title: String,
    body: String,
    status: RemoteRouteStatus?,
    checking: Boolean,
) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (checking) {
            LoadingIndicator(modifier = Modifier.size(18.dp))
        } else if (status != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(pathKindLabelRes(status.kind)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.symbol_check),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(3.dp),
                    )
                }
            }
        }
    }
}

private fun pathKindLabelRes(kind: PathKind?): Int = when (kind) {
    PathKind.LAN -> R.string.route_kind_lan
    PathKind.DIRECT -> R.string.route_kind_p2p_direct
    PathKind.PEER_RELAY -> R.string.route_kind_peer_relay
    PathKind.PUNCHED -> R.string.route_kind_punched
    PathKind.RELAYED -> R.string.route_kind_relayed
    PathKind.UNKNOWN, null -> R.string.status_online
}

private fun desktopSizeLabel(size: DesktopSizeMode): Int = when (size) {
    DesktopSizeMode.Native -> R.string.desktop_size_native
    DesktopSizeMode.PixelPerfect -> R.string.desktop_size_pixel_perfect
    DesktopSizeMode.Large -> R.string.desktop_size_large
}
