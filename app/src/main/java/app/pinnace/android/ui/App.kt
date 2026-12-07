package app.pinnace.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.data.AppSettings
import app.pinnace.android.data.ThemeMode
import app.pinnace.android.session.ConnectedHost
import app.pinnace.android.session.SessionFailure
import app.pinnace.android.ui.connect.ConnectScreen
import app.pinnace.android.ui.devices.DevicesScreen
import app.pinnace.android.ui.edit.EditHostScreen
import app.pinnace.android.ui.remote.RemoteScreen
import app.pinnace.android.ui.settings.SettingsScreen
import app.pinnace.android.ui.theme.PinnaceTheme
import app.pinnace.core.ffi.AuthenticationFailure
import app.pinnace.core.ffi.Failure
import androidx.compose.runtime.collectAsState

sealed interface Screen {
    data object Devices : Screen
    data object Settings : Screen
    data class EditHost(val profileId: String?) : Screen
    data class Connect(val profileId: String) : Screen
    data object Remote : Screen
}

/** A tiny back stack: the MVP has three levels and no deep links. */
class AppNavState(val container: AppContainer) {
    var screen by mutableStateOf<Screen>(Screen.Devices)
    var connected by mutableStateOf<ConnectedHost?>(null)
        private set

    fun openDevices() {
        screen = Screen.Devices
    }

    fun openSettings() {
        screen = Screen.Settings
    }

    fun editHost(profileId: String?) {
        screen = Screen.EditHost(profileId)
    }

    fun connect(profileId: String) {
        screen = Screen.Connect(profileId)
    }

    fun onAdmitted(host: ConnectedHost) {
        connected = host
        screen = Screen.Remote
    }

    fun leaveSession() {
        connected?.close()
        connected = null
        screen = Screen.Devices
    }

    fun back() {
        when (screen) {
            Screen.Devices -> Unit
            Screen.Settings -> openDevices()
            is Screen.EditHost -> openDevices()
            is Screen.Connect -> openDevices()
            Screen.Remote -> leaveSession()
        }
    }
}

@Composable
fun PinnaceApp(container: AppContainer) {
    val settings by container.settings.settings.collectAsState(AppSettings())
    val mode = settings.themeMode
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    PinnaceTheme(darkTheme = dark) {
        val nav = remember(container) { AppNavState(container) }
        BackHandler(enabled = nav.screen != Screen.Devices) { nav.back() }
        when (val screen = nav.screen) {
            Screen.Devices -> DevicesScreen(
                container = container,
                onAdd = { nav.editHost(null) },
                onOpen = { nav.connect(it) },
                onEdit = { nav.editHost(it) },
                onSettings = { nav.openSettings() },
            )

            Screen.Settings -> SettingsScreen(
                container = container,
                onBack = { nav.openDevices() },
            )

            is Screen.EditHost -> EditHostScreen(
                container = container,
                profileId = screen.profileId,
                onBack = { nav.openDevices() },
                onSaved = { nav.openDevices() },
            )

            is Screen.Connect -> ConnectScreen(
                container = container,
                profileId = screen.profileId,
                onCancel = { nav.openDevices() },
                onAdmitted = { nav.onAdmitted(it) },
            )

            Screen.Remote -> {
                val host = nav.connected
                if (host == null) {
                    nav.openDevices()
                } else {
                    RemoteScreen(
                        connected = host,
                        hostName = host.host.computerName,
                        onLeave = { nav.leaveSession() },
                    )
                }
            }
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
