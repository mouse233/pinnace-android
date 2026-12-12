package app.pinnace.android.session

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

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

/** About 37.5 MB per minute for video alone on metered networks. */
internal const val METERED_MAX_BITRATE_BPS = 5_000_000L
internal const val METERED_MAX_FPS = 30L

/** Nominal bitrate of 48 kHz stereo AAC-ELD / Opus audio when sound is enabled. */
internal const val AUDIO_ESTIMATED_BITRATE_BPS = 128_000L

/**
 * Maximum data rate and volume estimated from the active stream limits and whether session audio
 * is enabled. Values use decimal SI units (1 MB = 1,000,000 bytes, matching Mbps).
 */
internal data class StreamTrafficEstimate(
    val totalBitrateBps: Long,
    val bytesPerMinute: Long,
    val bytesPerHour: Long,
)

/**
 * Calculates the peak traffic ceiling for a session with [limits]. When [audioEnabled] is true,
 * [AUDIO_ESTIMATED_BITRATE_BPS] is added on top of the video bitrate ceiling.
 */
internal fun estimateStreamTraffic(
    limits: StreamLimits,
    audioEnabled: Boolean,
): StreamTrafficEstimate {
    val audioBps = if (audioEnabled) AUDIO_ESTIMATED_BITRATE_BPS else 0L
    val totalBps = limits.maxBitrateBps + audioBps
    val bytesPerMinute = (totalBps * 60L) / 8L
    val bytesPerHour = bytesPerMinute * 60L
    return StreamTrafficEstimate(
        totalBitrateBps = totalBps,
        bytesPerMinute = bytesPerMinute,
        bytesPerHour = bytesPerHour,
    )
}

/** Formats a decimal SI byte volume as MB or GB for display in connection settings footers. */
internal fun formatTrafficVolume(
    bytes: Long,
    locale: Locale = Locale.getDefault(),
): String = when {
    bytes >= 1_000_000_000L -> {
        val gb = bytes / 1_000_000_000.0
        String.format(locale, "%.1f GB", gb)
    }

    bytes >= 1_000_000L -> {
        val mb = bytes / 1_000_000.0
        if (mb >= 100.0 || abs(mb - mb.roundToInt()) < 0.05) {
            "${mb.roundToInt()} MB"
        } else {
            String.format(locale, "%.1f MB", mb)
        }
    }

    else -> {
        val kb = (bytes / 1_000.0).roundToInt().coerceAtLeast(1)
        "$kb KB"
    }
}
