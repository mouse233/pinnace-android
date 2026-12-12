package app.pinnace.android.data

import kotlinx.serialization.Serializable

/** The default Pinnace host port. */
const val DEFAULT_HOST_PORT: Int = 5988

private const val DEFAULT_DEVICE_NAME: String = "Pinnace host"

/**
 * One address the person entered. `host` is always a canonical IPv4 or IPv6 literal; the MVP
 * does not perform name resolution in the UI.
 */
@Serializable
data class HostAddress(
    val host: String,
    val port: Int = DEFAULT_HOST_PORT,
)

/** How the app reaches a saved host. */
@Serializable
enum class ConnectionMode {
    /** The addresses stored in [HostProfile.addresses], as in the MVP. */
    Direct,

    /** A saved WireGuard tunnel and the PinnaceHost address inside it. */
    WireGuard,

    /** A Pinnace host reached over the embedded userspace Tailnet node. */
    Tailscale,

    /**
     * A Pinnace host found through the person's Cloudflare account: the D1 mailbox for ICE
     * signaling, then a punched pair or Cloudflare's TURN relay.
     */
    Cloudflare,
}

/**
 * The fixed PinnaceHost endpoint inside a WireGuard tunnel. [targetHost] is an IP
 * literal covered by the tunnel's AllowedIPs; the app never resolves a name
 * through the system resolver, which would leave the tunnel.
 */
@Serializable
data class WireGuardBinding(
    val tunnelId: String,
    val targetHost: String,
    val targetPort: Int = DEFAULT_HOST_PORT,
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
    /** Legacy route choice. New profiles use [wireGuardOnly] for isolation. */
    val connectionMode: ConnectionMode = ConnectionMode.Direct,
    /** WireGuard tunnel and endpoint for this host, usable in parallel or in isolation. */
    val wireGuard: WireGuardBinding? = null,
    /** When true, isolate this device inside [wireGuard] and do not race Direct, Tailscale, or Cloudflare. */
    val wireGuardOnly: Boolean = false,
    /** The peer's Tailnet address when discovered or added via Tailscale. */
    val tailnetIp: String? = null,
    /**
     * The key a Cloudflare mailbox row names for this host, used to address signals. It is not
     * trust: only [hostKey], written after a proven admission, pins the host's identity.
     */
    val cloudflareTargetKey: String? = null,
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
    val hdrEnabled: Boolean = false,
    /** How large a logical Mac desktop this phone asks the host for. */
    val desktopSize: DesktopSizeMode = DesktopSizeMode.Native,
    /** Ask the host to lay the Mac's content out for this phone's viewport (`fitsContent`). */
    val fitsContent: Boolean = true,
    /** Start sessions as a watcher (`SessionRole.OBSERVE`) until the person takes control. */
    val observeOnly: Boolean = false,
    val lastSeenEpochMs: Long? = null,
    /** Key observed on the Tailnet before pairing verifies trust in the host. */
    val tailnetDiscoveredKey: String? = null,
) {
    val isPaired: Boolean get() = hostKey != null

    /** Whether this profile is isolated inside an explicit WireGuard tunnel. */
    val usesWireGuardOnly: Boolean get() = wireGuardOnly || connectionMode == ConnectionMode.WireGuard

    /** A short route name for the device list when the profile has no direct address. */
    val remoteRouteLabel: String?
        get() = when {
            wireGuard != null -> "WireGuard · ${wireGuard.targetHost}"
            tailnetIp != null -> "Tailscale · $tailnetIp"
            cloudflareTargetKey != null -> "Cloudflare"
            else -> null
        }

    /**
     * True when [name] is blank or only an auto-filled address/default placeholder from before
     * pairing, so a known [hostName] can take over automatically.
     */
    internal val hasAutoFallbackName: Boolean
        get() {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return true
            if (trimmed == DEFAULT_DEVICE_NAME) return true
            if (trimmed == wireGuard?.targetHost || trimmed == tailnetIp) return true
            return addresses.any { it.host == trimmed }
        }

    /**
     * A stable display name: the user's local alias when set (and not just an auto-filled
     * address/default placeholder), else the verified host computer name, else an address.
     */
    val displayName: String
        get() {
            val alias = name.trim()
            val computerName = hostName?.trim()?.takeIf { it.isNotEmpty() }
            if (computerName != null && hasAutoFallbackName) return computerName
            return alias.ifEmpty {
                computerName
                    ?: addresses.firstOrNull()?.host
                    ?: wireGuard?.targetHost
                    ?: tailnetIp
                    ?: DEFAULT_DEVICE_NAME
            }
        }

    /**
     * The name the device list shows; matches [displayName] so editing a device's Name updates
     * the card immediately even after pairing has populated [hostName].
     */
    val deviceName: String
        get() = displayName

    fun withTrustedKey(key: String, computerName: String?, seenEpochMs: Long): HostProfile =
        copy(
            hostKey = key,
            tailnetDiscoveredKey = null,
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

/**
 * How large a logical Mac desktop this phone asks the host for. The host fits every window into
 * this viewport and scales the whole stage when a window's minimum size exceeds it.
 */
@Serializable
enum class DesktopSizeMode {
    /** The picture's own dp size, so one Mac point maps to one Android dp and text stays 1:1. */
    Native,

    /**
     * Half the picture's physical pixels. The host's virtual display is usually HiDPI @2x, so
     * this maps one stream pixel to one screen pixel; it is a larger desktop than [Native] on a
     * phone whose density is above 2x.
     */
    PixelPerfect,

    /**
     * At least 660 points wide, so common 500–660 pt window minimums stop growing the stage.
     * Wider screens keep their native size; the extra desktop is paid for with smaller text.
     */
    Large,
}

/**
 * How the remote bar and the launcher are painted. [Oled] ignores the app theme so the controls
 * never tint the Mac's picture with a dynamic colour.
 */
@Serializable
enum class RemoteSkin {
    /** Follow the app's current Material theme. */
    MatchAppearance,

    /** A pure black OLED surface with fixed light-on-black accents. */
    Oled,
}

@Serializable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val remoteSkin: RemoteSkin = RemoteSkin.MatchAppearance,
    val autoKeyboard: Boolean = false,
)
