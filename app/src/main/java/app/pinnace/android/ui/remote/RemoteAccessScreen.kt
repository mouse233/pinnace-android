package app.pinnace.android.ui.remote

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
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
import app.pinnace.core.ffi.TailnetPeer
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Signing in to Tailscale and Cloudflare, and saving the hosts each makes discoverable as ordinary
 * Pinnace device profiles. Nothing here admits a device: the first connection still pairs (or asks
 * for the Mac's login password) exactly as a direct one does.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteAccessScreen(container: AppContainer, onBack: () -> Unit) {
    val tailnet by container.tailnet.state.collectAsState()
    val cloudflare by container.cloudflare.state.collectAsState()
    val resources = LocalResources.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var cloudflareHosts by remember { mutableStateOf<List<CloudflareHost>>(emptyList()) }
    var cloudflareLoading by remember { mutableStateOf(false) }
    var cloudflareError by remember { mutableStateOf<String?>(null) }
    var advancedOpen by remember { mutableStateOf(false) }
    var controlUrl by remember { mutableStateOf("") }
    var authKey by remember { mutableStateOf("") }

    fun openBrowser(url: String) {
        try {
            uriHandler.openUri(url)
        } catch (_: Exception) {
        }
    }

    LaunchedEffect(tailnet.authUrl) {
        tailnet.authUrl?.let(::openBrowser)
    }
    LaunchedEffect(cloudflare.authUrl) {
        cloudflare.authUrl?.let(::openBrowser)
    }
    LaunchedEffect(Unit) {
        container.tailnet.ensureStarted()
        delay(1_500)
        container.tailnet.refreshPeers()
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

    fun addTailscale(peer: TailnetPeer) {
        scope.launch {
            val hosts = container.hosts.hosts.first()
            val existing = hosts.firstOrNull {
                it.connectionMode == ConnectionMode.Tailscale && it.tailnetIp == peer.ip
            }
            val addedName = peer.name.ifBlank { peer.ip }
            if (existing == null) {
                container.hosts.upsert(
                    HostProfile(
                        id = UUID.randomUUID().toString(),
                        name = addedName,
                        connectionMode = ConnectionMode.Tailscale,
                        tailnetIp = peer.ip,
                    ),
                )
            }
            notify(resources.getString(R.string.remote_added, addedName))
        }
    }

    fun addCloudflare(host: CloudflareHost) {
        scope.launch {
            val hosts = container.hosts.hosts.first()
            val existing = hosts.firstOrNull {
                it.cloudflareTargetKey == host.key ||
                    (it.connectionMode == ConnectionMode.Cloudflare && it.hostKey == host.key)
            }
            val fallbackName = host.name.ifBlank { host.addresses.firstOrNull() ?: "Pinnace host" }
            val profile = if (existing != null) {
                existing.copy(
                    name = existing.name.ifBlank { fallbackName },
                    addresses = host.addresses.map { HostAddress(it) },
                    connectionMode = ConnectionMode.Cloudflare,
                    cloudflareTargetKey = host.key,
                )
            } else {
                HostProfile(
                    id = UUID.randomUUID().toString(),
                    name = fallbackName,
                    addresses = host.addresses.map { HostAddress(it) },
                    connectionMode = ConnectionMode.Cloudflare,
                    cloudflareTargetKey = host.key,
                )
            }
            container.hosts.upsert(profile)
            notify(resources.getString(R.string.remote_added, profile.name))
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.remote_access_title)) },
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
                SectionHeader(stringResource(R.string.remote_tailscale_title))
                ExpressiveGroupCard {
                    Text(
                        text = stringResource(R.string.remote_tailscale_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TailscaleControls(
                        state = tailnet,
                        onSignIn = { container.tailnet.startSignIn(null, null) },
                        onReopenBrowser = ::openBrowser,
                        onCancelSignIn = { container.tailnet.cancelSignIn() },
                        onAdvanced = { advancedOpen = true },
                        onSignOut = { scope.launch { container.tailnet.signOut() } },
                    )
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
                    if (tailnet.peers.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.remote_peers),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        tailnet.peers.forEach { peer ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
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
                    } else if (tailnet.signedIn) {
                        Text(
                            text = stringResource(R.string.remote_no_peers),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.remote_cloudflare_title))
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

                        else -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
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
                            when {
                                cloudflareLoading -> Text(
                                    text = stringResource(R.string.remote_connecting),
                                    style = MaterialTheme.typography.bodySmall,
                                )

                                cloudflareHosts.isEmpty() -> Text(
                                    text = cloudflareError
                                        ?: stringResource(R.string.remote_no_cloudflare_hosts),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                else -> {
                                    Text(
                                        text = stringResource(R.string.remote_cloudflare_hosts),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                    cloudflareHosts.forEach { host ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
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
                    cloudflare.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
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
            }
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(
                text = if (state.status?.connected == true) {
                    stringResource(R.string.remote_connected)
                } else {
                    stringResource(R.string.remote_connecting)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            state.status?.ipv4?.takeIf { it.isNotBlank() }?.let { ip ->
                Text(
                    text = stringResource(R.string.remote_tailnet_ip) + ": " + ip,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        TextButton(onClick = onSignOut) { Text(stringResource(R.string.remote_sign_out)) }
    }
}
