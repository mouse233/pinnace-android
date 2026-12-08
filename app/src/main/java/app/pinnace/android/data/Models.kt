package app.pinnace.android.data

import kotlinx.serialization.Serializable

/** The default Pinnace host port. */
const val DEFAULT_HOST_PORT: Int = 5988

/**
 * One address the person entered. `host` is always a canonical IPv4 or IPv6 literal; the MVP
 * does not perform name resolution in the UI.
 */
@Serializable
data class HostAddress(
    val host: String,
    val port: Int = DEFAULT_HOST_PORT,
)

/**
 * A host as the app knows it locally. The local alias is separate from the host's own computer
 * name, which is only filled in after `hello`.
 */
@Serializable
data class HostProfile(
    val id: String,
    val name: String,
    val hostName: String? = null,
    val addresses: List<HostAddress> = emptyList(),
    /** The host's device key, saved only after admission succeeds. Null means "not paired". */
    val hostKey: String? = null,
    val audioEnabled: Boolean = true,
    /** Derive the session's limits from whether the current network is metered. */
    val automaticPerformance: Boolean = true,
    /** Custom-mode bitrate ceiling in bits per second; null uses the session default. */
    val maxBitrate: Int? = null,
    /** Custom-mode frame-rate ceiling; null lets the host decide. */
    val maxFps: Int? = null,
    /** Allow HDR when this device's decoder supports it. */
    val hdrEnabled: Boolean = true,
    /** Ask the host to lay the Mac's content out for this phone's viewport (`fitsContent`). */
    val fitsContent: Boolean = true,
    /** Start sessions as a watcher (`SessionRole.OBSERVE`) until the person takes control. */
    val observeOnly: Boolean = false,
    val lastSeenEpochMs: Long? = null,
) {
    val isPaired: Boolean get() = hostKey != null

    /** A stable display name: the alias, else the verified host name, else the first address. */
    val displayName: String
        get() = name.ifBlank {
            hostName?.takeIf { it.isNotBlank() }
                ?: addresses.firstOrNull()?.host
                ?: "Pinnace host"
        }

    fun withTrustedKey(key: String, computerName: String?, seenEpochMs: Long): HostProfile =
        copy(
            hostKey = key,
            hostName = computerName?.takeIf { it.isNotBlank() } ?: hostName,
            lastSeenEpochMs = seenEpochMs,
        )
}

@Serializable
enum class ThemeMode {
    System,
    Light,
    Dark,
}

@Serializable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
)
