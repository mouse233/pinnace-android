package app.pinnace.android.ui.wireguard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.data.WireGuardTunnelSummary
import app.pinnace.android.ui.theme.pinnaceCardBackground
import app.pinnace.android.ui.theme.pinnacePageBackground
import app.pinnace.android.ui.theme.pinnaceTopAppBarColors
import app.pinnace.wireguard.WireGuardStatus
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.text.format.DateUtils

private const val MAX_CONFIG_BYTES = 1024 * 1024
private const val MAX_QR_DIMENSION = 2048

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WireGuardTunnelsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onEdit: (tunnelId: String?) -> Unit,
) {
    val tunnels by container.wireGuard.tunnels.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    var addOpen by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<WireGuardTunnelSummary?>(null) }
    var expanded by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun fail(error: Exception) {
        scope.launch {
            snackbar.showSnackbar(
                resources.getString(
                    R.string.wireguard_import_failed,
                    error.message ?: error.javaClass.simpleName,
                ),
            )
        }
    }

    fun importText(text: String, name: String) {
        scope.launch {
            busy = true
            try {
                val tunnel = container.wireGuard.import(text, name)
                snackbar.showSnackbar(resources.getString(R.string.wireguard_imported, tunnel.name))
            } catch (error: Exception) {
                fail(error)
            } finally {
                busy = false
            }
        }
    }

    val openConf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            try {
                val text = withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: error(resources.getString(R.string.wireguard_read_failed))
                    stream.use { input ->
                        val buffer = ByteArray(MAX_CONFIG_BYTES + 1)
                        var total = 0
                        while (total < buffer.size) {
                            val read = input.read(buffer, total, buffer.size - total)
                            if (read < 0) break
                            total += read
                        }
                        if (total > MAX_CONFIG_BYTES) {
                            error(resources.getString(R.string.wireguard_file_too_large))
                        }
                        String(buffer, 0, total, Charsets.UTF_8)
                    }
                }
                val name = withContext(Dispatchers.IO) { displayName(context, uri) }
                    ?.removeSuffix(".conf")
                    .orEmpty()
                importText(text, name)
            } catch (error: Exception) {
                fail(error)
            } finally {
                busy = false
            }
        }
    }

    val openQr = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            try {
                val text = withContext(Dispatchers.IO) { decodeQr(context, uri) }
                if (text == null) {
                    snackbar.showSnackbar(resources.getString(R.string.wireguard_qr_failed))
                } else {
                    importText(text, "")
                }
            } catch (error: Exception) {
                fail(error)
            } finally {
                busy = false
            }
        }
    }

    fun delete(summary: WireGuardTunnelSummary) {
        scope.launch {
            if (expanded == summary.id) expanded = null
            container.wireGuard.delete(summary.id)
            // A bound host must not keep a route to a tunnel that no longer exists.
            container.hosts.clearWireGuardTunnel(summary.id)
        }
    }

    Scaffold(
        containerColor = pinnacePageBackground(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.wireguard_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_arrow_back),
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                colors = pinnaceTopAppBarColors(),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            Box {
                ExtendedFloatingActionButton(
                    onClick = { addOpen = true },
                    icon = { Icon(painter = painterResource(R.drawable.symbol_add), contentDescription = null) },
                    text = { Text(stringResource(R.string.wireguard_add)) },
                )
                DropdownMenu(expanded = addOpen, onDismissRequest = { addOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.wireguard_import_conf)) },
                        onClick = {
                            addOpen = false
                            openConf.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.wireguard_import_qr)) },
                        onClick = {
                            addOpen = false
                            openQr.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.wireguard_create)) },
                        onClick = {
                            addOpen = false
                            onEdit(null)
                        },
                    )
                }
            }
        },
    ) { insets ->
        Column(modifier = Modifier.fillMaxSize().padding(insets)) {
            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (tunnels.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        stringResource(R.string.wireguard_empty),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        stringResource(R.string.wireguard_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.wireguard_qr_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(tunnels, key = { it.id }) { tunnel ->
                        TunnelCard(
                            summary = tunnel,
                            container = container,
                            expanded = expanded == tunnel.id,
                            onToggle = { expanded = if (expanded == tunnel.id) null else tunnel.id },
                            onEdit = { onEdit(tunnel.id) },
                            onDelete = { deleting = tunnel },
                        )
                    }
                }
            }
        }
    }

    deleting?.let { summary ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.wireguard_delete_title, summary.name)) },
            text = { Text(stringResource(R.string.wireguard_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    delete(summary)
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
private fun TunnelCard(
    summary: WireGuardTunnelSummary,
    container: AppContainer,
    expanded: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var failed by remember(summary.id) { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = pinnaceCardBackground()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f).clickable(onClick = onToggle),
            ) {
                Text(summary.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        !expanded -> stringResource(R.string.wireguard_status_unknown)
                        failed -> stringResource(R.string.wireguard_status_failed)
                        else -> stringResource(R.string.wireguard_status_running)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onEdit) {
                Icon(
                    painter = painterResource(R.drawable.symbol_edit),
                    contentDescription = stringResource(R.string.menu_edit),
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    painter = painterResource(R.drawable.symbol_delete),
                    contentDescription = stringResource(R.string.menu_delete),
                )
            }
        }
        if (expanded) {
            HorizontalDivider()
            TunnelStatus(container = container, tunnelId = summary.id, onError = { failed = it })
        }
        Text(
            text = if (expanded) {
                stringResource(R.string.wireguard_hide)
            } else {
                stringResource(R.string.wireguard_check)
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

/**
 * Holds a tunnel lease only while the card is expanded, so viewing status is
 * itself an on-demand start. The lease is released when the card collapses or
 * the screen leaves; the manager then stops the tunnel after its idle grace.
 */
@Composable
private fun TunnelStatus(container: AppContainer, tunnelId: String, onError: (Boolean) -> Unit) {
    val resources = LocalResources.current
    var status by remember(tunnelId) { mutableStateOf<WireGuardStatus?>(null) }
    var error by remember(tunnelId) { mutableStateOf<String?>(null) }
    LaunchedEffect(tunnelId) {
        onError(false)
        val tunnel = container.wireGuard.get(tunnelId)
        if (tunnel == null) {
            error = resources.getString(R.string.wireguard_not_found)
            onError(true)
            return@LaunchedEffect
        }
        val lease = try {
            container.tunnels.acquireTunnel(tunnel.id, tunnel.config)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: failure.javaClass.simpleName
            onError(true)
            return@LaunchedEffect
        }
        try {
            container.tunnels.statusFlow(tunnel.id).collect { status = it }
        } finally {
            lease.release()
        }
    }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        val current = status
        if (error != null) {
            Text(
                stringResource(R.string.wireguard_status_error, error!!),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        } else if (current == null) {
            Text(
                stringResource(R.string.wireguard_status_starting),
                style = MaterialTheme.typography.bodySmall,
            )
        } else {
            if (current.hasHandshake) {
                Text(
                    stringResource(
                        R.string.wireguard_status_handshake,
                        DateUtils.getRelativeTimeSpanString(
                            current.lastHandshakeUnix * 1000,
                            System.currentTimeMillis(),
                            DateUtils.MINUTE_IN_MILLIS,
                        ),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                Text(
                    stringResource(R.string.wireguard_status_no_handshake),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                stringResource(
                    R.string.wireguard_status_traffic,
                    formatBytes(current.rxBytes),
                    formatBytes(current.txBytes),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var index = 0
    while (value >= 1024 && index < units.lastIndex) {
        value /= 1024
        index++
    }
    return String.format(java.util.Locale.getDefault(), "%.1f %s", value, units[index])
}

private fun displayName(context: Context, uri: Uri): String? =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

/**
 * Decodes a QR image from the system photo picker. ZXing is pure Java; no camera
 * permission, GMS or network call is involved.
 */
private fun decodeQr(context: Context, uri: Uri): String? {
    val bitmap = decodeBitmap(context, uri) ?: return null
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return null
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val source = RGBLuminanceSource(width, height, pixels)
    val binary = BinaryBitmap(HybridBinarizer(source))
    val hints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
    )
    return try {
        MultiFormatReader().apply { setHints(hints) }.decode(binary).text
    } catch (_: Exception) {
        null
    }
}

private fun decodeBitmap(context: Context, uri: Uri): Bitmap? = try {
    val source = ImageDecoder.createSource(context.contentResolver, uri)
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = maxOf(info.size.width, info.size.height)
        if (longest > MAX_QR_DIMENSION) {
            val scale = MAX_QR_DIMENSION.toFloat() / longest
            decoder.setTargetSize(
                (info.size.width * scale).toInt().coerceAtLeast(1),
                (info.size.height * scale).toInt().coerceAtLeast(1),
            )
        }
    }
} catch (_: Exception) {
    null
}
