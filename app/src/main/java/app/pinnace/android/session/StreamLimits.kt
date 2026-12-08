package app.pinnace.android.session

/**
 * The limits one session starts with. Automatic mode follows whether the network is metered;
 * custom mode uses the ceilings the person chose for this host.
 */
internal data class StreamLimits(
    val maxBitrateBps: Long,
    val maxFps: Long?,
    /** Whether HDR may be used, before the decoder's own capability is considered. */
    val hdrAllowed: Boolean,
)

/**
 * Automatic keeps unmetered sessions at the highest bitrate the protocol allows and leaves the
 * frame rate to the host; on a metered network it caps both, and holds HDR back. Custom mode uses
 * the person's ceilings and ignores the network's metering.
 */
internal fun streamLimits(
    automatic: Boolean,
    customMaxBitrateBps: Int?,
    customMaxFps: Int?,
    hdrPreferred: Boolean,
    metered: Boolean,
): StreamLimits {
    if (!automatic) {
        return StreamLimits(
            maxBitrateBps = (customMaxBitrateBps?.toLong() ?: DEFAULT_MAX_BITRATE_BPS)
                .coerceIn(MIN_MAX_BITRATE_BPS, MAX_MAX_BITRATE_BPS),
            maxFps = customMaxFps?.toLong()?.takeIf { it > 0 },
            hdrAllowed = hdrPreferred,
        )
    }
    return if (metered) {
        StreamLimits(
            maxBitrateBps = METERED_MAX_BITRATE_BPS,
            maxFps = METERED_MAX_FPS,
            // Metered data is precious; HDR waits for a network that is not capped.
            hdrAllowed = false,
        )
    } else {
        StreamLimits(
            maxBitrateBps = MAX_MAX_BITRATE_BPS,
            maxFps = null,
            hdrAllowed = hdrPreferred,
        )
    }
}

internal const val DEFAULT_MAX_BITRATE_BPS = 20_000_000L
internal const val MIN_MAX_BITRATE_BPS = 500_000L
internal const val MAX_MAX_BITRATE_BPS = 100_000_000L

/** About 37.5 MB per minute, the metered ceiling the iOS client shows. */
private const val METERED_MAX_BITRATE_BPS = 5_000_000L
private const val METERED_MAX_FPS = 30L
