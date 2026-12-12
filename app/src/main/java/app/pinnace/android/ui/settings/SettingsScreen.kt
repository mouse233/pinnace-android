package app.pinnace.android.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.toClipEntry
import android.content.ClipData
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.data.AppSettings
import app.pinnace.android.data.RemoteSkin
import app.pinnace.android.data.ThemeMode
import app.pinnace.android.diagnostics.CoreLog
import app.pinnace.android.ui.components.ExpressiveGroupCard
import app.pinnace.android.ui.components.ExpressiveSingleChoiceGroup
import app.pinnace.android.ui.components.SectionHeader
import app.pinnace.android.ui.components.TonalCircleIcon
import app.pinnace.android.ui.components.TonalCircleIconSize
import app.pinnace.android.ui.components.TrailingChevron
import app.pinnace.android.ui.components.expressiveSegmentedListColors
import app.pinnace.android.ui.navigation.LegalDocumentKind
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onTailscale: () -> Unit,
    onCloudflare: () -> Unit,
    onWireGuard: () -> Unit,
    onLegalDocument: (LegalDocumentKind) -> Unit,
) {
    val settings by container.settings.settings.collectAsState(AppSettings())
    val tailnet by container.tailnet.state.collectAsState()
    val cloudflare by container.cloudflare.state.collectAsState()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var resetOpen by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }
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
    var logTick by remember { mutableIntStateOf(0) }
    val versionName = remember {
        try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (_: Exception) {
            null
        } ?: "0.1.0"
    }
    val uriHandler = LocalUriHandler.current

    fun notify(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    // The archive is written where the person chose; the passphrase never leaves this process.
    val createArchive = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val passphrase = pendingExportPass
        pendingExportPass = null
        if (uri == null || passphrase == null) return@rememberLauncherForActivityResult
        scope.launch {
            identityBusy = true
            val feedback = try {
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
            notify(feedback)
        }
    }
    val openArchive = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                pendingArchive = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("the chosen file could not be read")
                }
                importPass = ""
                importError = null
                importOpen = true
            } catch (error: Exception) {
                notify(
                    resources.getString(
                        R.string.identity_import_failed,
                        error.message ?: error.javaClass.simpleName,
                    ),
                )
            }
        }
    }

    val segmentedColors = expressiveSegmentedListColors()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_arrow_back),
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = insets.calculateTopPadding())
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.settings_appearance))
                ExpressiveGroupCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TonalCircleIcon(R.drawable.symbol_palette)
                        Text(
                            text = stringResource(R.string.settings_theme),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    ExpressiveSingleChoiceGroup(
                        options = ThemeMode.entries,
                        selected = settings.themeMode,
                        onSelect = { mode ->
                            scope.launch { container.settings.setThemeMode(mode) }
                        },
                        label = { mode -> stringResource(themeLabel(mode)) },
                    )

                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TonalCircleIcon(R.drawable.symbol_contrast)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.settings_remote_skin),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.remote_skin_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    ExpressiveSingleChoiceGroup(
                        options = RemoteSkin.entries,
                        selected = settings.remoteSkin,
                        onSelect = { skin ->
                            scope.launch { container.settings.setRemoteSkin(skin) }
                        },
                        label = { skin -> stringResource(remoteSkinLabel(skin)) },
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.settings_network))
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    val tailnetIp = tailnet.status?.ipv4?.takeIf { tailnet.signedIn && it.isNotBlank() }
                    SegmentedListItem(
                        onClick = onTailscale,
                        shapes = ListItemDefaults.segmentedShapes(0, 3),
                        colors = segmentedColors,
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = { TonalCircleIcon(R.drawable.symbol_tailscale) },
                        supportingContent = {
                            when {
                                tailnetIp != null -> Text(
                                    text = tailnetIp,
                                    color = MaterialTheme.colorScheme.primary,
                                )

                                tailnet.signedIn -> Text(stringResource(R.string.remote_connecting))
                                else -> Text(stringResource(R.string.settings_not_connected))
                            }
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (tailnetIp != null) {
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                clipboard.setClipEntry(
                                                    ClipData.newPlainText("Tailnet IP", tailnetIp).toClipEntry(),
                                                )
                                                notify(resources.getString(R.string.remote_ip_copied, tailnetIp))
                                            }
                                        },
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.symbol_content_copy),
                                            contentDescription = stringResource(R.string.remote_copy_ip),
                                        )
                                    }
                                }
                                TrailingChevron()
                            }
                        },
                    ) {
                        Text(stringResource(R.string.settings_tailscale))
                    }

                    SegmentedListItem(
                        onClick = onCloudflare,
                        shapes = ListItemDefaults.segmentedShapes(1, 3),
                        colors = segmentedColors,
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = { TonalCircleIcon(R.drawable.symbol_cloudflare) },
                        supportingContent = {
                            Text(
                                stringResource(
                                    when {
                                        !cloudflare.configured -> R.string.settings_not_configured
                                        cloudflare.signedIn -> R.string.remote_connected
                                        else -> R.string.settings_not_connected
                                    },
                                ),
                            )
                        },
                        trailingContent = { TrailingChevron() },
                    ) {
                        Text(stringResource(R.string.settings_cloudflare))
                    }

                    SegmentedListItem(
                        onClick = onWireGuard,
                        shapes = ListItemDefaults.segmentedShapes(2, 3),
                        colors = segmentedColors,
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = { TonalCircleIcon(R.drawable.symbol_wireguard) },
                        supportingContent = {
                            Text(stringResource(R.string.settings_wireguard_body))
                        },
                        trailingContent = { TrailingChevron() },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(stringResource(R.string.settings_wireguard))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.wireguard_experimental),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.settings_remote_connections_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.settings_security))
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(0, 2),
                        colors = segmentedColors,
                    ) {
                        val iconGap = 12.dp
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(iconGap),
                            ) {
                                TonalCircleIcon(R.drawable.symbol_key)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(stringResource(R.string.identity_title))
                                    Text(
                                        text = stringResource(R.string.identity_body),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.padding(start = TonalCircleIconSize + iconGap),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilledTonalButton(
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
                        }
                    }

                    SegmentedListItem(
                        onClick = { resetOpen = true },
                        enabled = !resetting && !identityBusy,
                        shapes = ListItemDefaults.segmentedShapes(1, 2),
                        colors = segmentedColors,
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = {
                            TonalCircleIcon(
                                icon = R.drawable.symbol_restart_alt,
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        },
                        supportingContent = {
                            Text(stringResource(R.string.reset_identity_body))
                        },
                        trailingContent = { TrailingChevron() },
                    ) {
                        Text(
                            text = stringResource(R.string.reset_identity),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.settings_diagnostics))
                ExpressiveGroupCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TonalCircleIcon(R.drawable.symbol_terminal)
                        Text(
                            text = stringResource(R.string.settings_core_log_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val logEntries = remember(logTick) { CoreLog.snapshot() }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (logEntries.isEmpty()) {
                            Text(
                                text = stringResource(R.string.settings_core_log_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp),
                            )
                        } else {
                            val time = remember { DateFormat.getTimeInstance(DateFormat.MEDIUM) }
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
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
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { logTick++ }) {
                            Icon(painter = painterResource(R.drawable.symbol_refresh), contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_core_log_refresh))
                        }
                        TextButton(
                            onClick = {
                                CoreLog.clear()
                                logTick++
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.symbol_delete_sweep),
                                contentDescription = null,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_core_log_clear))
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.settings_about))
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(0, 4),
                        colors = segmentedColors,
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = {
                            Image(
                                painter = painterResource(R.drawable.ic_pinnace_logo),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape),
                            )
                        },
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(stringResource(R.string.about_version, versionName))
                                Text(
                                    text = stringResource(R.string.about_unofficial),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                    ) {
                        Text(stringResource(R.string.app_name))
                    }

                    SegmentedListItem(
                        onClick = {
                            try {
                                uriHandler.openUri(REPOSITORY_URL)
                            } catch (_: Exception) {
                                notify(resources.getString(R.string.about_link_failed, REPOSITORY_URL))
                            }
                        },
                        shapes = ListItemDefaults.segmentedShapes(1, 4),
                        colors = segmentedColors,
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = { TonalCircleIcon(R.drawable.symbol_code) },
                        supportingContent = { Text(REPOSITORY_NAME) },
                        trailingContent = {
                            Icon(
                                painter = painterResource(R.drawable.symbol_open_in_new),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    ) {
                        Text(stringResource(R.string.about_repository))
                    }

                    SegmentedListItem(
                        onClick = { onLegalDocument(LegalDocumentKind.License) },
                        shapes = ListItemDefaults.segmentedShapes(2, 4),
                        colors = segmentedColors,
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = { TonalCircleIcon(R.drawable.symbol_gavel) },
                        supportingContent = { Text(stringResource(R.string.about_license_name)) },
                        trailingContent = { TrailingChevron() },
                    ) {
                        Text(stringResource(R.string.about_license))
                    }

                    SegmentedListItem(
                        onClick = { onLegalDocument(LegalDocumentKind.ThirdParty) },
                        shapes = ListItemDefaults.segmentedShapes(3, 4),
                        colors = segmentedColors,
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = { TonalCircleIcon(R.drawable.symbol_description) },
                        supportingContent = { Text(stringResource(R.string.about_third_party_subtitle)) },
                        trailingContent = { TrailingChevron() },
                    ) {
                        Text(stringResource(R.string.about_third_party_licenses))
                    }
                }
            }

            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }

    if (resetOpen) {
        AlertDialog(
            onDismissRequest = { if (!resetting) resetOpen = false },
            title = { Text(stringResource(R.string.reset_identity)) },
            text = { Text(stringResource(R.string.reset_identity_body)) },
            confirmButton = {
                FilledTonalButton(
                    enabled = !resetting,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    onClick = {
                        scope.launch {
                            resetting = true
                            val feedback = try {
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
                            notify(feedback)
                        }
                    },
                ) {
                    Text(stringResource(R.string.reset))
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
                        shape = RoundedCornerShape(16.dp),
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    OutlinedTextField(
                        value = exportRepeat,
                        onValueChange = { exportRepeat = it },
                        label = { Text(stringResource(R.string.identity_passphrase_confirm)) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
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
                        shape = RoundedCornerShape(16.dp),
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
                            val feedback = try {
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
                            notify(feedback)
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
}

private const val MIN_PASSPHRASE = 8

private const val REPOSITORY_URL = "https://github.com/mouse233/pinnace-android"
private const val REPOSITORY_NAME = "mouse233/pinnace-android"

private fun themeLabel(mode: ThemeMode): Int = when (mode) {
    ThemeMode.System -> R.string.theme_system
    ThemeMode.Light -> R.string.theme_light
    ThemeMode.Dark -> R.string.theme_dark
}

private fun remoteSkinLabel(skin: RemoteSkin): Int = when (skin) {
    RemoteSkin.MatchAppearance -> R.string.remote_skin_match
    RemoteSkin.Oled -> R.string.remote_skin_oled
}
