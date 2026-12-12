package app.pinnace.android.ui.connect

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.connection.LocalNetworkPermission
import app.pinnace.android.data.HostProfile
import app.pinnace.android.session.AdmissionPrompts
import app.pinnace.android.session.AdmissionState
import app.pinnace.android.session.ConnectedHost
import app.pinnace.android.session.RemoteMode
import app.pinnace.android.session.RemoteSession
import app.pinnace.android.session.RemoteSessionState
import app.pinnace.android.session.SessionException
import app.pinnace.android.session.SessionFailure
import app.pinnace.android.ui.MacUserAvatar
import app.pinnace.android.ui.components.WavyProgressIndicator
import app.pinnace.android.ui.navigation.ActiveRemoteSession
import app.pinnace.android.ui.remote.BlobImageCache
import app.pinnace.android.ui.remote.LauncherDecodeTargets
import app.pinnace.android.ui.remote.LauncherLoadingStage
import app.pinnace.android.ui.remote.LocalBlobImages
import app.pinnace.android.ui.remote.createRemoteSession
import app.pinnace.android.ui.remote.prepareLauncherAssets
import app.pinnace.android.ui.remote.rememberLauncherDecodeTargets
import app.pinnace.android.ui.sessionFailureText
import app.pinnace.android.ui.theme.pinnacePageBackground
import app.pinnace.android.ui.theme.pinnaceTopAppBarColors
import app.pinnace.core.ffi.CodeRejection
import app.pinnace.core.ffi.HostFeature
import app.pinnace.core.ffi.MacUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext

internal sealed interface SessionStartupStage {
    data object StartingSession : SessionStartupStage
    data class LoadingLauncher(val stage: LauncherLoadingStage) : SessionStartupStage
}

private class ConnectState(
    private val container: AppContainer,
    private val scope: CoroutineScope,
    private val profileId: String,
    private val reconnect: suspend () -> ConnectedHost,
    private val onSessionReady: (ActiveRemoteSession) -> Unit,
) : AdmissionPrompts {

    data class CodePrompt(val hostName: String, val previous: CodeRejection?)
    data class PasswordPrompt(val user: MacUser, val rejected: Boolean)

    var profile by mutableStateOf<HostProfile?>(null)
        private set
    var phase by mutableStateOf<AdmissionState?>(null)
        private set
    var sessionStage by mutableStateOf<SessionStartupStage?>(null)
        private set
    var codePrompt by mutableStateOf<CodePrompt?>(null)
        private set
    var passwordPrompt by mutableStateOf<PasswordPrompt?>(null)
        private set
    var failure by mutableStateOf<SessionFailure?>(null)
        private set

    /**
     * Whether the password typed at admission is kept for a biometric remote unlock. Off by
     * default: the whitepaper requires remembering the Mac password to be an explicit opt-in.
     */
    var rememberPassword by mutableStateOf(false)

    private var job: Job? = null
    private var code = CompletableDeferred<String?>()
    private var password = CompletableDeferred<String?>()
    private var acceptedPassword: String? = null
    private var pendingSession: ActiveRemoteSession? = null
    private var handedOff = false

    fun start(
        context: Context,
        targets: LauncherDecodeTargets,
        blobCache: BlobImageCache,
    ) {
        if (job != null || handedOff) return
        failure = null
        phase = null
        sessionStage = null
        acceptedPassword = null
        job = scope.launch {
            profile = container.hosts.get(profileId)
            val clientName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android"
            var host: ConnectedHost? = null
            try {
                host = container.connector.connect(
                    profileId = profileId,
                    clientName = clientName,
                    prompts = this@ConnectState,
                ) { phase = it }

                // Only touch the saved credential when a password was typed this time, so a host
                // that did not ask for one leaves an earlier opt-in alone.
                acceptedPassword?.let { password ->
                    try {
                        if (rememberPassword) {
                            // A login password was just proven; keep it encrypted for a later
                            // biometric unlock. A Keystore failure must not block the session.
                            container.credentials.save(profileId, password)
                        } else {
                            container.credentials.delete(profileId)
                        }
                    } catch (_: Exception) {
                    }
                }
                acceptedPassword = null

                sessionStage = SessionStartupStage.StartingSession
                val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                val session = createRemoteSession(
                    connected = host,
                    scope = sessionScope,
                    context = context.applicationContext,
                    targets = targets,
                    iconCache = container.launcherIcons,
                    reconnect = reconnect,
                )
                val active = ActiveRemoteSession(
                    connected = host,
                    session = session,
                    launcherPrepared = false,
                    sessionScope = sessionScope,
                )
                pendingSession = active
                host = null

                val previewJob = launch {
                    session.preview.collect { bytes ->
                        if (bytes != null) container.previews.put(profileId, bytes)
                    }
                }
                try {
                    session.start()

                    when (val settled = session.state.first { it !is RemoteSessionState.Starting }) {
                        is RemoteSessionState.Failed -> {
                            cleanupPendingSession()
                            failure = settled.failure
                            return@launch
                        }

                        RemoteSessionState.Ended -> {
                            cleanupPendingSession()
                            failure = SessionFailure.Closed
                            return@launch
                        }

                        is RemoteSessionState.Streaming,
                        RemoteSessionState.Starting -> Unit
                    }

                    val launcherSupported = HostFeature.LAUNCHER in active.connected.host.features
                    var launcherPrepared = !launcherSupported
                    if (launcherSupported &&
                        session.mode.value == RemoteMode.LAUNCHER &&
                        session.lockedUser.value == null
                    ) {
                        sessionStage = SessionStartupStage.LoadingLauncher(
                            LauncherLoadingStage.SessionReady,
                        )
                        launcherPrepared = awaitLauncherOrBypass(
                            session = session,
                            blobCache = blobCache,
                            targets = targets,
                            onStage = { stage ->
                                sessionStage = SessionStartupStage.LoadingLauncher(stage)
                            },
                        )
                        when (val after = session.state.value) {
                            is RemoteSessionState.Failed -> {
                                cleanupPendingSession()
                                failure = after.failure
                                return@launch
                            }

                            RemoteSessionState.Ended -> {
                                cleanupPendingSession()
                                failure = SessionFailure.Closed
                                return@launch
                            }

                            is RemoteSessionState.Streaming,
                            RemoteSessionState.Starting -> Unit
                        }
                    }

                    val ready = ActiveRemoteSession(
                        connected = active.connected,
                        session = active.session,
                        launcherPrepared = launcherPrepared && session.lockedUser.value == null,
                        sessionScope = sessionScope,
                    )
                    pendingSession = null
                    handedOff = true
                    onSessionReady(ready)
                } finally {
                    previewJob.cancel()
                }
            } catch (cancelled: CancellationException) {
                host?.close()
                cleanupPendingSession(sendLeave = true)
                throw cancelled
            } catch (error: SessionException) {
                host?.close()
                cleanupPendingSession()
                failure = error.failure
            } catch (error: Exception) {
                host?.close()
                cleanupPendingSession()
                failure = SessionFailure.Unknown(error.message ?: "The connection failed.")
            }
        }
    }

    private suspend fun awaitLauncherOrBypass(
        session: RemoteSession,
        blobCache: BlobImageCache,
        targets: LauncherDecodeTargets,
        onStage: (LauncherLoadingStage) -> Unit,
    ): Boolean = coroutineScope {
        val prep = async {
            prepareLauncherAssets(
                session = session,
                blobCache = blobCache,
                iconTargetPx = targets.iconTargetPx,
                thumbnailTargetPx = targets.thumbnailTargetPx,
                onStage = onStage,
            )
        }
        val interrupt = async {
            combine(session.state, session.lockedUser, session.mode) { s, locked, m ->
                s !is RemoteSessionState.Streaming || locked != null || m != RemoteMode.LAUNCHER
            }.first { it }
        }
        select {
            prep.onAwait {
                interrupt.cancel()
                true
            }
            interrupt.onAwait {
                prep.cancel()
                session.lockedUser.value == null
            }
        }
    }

    private fun cleanupPendingSession(sendLeave: Boolean = false) {
        val active = pendingSession ?: return
        pendingSession = null
        if (sendLeave) {
            active.session.endQuietly()
        }
        active.close()
    }

    fun submitCode(value: String) {
        if (value.length == 6) code.complete(value)
    }

    fun submitPassword(value: String) {
        if (value.isNotEmpty()) password.complete(value)
    }

    fun cancel() {
        if (handedOff) return
        code.complete(null)
        password.complete(null)
        job?.cancel()
        job = null
        cleanupPendingSession(sendLeave = true)
    }

    fun retry(
        context: Context,
        targets: LauncherDecodeTargets,
        blobCache: BlobImageCache,
    ) {
        cleanupPendingSession()
        job = null
        code = CompletableDeferred()
        password = CompletableDeferred()
        start(context, targets, blobCache)
    }

    override suspend fun enterCode(hostName: String, previous: CodeRejection?): String? {
        val deferred = CompletableDeferred<String?>()
        code = deferred
        codePrompt = CodePrompt(hostName, previous)
        return try {
            deferred.await()
        } finally {
            codePrompt = null
        }
    }

    override suspend fun enterPassword(user: MacUser, rejected: Boolean): String? {
        val deferred = CompletableDeferred<String?>()
        password = deferred
        passwordPrompt = PasswordPrompt(user, rejected)
        return try {
            deferred.await().also { if (it != null) acceptedPassword = it }
        } finally {
            passwordPrompt = null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectScreen(
    container: AppContainer,
    profileId: String,
    initialHostName: String = "",
    reconnect: suspend () -> ConnectedHost,
    onCancel: () -> Unit,
    onSessionReady: (ActiveRemoteSession) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val targets = rememberLauncherDecodeTargets()
    val blobCache = LocalBlobImages.current
    val state = remember(profileId) {
        ConnectState(container, scope, profileId, reconnect, onSessionReady)
    }
    var permissionDenied by remember(state) { mutableStateOf(false) }
    var awaitingPermission by remember(state) { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        awaitingPermission = false
        if (granted) {
            permissionDenied = false
            state.retry(context, targets, blobCache)
        } else {
            permissionDenied = true
        }
    }
    LaunchedEffect(state) {
        state.start(context, targets, blobCache)
    }
    val needsLocalNetwork = state.failure == SessionFailure.LocalNetworkPermissionRequired
    LaunchedEffect(state, needsLocalNetwork) {
        if (!needsLocalNetwork) return@LaunchedEffect
        if (LocalNetworkPermission.isGranted(context)) {
            state.retry(context, targets, blobCache)
        } else if (!awaitingPermission && !permissionDenied) {
            awaitingPermission = true
            permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }

    // Default the opt-in to an already saved credential, so leaving the box alone keeps it; a host
    // that asks for a password again only saves or deletes when the person actually typed one.
    LaunchedEffect(state) {
        state.rememberPassword = withContext(Dispatchers.IO) {
            container.credentials.has(profileId)
        }
    }

    // Popping the destination must cancel an in-flight admission or session startup; otherwise a
    // late completion would try to navigate from a screen that is already gone or leak the socket.
    DisposableEffect(state) {
        onDispose { state.cancel() }
    }

    // Returning from app settings with the permission now granted should not make the person
    // leave and reconnect by hand.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, state) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME &&
                permissionDenied && LocalNetworkPermission.isGranted(context)
            ) {
                permissionDenied = false
                awaitingPermission = false
                state.retry(context, targets, blobCache)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    var codeText by remember { mutableStateOf("") }
    var passwordText by remember { mutableStateOf("") }

    Scaffold(
        containerColor = pinnacePageBackground(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.connect_title)) },
                navigationIcon = {
                    IconButton(onClick = { state.cancel(); onCancel() }) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_arrow_back),
                            contentDescription = stringResource(R.string.cancel),
                        )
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
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            val hostName = state.profile?.displayName ?: initialHostName
            Text(
                text = hostName,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )

            val failure = state.failure
            val prompt = state.codePrompt
            val password = state.passwordPrompt

            when {
                needsLocalNetwork -> {
                    Text(
                        text = stringResource(R.string.local_network_rationale),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    if (permissionDenied) {
                        Text(
                            text = stringResource(R.string.local_network_denied),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                        // Android treats a denial of this permission as final for the session, so
                        // the system dialog is not offered again; app settings is the way back.
                        Button(onClick = ::openAppSettings) {
                            Text(stringResource(R.string.local_network_open_settings))
                        }
                    }
                }

                failure != null -> {
                    Text(
                        text = sessionFailureText(failure),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    Button(onClick = {
                        codeText = ""
                        passwordText = ""
                        state.retry(context, targets, blobCache)
                    }) {
                        Text(stringResource(R.string.retry))
                    }
                }

                prompt != null -> {
                    Text(
                        text = stringResource(R.string.phase_pairing),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    // This line explains a rejection; the first prompt has none to explain, and
                    // repeating the "Pairing" title here would show it twice.
                    prompt.previous?.let { rejection ->
                        Text(
                            text = when (rejection) {
                                CodeRejection.WRONG -> stringResource(R.string.code_wrong)
                                CodeRejection.TOO_SOON -> stringResource(R.string.code_too_soon)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    OutlinedTextField(
                        value = codeText,
                        onValueChange = { value ->
                            codeText = value.filter(Char::isDigit).take(6)
                        },
                        label = { Text(stringResource(R.string.code_label)) },
                        placeholder = { Text(stringResource(R.string.code_hint)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.widthIn(max = 280.dp),
                    )
                    Button(
                        onClick = { state.submitCode(codeText); codeText = "" },
                        enabled = codeText.length == 6,
                    ) {
                        Text(stringResource(R.string.connect))
                    }
                }

                password != null -> {
                    MacUserAvatar(password.user, size = 48.dp)
                    Text(
                        text = stringResource(
                            R.string.password_for,
                            password.user.name,
                            password.user.computerName,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    if (password.rejected) {
                        Text(
                            stringResource(R.string.password_rejected),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    OutlinedTextField(
                        value = passwordText,
                        onValueChange = { passwordText = it },
                        label = { Text(stringResource(R.string.connect_password_label)) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        modifier = Modifier.widthIn(max = 320.dp),
                    )
                    Row(
                        modifier = Modifier.widthIn(max = 320.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = state.rememberPassword,
                            onCheckedChange = { state.rememberPassword = it },
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.save_password_for_unlock),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = stringResource(R.string.save_password_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Button(
                        onClick = { state.submitPassword(passwordText); passwordText = "" },
                        enabled = passwordText.isNotEmpty(),
                    ) {
                        Text(stringResource(R.string.connect))
                    }
                }

                else -> {
                    WavyProgressIndicator(
                        progress = startupProgress(state.phase, state.sessionStage),
                        modifier = Modifier.width(180.dp),
                    )
                    Text(
                        text = startupStatusText(state.phase, state.sessionStage, hostName),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { state.cancel(); onCancel() }) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}

internal fun startupProgress(
    phase: AdmissionState?,
    sessionStage: SessionStartupStage?,
): Float = when (sessionStage) {
    is SessionStartupStage.LoadingLauncher -> sessionStage.stage.progress
    SessionStartupStage.StartingSession -> 0.18f
    null -> when (phase) {
        null,
        AdmissionState.Connecting -> 0.06f
        AdmissionState.WaitingForHost -> 0.10f
        AdmissionState.AwaitingCode,
        is AdmissionState.CodeRejected -> 0.12f
        is AdmissionState.CheckingCode -> 0.12f
        is AdmissionState.AwaitingPassword -> 0.14f
        is AdmissionState.Admitted -> 0.18f
    }
}

@Composable
private fun startupStatusText(
    phase: AdmissionState?,
    sessionStage: SessionStartupStage?,
    hostName: String,
): String = when (sessionStage) {
    is SessionStartupStage.LoadingLauncher -> stringResource(R.string.launcher_loading)
    SessionStartupStage.StartingSession -> stringResource(R.string.remote_starting)
    null -> phaseText(phase, hostName)
}

@Composable
private fun phaseText(phase: AdmissionState?, hostName: String): String = when (phase) {
    is AdmissionState.CheckingCode ->
        stringResource(R.string.phase_checking, phase.round.coerceAtLeast(1))

    is AdmissionState.AwaitingPassword -> stringResource(R.string.phase_authenticating)
    is AdmissionState.Admitted -> stringResource(R.string.phase_admitted)
    AdmissionState.Connecting -> stringResource(R.string.phase_connecting, hostName)
    AdmissionState.WaitingForHost -> stringResource(R.string.phase_waiting)
    AdmissionState.AwaitingCode -> stringResource(R.string.phase_pairing)
    is AdmissionState.CodeRejected -> stringResource(R.string.phase_pairing)
    null -> stringResource(R.string.phase_connecting, hostName)
}
