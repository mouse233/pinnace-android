package app.pinnace.android.ui.edit

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.Button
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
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
import app.pinnace.android.session.estimateStreamTraffic
import app.pinnace.android.session.formatTrafficVolume
import app.pinnace.android.session.streamLimits
import app.pinnace.android.ui.components.ExpressiveGroupCard
import app.pinnace.android.ui.components.ExpressiveSingleChoiceGroup
import app.pinnace.android.ui.components.SectionFooter
import app.pinnace.android.ui.components.SectionFooterBullet
import app.pinnace.android.ui.components.SectionHeader
import app.pinnace.android.ui.components.TonalCircleIcon
import app.pinnace.android.ui.components.expressiveSegmentedListColors
import app.pinnace.android.ui.protocolVersionText
import app.pinnace.android.ui.theme.pinnaceNestedSurface
import app.pinnace.android.ui.theme.pinnacePageBackground
import app.pinnace.android.ui.theme.pinnaceTopAppBarColors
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

    // A discovered host arrives with a draft address; the plain manual entry does not.
    val addingManually = profileId == null && draftHost.isNullOrBlank()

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
    var addressesExpanded by remember { mutableStateOf(addingManually) }
    val tunnels by wireGuard.tunnels.collectAsStateWithLifecycle(emptyList())
    var wireGuardEnabled by remember { mutableStateOf(false) }
    var wireGuardExpanded by remember { mutableStateOf(false) }
    var wireGuardOnly by remember { mutableStateOf(false) }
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
    var directStatus by remember { mutableStateOf<RemoteRouteStatus?>(null) }
    var directChecking by remember { mutableStateOf(false) }
    var wireGuardStatus by remember { mutableStateOf<RemoteRouteStatus?>(null) }
    var wireGuardChecking by remember { mutableStateOf(false) }
    var tailscaleStatus by remember { mutableStateOf<RemoteRouteStatus?>(null) }
    var tailscaleChecking by remember { mutableStateOf(false) }
    var cloudflareStatus by remember { mutableStateOf<RemoteRouteStatus?>(null) }
    var cloudflareChecking by remember { mutableStateOf(false) }
    val tailnetState = tailnet?.state?.collectAsStateWithLifecycle()
    val cloudflareState = cloudflare?.state?.collectAsStateWithLifecycle()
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
        name = if (profile.hostName?.isNotBlank() == true && profile.hasAutoFallbackName) {
            ""
        } else {
            profile.name
        }
        desktopSize = profile.desktopSize
        fitsContent = profile.fitsContent
        observeOnly = profile.observeOnly
        soundEnabled = profile.audioEnabled
        automaticPerformance = profile.automaticPerformance
        maxFps = profile.maxFps
        bitrateIndex = nearestBitrateIndex(profile.maxBitrate)
        hdrEnabled = profile.hdrEnabled
        wireGuardEnabled = profile.wireGuard != null
        wireGuardOnly = profile.usesWireGuardOnly
        selectedTunnelId = profile.wireGuard?.tunnelId
        targetHost = profile.wireGuard?.targetHost.orEmpty()
        targetPort = (profile.wireGuard?.targetPort ?: DEFAULT_HOST_PORT).toString()
        addresses.clear()
        if (profile.addresses.isEmpty()) {
            if (profile.hostKey == null &&
                profile.wireGuard == null &&
                profile.tailnetIp == null &&
                profile.cloudflareTargetKey == null
            ) {
                addresses.add(AddressField())
            }
        } else {
            profile.addresses.forEach { addresses.add(AddressField(it.host, it.port.toString())) }
        }
    }

    // Automatically check Direct, WireGuard, Tailscale, and Cloudflare reachability for existing hosts.
    val isolatedWireGuard = wireGuardEnabled && wireGuardOnly
    LaunchedEffect(existing?.id, existing?.addresses, existing?.hostKey, isolatedWireGuard) {
        val profile = existing ?: return@LaunchedEffect
        if (isolatedWireGuard ||
            profile.addresses.isEmpty() ||
            !LocalNetworkPermission.isGranted(context)
        ) {
            directStatus = null
            directChecking = false
            return@LaunchedEffect
        }
        directChecking = true
        try {
            directStatus = probe.probeDirect(profile.addresses, profile.hostKey).asRemoteRouteStatus()
        } finally {
            directChecking = false
        }
    }

    LaunchedEffect(existing?.id, existing?.wireGuard) {
        val profile = existing ?: return@LaunchedEffect
        if (profile.wireGuard == null) {
            wireGuardStatus = null
            wireGuardChecking = false
            return@LaunchedEffect
        }
        wireGuardChecking = true
        try {
            wireGuardStatus = probe.probeWireGuard(profile)
        } finally {
            wireGuardChecking = false
        }
    }

    LaunchedEffect(existing?.id, tailnetState?.value?.signedIn, isolatedWireGuard) {
        val profile = existing ?: return@LaunchedEffect
        if (isolatedWireGuard || tailnetState?.value?.signedIn != true) {
            tailscaleStatus = null
            tailscaleChecking = false
            return@LaunchedEffect
        }
        if (profile.hostKey == null && profile.tailnetIp == null) return@LaunchedEffect
        tailscaleChecking = true
        try {
            tailscaleStatus = probe.probeTailscale(profile)
        } finally {
            tailscaleChecking = false
        }
    }

    LaunchedEffect(existing?.id, cloudflareState?.value?.signedIn, isolatedWireGuard) {
        val profile = existing ?: return@LaunchedEffect
        if (isolatedWireGuard || cloudflareState?.value?.signedIn != true) {
            cloudflareStatus = null
            cloudflareChecking = false
            return@LaunchedEffect
        }
        if (profile.hostKey == null && profile.cloudflareTargetKey == null) return@LaunchedEffect
        cloudflareChecking = true
        try {
            cloudflareStatus = probe.probeCloudflare(profile)
        } finally {
            cloudflareChecking = false
        }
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
        val wgOnly = wireGuardEnabled && wireGuardOnly
        // Direct addresses stay untouched while isolated WireGuard is chosen;
        // they are not used and must not be validated as if they were.
        val parsed = if (!wgOnly) {
            parseAddresses()
        } else {
            existing?.addresses ?: emptyList()
        }
        if (invalidHost || invalidPort) {
            addressesExpanded = true
            return
        }
        if (!wireGuardEnabled && parsed.isEmpty() && !hasRemoteIdentity) {
            if (addresses.isEmpty()) addresses.add(AddressField())
            noAddress = true
            addressesExpanded = true
            return
        }
        scope.launch {
            val binding = if (wireGuardEnabled) resolveBinding() else null
            if (wireGuardEnabled && binding == null) {
                wireGuardExpanded = true
                return@launch
            }
            val trimmedName = name.trim()
            val current = existing
            if (current == null) {
                hosts.upsert(
                    HostProfile(
                        id = UUID.randomUUID().toString(),
                        name = trimmedName,
                        addresses = parsed,
                        connectionMode = ConnectionMode.Direct,
                        wireGuard = binding,
                        wireGuardOnly = binding != null && wgOnly,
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
                    name = trimmedName,
                    addresses = parsed,
                    connectionMode = ConnectionMode.Direct,
                    wireGuard = binding,
                    wireGuardOnly = binding != null && wgOnly,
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
        val wgOnly = wireGuardEnabled && wireGuardOnly
        val parsedNow = if (!wgOnly) parseAddresses() else emptyList()
        if (!wgOnly && (invalidHost || invalidPort)) {
            addressesExpanded = true
        }
        if (!wgOnly &&
            parsedNow.isNotEmpty() &&
            !LocalNetworkPermission.isGranted(context) &&
            !hasRemoteIdentity &&
            !wireGuardEnabled
        ) {
            permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            return
        }
        scope.launch {
            testing = true
            try {
                val parsed = if (!wgOnly) {
                    parseAddresses()
                } else {
                    existing?.addresses ?: emptyList()
                }
                if (!wireGuardEnabled && parsed.isEmpty() && !hasRemoteIdentity) {
                    if (addresses.isEmpty()) addresses.add(AddressField())
                    noAddress = true
                    addressesExpanded = true
                    testResult = resources.getString(R.string.test_no_address)
                    return@launch
                }
                val binding = if (wireGuardEnabled) resolveBinding() else null
                if (wireGuardEnabled && binding == null) {
                    wireGuardExpanded = true
                    testResult = resources.getString(R.string.test_no_tunnel)
                    return@launch
                }
                val profile = (existing ?: HostProfile(id = "draft", name = name)).copy(
                    name = name,
                    addresses = parsed,
                    connectionMode = ConnectionMode.Direct,
                    wireGuard = binding,
                    wireGuardOnly = binding != null && wgOnly,
                )
                val overall = if (profile.usesWireGuardOnly) {
                    wireGuardChecking = true
                    try {
                        val wgRes = probe.probeWireGuard(profile).also { wireGuardStatus = it }
                        if (wgRes != null) {
                            if (profile.hostKey != null) {
                                HostReachability.Online(wgRes.millis, wgRes.kind, "WireGuard")
                            } else {
                                HostReachability.Reachable(wgRes.millis, "WireGuard")
                            }
                        } else {
                            probe.probe(profile, allowCloudflare = false)
                        }
                    } finally {
                        wireGuardChecking = false
                    }
                } else {
                    coroutineScope {
                        val directJob = async {
                            if (parsed.isNotEmpty() && LocalNetworkPermission.isGranted(context)) {
                                directChecking = true
                                try {
                                    probe.probeDirect(parsed, profile.hostKey).also {
                                        directStatus = it.asRemoteRouteStatus()
                                    }
                                } finally {
                                    directChecking = false
                                }
                            } else {
                                directStatus = null
                                null
                            }
                        }
                        val wgJob = async {
                            if (binding != null) {
                                wireGuardChecking = true
                                try {
                                    probe.probeWireGuard(profile).also { wireGuardStatus = it }
                                } finally {
                                    wireGuardChecking = false
                                }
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
                        val wgRes = wgJob.await()
                        val tailRes = tailJob.await()
                        val cfRes = cfJob.await()

                        fun RemoteRouteStatus.asReachability(label: String): HostReachability =
                            if (profile.hostKey != null) {
                                HostReachability.Online(millis, kind, label)
                            } else {
                                HostReachability.Reachable(millis, label)
                            }

                        fun HostReachability.millisOrNull(): Long? = when (this) {
                            is HostReachability.Online -> millis
                            is HostReachability.Reachable -> millis
                            else -> null
                        }

                        val candidates = listOfNotNull(
                            directRes?.takeIf { it.millisOrNull() != null },
                            wgRes?.asReachability("WireGuard"),
                            tailRes?.asReachability("Tailscale"),
                            cfRes?.asReachability("Cloudflare"),
                        )
                        val fastest = candidates.minByOrNull { it.millisOrNull() ?: Long.MAX_VALUE }
                        fastest ?: directRes ?: probe.probe(profile, allowCloudflare = true)
                    }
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

                    is HostReachability.VersionMismatch ->
                        protocolVersionText(resources, overall.peer, overall.own)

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
        containerColor = pinnacePageBackground(),
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        stringResource(
                            when {
                                profileId != null -> R.string.edit_edit_title
                                addingManually -> R.string.add_manually
                                else -> R.string.edit_add_title
                            },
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
                colors = pinnaceTopAppBarColors(),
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
                    if (!isolatedWireGuard) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column {
                                val collapsedSummary = formatAddressSummary(addresses)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { addressesExpanded = !addressesExpanded }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.symbol_route),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.edit_addresses_title),
                                                style = MaterialTheme.typography.titleMedium,
                                            )
                                            Icon(
                                                painter = painterResource(
                                                    if (addressesExpanded) {
                                                        R.drawable.symbol_expand_less
                                                    } else {
                                                        R.drawable.symbol_keyboard_arrow_down
                                                    },
                                                ),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        CollapsibleContent(
                                            visible = !addressesExpanded,
                                            spacing = 2.dp,
                                        ) {
                                            Text(
                                                text = collapsedSummary
                                                    ?: stringResource(R.string.edit_addresses_none),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    RouteStatusBadge(
                                        checking = directChecking,
                                        label = directStatus?.let {
                                            stringResource(R.string.edit_wireguard_ms, it.millis)
                                        },
                                    )
                                }

                                CollapsibleContent(
                                    visible = addressesExpanded,
                                    spacing = 10.dp,
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (addresses.isEmpty()) {
                                            Text(
                                                text = stringResource(R.string.edit_addresses_optional_hint),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        addresses.forEachIndexed { index, field ->
                                            val hostError = invalidHost &&
                                                Addresses.canonicalIp(field.host) == null
                                            val portError = invalidPort &&
                                                Addresses.parsePort(
                                                    field.port.ifBlank { DEFAULT_HOST_PORT.toString() },
                                                ) == null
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
                                                        directStatus = null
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
                                                        directStatus = null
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
                                                if (addresses.size > 1 || hasRemoteIdentity || wireGuardEnabled) {
                                                    IconButton(
                                                        onClick = {
                                                            addresses.removeAt(index)
                                                            directStatus = null
                                                        },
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
                                        TextButton(
                                            onClick = {
                                                addresses.add(AddressField())
                                                noAddress = false
                                            },
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.symbol_add),
                                                contentDescription = null,
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(stringResource(R.string.add_address))
                                        }
                                    }
                                }
                            }
                            if (tailscaleStatus != null || (tailscaleChecking && existing?.tailnetIp != null)) {
                                AutoRemoteRouteRow(
                                    icon = R.drawable.symbol_tailscale,
                                    title = stringResource(R.string.edit_tailscale_reachable),
                                    status = tailscaleStatus,
                                    checking = tailscaleChecking,
                                )
                            }
                            if (cloudflareStatus != null || (cloudflareChecking && existing?.cloudflareTargetKey != null)) {
                                AutoRemoteRouteRow(
                                    icon = R.drawable.symbol_cloudflare,
                                    title = stringResource(R.string.edit_cloudflare_reachable),
                                    status = cloudflareStatus,
                                    checking = cloudflareChecking,
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }

                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .then(
                                    if (wireGuardEnabled) {
                                        Modifier.clickable { wireGuardExpanded = !wireGuardExpanded }
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.symbol_wireguard),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                            if (!wireGuardEnabled) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.edit_wireguard_section),
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = stringResource(R.string.edit_wireguard_none),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        wireGuardEnabled = true
                                        wireGuardExpanded = true
                                        noAddress = false
                                        if (selectedTunnelId == null && tunnels.size == 1) {
                                            selectedTunnelId = tunnels.first().id
                                        }
                                    },
                                ) {
                                    Text(stringResource(R.string.edit_wireguard_configure))
                                }
                            } else {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.edit_wireguard_section),
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Icon(
                                        painter = painterResource(
                                            if (wireGuardExpanded) {
                                                R.drawable.symbol_expand_less
                                            } else {
                                                R.drawable.symbol_keyboard_arrow_down
                                            },
                                        ),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                RouteStatusBadge(
                                    checking = wireGuardChecking,
                                    label = wireGuardStatus?.let {
                                        stringResource(R.string.edit_wireguard_ms, it.millis)
                                    },
                                )
                            }
                        }

                        CollapsibleContent(
                            visible = wireGuardEnabled && wireGuardExpanded,
                            spacing = 10.dp,
                        ) {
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
                                            else -> null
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

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.edit_wireguard_only),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = wireGuardOnly,
                                        onCheckedChange = { wireGuardOnly = it },
                                    )
                                }

                                Button(
                                    onClick = {
                                        wireGuardEnabled = false
                                        wireGuardExpanded = false
                                        wireGuardOnly = false
                                        wireGuardStatus = null
                                        noTunnel = false
                                        invalidTarget = false
                                        targetOutsideTunnel = false
                                        if (addresses.isEmpty() && !hasRemoteIdentity) {
                                            addresses.add(AddressField())
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(stringResource(R.string.edit_wireguard_remove))
                                }
                            }
                        }
                    }

                    Column {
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

                        CollapsibleContent(
                            visible = testResult != null,
                            spacing = 12.dp,
                        ) {
                            testResult?.let { feedback ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = pinnaceNestedSurface(),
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
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.connection_section))
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    ToggleableSettingItem(
                        title = stringResource(R.string.sound_default),
                        icon = R.drawable.symbol_volume_up,
                        checked = soundEnabled,
                        onCheckedChange = { soundEnabled = it },
                        shapes = ListItemDefaults.segmentedShapes(0, 2),
                    )

                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(1, 2),
                        colors = segmentedColors,
                    ) {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                TonalCircleIcon(R.drawable.symbol_speed)
                                Text(
                                    text = stringResource(R.string.connection_performance),
                                    style = MaterialTheme.typography.titleMedium,
                                )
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
                                modifier = Modifier.padding(top = 12.dp),
                            )

                            CollapsibleContent(
                                visible = !automaticPerformance,
                                spacing = 12.dp,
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
                val selectedBitrateMbps = BITRATE_PRESETS_MBPS[bitrateIndex]
                val audioNote = stringResource(
                    if (soundEnabled) {
                        R.string.performance_footer_audio_on
                    } else {
                        R.string.performance_footer_audio_off
                    },
                )
                SectionFooter {
                    if (automaticPerformance) {
                        val unmeteredEstimate = estimateStreamTraffic(
                            limits = streamLimits(
                                automatic = true,
                                customMaxBitrateBps = null,
                                customMaxFps = null,
                                metered = false,
                            ),
                            audioEnabled = soundEnabled,
                        )
                        val meteredEstimate = estimateStreamTraffic(
                            limits = streamLimits(
                                automatic = true,
                                customMaxBitrateBps = null,
                                customMaxFps = null,
                                metered = true,
                            ),
                            audioEnabled = soundEnabled,
                        )
                        Text(
                            text = stringResource(
                                R.string.performance_footer_automatic_intro,
                                audioNote,
                            ),
                        )
                        SectionFooterBullet(
                            text = stringResource(
                                R.string.performance_footer_automatic_unmetered,
                                formatTrafficVolume(unmeteredEstimate.bytesPerMinute),
                            ),
                        )
                        SectionFooterBullet(
                            text = stringResource(
                                R.string.performance_footer_automatic_metered,
                                formatTrafficVolume(meteredEstimate.bytesPerMinute),
                            ),
                        )
                    } else {
                        val fpsLabel = maxFps?.let { stringResource(R.string.fps_value, it) }
                            ?: stringResource(R.string.frame_rate_host)
                        val customEstimate = estimateStreamTraffic(
                            limits = streamLimits(
                                automatic = false,
                                customMaxBitrateBps = selectedBitrateMbps * 1_000_000,
                                customMaxFps = maxFps,
                                metered = false,
                            ),
                            audioEnabled = soundEnabled,
                        )
                        val perMinute = formatTrafficVolume(customEstimate.bytesPerMinute)
                        val perHour = formatTrafficVolume(customEstimate.bytesPerHour)
                        Text(
                            text = stringResource(
                                R.string.performance_footer_custom_intro,
                                selectedBitrateMbps,
                                fpsLabel,
                                audioNote,
                            ),
                        )
                        SectionFooterBullet(
                            text = stringResource(
                                R.string.performance_footer_custom_unmetered,
                                perMinute,
                                perHour,
                            ),
                        )
                        SectionFooterBullet(
                            text = stringResource(
                                R.string.performance_footer_custom_metered,
                                perMinute,
                                perHour,
                            ),
                        )
                    }
                    Text(text = stringResource(R.string.performance_footer_note))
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
                        Text(
                            text = stringResource(R.string.desktop_size_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    ExpressiveSingleChoiceGroup(
                        options = DesktopSizeMode.entries,
                        selected = desktopSize,
                        onSelect = { desktopSize = it },
                        label = { size -> stringResource(desktopSizeLabel(size)) },
                    )
                }
                SectionFooter(modifier = Modifier.padding(bottom = 4.dp)) {
                    SectionFooterBullet(text = stringResource(R.string.desktop_size_footer_native))
                    SectionFooterBullet(text = stringResource(R.string.desktop_size_footer_pixel_perfect))
                    SectionFooterBullet(text = stringResource(R.string.desktop_size_footer_large))
                }
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    ToggleableSettingItem(
                        title = stringResource(R.string.fit_content),
                        icon = R.drawable.symbol_fit_screen,
                        checked = fitsContent,
                        onCheckedChange = { fitsContent = it },
                        shapes = ListItemDefaults.segmentedShapes(0, 3),
                    )
                    ToggleableSettingItem(
                        title = stringResource(R.string.hdr),
                        icon = R.drawable.symbol_hdr_on,
                        checked = hdrEnabled,
                        onCheckedChange = { hdrEnabled = it },
                        shapes = ListItemDefaults.segmentedShapes(1, 3),
                    )
                    ToggleableSettingItem(
                        title = stringResource(R.string.observe_only),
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
                                pinnaceNestedSurface()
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
                        text = stringResource(
                            if (current?.isPaired == true) {
                                R.string.status_paired
                            } else {
                                R.string.status_not_paired
                            },
                        ),
                        style = MaterialTheme.typography.titleMedium,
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
    @DrawableRes icon: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    shapes: ListItemShapes,
    body: String? = null,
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
        supportingContent = body?.let { { Text(it) } },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
            )
        },
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
        )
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
    if (previous.usesWireGuardOnly != updated.usesWireGuardOnly) return true
    if (previous.wireGuard != updated.wireGuard) return true
    if (!updated.usesWireGuardOnly && previous.addresses != updated.addresses) {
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

/**
 * Expanding body or summary for an inline section.
 *
 * The spacing above the body lives inside the animated content on purpose. An
 * [AnimatedVisibility] node stops being emitted once its exit transition finishes, so a gap
 * supplied by the parent's `Arrangement.spacedBy` would disappear a beat after the animation
 * has visually collapsed and make the rows below jump.
 */
// Section heights use critically damped springs. The expressive spatial specs deliberately
// overshoot (damping 0.8 on enter, 0.6 on exit); on a collapsing section that rebound reads as
// the content below bouncing after the animation.
private val SectionExpandSpec = spring<IntSize>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 380f,
)
private val SectionCollapseSpec = spring<IntSize>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 800f,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CollapsibleContent(
    visible: Boolean,
    spacing: Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(animationSpec = SectionExpandSpec) +
            fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(animationSpec = SectionCollapseSpec) +
            fadeOut(motion.fastEffectsSpec()),
    ) {
        Column(
            modifier = Modifier.padding(top = spacing),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RouteStatusBadge(
    checking: Boolean,
    label: String?,
) {
    if (checking) {
        LoadingIndicator(modifier = Modifier.size(18.dp))
    } else if (label != null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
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

@Composable
private fun AutoRemoteRouteRow(
    @DrawableRes icon: Int,
    title: String,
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
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        RouteStatusBadge(
            checking = checking,
            label = status?.let { stringResource(pathKindLabelRes(it.kind)) },
        )
    }
}

private fun formatAddressSummary(fields: List<AddressField>): String? =
    formatAddressSummaryPairs(fields.map { it.host to it.port })

internal fun formatAddressSummaryPairs(fields: List<Pair<String, String>>): String? {
    val formatted = fields.mapNotNull { (rawHost, rawPort) ->
        val host = rawHost.trim()
        if (host.isEmpty()) return@mapNotNull null
        val port = rawPort.trim().ifBlank { DEFAULT_HOST_PORT.toString() }
        if (host.contains(':') && !host.startsWith("[")) {
            "[$host]:$port"
        } else {
            "$host:$port"
        }
    }
    return formatted.takeIf { it.isNotEmpty() }?.joinToString(", ")
}

internal fun HostReachability.asRemoteRouteStatus(): RemoteRouteStatus? = when (this) {
    is HostReachability.Online -> RemoteRouteStatus(kind, millis)
    is HostReachability.Reachable -> RemoteRouteStatus(null, millis)
    else -> null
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
