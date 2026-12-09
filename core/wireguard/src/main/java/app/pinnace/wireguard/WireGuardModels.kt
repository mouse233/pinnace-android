package app.pinnace.wireguard

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A validated wg-quick configuration in the shape the Go bridge expects. Keys are
 * the base64 spelling WireGuard uses; callers must keep an instance only inside
 * Keystore-protected storage.
 *
 * The field names match native/wireguard's JSON tags exactly; the bridge rejects
 * unknown fields so a mismatch fails loudly rather than being dropped.
 */
@Serializable
data class WireGuardConfig(
    val privateKey: String = "",
    val addresses: List<String> = emptyList(),
    val dns: List<String> = emptyList(),
    val mtu: Int = DEFAULT_MTU,
    val listenPort: Int = 0,
    val peers: List<WireGuardPeer> = emptyList(),
) {
    // Never let a log, crash report or preview print the private key.
    override fun toString(): String =
        "WireGuardConfig(privateKey=***, addresses=$addresses, dns=$dns, mtu=$mtu, " +
            "listenPort=$listenPort, peers=$peers)"
}

@Serializable
data class WireGuardPeer(
    val publicKey: String = "",
    val presharedKey: String = "",
    val endpoint: String = "",
    val allowedIPs: List<String> = emptyList(),
    val persistentKeepalive: Int = 0,
) {
    override fun toString(): String =
        "WireGuardPeer(publicKey=$publicKey, presharedKey=" +
            (if (presharedKey.isEmpty()) "" else "***") +
            ", endpoint=$endpoint, allowedIPs=$allowedIPs, persistentKeepalive=$persistentKeepalive)"
}

/** One peer's live counters, read from wireguard-go's UAPI. */
@Serializable
data class WireGuardPeerStatus(
    val publicKey: String = "",
    val endpoint: String = "",
    val allowedIPs: List<String> = emptyList(),
    val lastHandshakeUnix: Long = 0,
    val rxBytes: Long = 0,
    val txBytes: Long = 0,
    val persistentKeepalive: Int = 0,
)

/**
 * A tunnel's live state. [hasHandshake] is false until the first real handshake;
 * counters stay zero rather than being filled with placeholders.
 */
@Serializable
data class WireGuardStatus(
    val listenPort: Int = 0,
    val peers: List<WireGuardPeerStatus> = emptyList(),
    val hasHandshake: Boolean = false,
    val lastHandshakeUnix: Long = 0,
) {
    val rxBytes: Long get() = peers.sumOf { it.rxBytes }
    val txBytes: Long get() = peers.sumOf { it.txBytes }
}

/** The Go probe's classification. Only [Reachable] means the remote TCP handshake completed. */
@Serializable
enum class WireGuardProbeOutcome {
    @SerialName("reachable")
    Reachable,

    @SerialName("refused")
    Refused,

    @SerialName("timeout")
    Timeout,

    @SerialName("unreachable")
    Unreachable,

    @SerialName("unavailable")
    Unavailable,

    @SerialName("canceled")
    Canceled,

    @SerialName("failed")
    Failed,
}

/** A remote TCP reachability result through the tunnel, with the real dial time. */
@Serializable
data class WireGuardTcpProbe(
    val outcome: WireGuardProbeOutcome = WireGuardProbeOutcome.Failed,
    val millis: Long = 0,
    val detail: String = "",
)

/** A tunnel plus the user-visible metadata Pinnace stores beside it. */
@Serializable
data class WireGuardTunnel(
    val id: String,
    val name: String,
    val config: WireGuardConfig,
    val importedAtEpochMs: Long = 0,
)

const val DEFAULT_MTU: Int = 1420
const val MIN_MTU: Int = 576
const val MAX_MTU: Int = 65535
