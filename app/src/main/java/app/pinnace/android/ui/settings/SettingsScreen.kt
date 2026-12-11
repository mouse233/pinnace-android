package app.pinnace.android.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.data.AppSettings
import app.pinnace.android.data.DesktopSizeMode
import app.pinnace.android.data.RemoteSkin
import app.pinnace.android.data.ThemeMode
import app.pinnace.android.diagnostics.CoreLog
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.text.font.FontFamily
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, onBack: () -> Unit, onWireGuard: () -> Unit) {
    val settings by container.settings.settings.collectAsState(AppSettings())
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var resetOpen by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var exportOpen by remember { mutableStateOf(false) }
    var importOpen by remember { mutableStateOf(false) }
    var exportPass by remember { mutableStateOf("") }
    var exportRepeat by remember { mutableStateOf("") }
    var importPass by remember { mutableStateOf("") }
    var exportError by remember { mutableStateOf<String?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    // Kept across the system file picker, which leaves this composition untouched.
    var pendingExportPass by remember { mutableStateOf<CharArray?>(null) }
    var pendingArchive by remember { mutableStateOf<ByteArray?>(null) }
    var identityBusy by remember { mutableStateOf(false) }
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
    val uriHandler = LocalUriHandler.current
    var legalDocument by remember { mutableStateOf<LegalDocument?>(null) }
    var aboutMessage by remember { mutableStateOf<String?>(null) }

    // The archive is written where the person chose; the passphrase never leaves this process.
    val createArchive = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val passphrase = pendingExportPass
        pendingExportPass = null
        if (uri == null || passphrase == null) return@rememberLauncherForActivityResult
        scope.launch {
            identityBusy = true
            message = try {
                val bytes = withContext(Dispatchers.IO) {
                    container.identity.export(passphrase)
                }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: error("the chosen file could not be opened")
                }
                resources.getString(R.string.identity_export_done)
            } catch (error: Exception) {
                resources.getString(
                    R.string.identity_export_failed,
                    error.message ?: error.javaClass.simpleName,
                )
            } finally {
                passphrase.fill('\u0000')
                identityBusy = false
            }
        }
    }
    val openArchive = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            message = try {
                pendingArchive = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("the chosen file could not be read")
                }
                importPass = ""
                importError = null
                importOpen = true
                null
            } catch (error: Exception) {
                resources.getString(
                    R.string.identity_import_failed,
                    error.message ?: error.javaClass.simpleName,
                )
            }
        }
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

            Text(
                stringResource(R.string.settings_remote_skin),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                stringResource(R.string.remote_skin_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val skins = RemoteSkin.entries
                skins.forEachIndexed { index, skin ->
                    SegmentedButton(
                        selected = settings.remoteSkin == skin,
                        onClick = {
                            scope.launch { container.settings.setRemoteSkin(skin) }
                        },
                        shape = SegmentedButtonDefaults.itemShape(index, skins.size),
                    ) {
                        Text(stringResource(remoteSkinLabel(skin)))
                    }
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.settings_display),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                stringResource(R.string.desktop_size_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val sizes = DesktopSizeMode.entries
                sizes.forEachIndexed { index, size ->
                    SegmentedButton(
                        selected = settings.desktopSize == size,
                        onClick = {
                            scope.launch { container.settings.setDesktopSize(size) }
                        },
                        shape = SegmentedButtonDefaults.itemShape(index, sizes.size),
                    ) {
                        Text(stringResource(desktopSizeLabel(size)))
                    }
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.settings_security),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                stringResource(R.string.identity_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                stringResource(R.string.identity_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        exportPass = ""
                        exportRepeat = ""
                        exportError = null
                        exportOpen = true
                    },
                    enabled = !identityBusy && !resetting,
                ) {
                    Text(stringResource(R.string.identity_export))
                }
                OutlinedButton(
                    onClick = { openArchive.launch(arrayOf("*/*")) },
                    enabled = !identityBusy && !resetting,
                ) {
                    Text(stringResource(R.string.identity_import))
                }
            }
            Text(
                stringResource(R.string.reset_identity_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = { resetOpen = true }, enabled = !resetting && !identityBusy) {
                Text(stringResource(R.string.reset_identity))
            }
            message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.settings_wireguard),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    stringResource(R.string.wireguard_experimental),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            Text(
                stringResource(R.string.settings_wireguard_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onWireGuard) {
                Text(stringResource(R.string.settings_wireguard))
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_pinnace_logo),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        stringResource(R.string.about_version, versionName),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Text(
                stringResource(R.string.about_unofficial),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AboutLinkRow(
                label = stringResource(R.string.about_repository),
                value = REPOSITORY_NAME,
                onClick = {
                    aboutMessage = null
                    try {
                        uriHandler.openUri(REPOSITORY_URL)
                    } catch (_: Exception) {
                        aboutMessage =
                            resources.getString(R.string.about_link_failed, REPOSITORY_URL)
                    }
                },
            )
            AboutLinkRow(
                label = stringResource(R.string.about_license),
                value = stringResource(R.string.about_license_name),
                onClick = { legalDocument = LegalDocument.License },
            )
            AboutLinkRow(
                label = stringResource(R.string.about_third_party_licenses),
                value = stringResource(R.string.about_view),
                onClick = { legalDocument = LegalDocument.ThirdParty },
            )
            aboutMessage?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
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

    if (exportOpen) {
        AlertDialog(
            onDismissRequest = { if (!identityBusy) exportOpen = false },
            title = { Text(stringResource(R.string.identity_export_title)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.identity_export_body),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = exportPass,
                        onValueChange = { exportPass = it },
                        label = { Text(stringResource(R.string.identity_passphrase)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    OutlinedTextField(
                        value = exportRepeat,
                        onValueChange = { exportRepeat = it },
                        label = { Text(stringResource(R.string.identity_passphrase_confirm)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    exportError?.let { error ->
                        Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !identityBusy,
                    onClick = {
                        when {
                            exportPass.length < MIN_PASSPHRASE ->
                                exportError = resources.getString(R.string.identity_passphrase_short)

                            exportPass != exportRepeat ->
                                exportError = resources.getString(R.string.identity_passphrase_mismatch)

                            else -> {
                                exportOpen = false
                                pendingExportPass = exportPass.toCharArray()
                                createArchive.launch("pinnace-identity.pnx")
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.identity_export))
                }
            },
            dismissButton = {
                TextButton(onClick = { exportOpen = false }, enabled = !identityBusy) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (importOpen) {
        AlertDialog(
            onDismissRequest = { if (!identityBusy) importOpen = false },
            title = { Text(stringResource(R.string.identity_import_title)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.identity_import_body),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = importPass,
                        onValueChange = { importPass = it },
                        label = { Text(stringResource(R.string.identity_passphrase)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    importError?.let { error ->
                        Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !identityBusy,
                    onClick = {
                        val archive = pendingArchive
                        if (importPass.length < MIN_PASSPHRASE) {
                            importError = resources.getString(R.string.identity_passphrase_short)
                            return@TextButton
                        }
                        if (archive == null) {
                            importOpen = false
                            return@TextButton
                        }
                        scope.launch {
                            identityBusy = true
                            val passphrase = importPass.toCharArray()
                            message = try {
                                val outcome = withContext(Dispatchers.IO) {
                                    container.identity.importArchive(archive, passphrase)
                                }
                                if (outcome.keyChanged) {
                                    // Trust and saved passwords belong to the replaced identity.
                                    container.hosts.forgetAllTrust()
                                    try {
                                        container.credentials.deleteAll()
                                    } catch (_: Exception) {
                                    }
                                    resources.getString(R.string.identity_import_done_changed)
                                } else {
                                    resources.getString(R.string.identity_import_done)
                                }
                            } catch (error: Exception) {
                                resources.getString(
                                    R.string.identity_import_failed,
                                    error.message ?: error.javaClass.simpleName,
                                )
                            } finally {
                                passphrase.fill('\u0000')
                                identityBusy = false
                                importOpen = false
                                pendingArchive = null
                                importPass = ""
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.identity_import))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        importOpen = false
                        pendingArchive = null
                        importPass = ""
                    },
                    enabled = !identityBusy,
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    legalDocument?.let { document ->
        // The files are small and read once per opening, but keep I/O off the main thread.
        val content by produceState<Result<String>?>(initialValue = null, document) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    context.assets.open(document.assetName).bufferedReader().use { it.readText() }
                }
            }
        }
        AlertDialog(
            onDismissRequest = { legalDocument = null },
            title = { Text(stringResource(document.titleRes)) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    val text = content
                    Text(
                        text = when {
                            text == null -> ""
                            text.isFailure -> stringResource(R.string.about_legal_load_failed)
                            else -> text.getOrThrow()
                        },
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { legalDocument = null }) {
                    Text(stringResource(R.string.about_close))
                }
            },
        )
    }
}

private const val MIN_PASSPHRASE = 8

private const val REPOSITORY_URL = "https://github.com/mouse233/pinnace-android"
private const val REPOSITORY_NAME = "github.com/mouse233/pinnace-android"

private enum class LegalDocument(val assetName: String, val titleRes: Int) {
    License("LICENSE.txt", R.string.about_license),
    ThirdParty("THIRD_PARTY_NOTICES.md", R.string.about_third_party_licenses),
}

@Composable
private fun AboutLinkRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun themeLabel(mode: ThemeMode): Int = when (mode) {
    ThemeMode.System -> R.string.theme_system
    ThemeMode.Light -> R.string.theme_light
    ThemeMode.Dark -> R.string.theme_dark
}

private fun desktopSizeLabel(size: DesktopSizeMode): Int = when (size) {
    DesktopSizeMode.Native -> R.string.desktop_size_native
    DesktopSizeMode.PixelPerfect -> R.string.desktop_size_pixel_perfect
    DesktopSizeMode.Large -> R.string.desktop_size_large
}

private fun remoteSkinLabel(skin: RemoteSkin): Int = when (skin) {
    RemoteSkin.MatchAppearance -> R.string.remote_skin_match
    RemoteSkin.Oled -> R.string.remote_skin_oled
}
