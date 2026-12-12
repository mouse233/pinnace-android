package app.pinnace.android.ui.connect

import android.Manifest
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.connection.LocalNetworkPermission
import app.pinnace.android.data.HostProfile
import app.pinnace.android.session.AdmissionPrompts
import app.pinnace.android.session.AdmissionState
import app.pinnace.android.session.ConnectedHost
import app.pinnace.android.session.SessionException
import app.pinnace.android.session.SessionFailure
import app.pinnace.android.ui.MacUserAvatar
import app.pinnace.android.ui.sessionFailureText
import app.pinnace.android.ui.theme.pinnacePageBackground
import app.pinnace.android.ui.theme.pinnaceTopAppBarColors
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.pinnace.core.ffi.CodeRejection
import app.pinnace.core.ffi.MacUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class ConnectState(
    private val container: AppContainer,
    private val scope: CoroutineScope,
    private val profileId: String,
    private val onAdmitted: (ConnectedHost) -> Unit,
) : AdmissionPrompts {

    data class CodePrompt(val hostName: String, val previous: CodeRejection?)
    data class PasswordPrompt(val user: MacUser, val rejected: Boolean)

    var profile by mutableStateOf<HostProfile?>(null)
        private set
    var phase by mutableStateOf<AdmissionState?>(null)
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

    fun start() {
        if (job != null) return
        failure = null
        phase = null
        acceptedPassword = null
        job = scope.launch {
            profile = container.hosts.get(profileId)
            val clientName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android"
            try {
                val host = container.connector.connect(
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
                onAdmitted(host)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: SessionException) {
                failure = error.failure
            } catch (error: Exception) {
                failure = SessionFailure.Unknown(error.message ?: "The connection failed.")
            }
        }
    }

    fun submitCode(value: String) {
        if (value.length == 6) code.complete(value)
    }

    fun submitPassword(value: String) {
        if (value.isNotEmpty()) password.complete(value)
    }

    fun cancel() {
        code.complete(null)
        password.complete(null)
        job?.cancel()
        job = null
    }

    fun retry() {
        job = null
        code = CompletableDeferred()
        password = CompletableDeferred()
        start()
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
    onCancel: () -> Unit,
    onAdmitted: (ConnectedHost) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val state = remember(profileId) {
        ConnectState(container, scope, profileId, onAdmitted)
    }
    var permissionDenied by remember(state) { mutableStateOf(false) }
    var awaitingPermission by remember(state) { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        awaitingPermission = false
        if (granted) {
            permissionDenied = false
            state.retry()
        } else {
            permissionDenied = true
        }
    }
    androidx.compose.runtime.LaunchedEffect(state) {
        state.start()
    }
    val needsLocalNetwork = state.failure == SessionFailure.LocalNetworkPermissionRequired
    androidx.compose.runtime.LaunchedEffect(state, needsLocalNetwork) {
        if (!needsLocalNetwork) return@LaunchedEffect
        if (LocalNetworkPermission.isGranted(context)) {
            state.retry()
        } else if (!awaitingPermission && !permissionDenied) {
            awaitingPermission = true
            permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }

    // Default the opt-in to an already saved credential, so leaving the box alone keeps it; a host
    // that asks for a password again only saves or deletes when the person actually typed one.
    androidx.compose.runtime.LaunchedEffect(state) {
        state.rememberPassword = withContext(Dispatchers.IO) {
            container.credentials.has(profileId)
        }
    }

    // Popping the destination must cancel an in-flight admission; otherwise a late success would
    // try to navigate from a screen that is already gone.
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
                state.retry()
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
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val hostName = state.profile?.displayName ?: ""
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
                    )
                    Button(onClick = {
                        codeText = ""
                        passwordText = ""
                        state.retry()
                    }) {
                        Text(stringResource(R.string.retry))
                    }
                }

                prompt != null -> {
                    Text(
                        text = stringResource(R.string.phase_pairing),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = when (prompt.previous) {
                            null -> stringResource(R.string.phase_pairing)
                            CodeRejection.WRONG -> stringResource(R.string.code_wrong)
                            CodeRejection.TOO_SOON -> stringResource(R.string.code_too_soon)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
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
                    CircularProgressIndicator()
                    Text(
                        text = phaseText(state.phase, hostName),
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
