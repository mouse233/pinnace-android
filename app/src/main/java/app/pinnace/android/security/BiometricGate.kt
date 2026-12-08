package app.pinnace.android.security

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal

/**
 * Asks for the phone's own biometric or device credential before a saved Mac password is used.
 *
 * This uses the platform prompt rather than an androidx dependency: `minSdk` is 31, so the prompt
 * and its allowed-authenticator flags are always available. The saved password itself is kept in
 * [app.pinnace.android.data.CredentialStore], encrypted with a Keystore key.
 */
class BiometricGate(context: Context) {

    private val activity: Activity? = context.findActivity()
    private var cancellation: CancellationSignal? = null
    private var prompt: BiometricPrompt? = null

    val isAvailable: Boolean
        get() {
            val activity = activity ?: return false
            val manager = activity.getSystemService(BiometricManager::class.java) ?: return false
            return manager.canAuthenticate(ALLOWED) == BiometricManager.BIOMETRIC_SUCCESS
        }

    /**
     * Shows the system prompt. [onSuccess] runs on the main thread; [onError] receives a message
     * for failures other than the person cancelling, and is not called when they do.
     */
    fun authenticate(
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val activity = activity ?: return onError("No activity to show the prompt in.")
        cancel()
        val signal = CancellationSignal()
        cancellation = signal
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                cancellation = null
                prompt = null
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                cancellation = null
                prompt = null
                if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED &&
                    errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                ) {
                    onError(errString.toString())
                }
            }
        }
        try {
            val created = BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(ALLOWED)
                .build()
            prompt = created
            created.authenticate(signal, activity.mainExecutor, callback)
        } catch (error: Exception) {
            cancellation = null
            prompt = null
            onError(error.message ?: error.javaClass.simpleName)
        }
    }

    fun cancel() {
        cancellation?.cancel()
        cancellation = null
        prompt = null
    }

    private companion object {
        const val ALLOWED =
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
