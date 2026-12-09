package app.pinnace.android.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The Keystore-backed AES-GCM envelope used for app-private secrets.
 *
 * The key is non-exportable and app-bound. The file format is
 * `MAGIC | version | iv length | iv | ciphertext`, so a store can reject a
 * file that is not ours before it asks the Keystore to decrypt it. Callers own
 * the directory and file names; this object only wraps and unwraps bytes.
 */
internal object KeystoreAesGcm {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private val MAGIC = byteArrayOf('P'.code.toByte(), 'N'.code.toByte(), 'C'.code.toByte(), 'R'.code.toByte())
    private const val VERSION: Byte = 1
    private val lock = Any()

    fun encrypt(alias: String, payload: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(alias))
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

    fun decrypt(alias: String, bytes: ByteArray): ByteArray {
        require(bytes.size > MAGIC.size + 2) { "secret file is truncated" }
        require(bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            "secret file has a bad header"
        }
        val version = bytes[MAGIC.size]
        require(version == VERSION) { "secret file version $version is not supported" }
        val ivLength = bytes[MAGIC.size + 1].toInt() and 0xFF
        val ivStart = MAGIC.size + 2
        require(bytes.size > ivStart + ivLength) { "secret file has a truncated IV" }
        val iv = bytes.copyOfRange(ivStart, ivStart + ivLength)
        val ciphertext = bytes.copyOfRange(ivStart + ivLength, bytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(alias), GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }

    fun deleteKey(alias: String) {
        synchronized(lock) {
            val keystore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keystore.containsAlias(alias)) keystore.deleteEntry(alias)
        }
    }

    private fun getOrCreateKey(alias: String): SecretKey = synchronized(lock) {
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
}
