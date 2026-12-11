package app.pinnace.android.session

/**
 * The performance limits one session starts with. Automatic mode follows whether the network is
 * metered; custom mode uses the ceilings the person chose for this host. HDR is configured
 * independently in the display settings.
 */
internal data class StreamLimits(
    val maxBitrateBps: Long,
    val maxFps: Long?,
)

/**
 * Automatic keeps unmetered sessions at the highest bitrate the protocol allows and leaves the
 * frame rate to the host; on a metered network it caps both. Custom mode uses the person's
 * ceilings and ignores the network's metering.
 */
internal fun streamLimits(
    automatic: Boolean,
    customMaxBitrateBps: Int?,
    customMaxFps: Int?,
    metered: Boolean,
): StreamLimits {
    if (!automatic) {
        return StreamLimits(
            maxBitrateBps = (customMaxBitrateBps?.toLong() ?: DEFAULT_MAX_BITRATE_BPS)
                .coerceIn(MIN_MAX_BITRATE_BPS, MAX_MAX_BITRATE_BPS),
            maxFps = customMaxFps?.toLong()?.takeIf { it > 0 },
        )
    }
    return if (metered) {
        StreamLimits(
            maxBitrateBps = METERED_MAX_BITRATE_BPS,
            maxFps = METERED_MAX_FPS,
        )
    } else {
        StreamLimits(
            maxBitrateBps = MAX_MAX_BITRATE_BPS,
            maxFps = null,
        )
    }
}

internal const val DEFAULT_MAX_BITRATE_BPS = 20_000_000L
internal const val MIN_MAX_BITRATE_BPS = 500_000L
internal const val MAX_MAX_BITRATE_BPS = 100_000_000L

/** About 37.5 MB per minute, the metered ceiling the iOS client shows. */
private const val METERED_MAX_BITRATE_BPS = 5_000_000L
private const val METERED_MAX_FPS = 30L
