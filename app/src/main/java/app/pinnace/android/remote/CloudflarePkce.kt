package app.pinnace.android.remote

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** RFC 7636 verifier, challenge and state helpers, kept out of the OAuth flow for testing. */
internal object CloudflarePkce {
    private val random = SecureRandom()

    fun randomString(bytes: Int = 32): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(bytes).also(random::nextBytes))

    fun challenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }
}
