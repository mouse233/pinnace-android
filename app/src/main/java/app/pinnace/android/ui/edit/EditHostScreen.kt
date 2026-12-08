package app.pinnace.android.ui.edit

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import app.pinnace.android.connection.LocalNetworkPermission
import app.pinnace.android.data.HostAddress
import app.pinnace.android.data.HostProfile
import app.pinnace.android.data.HostRepository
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
    profileId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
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

    LaunchedEffect(profileId) {
        if (profileId == null) return@LaunchedEffect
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
        addresses.clear()
        if (profile.addresses.isEmpty()) {
            addresses.add(AddressField())
        } else {
            profile.addresses.forEach { addresses.add(AddressField(it.host, it.port.toString())) }
        }
    }

    fun save() {
        invalidHost = false
        invalidPort = false
        noAddress = false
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
        if (parsed.isEmpty()) {
            noAddress = true
            return
        }
        val fallback = name.trim().ifBlank { parsed.first().host }
        scope.launch {
            val current = existing
            if (current == null) {
                hosts.upsert(
                    HostProfile(
                        id = UUID.randomUUID().toString(),
                        name = fallback,
                        addresses = parsed,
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
        val field = addresses.firstOrNull() ?: return
        if (!LocalNetworkPermission.isGranted(context)) {
            permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            return
        }
        when (val result = Addresses.validate(field.host, field.port)) {
            is Addresses.Validation.Invalid -> testResult = result.reason
            is Addresses.Validation.Valid -> scope.launch {
                val address = result.address
                testResult = when (val probe = ConnectionDiagnostics.probeTcp(address)) {
                    is ConnectionDiagnostics.Probe.Reachable ->
                        resources.getString(R.string.test_reachable, Addresses.display(address), probe.millis)

                    is ConnectionDiagnostics.Probe.Refused ->
                        resources.getString(R.string.test_refused, Addresses.display(address))

                    is ConnectionDiagnostics.Probe.TimedOut ->
                        resources.getString(R.string.test_timeout, Addresses.display(address))

                    is ConnectionDiagnostics.Probe.Failed ->
                        resources.getString(R.string.test_failed, Addresses.display(address), probe.detail)
                }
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
