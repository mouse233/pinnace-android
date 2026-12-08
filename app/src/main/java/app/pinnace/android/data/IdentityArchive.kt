package app.pinnace.android.data

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The portable form of the device identity: the DER certificate and private key sealed under a
 * passphrase. The Keystore-wrapped file only works on one device and is lost with it, so this is
 * how a person keeps the identity they paired with, or moves it to a new phone without pairing
 * every host again.
 *
 * The format is self-describing so a future version can be told apart:
 *
 * ```
 * "PNIDX"  magic, 5 bytes
 * version  u8, 1
 * rounds   u32, PBKDF2 iterations, big endian
 * saltLen  u8
 * ivLen    u8
 * salt     saltLen bytes
 * iv       ivLen bytes
 * sealed   AES-256-GCM ciphertext, tag included
 * ```
 *
 * PBKDF2-HMAC-SHA256 derives the key; the salt and IV are fresh for every export. Whoever has the
 * file and the passphrase can act as this device, so both must be kept together and private.
 */
internal object IdentityArchive {

    /** OWASP's 2023 floor for PBKDF2-HMAC-SHA256; a phone takes well under a second. */
    const val DEFAULT_ROUNDS = 210_000

    private const val MIN_ROUNDS = 1_000
    private const val MAX_ROUNDS = 10_000_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    private val MAGIC = byteArrayOf('P'.code.toByte(), 'N'.code.toByte(), 'I'.code.toByte(),
        'D'.code.toByte(), 'X'.code.toByte())
    private const val VERSION: Byte = 1
    private const val HEADER_BYTES = 5 + 1 + 4 + 1 + 1

    class InvalidArchiveException(message: String, cause: Throwable? = null) : Exception(message, cause)

    fun seal(payload: ByteArray, passphrase: CharArray, rounds: Int = DEFAULT_ROUNDS): ByteArray {
        require(rounds in MIN_ROUNDS..MAX_ROUNDS) { "rounds out of range" }
        require(passphrase.isNotEmpty()) { "the passphrase is empty" }
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            deriveKey(passphrase, salt, rounds),
            GCMParameterSpec(TAG_BITS, iv),
        )
        val sealed = cipher.doFinal(payload)
        return ByteBuffer.allocate(HEADER_BYTES + salt.size + iv.size + sealed.size)
            .put(MAGIC)
            .put(VERSION)
            .putInt(rounds)
            .put(salt.size.toByte())
            .put(iv.size.toByte())
            .put(salt)
            .put(iv)
            .put(sealed)
            .array()
    }

    /** Opens [archive]; a wrong passphrase and a damaged file both surface as an invalid archive. */
    fun open(archive: ByteArray, passphrase: CharArray): ByteArray {
        require(passphrase.isNotEmpty()) { "the passphrase is empty" }
        if (archive.size <= HEADER_BYTES) throw InvalidArchiveException("The file is too short.")
        val buffer = ByteBuffer.wrap(archive)
        val magic = ByteArray(MAGIC.size).also(buffer::get)
        if (!magic.contentEquals(MAGIC)) {
            throw InvalidArchiveException("This is not a Pinnace identity file.")
        }
        val version = buffer.get()
        if (version != VERSION) {
            throw InvalidArchiveException("This identity file uses version $version, which is not supported.")
        }
        val rounds = buffer.int
        if (rounds !in MIN_ROUNDS..MAX_ROUNDS) {
            throw InvalidArchiveException("The identity file names an invalid work factor.")
        }
        val saltLength = buffer.get().toInt() and 0xFF
        val ivLength = buffer.get().toInt() and 0xFF
        if (saltLength == 0 || ivLength == 0 ||
            archive.size < HEADER_BYTES + saltLength + ivLength + TAG_BITS / 8
        ) {
            throw InvalidArchiveException("The identity file is truncated.")
        }
        val salt = ByteArray(saltLength).also(buffer::get)
        val iv = ByteArray(ivLength).also(buffer::get)
        val sealed = ByteArray(buffer.remaining()).also(buffer::get)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                deriveKey(passphrase, salt, rounds),
                GCMParameterSpec(TAG_BITS, iv),
            )
            cipher.doFinal(sealed)
        } catch (error: Exception) {
            throw InvalidArchiveException(
                "The passphrase is wrong or the file has been damaged.",
                error,
            )
        }
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, rounds: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, rounds, KEY_BITS)
        try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
