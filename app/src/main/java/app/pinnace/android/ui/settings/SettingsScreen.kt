package app.pinnace.android.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.data.AppSettings
import app.pinnace.android.data.RemoteSkin
import app.pinnace.android.data.ThemeMode
import app.pinnace.android.ui.components.ExpressiveGroupCard
import app.pinnace.android.ui.components.ExpressiveSingleChoiceGroup
import app.pinnace.android.ui.components.SectionHeader
import app.pinnace.android.ui.components.TonalCircleIcon
import app.pinnace.android.ui.components.TonalCircleIconSize
import app.pinnace.android.ui.components.TrailingChevron
import app.pinnace.android.ui.components.expressiveSegmentedListColors
import app.pinnace.android.ui.navigation.LegalDocumentKind
import app.pinnace.android.ui.theme.pinnacePageBackground
import app.pinnace.android.ui.theme.pinnaceTopAppBarColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onTailscale: () -> Unit,
    onCloudflare: () -> Unit,
    onWireGuard: () -> Unit,
    onDataUsage: () -> Unit,
    onDiagnostics: () -> Unit,
    onLegalDocument: (LegalDocumentKind) -> Unit,
) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val tailnet by container.tailnet.state.collectAsStateWithLifecycle()
    val cloudflare by container.cloudflare.state.collectAsStateWithLifecycle()
    val wireGuardTunnels by container.wireGuard.tunnels.collectAsStateWithLifecycle(emptyList())
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val versionName = remember {
        try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (_: Exception) {
            null
        } ?: "0.1.0-alpha"
    }
    val uriHandler = LocalUriHandler.current

    fun notify(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    val segmentedColors = expressiveSegmentedListColors()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = pinnacePageBackground(),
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
                                style = MaterialTheme.typography.bodyMedium,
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
                        Text(
                            text = stringResource(R.string.settings_tailscale),
                            style = MaterialTheme.typography.titleMedium,
                        )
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
                        Text(
                            text = stringResource(R.string.settings_cloudflare),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }

                    SegmentedListItem(
                        onClick = onWireGuard,
                        shapes = ListItemDefaults.segmentedShapes(2, 3),
                        colors = segmentedColors,
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = { TonalCircleIcon(R.drawable.symbol_wireguard) },
                        supportingContent = {
                            Text(
                                pluralStringResource(
                                    R.plurals.wireguard_tunnels_count,
                                    wireGuardTunnels.size,
                                    wireGuardTunnels.size,
                                ),
                            )
                        },
                        trailingContent = { TrailingChevron() },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.settings_wireguard),
                                style = MaterialTheme.typography.titleMedium,
                            )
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
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.settings_data))
                SegmentedListItem(
                    onClick = onDataUsage,
                    shapes = ListItemDefaults.segmentedShapes(0, 1),
                    colors = segmentedColors,
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { TonalCircleIcon(R.drawable.symbol_data_usage) },
                    supportingContent = { Text(stringResource(R.string.settings_data_usage_body)) },
                    trailingContent = { TrailingChevron() },
                ) {
                    Text(
                        text = stringResource(R.string.settings_data_usage),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.settings_diagnostics))
                SegmentedListItem(
                    onClick = onDiagnostics,
                    shapes = ListItemDefaults.segmentedShapes(0, 1),
                    colors = segmentedColors,
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { TonalCircleIcon(R.drawable.symbol_terminal) },
                    trailingContent = { TrailingChevron() },
                ) {
                    Text(
                        text = stringResource(R.string.settings_diagnostics_info),
                        style = MaterialTheme.typography.titleMedium,
                    )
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
                                    .size(TonalCircleIconSize)
                                    .clip(CircleShape),
                            )
                        },
                        supportingContent = {
                            Text(stringResource(R.string.about_version, versionName.removePrefix("v")))
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleMedium,
                        )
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
                        Text(
                            text = stringResource(R.string.about_repository),
                            style = MaterialTheme.typography.titleMedium,
                        )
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
                        Text(
                            text = stringResource(R.string.about_license),
                            style = MaterialTheme.typography.titleMedium,
                        )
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
                        Text(
                            text = stringResource(R.string.about_third_party_licenses),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }

            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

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
