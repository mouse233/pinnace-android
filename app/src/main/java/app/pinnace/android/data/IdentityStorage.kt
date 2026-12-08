package app.pinnace.android.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import app.pinnace.core.ffi.Identity
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Persists the Pinnace device identity (certificate + private key, both DER) encrypted with an
 * Android Keystore AES-GCM key. The Rust P-256 key itself is not hardware-backed; the Keystore
 * only wraps the stored bytes, as the whitepaper requires until hardware signing is verified.
 *
 * The file lives in app-private storage and is excluded from backup by `allowBackup=false`.
 */
class IdentityStorage(private val context: Context) {

    class IdentityUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)

    private val file = File(context.filesDir, "identity.v1.bin")
    private val alias = "pinnace.identity.wrap.v1"
    private val mutex = Mutex()

    private val lock = Any()

    /** Loads the stored identity, or generates and stores one on first launch. */
    suspend fun loadOrCreate(): Identity = withContext(Dispatchers.IO) {
        mutex.withLock {
            readOrNull() ?: generateAndStore()
        }
    }

    /** What an imported archive did to the pairings made with the previous key. */
    data class ImportOutcome(val keyChanged: Boolean)

    /**
     * Seals the current identity under [passphrase] so it can be kept or moved to another device.
     * The Keystore-wrapped file itself is not portable: it is bound to this install.
     */
    suspend fun export(passphrase: CharArray): ByteArray = withContext(Dispatchers.IO) {
        mutex.withLock {
            val identity = readOrNull() ?: generateAndStore()
            try {
                IdentityArchive.seal(encode(identity), passphrase)
            } finally {
                identity.destroy()
            }
        }
    }

    /**
     * Replaces the stored identity with the one in [archive], which must have been made by
     * [export] with the same passphrase. Hosts paired with the same key stay paired; a different
     * key means their saved trust is unusable, which [ImportOutcome.keyChanged] reports.
     */
    suspend fun importArchive(archive: ByteArray, passphrase: CharArray): ImportOutcome =
        withContext(Dispatchers.IO) {
            val payload = IdentityArchive.open(archive, passphrase)
            val (certificate, privateKey) = decode(payload)
            val imported = try {
                Identity.fromDer(certificate, privateKey)
            } catch (error: Exception) {
                throw IdentityArchive.InvalidArchiveException(
                    "The file does not contain a usable identity.",
                    error,
                )
            }
            val importedKey = imported.key()
            imported.destroy()
            mutex.withLock {
                val existingKey = try {
                    readOrNull()?.let { existing ->
                        try {
                            existing.key()
                        } finally {
                            existing.destroy()
                        }
                    }
                } catch (_: IdentityUnavailableException) {
                    null
                }
                write(payload)
                ImportOutcome(keyChanged = existingKey != null && existingKey != importedKey)
            }
        }

    /**
     * Deletes the local identity and creates a new one. Every host that paired with the old device
     * key must pair again; the UI must say so before calling this.
     */
    suspend fun reset(): Identity = withContext(Dispatchers.IO) {
        mutex.withLock {
            synchronized(lock) {
                file.delete()
                deleteKeystoreKey()
                generateAndStore()
            }
        }
    }

    private fun readOrNull(): Identity? {
        if (!file.exists()) return null
        val bytes = file.readBytes()
        return try {
            val (certificate, privateKey) = decode(decrypt(bytes))
            Identity.fromDer(certificate, privateKey)
        } catch (error: Exception) {
            throw IdentityUnavailableException(
                "The saved device identity can't be decrypted. Reset it and pair again.",
                error,
            )
        }
    }

    private fun generateAndStore(): Identity {
        val identity = Identity.generate()
        write(encode(identity))
        return identity
    }

    private fun encode(identity: Identity): ByteArray {
        val certificate = identity.certificate()
        val privateKey = identity.privateKey()
        return ByteBuffer.allocate(4 + certificate.size + 4 + privateKey.size)
            .putInt(certificate.size)
            .put(certificate)
            .putInt(privateKey.size)
            .put(privateKey)
            .array()
    }

    private fun decode(payload: ByteArray): Pair<ByteArray, ByteArray> {
        val buffer = ByteBuffer.wrap(payload)
        val certificate = ByteArray(buffer.int)
        buffer.get(certificate)
        val privateKey = ByteArray(buffer.int)
        buffer.get(privateKey)
        return certificate to privateKey
    }

    private fun write(payload: ByteArray) {
        val encrypted = encrypt(payload)
        val temporary = File(file.parentFile, "${file.name}.tmp")
        temporary.writeBytes(encrypted)
        if (!temporary.renameTo(file)) {
            file.writeBytes(encrypted)
            temporary.delete()
        }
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
        require(bytes.size > MAGIC.size + 2) { "identity file is truncated" }
        require(bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) { "identity file has a bad header" }
        val version = bytes[MAGIC.size]
        require(version == VERSION) { "identity file version $version is not supported" }
        val ivLength = bytes[MAGIC.size + 1].toInt() and 0xFF
        val ivStart = MAGIC.size + 2
        require(bytes.size > ivStart + ivLength) { "identity file has a truncated IV" }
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

    private fun deleteKeystoreKey() {
        val keystore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keystore.containsAlias(alias)) keystore.deleteEntry(alias)
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        val MAGIC = byteArrayOf('P'.code.toByte(), 'N'.code.toByte(), 'I'.code.toByte(), 'D'.code.toByte())
        const val VERSION: Byte = 1
    }
}
