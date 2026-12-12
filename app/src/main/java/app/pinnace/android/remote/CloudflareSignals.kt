package app.pinnace.android.remote

import app.pinnace.core.ffi.Mapping
import java.security.SecureRandom
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The flat JSON body a Cloudflare mailbox carries (Protocol v1 section 11).
 *
 * `type` is `offer` from a client and `answer` from a host. `nat` stays a string because the wire
 * form is lowercase, independent of the FFI enum names.
 */
@Serializable
internal data class SignalBody(
    val type: String,
    val attempt: String,
    val ufrag: String,
    val pwd: String,
    val candidates: List<String>,
    val nat: String,
)

/** One readable answer, with the device key that left it. */
internal data class SignalAnswer(
    val sender: String,
    val body: SignalBody,
)

internal object SignalCodec {

    const val LIFETIME_SECONDS: Long = 300

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val attemptPattern = Regex("[0-9a-f]{32}")
    private val natValues = setOf("independent", "dependent", "unknown")
    private val random = SecureRandom()

    /** 16 random bytes as 32 lowercase hex characters. */
    fun newAttempt(): String {
        val bytes = ByteArray(16).also(random::nextBytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun encode(body: SignalBody): String = json.encodeToString(SignalBody.serializer(), body)

    /**
     * Decodes one signal, or null when it is not a well-formed offer/answer. Unknown fields are
     * ignored, as the protocol requires; a missing or mistyped field is a rejection.
     */
    fun decode(text: String): SignalBody? {
        val body = runCatching { json.decodeFromString<SignalBody>(text) }.getOrNull() ?: return null
        if (body.type != "offer" && body.type != "answer") return null
        if (!attemptPattern.matches(body.attempt)) return null
        if (body.ufrag.length !in 4..256 || body.pwd.length !in 22..256) return null
        if (body.nat !in natValues) return null
        if (body.candidates.isEmpty() || body.candidates.any { it.isBlank() }) return null
        return body
    }

    fun isRelay(candidate: String): Boolean = candidate.contains(" typ relay")
}

internal fun Mapping.toNat(): String = when (this) {
    Mapping.INDEPENDENT -> "independent"
    Mapping.DEPENDENT -> "dependent"
    Mapping.UNKNOWN -> "unknown"
}

internal fun String.toMapping(): Mapping = when (this) {
    "independent" -> Mapping.INDEPENDENT
    "dependent" -> Mapping.DEPENDENT
    else -> Mapping.UNKNOWN
}
