package app.pinnace.android.ui.remote

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.data.ConnectionMode
import app.pinnace.android.data.HostAddress
import app.pinnace.android.data.HostProfile
import app.pinnace.android.remote.CloudflareHost
import app.pinnace.android.remote.TailnetState
import app.pinnace.android.ui.components.ExpressiveGroupCard
import app.pinnace.android.ui.components.SectionHeader
import app.pinnace.android.ui.theme.pinnacePageBackground
import app.pinnace.android.ui.theme.pinnaceTopAppBarColors
import app.pinnace.core.ffi.TailnetPeer
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Tailscale / Headscale account management and peer discovery. Added hosts are saved as standard
 * multi-route device profiles so direct LAN addresses, Tailscale and Cloudflare race together.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TailscaleSettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val tailnet by container.tailnet.state.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val openBrowser = rememberSignInTabLauncher(snackbar)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var advancedOpen by remember { mutableStateOf(false) }
    var resetOpen by remember { mutableStateOf(false) }
    var controlUrl by remember { mutableStateOf("") }
    var authKey by remember { mutableStateOf("") }

    LaunchedEffect(tailnet.authUrl) {
        tailnet.authUrl?.let(openBrowser)
    }
    LaunchedEffect(Unit) {
        container.tailnet.ensureStarted()
        delay(1_500)
        container.tailnet.refreshPeers()
    }

    fun notify(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    fun addTailscale(peer: TailnetPeer) {
        scope.launch {
            val hosts = container.hosts.hosts.first()
            val existing = hosts.firstOrNull {
                it.tailnetIp == peer.ip || it.addresses.any { addr -> addr.host == peer.ip }
            }
            val addedName = peer.name.ifBlank { peer.ip }
            val profile = if (existing != null) {
                existing.copy(
                    name = existing.name.ifBlank { addedName },
                    tailnetIp = peer.ip,
                )
            } else {
                HostProfile(
                    id = UUID.randomUUID().toString(),
                    name = addedName,
                    connectionMode = ConnectionMode.Direct,
                    tailnetIp = peer.ip,
                )
            }
            container.hosts.upsert(profile)
            notify(resources.getString(R.string.remote_added, addedName))
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = pinnacePageBackground(),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.remote_tailscale_title)) },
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
            ExpressiveGroupCard {
                Text(
                    text = stringResource(R.string.remote_tailscale_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TailscaleControls(
                    state = tailnet,
                    onSignIn = { container.tailnet.startSignIn(null, null) },
                    onReopenBrowser = openBrowser,
                    onCancelSignIn = { container.tailnet.cancelSignIn() },
                    onAdvanced = { advancedOpen = true },
                    onReset = { resetOpen = true },
                    onCopyIp = { ip ->
                        scope.launch {
                            clipboard.setClipEntry(ClipData.newPlainText("Tailnet IP", ip).toClipEntry())
                            notify(resources.getString(R.string.remote_ip_copied, ip))
                        }
                    },
                    onSignOut = { scope.launch { container.tailnet.signOut() } },
                )
                if (resetOpen) {
                    AlertDialog(
                        onDismissRequest = { resetOpen = false },
                        title = { Text(stringResource(R.string.remote_reset_title)) },
                        text = { Text(stringResource(R.string.remote_reset_body)) },
                        confirmButton = {
                            Button(
                                onClick = {
                                    resetOpen = false
                                    scope.launch { container.tailnet.reset() }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                            ) {
                                Text(stringResource(R.string.remote_reset))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { resetOpen = false }) {
                                Text(stringResource(R.string.remote_cancel))
                            }
                        },
                    )
                }
                if (advancedOpen) {
                    OutlinedTextField(
                        value = controlUrl,
                        onValueChange = { controlUrl = it },
                        label = { Text(stringResource(R.string.remote_control_server)) },
                        supportingText = { Text(stringResource(R.string.remote_control_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = authKey,
                        onValueChange = { authKey = it },
                        label = { Text(stringResource(R.string.remote_auth_key)) },
                        supportingText = { Text(stringResource(R.string.remote_auth_key_hint)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { advancedOpen = false }) {
                            Text(stringResource(R.string.remote_cancel))
                        }
                        TextButton(
                            onClick = {
                                advancedOpen = false
                                container.tailnet.startSignIn(
                                    controlUrl.takeIf { it.isNotBlank() },
                                    authKey.takeIf { it.isNotBlank() },
                                )
                            },
                        ) {
                            Text(stringResource(R.string.remote_sign_in))
                        }
                    }
                }
                tailnet.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }

            if (tailnet.peers.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(stringResource(R.string.remote_peers))
                    ExpressiveGroupCard {
                        tailnet.peers.forEach { peer ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(peer.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = peer.ip,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(onClick = { addTailscale(peer) }) {
                                    Text(stringResource(R.string.remote_add))
                                }
                            }
                        }
                    }
                }
            } else if (tailnet.signedIn) {
                Text(
                    text = stringResource(R.string.remote_no_peers),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

/**
 * Cloudflare account sign-in and D1 mailbox host discovery. Added hosts stay standard multi-route
 * profiles so direct LAN addresses, Tailscale and Cloudflare race together.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudflareSettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val cloudflare by container.cloudflare.state.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val openBrowser = rememberSignInTabLauncher(snackbar)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var cloudflareHosts by remember { mutableStateOf<List<CloudflareHost>>(emptyList()) }
    var cloudflareLoading by remember { mutableStateOf(false) }
    var cloudflareError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(cloudflare.authUrl) {
        cloudflare.authUrl?.let(openBrowser)
    }
    LaunchedEffect(cloudflare.signedIn) {
        if (!cloudflare.signedIn) {
            cloudflareHosts = emptyList()
            return@LaunchedEffect
        }
        cloudflareLoading = true
        cloudflareError = null
        cloudflareHosts = runCatching { container.cloudflare.hosts() }
            .onFailure { cloudflareError = it.message }
            .getOrDefault(emptyList())
        cloudflareLoading = false
    }

    fun notify(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    fun addCloudflare(host: CloudflareHost) {
        scope.launch {
            val hosts = container.hosts.hosts.first()
            val existing = hosts.firstOrNull {
                it.cloudflareTargetKey == host.key || it.hostKey == host.key
            }
            val fallbackName = host.name.ifBlank { host.addresses.firstOrNull() ?: "Pinnace host" }
            val profile = if (existing != null) {
                existing.copy(
                    name = existing.name.ifBlank { fallbackName },
                    addresses = if (existing.addresses.isEmpty()) {
                        host.addresses.map { HostAddress(it) }
                    } else {
                        existing.addresses
                    },
                    cloudflareTargetKey = host.key,
                )
            } else {
                HostProfile(
                    id = UUID.randomUUID().toString(),
                    name = fallbackName,
                    addresses = host.addresses.map { HostAddress(it) },
                    connectionMode = ConnectionMode.Direct,
                    cloudflareTargetKey = host.key,
                )
            }
            container.hosts.upsert(profile)
            notify(resources.getString(R.string.remote_added, profile.name))
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = pinnacePageBackground(),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.remote_cloudflare_title)) },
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
            ExpressiveGroupCard {
                Text(
                    text = stringResource(R.string.remote_cloudflare_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when {
                    !cloudflare.configured -> Text(
                        text = stringResource(R.string.remote_not_configured),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    !cloudflare.signedIn -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (cloudflare.busy) {
                            Text(
                                text = stringResource(R.string.remote_signing_in),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            cloudflare.authUrl?.let { url ->
                                TextButton(onClick = { openBrowser(url) }) {
                                    Text(stringResource(R.string.remote_open_browser))
                                }
                            }
                            TextButton(onClick = { container.cloudflare.cancelSignIn() }) {
                                Text(stringResource(R.string.remote_cancel))
                            }
                        } else {
                            TextButton(onClick = { container.cloudflare.startSignIn() }) {
                                Text(stringResource(R.string.remote_sign_in))
                            }
                        }
                    }

                    else -> Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.remote_connected),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = { scope.launch { container.cloudflare.signOut() } }) {
                            Text(stringResource(R.string.remote_sign_out))
                        }
                    }
                }
                cloudflare.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }

            if (cloudflare.signedIn) {
                when {
                    cloudflareLoading -> Text(
                        text = stringResource(R.string.remote_connecting),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )

                    cloudflareHosts.isEmpty() -> Text(
                        text = cloudflareError ?: stringResource(R.string.remote_no_cloudflare_hosts),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )

                    else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(stringResource(R.string.remote_cloudflare_hosts))
                        ExpressiveGroupCard {
                            cloudflareHosts.forEach { host ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(host.name, style = MaterialTheme.typography.bodyMedium)
                                        host.addresses.firstOrNull()?.let {
                                            Text(
                                                text = it,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    TextButton(onClick = { addCloudflare(host) }) {
                                        Text(stringResource(R.string.remote_add))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberSignInTabLauncher(snackbar: SnackbarHostState): (String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val unavailableMessage = stringResource(R.string.remote_browser_unavailable)

    return remember(context, scope, snackbar, unavailableMessage) {
        { url ->
            try {
                CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url))
            } catch (_: ActivityNotFoundException) {
                scope.launch { snackbar.showSnackbar(unavailableMessage) }
            }
        }
    }
}

@Composable
private fun TailscaleControls(
    state: TailnetState,
    onSignIn: () -> Unit,
    onReopenBrowser: (String) -> Unit,
    onCancelSignIn: () -> Unit,
    onAdvanced: () -> Unit,
    onReset: () -> Unit,
    onCopyIp: (String) -> Unit,
    onSignOut: () -> Unit,
) {
    if (!state.signedIn) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.busy) {
                Text(
                    text = stringResource(R.string.remote_signing_in),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                state.authUrl?.let { url ->
                    TextButton(onClick = { onReopenBrowser(url) }) {
                        Text(stringResource(R.string.remote_open_browser))
                    }
                }
                TextButton(onClick = onCancelSignIn) {
                    Text(stringResource(R.string.remote_cancel))
                }
            } else {
                TextButton(onClick = onSignIn) { Text(stringResource(R.string.remote_sign_in)) }
                TextButton(onClick = onAdvanced) { Text(stringResource(R.string.remote_advanced)) }
                Button(
                    onClick = onReset,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.remote_reset))
                }
            }
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (state.status?.connected == true) {
                    stringResource(R.string.remote_connected)
                } else {
                    stringResource(R.string.remote_connecting)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            state.status?.ipv4?.takeIf { it.isNotBlank() }?.let { ip ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.remote_tailnet_ip) + ": " + ip,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    IconButton(onClick = { onCopyIp(ip) }) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_content_copy),
                            contentDescription = stringResource(R.string.remote_copy_ip),
                        )
                    }
                }
            }
        }
        TextButton(onClick = onSignOut) { Text(stringResource(R.string.remote_sign_out)) }
    }
}
