package app.pinnace.android.ui

import android.content.res.Resources
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.data.AppSettings
import app.pinnace.android.data.ThemeMode
import app.pinnace.android.session.AdmissionPrompts
import app.pinnace.android.session.ConnectedHost
import app.pinnace.android.session.SessionException
import app.pinnace.android.session.SessionFailure
import app.pinnace.android.ui.connect.ConnectScreen
import app.pinnace.android.ui.devices.AddDeviceScreen
import app.pinnace.android.ui.devices.DevicesScreen
import app.pinnace.android.ui.edit.EditHostScreen
import app.pinnace.android.ui.navigation.DepthChild
import app.pinnace.android.ui.navigation.DepthDetail
import app.pinnace.android.ui.navigation.DepthLeaf
import app.pinnace.android.ui.navigation.DepthRoot
import app.pinnace.android.ui.navigation.DepthSession
import app.pinnace.android.ui.navigation.PinnaceNavigationTransitions
import app.pinnace.android.ui.navigation.PinnaceNavigator
import app.pinnace.android.ui.navigation.Route
import app.pinnace.android.ui.navigation.routeDepthMetadata
import app.pinnace.android.ui.remote.PipController
import app.pinnace.android.ui.remote.RemoteScreen
import app.pinnace.android.ui.settings.DataUsageScreen
import app.pinnace.android.ui.settings.DiagnosticsScreen
import app.pinnace.android.ui.settings.LegalDocumentScreen
import app.pinnace.android.ui.settings.SettingsScreen
import app.pinnace.android.ui.theme.PinnaceTheme
import app.pinnace.android.ui.theme.pinnacePageBackground
import app.pinnace.core.ffi.AuthenticationFailure
import app.pinnace.core.ffi.CodeRejection
import app.pinnace.core.ffi.Failure
import app.pinnace.core.ffi.MacUser

@Composable
fun PinnaceApp(container: AppContainer, pip: PipController? = null) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val scope = rememberCoroutineScope()
    // Edge-to-edge reapplies its system bar defaults on configuration changes. Observe the
    // system configuration even when the app theme is fixed so our status bar policy runs again.
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.themeMode) {
        ThemeMode.System -> systemDark
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    PinnaceTheme(darkTheme = dark) {
        // Stable host keys survive process death; the live ConnectedHost does not and is owned by
        // the navigator (see PinnaceNavigator.discardRestoredRemote).
        val backStack = rememberNavBackStack(Route.Devices)
        val navigator = remember(backStack) { PinnaceNavigator(backStack) }
        val remote = backStack.lastOrNull() as? Route.Remote
        var editingRemoteHost by remember(remote) { mutableStateOf(false) }
        val window = LocalActivity.current?.window
        // The remote screen paints black behind the transparent status bar. Its host editor
        // covers that surface with the app theme while the session stays connected.
        val showRemoteSurface = remote != null && navigator.sessionFor(remote.profileId) != null && !editingRemoteHost
        SideEffect {
            window?.let {
                WindowCompat.getInsetsController(it, it.decorView).isAppearanceLightStatusBars =
                    !dark && !showRemoteSurface
            }
        }

        // Scenes are translucent while they move and fade, so the window surface behind them shows
        // through. This fixed, opaque layer sits outside every navigation transition and keeps the
        // background stable; only the scenes animate above it.
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = pinnacePageBackground(),
        ) {
            SharedTransitionLayout {
                NavDisplay(
                    backStack = backStack,
                    onBack = { navigator.goBack() },
                    entryDecorators = listOf(
                        rememberSaveableStateHolderNavEntryDecorator(),
                        rememberViewModelStoreNavEntryDecorator(),
                    ),
                    sharedTransitionScope = this,
                    transitionSpec = {
                        PinnaceNavigationTransitions.forward(initialState, targetState)
                    },
                    popTransitionSpec = {
                        PinnaceNavigationTransitions.backward(initialState, targetState)
                    },
                    entryProvider = entryProvider {
                        entry<Route.Devices>(metadata = routeDepthMetadata(DepthRoot)) {
                            DevicesScreen(
                                container = container,
                                onAdd = { navigator.addDevice() },
                                onOpen = { profileId, hostName -> navigator.connect(profileId, hostName) },
                                onEdit = { navigator.editHost(it) },
                                onSettings = { navigator.openSettings() },
                            )
                        }

                        entry<Route.AddDevice>(metadata = routeDepthMetadata(DepthChild)) {
                            AddDeviceScreen(
                                container = container,
                                onBack = dropUnlessResumed { navigator.goBack() },
                                onConfigure = { found ->
                                    navigator.configureDiscovered(
                                        name = found.name,
                                        host = found.host,
                                        port = found.port,
                                    )
                                },
                                onOpenTailnetHost = {
                                    navigator.openDiscoveredTailnetHost(
                                        profileId = it.id,
                                        isPaired = it.isPaired,
                                        hostName = it.displayName,
                                    )
                                },
                                onManual = dropUnlessResumed { navigator.addHostManually() },
                            )
                        }

                        entry<Route.Settings>(metadata = routeDepthMetadata(DepthChild)) {
                            SettingsScreen(
                                container = container,
                                onBack = dropUnlessResumed { navigator.goBack() },
                                onTailscale = { navigator.openTailscale() },
                                onCloudflare = { navigator.openCloudflare() },
                                onWireGuard = { navigator.openWireGuard() },
                                onDataUsage = { navigator.openDataUsage() },
                                onDiagnostics = { navigator.openDiagnostics() },
                                onLegalDocument = { navigator.openLegalDocument(it) },
                            )
                        }

                        entry<Route.TailscaleSettings>(metadata = routeDepthMetadata(DepthDetail)) {
                            app.pinnace.android.ui.remote.TailscaleSettingsScreen(
                                container = container,
                                onBack = dropUnlessResumed { navigator.goBack() },
                            )
                        }

                        entry<Route.CloudflareSettings>(metadata = routeDepthMetadata(DepthDetail)) {
                            app.pinnace.android.ui.remote.CloudflareSettingsScreen(
                                container = container,
                                onBack = dropUnlessResumed { navigator.goBack() },
                            )
                        }

                        entry<Route.LegalDocument>(metadata = routeDepthMetadata(DepthDetail)) { route ->
                            LegalDocumentScreen(
                                kind = route.kind,
                                onBack = dropUnlessResumed { navigator.goBack() },
                            )
                        }

                        entry<Route.Diagnostics>(metadata = routeDepthMetadata(DepthDetail)) {
                            DiagnosticsScreen(
                                onBack = dropUnlessResumed { navigator.goBack() },
                            )
                        }

                        entry<Route.DataUsage>(metadata = routeDepthMetadata(DepthDetail)) {
                            DataUsageScreen(
                                container = container,
                                onBack = dropUnlessResumed { navigator.goBack() },
                            )
                        }

                        entry<Route.WireGuardTunnels>(metadata = routeDepthMetadata(DepthDetail)) {
                            app.pinnace.android.ui.wireguard.WireGuardTunnelsScreen(
                                container = container,
                                onBack = dropUnlessResumed { navigator.goBack() },
                                onEdit = { navigator.editWireGuardTunnel(it) },
                            )
                        }

                        entry<Route.WireGuardEdit>(metadata = routeDepthMetadata(DepthLeaf)) { route ->
                            app.pinnace.android.ui.wireguard.WireGuardEditScreen(
                                container = container,
                                tunnelId = route.tunnelId,
                                onBack = dropUnlessResumed { navigator.goBack() },
                                onSaved = dropUnlessResumed { navigator.goBack() },
                            )
                        }

                        entry<Route.EditHost>(metadata = routeDepthMetadata(DepthDetail)) { route ->
                            EditHostScreen(
                                hosts = container.hosts,
                                wireGuard = container.wireGuard,
                                probe = container.probe,
                                profileId = route.profileId,
                                onBack = dropUnlessResumed { navigator.goBack() },
                                onSaved = dropUnlessResumed {
                                    navigator.finishEditingHost()
                                },
                                draftName = route.draftName,
                                draftHost = route.draftHost,
                                draftPort = route.draftPort,
                                tailnet = container.tailnet,
                                cloudflare = container.cloudflare,
                            )
                        }

                        entry<Route.Connect>(metadata = routeDepthMetadata(DepthChild)) { route ->
                            val reconnect = remember(route.profileId) {
                                reconnectFactory(container, route.profileId)
                            }
                            ConnectScreen(
                                container = container,
                                profileId = route.profileId,
                                initialHostName = route.hostName,
                                reconnect = reconnect,
                                onCancel = dropUnlessResumed { navigator.goBack() },
                                onSessionReady = { navigator.onSessionReady(it) },
                            )
                        }

                        entry<Route.Remote>(metadata = routeDepthMetadata(DepthSession)) { route ->
                            val active = navigator.sessionFor(route.profileId)
                            if (active == null) {
                                // Restored from process death: the session did not survive.
                                LaunchedEffect(route) { navigator.discardRestoredRemote() }
                            } else {
                                // Release after the pop transition, never before it: the outgoing
                                // Remote entry keeps rendering (and streaming) while it fades out.
                                DisposableEffect(active) {
                                    onDispose { navigator.releaseSession(route.profileId, active) }
                                }
                                RemoteScreen(
                                    connected = active.connected,
                                    session = active.session,
                                    initialLauncherPrepared = active.launcherPrepared,
                                    hostName = active.connected.host.computerName,
                                    hosts = container.hosts,
                                    previews = container.previews,
                                    credentials = container.credentials,
                                    wireGuard = container.wireGuard,
                                    probe = container.probe,
                                    onLeave = { navigator.goBack() },
                                    editingHost = editingRemoteHost,
                                    onEditingHostChange = { editingRemoteHost = it },
                                    remoteSkin = settings.remoteSkin,
                                    autoKeyboard = settings.autoKeyboard,
                                    onAutoKeyboardChange = { enabled ->
                                        scope.launch { container.settings.setAutoKeyboard(enabled) }
                                    },
                                    pip = pip,
                                    tailnet = container.tailnet,
                                    cloudflare = container.cloudflare,
                                )
                            }
                        }
                    },
                )
            }
        }
    }
}

/**
 * A session cannot answer a pairing code or a password prompt in place, so a reconnect only works
 * when admission needs neither. The saved credential covers a host that asks for its password again.
 */
private fun reconnectFactory(
    container: AppContainer,
    profileId: String,
): suspend () -> ConnectedHost = suspend {
    container.connector.connect(
        profileId = profileId,
        clientName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android",
        prompts = object : AdmissionPrompts {
            override suspend fun enterCode(
                hostName: String,
                previous: CodeRejection?,
            ): String? = null

            override suspend fun enterPassword(
                user: MacUser,
                rejected: Boolean,
            ): String? =
                container.credentials.load(profileId)
                    ?: throw SessionException(
                        SessionFailure.Unknown(
                            "the host asks for its password before each connection; save it for " +
                                "biometric unlock to reconnect automatically.",
                        ),
                    )
        },
    )
}

internal fun protocolVersionText(resources: Resources, peer: UByte, own: UByte): String =
    if (peer > own) {
        resources.getString(R.string.failure_protocol_update_app, peer.toInt(), own.toInt())
    } else {
        resources.getString(R.string.failure_protocol_update_host, peer.toInt(), own.toInt())
    }

@Composable
fun sessionFailureText(failure: SessionFailure): String = when (failure) {
    SessionFailure.NoAddresses -> stringResource(R.string.failure_no_addresses)
    SessionFailure.LocalNetworkPermissionRequired -> stringResource(R.string.local_network_denied)
    is SessionFailure.Unreachable -> stringResource(R.string.failure_unreachable)
    is SessionFailure.WireGuardUnavailable ->
        stringResource(R.string.failure_wireguard, failure.detail)

    is SessionFailure.RemoteRouteUnavailable ->
        stringResource(R.string.failure_remote_route, failure.detail)

    SessionFailure.HostIdentityMismatch -> stringResource(R.string.failure_host_changed)
    SessionFailure.Cancelled -> stringResource(R.string.cancelled)
    is SessionFailure.IdentityUnavailable -> stringResource(R.string.failure_identity)
    is SessionFailure.ProtocolError -> stringResource(R.string.failure_protocol, failure.detail)
    // The preamble says which end is older: the numbers are the host's and this app's, in that order.
    is SessionFailure.ProtocolVersion ->
        protocolVersionText(LocalResources.current, failure.peer, failure.own)

    is SessionFailure.Network -> stringResource(R.string.failure_network, failure.detail)
    SessionFailure.Closed -> stringResource(R.string.failure_closed)
    is SessionFailure.HostRefused -> when (failure.reason) {
        AuthenticationFailure.WRONG_PASSWORD -> stringResource(R.string.failure_password)
        AuthenticationFailure.PAIRING_CLOSED -> stringResource(R.string.failure_pairing_closed)
        AuthenticationFailure.CODES_USED_UP -> stringResource(R.string.failure_codes_used_up)
        AuthenticationFailure.PASSWORD_LOCKED -> stringResource(R.string.failure_password_locked)
        AuthenticationFailure.PASSWORD_BUSY -> stringResource(R.string.failure_password_busy)
        AuthenticationFailure.DENIED -> stringResource(R.string.failure_denied)
    }

    is SessionFailure.HostFailed -> failureText(failure.failure)

    is SessionFailure.ReconnectFailed ->
        stringResource(R.string.failure_reconnect, sessionFailureText(failure.cause))

    is SessionFailure.VideoUnavailable -> stringResource(R.string.failure_video, failure.detail)
    is SessionFailure.Unknown -> stringResource(R.string.failure_unknown, failure.detail)
}

/**
 * The host's own reason, worded so the person can act on it. Every protocol `Failure` case has a
 * message; `Other` keeps the Mac's or a plugin's wording.
 */
@Composable
fun failureText(failure: Failure): String = when (failure) {
    Failure.Accessibility -> stringResource(R.string.failure_accessibility)
    Failure.ScreenRecording, Failure.AudioRecording ->
        stringResource(R.string.failure_screen_recording)

    Failure.VirtualDisplay -> stringResource(R.string.failure_virtual_display)
    Failure.UnsupportedCodecs -> stringResource(R.string.failure_codecs)
    Failure.ScreenLocked -> stringResource(R.string.failure_screen_locked)
    Failure.NoMenuBar -> stringResource(R.string.failure_no_menu_bar)
    Failure.Changed -> stringResource(R.string.failure_changed)
    Failure.NotInDock -> stringResource(R.string.failure_not_in_dock)
    Failure.NotResponding -> stringResource(R.string.failure_not_responding)
    Failure.NoWindow -> stringResource(R.string.failure_no_window)
    Failure.WindowGone -> stringResource(R.string.failure_window_gone)
    Failure.WindowUnreachable -> stringResource(R.string.failure_window_unreachable)
    Failure.CannotMove -> stringResource(R.string.failure_cannot_move)
    Failure.NoCloseButton -> stringResource(R.string.failure_no_close_button)
    Failure.StillOpen -> stringResource(R.string.failure_still_open)
    is Failure.OpenFailed -> stringResource(R.string.failure_open_failed, failure.detail)
    is Failure.UnknownProvider ->
        stringResource(R.string.failure_unknown_provider, failure.provider)

    Failure.ThreadNotFound -> stringResource(R.string.failure_thread_not_found)
    is Failure.AppNotInstalled ->
        stringResource(R.string.failure_app_not_installed, failure.app)

    is Failure.Other -> stringResource(R.string.failure_unknown, failure.detail)
    Failure.ReadOnly -> stringResource(R.string.failure_read_only)
    Failure.RequestGone -> stringResource(R.string.failure_request_gone)
}
