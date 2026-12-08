package app.pinnace.android.ui

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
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
import app.pinnace.android.session.SessionFailure
import app.pinnace.android.ui.connect.ConnectScreen
import app.pinnace.android.ui.devices.DevicesScreen
import app.pinnace.android.ui.edit.EditHostScreen
import app.pinnace.android.ui.navigation.DepthChild
import app.pinnace.android.ui.navigation.DepthRoot
import app.pinnace.android.ui.navigation.DepthSession
import app.pinnace.android.ui.navigation.PinnaceNavigationTransitions
import app.pinnace.android.ui.navigation.PinnaceNavigator
import app.pinnace.android.ui.navigation.Route
import app.pinnace.android.ui.navigation.routeDepthMetadata
import app.pinnace.android.ui.remote.PipController
import app.pinnace.android.ui.remote.RemoteScreen
import app.pinnace.android.ui.settings.SettingsScreen
import app.pinnace.android.ui.theme.PinnaceTheme
import app.pinnace.core.ffi.AuthenticationFailure
import app.pinnace.core.ffi.Failure

@Composable
fun PinnaceApp(container: AppContainer, pip: PipController? = null) {
    val settings by container.settings.settings.collectAsState(AppSettings())
    val mode = settings.themeMode
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    PinnaceTheme(darkTheme = dark) {
        // Stable host keys survive process death; the live ConnectedHost does not and is owned by
        // the navigator (see PinnaceNavigator.discardRestoredRemote).
        val backStack = rememberNavBackStack(Route.Devices)
        val navigator = remember(backStack) { PinnaceNavigator(backStack) }
        val motionScheme = MaterialTheme.motionScheme
        val layoutDirection = LocalLayoutDirection.current
        val transitions = remember(motionScheme, layoutDirection) {
            PinnaceNavigationTransitions(motionScheme, layoutDirection)
        }

        SharedTransitionLayout {
            NavDisplay(
                backStack = backStack,
                onBack = { navigator.goBack() },
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
                sharedTransitionScope = this,
                transitionSpec = { transitions.enter(initialState, targetState) },
                popTransitionSpec = { transitions.pop(initialState, targetState) },
                predictivePopTransitionSpec = {
                    transitions.predictivePop(initialState, targetState)
                },
                entryProvider = entryProvider {
                    entry<Route.Devices>(metadata = routeDepthMetadata(DepthRoot)) {
                        DevicesScreen(
                            container = container,
                            onAdd = { navigator.editHost(null) },
                            onOpen = { navigator.connect(it) },
                            onEdit = { navigator.editHost(it) },
                            onSettings = { navigator.openSettings() },
                        )
                    }

                    entry<Route.Settings>(metadata = routeDepthMetadata(DepthChild)) {
                        SettingsScreen(
                            container = container,
                            onBack = dropUnlessResumed { navigator.goBack() },
                        )
                    }

                    entry<Route.EditHost>(metadata = routeDepthMetadata(DepthChild)) { route ->
                        EditHostScreen(
                            hosts = container.hosts,
                            profileId = route.profileId,
                            onBack = dropUnlessResumed { navigator.goBack() },
                            onSaved = dropUnlessResumed { navigator.goBack() },
                        )
                    }

                    entry<Route.Connect>(metadata = routeDepthMetadata(DepthChild)) { route ->
                        ConnectScreen(
                            container = container,
                            profileId = route.profileId,
                            onCancel = dropUnlessResumed { navigator.goBack() },
                            onAdmitted = { navigator.onAdmitted(it) },
                        )
                    }

                    entry<Route.Remote>(metadata = routeDepthMetadata(DepthSession)) { route ->
                        val host = navigator.hostFor(route.profileId)
                        if (host == null) {
                            // Restored from process death: the session did not survive.
                            LaunchedEffect(route) { navigator.discardRestoredRemote() }
                        } else {
                            // Release after the pop transition, never before it: the outgoing
                            // Remote entry keeps rendering (and streaming) while it fades out.
                            DisposableEffect(host) {
                                onDispose { navigator.releaseHost(route.profileId, host) }
                            }
                            RemoteScreen(
                                connected = host,
                                hostName = host.host.computerName,
                                hosts = container.hosts,
                                previews = container.previews,
                                credentials = container.credentials,
                                onLeave = { navigator.goBack() },
                                pip = pip,
                            )
                        }
                    }
                },
            )
        }
    }
}

@Composable
fun sessionFailureText(failure: SessionFailure): String = when (failure) {
    SessionFailure.NoAddresses -> stringResource(R.string.failure_no_addresses)
    is SessionFailure.Unreachable -> stringResource(R.string.failure_unreachable)
    SessionFailure.HostIdentityMismatch -> stringResource(R.string.failure_host_changed)
    SessionFailure.Cancelled -> stringResource(R.string.cancelled)
    is SessionFailure.IdentityUnavailable -> stringResource(R.string.failure_identity)
    is SessionFailure.ProtocolError -> stringResource(R.string.failure_protocol, failure.detail)
    is SessionFailure.Network -> stringResource(R.string.failure_network, failure.detail)
    SessionFailure.Closed -> stringResource(R.string.failure_closed)
    is SessionFailure.HostRefused -> when (failure.reason) {
        AuthenticationFailure.WRONG_PASSWORD -> stringResource(R.string.failure_password)
        AuthenticationFailure.PAIRING_CLOSED -> stringResource(R.string.failure_pairing_closed)
        AuthenticationFailure.TOO_MANY_ATTEMPTS -> stringResource(R.string.failure_too_many)
        AuthenticationFailure.DENIED -> stringResource(R.string.failure_denied)
    }

    is SessionFailure.HostFailed -> when (failure.failure) {
        Failure.ScreenRecording, Failure.AudioRecording ->
            stringResource(R.string.failure_screen_recording)

        Failure.UnsupportedCodecs -> stringResource(R.string.failure_codecs)
        else -> stringResource(R.string.failure_unknown, failure.failure.toString())
    }

    is SessionFailure.VideoUnavailable -> stringResource(R.string.failure_video, failure.detail)
    is SessionFailure.Unknown -> stringResource(R.string.failure_unknown, failure.detail)
}
