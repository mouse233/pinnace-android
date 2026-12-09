package app.pinnace.android.data

import android.content.Context
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Remembers a host's login password so [app.pinnace.android.session.RemoteSession] can unlock a
 * locked Mac after the person passes an Android biometric or device-credential prompt.
 *
 * The password is encrypted with an Android Keystore AES-GCM key and stored in app-private
 * storage, separate from host profiles and the device identity. It is never backed up
 * (`allowBackup=false`), never logged, and is removed with its host profile or an identity reset.
 *
 * The biometric prompt is deliberately an app-level gate rather than a Keystore auth-bound key:
 * device-credential prompts cannot authorize an auth-bound cipher on every Android release, and
 * the key itself stays non-exportable and app-bound.
 */
class CredentialStore(context: Context) {

    private val directory = File(context.filesDir, "credentials")
    private val alias = ALIAS
    private val mutex = Mutex()

    fun has(profileId: String): Boolean = fileFor(profileId).exists()

    /** Encrypts and stores [password], replacing any earlier one for this host. */
    suspend fun save(profileId: String, password: String) = withContext(Dispatchers.IO) {
        if (password.isEmpty()) return@withContext
        mutex.withLock {
            directory.mkdirs()
            val encrypted = encrypt(password.toByteArray(Charsets.UTF_8))
            val file = fileFor(profileId)
            val temporary = File(file.parentFile, "${file.name}.tmp")
            temporary.writeBytes(encrypted)
            if (!temporary.renameTo(file)) {
                file.writeBytes(encrypted)
                temporary.delete()
            }
        }
    }

    /**
     * Decrypts the saved password, or null when there is none or it can no longer be read (as
     * after the Keystore key was invalidated). An unreadable file is deleted so the person is
     * asked for the password again instead of being offered a dead credential.
     */
    suspend fun load(profileId: String): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = fileFor(profileId)
            if (!file.exists()) return@withLock null
            val password = try {
                String(decrypt(file.readBytes()), Charsets.UTF_8)
            } catch (_: Exception) {
                file.delete()
                return@withLock null
            }
            password.takeIf { it.isNotEmpty() }
        }
    }

    suspend fun delete(profileId: String) = withContext(Dispatchers.IO) {
        mutex.withLock { fileFor(profileId).delete() }
    }

    /** Forgets every saved password, as when the device identity is replaced. */
    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        mutex.withLock {
            directory.deleteRecursively()
            KeystoreAesGcm.deleteKey(alias)
        }
    }

    private fun fileFor(profileId: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(profileId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(directory, "$digest.bin")
    }

    private fun encrypt(payload: ByteArray): ByteArray = KeystoreAesGcm.encrypt(alias, payload)

    private fun decrypt(bytes: ByteArray): ByteArray = KeystoreAesGcm.decrypt(alias, bytes)

    private companion object {
        const val ALIAS = "pinnace.credential.wrap.v1"
    }
}
