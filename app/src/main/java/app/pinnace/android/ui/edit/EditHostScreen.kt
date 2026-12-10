package app.pinnace.android.ui.edit

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pinnace.android.R
import app.pinnace.android.connection.Addresses
import app.pinnace.android.connection.ConnectionDiagnostics
import app.pinnace.android.connection.ConnectionRoute
import app.pinnace.android.connection.HostProbe
import app.pinnace.android.connection.HostReachability
import app.pinnace.android.connection.LocalNetworkPermission
import app.pinnace.android.connection.WireGuardRoutes
import app.pinnace.android.data.ConnectionMode
import app.pinnace.android.data.DEFAULT_HOST_PORT
import app.pinnace.android.data.HostAddress
import app.pinnace.android.data.HostProfile
import app.pinnace.android.data.HostRepository
import app.pinnace.android.data.WireGuardBinding
import app.pinnace.android.data.WireGuardRepository
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private class AddressField(host: String = "", port: String = "") {
    var host by mutableStateOf(host)
    var port by mutableStateOf(port)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditHostScreen(
    hosts: HostRepository,
    wireGuard: WireGuardRepository,
    probe: HostProbe,
    profileId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    /** Prefill for a new profile, used by a discovered host from the Add device page. */
    draftName: String? = null,
    draftHost: String? = null,
    draftPort: Int? = null,
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val context = LocalContext.current
    var existing by remember { mutableStateOf<HostProfile?>(null) }
    var name by remember { mutableStateOf("") }
    var fitsContent by remember { mutableStateOf(true) }
    var observeOnly by remember { mutableStateOf(false) }
    var soundEnabled by remember { mutableStateOf(true) }
    var automaticPerformance by remember { mutableStateOf(true) }
    var maxFps by remember { mutableStateOf<Int?>(null) }
    var bitrateIndex by remember { mutableStateOf(BITRATE_PRESETS_MBPS.indexOf(20)) }
    var hdrEnabled by remember { mutableStateOf(true) }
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
    var testResult by remember { mutableStateOf<String?>(null) }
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
        fitsContent = profile.fitsContent
        observeOnly = profile.observeOnly
        soundEnabled = profile.audioEnabled
        automaticPerformance = profile.automaticPerformance
        maxFps = profile.maxFps
        bitrateIndex = nearestBitrateIndex(profile.maxBitrate)
        hdrEnabled = profile.hdrEnabled
        connectionMode = profile.connectionMode
        selectedTunnelId = profile.wireGuard?.tunnelId
        targetHost = profile.wireGuard?.targetHost.orEmpty()
        targetPort = (profile.wireGuard?.targetPort ?: DEFAULT_HOST_PORT).toString()
        addresses.clear()
        if (profile.addresses.isEmpty()) {
            addresses.add(AddressField())
        } else {
            profile.addresses.forEach { addresses.add(AddressField(it.host, it.port.toString())) }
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
        if (connectionMode == ConnectionMode.Direct && parsed.isEmpty()) {
            noAddress = true
            return
        }
        scope.launch {
            val binding = if (connectionMode == ConnectionMode.WireGuard) resolveBinding() else null
            if (connectionMode == ConnectionMode.WireGuard && binding == null) return@launch
            val fallback = name.trim().ifBlank {
                parsed.firstOrNull()?.host ?: binding?.targetHost ?: "Pinnace host"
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
                        fitsContent = fitsContent,
                        observeOnly = observeOnly,
                    ),
                )
            } else {
                hosts.upsert(
                    current.copy(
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
                        fitsContent = fitsContent,
                        observeOnly = observeOnly,
                    ),
                )
            }
            onSaved()
        }
    }

    fun test() {
        // A direct test opens a LAN socket; a tunneled test only reaches loopback,
        // and the tunnel's own UDP socket is ordinary Internet access.
        if (connectionMode == ConnectionMode.Direct && !LocalNetworkPermission.isGranted(context)) {
            permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            return
        }
        invalidHost = false
        invalidPort = false
        invalidTarget = false
        noTunnel = false
        targetOutsideTunnel = false
        scope.launch {
            val parsed = if (connectionMode == ConnectionMode.Direct) {
                parseAddresses()
            } else {
                existing?.addresses ?: emptyList()
            }
            if (connectionMode == ConnectionMode.Direct && parsed.isEmpty()) {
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
            testResult = when (val result = probe.probe(profile)) {
                is HostReachability.Online -> resources.getString(
                    R.string.test_online,
                    result.label ?: resources.getString(R.string.status_online),
                    result.millis,
                )

                is HostReachability.Reachable ->
                    resources.getString(R.string.test_reachable_unpaired, result.label, result.millis)

                is HostReachability.Refused -> resources.getString(
                    R.string.test_refused,
                    result.label ?: profile.displayName,
                )

                is HostReachability.TimedOut -> resources.getString(
                    R.string.test_timeout,
                    result.label ?: profile.displayName,
                )

                HostReachability.IdentityChanged ->
                    resources.getString(R.string.test_identity_changed)

                HostReachability.Unreachable ->
                    resources.getString(R.string.test_unreachable)

                is HostReachability.Failed ->
                    resources.getString(R.string.test_probe_failed, result.detail)

                HostReachability.Checking, HostReachability.Unknown ->
                    resources.getString(R.string.test_probe_failed, "unexpected state")
            }
        }
    }

    LaunchedEffect(permissionRetry) {
        if (permissionRetry) {
            permissionRetry = false
            test()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (profileId == null) R.string.edit_add_title else R.string.edit_edit_title,
                        ),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                actions = {
                    TextButton(onClick = ::save) { Text(stringResource(R.string.save)) }
                },
            )
        },
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.name_label)) },
                placeholder = { Text(stringResource(R.string.name_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.connection_route_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                stringResource(R.string.connection_route_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = listOf(
                    ConnectionMode.Direct to R.string.route_direct,
                    ConnectionMode.WireGuard to R.string.route_wireguard,
                )
                modes.forEachIndexed { index, (mode, label) ->
                    SegmentedButton(
                        selected = connectionMode == mode,
                        onClick = {
                            connectionMode = mode
                            if (mode == ConnectionMode.Direct && addresses.isEmpty()) {
                                addresses.add(AddressField())
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                    ) {
                        Text(stringResource(label))
                    }
                }
            }

            if (connectionMode == ConnectionMode.Direct) {
                Text(stringResource(R.string.address_label), style = MaterialTheme.typography.titleSmall)
                addresses.forEachIndexed { index, field ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = field.host,
                            onValueChange = { field.host = it },
                            label = { Text(stringResource(R.string.address_label)) },
                            placeholder = { Text(stringResource(R.string.address_hint)) },
                            singleLine = true,
                            isError = invalidHost && Addresses.canonicalIp(field.host) == null,
                            modifier = Modifier.weight(1.6f),
                        )
                        OutlinedTextField(
                            value = field.port,
                            onValueChange = { field.port = it },
                            label = { Text(stringResource(R.string.port_label)) },
                            singleLine = true,
                            isError = invalidPort && Addresses.parsePort(field.port.ifBlank { "5988" }) == null,
                            modifier = Modifier.weight(0.8f),
                        )
                        if (addresses.size > 1) {
                            IconButton(onClick = { addresses.removeAt(index) }) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.remove_address),
                                )
                            }
                        }
                    }
                }
                if (invalidHost) {
                    Text(
                        stringResource(R.string.address_invalid),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (invalidPort) {
                    Text(
                        stringResource(R.string.port_invalid),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (noAddress) {
                    Text(
                        stringResource(R.string.at_least_one_address),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { addresses.add(AddressField()) }) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.add_address))
                    }
                }
            } else {
                Text(
                    stringResource(R.string.tunnel_label),
                    style = MaterialTheme.typography.titleSmall,
                )
                Box {
                    OutlinedButton(
                        onClick = { tunnelMenuOpen = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            tunnels.firstOrNull { it.id == selectedTunnelId }?.name
                                ?: stringResource(R.string.tunnel_none),
                        )
                    }
                    DropdownMenu(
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
                            )
                        }
                    }
                }
                if (tunnels.isEmpty()) {
                    Text(
                        stringResource(R.string.tunnel_none_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (noTunnel) {
                    Text(
                        stringResource(R.string.tunnel_required),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = targetHost,
                        onValueChange = { targetHost = it },
                        label = { Text(stringResource(R.string.tunnel_target_label)) },
                        placeholder = { Text(stringResource(R.string.tunnel_target_hint)) },
                        singleLine = true,
                        isError = invalidTarget && Addresses.canonicalIp(targetHost) == null,
                        modifier = Modifier.weight(1.6f),
                    )
                    OutlinedTextField(
                        value = targetPort,
                        onValueChange = { targetPort = it },
                        label = { Text(stringResource(R.string.port_label)) },
                        singleLine = true,
                        isError = invalidTarget && Addresses.parsePort(targetPort) == null,
                        modifier = Modifier.weight(0.8f),
                    )
                }
                if (invalidTarget) {
                    Text(
                        stringResource(R.string.tunnel_target_invalid),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (targetOutsideTunnel) {
                    Text(
                        stringResource(R.string.tunnel_target_outside),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    stringResource(R.string.tunnel_target_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = ::test) { Text(stringResource(R.string.menu_test)) }
            }
            testResult?.let {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.connection_section),
                style = MaterialTheme.typography.titleSmall,
            )
            SettingSwitch(
                title = stringResource(R.string.sound_default),
                body = stringResource(R.string.sound_default_body),
                checked = soundEnabled,
                onCheckedChange = { soundEnabled = it },
            )

            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.connection_performance),
                style = MaterialTheme.typography.titleSmall,
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = listOf(
                    true to R.string.performance_automatic,
                    false to R.string.performance_custom,
                )
                modes.forEachIndexed { index, (automatic, label) ->
                    SegmentedButton(
                        selected = automaticPerformance == automatic,
                        onClick = { automaticPerformance = automatic },
                        shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                    ) {
                        Text(stringResource(label))
                    }
                }
            }
            Text(
                stringResource(
                    if (automaticPerformance) R.string.performance_automatic_body
                    else R.string.performance_custom_body,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!automaticPerformance) {
                Text(
                    stringResource(R.string.max_frame_rate),
                    style = MaterialTheme.typography.titleSmall,
                )
                val frameRates = listOf<Int?>(null, 30, 60, 120)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    frameRates.forEachIndexed { index, fps ->
                        SegmentedButton(
                            selected = maxFps == fps,
                            onClick = { maxFps = fps },
                            shape = SegmentedButtonDefaults.itemShape(index, frameRates.size),
                        ) {
                            Text(
                                if (fps == null) {
                                    stringResource(R.string.frame_rate_host)
                                } else {
                                    stringResource(R.string.fps_value, fps)
                                },
                            )
                        }
                    }
                }

                Text(
                    stringResource(R.string.max_bitrate),
                    style = MaterialTheme.typography.titleSmall,
                )
                Slider(
                    value = bitrateIndex.toFloat(),
                    onValueChange = { bitrateIndex = it.roundToInt() },
                    valueRange = 0f..BITRATE_PRESETS_MBPS.lastIndex.toFloat(),
                    steps = BITRATE_PRESETS_MBPS.size - 2,
                )
                Text(
                    stringResource(
                        R.string.mbps_value,
                        BITRATE_PRESETS_MBPS[bitrateIndex],
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )

                SettingSwitch(
                    title = stringResource(R.string.hdr),
                    body = stringResource(R.string.hdr_body),
                    checked = hdrEnabled,
                    onCheckedChange = { hdrEnabled = it },
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(stringResource(R.string.session_section), style = MaterialTheme.typography.titleSmall)
            SettingSwitch(
                title = stringResource(R.string.fit_content),
                body = stringResource(R.string.fit_content_body),
                checked = fitsContent,
                onCheckedChange = { fitsContent = it },
            )
            SettingSwitch(
                title = stringResource(R.string.observe_only),
                body = stringResource(R.string.observe_only_body),
                checked = observeOnly,
                onCheckedChange = { observeOnly = it },
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(stringResource(R.string.pairing_section), style = MaterialTheme.typography.titleSmall)
            val current = existing
            if (current?.isPaired == true) {
                Text(
                    stringResource(R.string.paired_with, current.hostName ?: current.displayName),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = { forgetOpen = true }) {
                    Text(stringResource(R.string.forget_pairing))
                }
            } else {
                Text(
                    stringResource(R.string.not_paired_yet),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (forgetOpen) {
        val current = existing
        AlertDialog(
            onDismissRequest = { forgetOpen = false },
            title = { Text(stringResource(R.string.forget_pairing)) },
            text = { Text(stringResource(R.string.forget_pairing_body)) },
            confirmButton = {
                TextButton(onClick = {
                    forgetOpen = false
                    if (current != null) {
                        scope.launch {
                            hosts.forgetTrust(current.id)
                            existing = hosts.get(current.id)
                        }
                    }
                }) {
                    Text(stringResource(R.string.forget_pairing), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { forgetOpen = false }) { Text(stringResource(R.string.cancel)) }
            },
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

@Composable
private fun SettingSwitch(
    title: String,
    body: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
