package app.pinnace.android.ui.wireguard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.ui.theme.pinnaceCardBackground
import app.pinnace.android.ui.theme.pinnacePageBackground
import app.pinnace.android.ui.theme.pinnaceTopAppBarColors
import app.pinnace.wireguard.DEFAULT_MTU
import app.pinnace.wireguard.WireGuardConfig
import app.pinnace.wireguard.WireGuardNative
import app.pinnace.wireguard.WireGuardPeer
import app.pinnace.wireguard.WireGuardTunnel
import java.util.UUID
import kotlinx.coroutines.launch

private class PeerField(
    publicKey: String = "",
    presharedKey: String = "",
    endpoint: String = "",
    allowedIPs: String = "",
    keepalive: String = "0",
) {
    var publicKey by mutableStateOf(publicKey)
    var presharedKey by mutableStateOf(presharedKey)
    var endpoint by mutableStateOf(endpoint)
    var allowedIPs by mutableStateOf(allowedIPs)
    var keepalive by mutableStateOf(keepalive)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WireGuardEditScreen(
    container: AppContainer,
    tunnelId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var name by remember { mutableStateOf("") }
    var privateKey by remember { mutableStateOf("") }
    var addresses by remember { mutableStateOf("") }
    var dns by remember { mutableStateOf("") }
    var mtu by remember { mutableStateOf(DEFAULT_MTU.toString()) }
    var listenPort by remember { mutableStateOf("0") }
    var showSecrets by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var importedAt by remember { mutableStateOf(0L) }
    val peers = remember { mutableStateListOf(PeerField()) }

    LaunchedEffect(tunnelId) {
        if (tunnelId == null) return@LaunchedEffect
        val tunnel = container.wireGuard.get(tunnelId)
        if (tunnel == null) {
            error = resources.getString(R.string.wireguard_not_found)
            return@LaunchedEffect
        }
        importedAt = tunnel.importedAtEpochMs
        name = tunnel.name
        privateKey = tunnel.config.privateKey
        addresses = tunnel.config.addresses.joinToString(", ")
        dns = tunnel.config.dns.joinToString(", ")
        mtu = tunnel.config.mtu.toString()
        listenPort = tunnel.config.listenPort.toString()
        peers.clear()
        tunnel.config.peers.forEach { peer ->
            peers.add(
                PeerField(
                    publicKey = peer.publicKey,
                    presharedKey = peer.presharedKey,
                    endpoint = peer.endpoint,
                    allowedIPs = peer.allowedIPs.joinToString(", "),
                    keepalive = peer.persistentKeepalive.toString(),
                ),
            )
        }
        if (peers.isEmpty()) peers.add(PeerField())
    }

    fun split(text: String): List<String> =
        text.split(',').map(String::trim).filter(String::isNotEmpty)

    fun save() {
        error = null
        val label = name.trim()
        if (label.isEmpty()) {
            error = resources.getString(R.string.wireguard_name_required)
            return
        }
        fun number(text: String): Int? {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return 0
            return trimmed.toIntOrNull() ?: run {
                error = resources.getString(R.string.wireguard_number_required)
                null
            }
        }
        val mtuValue = number(mtu) ?: return
        val listenPortValue = number(listenPort) ?: return
        val parsedPeers = mutableListOf<WireGuardPeer>()
        for (peer in peers) {
            val keepalive = number(peer.keepalive) ?: return
            parsedPeers += WireGuardPeer(
                publicKey = peer.publicKey.trim(),
                presharedKey = peer.presharedKey.trim(),
                endpoint = peer.endpoint.trim(),
                allowedIPs = split(peer.allowedIPs),
                persistentKeepalive = keepalive,
            )
        }
        val config = WireGuardConfig(
            privateKey = privateKey.trim(),
            addresses = split(addresses),
            dns = split(dns),
            mtu = mtuValue,
            listenPort = listenPortValue,
            peers = parsedPeers,
        )
        scope.launch {
            busy = true
            try {
                WireGuardNative.validate(config)
                val tunnel = WireGuardTunnel(
                    id = tunnelId ?: UUID.randomUUID().toString(),
                    name = label,
                    config = config,
                    importedAtEpochMs = importedAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
                )
                container.wireGuard.save(tunnel)
                onSaved()
            } catch (failure: Exception) {
                error = failure.message ?: failure.javaClass.simpleName
            } finally {
                busy = false
            }
        }
    }

    Scaffold(
        containerColor = pinnacePageBackground(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (tunnelId == null) R.string.wireguard_add_title
                            else R.string.wireguard_edit_title,
                        ),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_arrow_back),
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                actions = {
                    TextButton(onClick = ::save, enabled = !busy) {
                        Text(stringResource(R.string.save))
                    }
                },
                colors = pinnaceTopAppBarColors(),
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
                label = { Text(stringResource(R.string.wireguard_name_label)) },
                placeholder = { Text(stringResource(R.string.wireguard_name_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = privateKey,
                onValueChange = { privateKey = it },
                label = { Text(stringResource(R.string.wireguard_private_key)) },
                singleLine = true,
                visualTransformation = secret(showSecrets),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = mtu,
                    onValueChange = { mtu = it },
                    label = { Text(stringResource(R.string.wireguard_mtu)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = listenPort,
                    onValueChange = { listenPort = it },
                    label = { Text(stringResource(R.string.wireguard_listen_port)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1.4f),
                )
            }
            OutlinedTextField(
                value = addresses,
                onValueChange = { addresses = it },
                label = { Text(stringResource(R.string.wireguard_addresses)) },
                placeholder = { Text(stringResource(R.string.wireguard_addresses_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = dns,
                onValueChange = { dns = it },
                label = { Text(stringResource(R.string.wireguard_dns)) },
                placeholder = { Text(stringResource(R.string.wireguard_dns_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.wireguard_peers),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { showSecrets = !showSecrets }) {
                    Text(
                        stringResource(
                            if (showSecrets) R.string.wireguard_hide_secret
                            else R.string.wireguard_show_secret,
                        ),
                    )
                }
            }
            peers.forEachIndexed { index, peer ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = pinnaceCardBackground()),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.wireguard_peer, index + 1),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            if (peers.size > 1) {
                                IconButton(onClick = { peers.removeAt(index) }) {
                                    Icon(
                                        painter = painterResource(R.drawable.symbol_close),
                                        contentDescription = stringResource(R.string.wireguard_remove_peer),
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = peer.publicKey,
                            onValueChange = { peer.publicKey = it },
                            label = { Text(stringResource(R.string.wireguard_public_key)) },
                            singleLine = true,
                            visualTransformation = secret(showSecrets),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = peer.presharedKey,
                            onValueChange = { peer.presharedKey = it },
                            label = { Text(stringResource(R.string.wireguard_preshared_key)) },
                            singleLine = true,
                            visualTransformation = secret(showSecrets),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = peer.endpoint,
                            onValueChange = { peer.endpoint = it },
                            label = { Text(stringResource(R.string.wireguard_endpoint)) },
                            placeholder = { Text(stringResource(R.string.wireguard_endpoint_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = peer.allowedIPs,
                            onValueChange = { peer.allowedIPs = it },
                            label = { Text(stringResource(R.string.wireguard_allowed_ips)) },
                            placeholder = { Text(stringResource(R.string.wireguard_allowed_ips_hint)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = peer.keepalive,
                            onValueChange = { peer.keepalive = it },
                            label = { Text(stringResource(R.string.wireguard_keepalive)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            TextButton(onClick = { peers.add(PeerField()) }) {
                Icon(painter = painterResource(R.drawable.symbol_add), contentDescription = null)
                Text(stringResource(R.string.wireguard_add_peer))
            }

            error?.let {
                Text(
                    stringResource(R.string.wireguard_invalid, it),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

private fun secret(show: Boolean): VisualTransformation =
    if (show) VisualTransformation.None else PasswordVisualTransformation()
