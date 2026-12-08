package app.pinnace.android.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.data.AppSettings
import app.pinnace.android.data.ThemeMode
import app.pinnace.android.diagnostics.CoreLog
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.text.font.FontFamily
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val settings by container.settings.settings.collectAsState(AppSettings())
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var resetOpen by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    // Re-reading the ring buffer is manual: logs are for support, not a live console.
    var logTick by remember { mutableStateOf(0) }
    val versionName = remember {
        try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (_: Exception) {
            null
        } ?: "0.1.0"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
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
            Text(
                stringResource(R.string.settings_appearance),
                style = MaterialTheme.typography.titleSmall,
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = ThemeMode.entries
                modes.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = settings.themeMode == mode,
                        onClick = {
                            scope.launch { container.settings.setThemeMode(mode) }
                        },
                        shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                    ) {
                        Text(stringResource(themeLabel(mode)))
                    }
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.settings_security),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                stringResource(R.string.reset_identity_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = { resetOpen = true }, enabled = !resetting) {
                Text(stringResource(R.string.reset_identity))
            }
            message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.settings_diagnostics),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                stringResource(R.string.settings_core_log_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val logEntries = remember(logTick) { CoreLog.snapshot() }
            if (logEntries.isEmpty()) {
                Text(
                    stringResource(R.string.settings_core_log_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val time = remember { DateFormat.getTimeInstance(DateFormat.MEDIUM) }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    logEntries.takeLast(8).forEach { entry ->
                        Text(
                            text = "${time.format(Date(entry.atMillis))} ${entry.level} " +
                                "${entry.target}: ${entry.message}",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { logTick++ }) {
                    Text(stringResource(R.string.settings_core_log_refresh))
                }
                TextButton(
                    onClick = {
                        CoreLog.clear()
                        logTick++
                    },
                ) {
                    Text(stringResource(R.string.settings_core_log_clear))
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.settings_about),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                stringResource(R.string.about_version, versionName),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(R.string.about_unofficial),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (resetOpen) {
        AlertDialog(
            onDismissRequest = { if (!resetting) resetOpen = false },
            title = { Text(stringResource(R.string.reset_identity)) },
            text = { Text(stringResource(R.string.reset_identity_body)) },
            confirmButton = {
                TextButton(
                    enabled = !resetting,
                    onClick = {
                        scope.launch {
                            resetting = true
                            message = try {
                                container.identity.reset()
                                // A host key was saved against the old device identity, so it can
                                // never be used again; forgetting it lets the next connection pair.
                                container.hosts.forgetAllTrust()
                                // Saved Mac passwords belong to the discarded identity too. A
                                // Keystore failure here must not report the identity reset as failed.
                                try {
                                    container.credentials.deleteAll()
                                } catch (_: Exception) {
                                }
                                resources.getString(R.string.identity_reset_done)
                            } catch (error: Exception) {
                                resources.getString(
                                    R.string.identity_reset_failed,
                                    error.message ?: error.javaClass.simpleName,
                                )
                            }
                            resetting = false
                            resetOpen = false
                        }
                    },
                ) {
                    Text(
                        stringResource(R.string.reset),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { resetOpen = false }, enabled = !resetting) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

private fun themeLabel(mode: ThemeMode): Int = when (mode) {
    ThemeMode.System -> R.string.theme_system
    ThemeMode.Light -> R.string.theme_light
    ThemeMode.Dark -> R.string.theme_dark
}
