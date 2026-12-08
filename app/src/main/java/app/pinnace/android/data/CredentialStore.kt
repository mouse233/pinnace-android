package app.pinnace.android.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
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
    private val alias = "pinnace.credential.wrap.v1"
    private val mutex = Mutex()
    private val lock = Any()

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
            synchronized(lock) {
                val keystore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                if (keystore.containsAlias(alias)) keystore.deleteEntry(alias)
            }
        }
    }

    private fun fileFor(profileId: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(profileId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(directory, "$digest.bin")
    }

    private fun encrypt(payload: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ciphertext = cipher.doFinal(payload)
        val iv = cipher.iv
        return ByteBuffer.allocate(MAGIC.size + 1 + 1 + iv.size + ciphertext.size)
            .put(MAGIC)
            .put(VERSION)
            .put(iv.size.toByte())
            .put(iv)
            .put(ciphertext)
            .array()
    }

    private fun decrypt(bytes: ByteArray): ByteArray {
        require(bytes.size > MAGIC.size + 2) { "credential file is truncated" }
        require(bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            "credential file has a bad header"
        }
        val version = bytes[MAGIC.size]
        require(version == VERSION) { "credential file version $version is not supported" }
        val ivLength = bytes[MAGIC.size + 1].toInt() and 0xFF
        val ivStart = MAGIC.size + 2
        require(bytes.size > ivStart + ivLength) { "credential file has a truncated IV" }
        val iv = bytes.copyOfRange(ivStart, ivStart + ivLength)
        val ciphertext = bytes.copyOfRange(ivStart + ivLength, bytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun getOrCreateKey(): SecretKey = synchronized(lock) {
        val keystore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keystore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(false)
                .build(),
        )
        generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        val MAGIC = byteArrayOf('P'.code.toByte(), 'N'.code.toByte(), 'C'.code.toByte(), 'R'.code.toByte())
        const val VERSION: Byte = 1
    }
}
