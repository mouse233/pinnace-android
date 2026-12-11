package app.pinnace.android.ui.remote

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.pinnace.android.R
import app.pinnace.android.ui.MacUserAvatar
import app.pinnace.core.ffi.MacUser
import app.pinnace.core.ffi.UnlockFailure

/**
 * Covers a locked Mac's session. A password saved at admission is released only after the phone's
 * biometric or device-credential prompt; without one, the person types the Mac password here.
 */
@Composable
internal fun UnlockOverlay(
    user: MacUser,
    hostName: String,
    unlockSupported: Boolean,
    savedPassword: Boolean,
    biometricAvailable: Boolean,
    failure: UnlockFailure?,
    busy: Boolean,
    message: String?,
    onBiometric: () -> Unit,
    onSubmitPassword: (String) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.84f)),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            tonalElevation = 6.dp,
            modifier = Modifier.padding(32.dp).widthIn(max = 420.dp),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (user.picture != null) {
                    MacUserAvatar(user, size = 64.dp)
                } else {
                    Icon(
                        painter = painterResource(R.drawable.symbol_lock),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.unlock_title),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.unlock_body, user.name, hostName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                PasswordUnlockControls(
                    stateKey = user,
                    unlockSupported = unlockSupported,
                    savedPassword = savedPassword,
                    biometricAvailable = biometricAvailable,
                    failure = failure,
                    busy = busy,
                    message = message,
                    submitLabel = stringResource(R.string.unlock_button),
                    onBiometric = onBiometric,
                    onSubmitPassword = onSubmitPassword,
                )
            }
        }
    }
}

/**
 * Answers a Mac authentication prompt (Touch ID, Safari AutoFill, or Passwords lock page) with
 * the Mac's login password, or lets the person dismiss it locally to act on the Mac directly.
 */
@Composable
internal fun AuthPromptDialog(
    promptText: String,
    unlockSupported: Boolean,
    savedPassword: Boolean,
    biometricAvailable: Boolean,
    failure: UnlockFailure?,
    busy: Boolean,
    message: String?,
    onBiometric: () -> Unit,
    onSubmitPassword: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = {
            Icon(
                painter = painterResource(R.drawable.symbol_lock),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.auth_prompt_title),
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (promptText.isNotBlank()) {
                    Text(
                        text = promptText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                PasswordUnlockControls(
                    stateKey = promptText,
                    unlockSupported = unlockSupported,
                    savedPassword = savedPassword,
                    biometricAvailable = biometricAvailable,
                    failure = failure,
                    busy = busy,
                    message = message,
                    submitLabel = stringResource(R.string.auth_prompt_authorize),
                    onBiometric = onBiometric,
                    onSubmitPassword = onSubmitPassword,
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(R.string.auth_prompt_dismiss))
            }
        },
    )
}

@Composable
private fun ColumnScope.PasswordUnlockControls(
    stateKey: Any?,
    unlockSupported: Boolean,
    savedPassword: Boolean,
    biometricAvailable: Boolean,
    failure: UnlockFailure?,
    busy: Boolean,
    message: String?,
    submitLabel: String,
    onBiometric: () -> Unit,
    onSubmitPassword: (String) -> Unit,
) {
    var showPassword by remember(stateKey, savedPassword, biometricAvailable) {
        mutableStateOf(!savedPassword || !biometricAvailable)
    }
    var password by remember(stateKey) { mutableStateOf("") }

    fun submit() {
        if (password.isEmpty() || busy) return
        onSubmitPassword(password)
        password = ""
    }

    when {
        !unlockSupported -> Text(
            text = stringResource(R.string.unlock_unavailable),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )

        busy -> CircularProgressIndicator()

        showPassword -> {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(stringResource(R.string.unlock_password_label)) },
                singleLine = true,
                enabled = !busy,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { submit() },
                enabled = password.isNotEmpty() && !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(submitLabel)
            }
            if (savedPassword && biometricAvailable) {
                TextButton(onClick = { showPassword = false }) {
                    Text(stringResource(R.string.unlock_with_biometrics))
                }
            }
        }

        else -> {
            Button(
                onClick = onBiometric,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.unlock_with_biometrics))
            }
            Text(
                text = stringResource(R.string.unlock_saved_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = { showPassword = true }, enabled = !busy) {
                Text(stringResource(R.string.unlock_enter_password))
            }
        }
    }

    val problem = when {
        failure == UnlockFailure.WRONG_PASSWORD ->
            stringResource(R.string.unlock_wrong_password)

        failure == UnlockFailure.TOO_MANY_ATTEMPTS ->
            stringResource(R.string.unlock_too_many)

        failure == UnlockFailure.PROMPT_GONE ->
            stringResource(R.string.unlock_prompt_gone)

        else -> message
    }
    problem?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
    }
}
