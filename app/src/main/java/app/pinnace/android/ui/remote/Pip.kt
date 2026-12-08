package app.pinnace.android.ui.remote

import androidx.compose.ui.geometry.Rect
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow

/**
 * The window services the remote screen needs to shrink into picture-in-picture. The system owns
 * the transition: with automatic entry enabled, swiping home animates the current window into the
 * PiP window without recreating the activity or the video Surface.
 */
interface PipController {
    /** Whether the activity is currently in a picture-in-picture window. */
    val inPictureInPicture: StateFlow<Boolean>

    /**
     * Turns automatic PiP entry on or off, and points the system at [sourceRect] — the visible
     * picture in window pixels — so it can grow the PiP window out of that rectangle.
     */
    fun setPictureInPicture(enabled: Boolean, sourceRect: Rect?)
}

/**
 * A ratio the system accepts for a PiP window, between 1:2.39 and 2.39:1, as a fraction so this
 * file stays free of Android types. Width and height are the visible picture's pixels.
 */
internal fun pipAspect(width: Float, height: Float): Pair<Int, Int> {
    if (width <= 0f || height <= 0f) return 1_000 to 1_000
    val ratio = width / height
    return when {
        ratio > 2.39f -> 2_390 to 1_000
        ratio < 1f / 2.39f -> 1_000 to 2_390
        ratio >= 1f -> (ratio * 1_000f).roundToInt() to 1_000
        else -> 1_000 to (1_000f / ratio).roundToInt()
    }
}

/**
 * Keeps picture-in-picture aspect-ratio changes inside the system's quota. The system allows 60
 * ratio changes in 60 seconds per app and refuses the rest ("Too many PiP aspect ratio change
 * requests"), while a picture settling into place can report a new ratio on every layout pass.
 * Changes are therefore spaced at least [minIntervalMs] apart, and the latest one is kept rather
 * than dropped so the window still ends up matching the picture.
 */
internal class PipAspectThrottle(private val minIntervalMs: Long = 1_500L) {

    /** What the caller should do with a request. */
    sealed interface Decision {
        /** The system already holds these params; leave it alone. */
        data object Unchanged : Decision

        /** Hand the params to the system now. */
        data object ApplyNow : Decision

        /** Hand the params over after [delayMs], replacing any earlier pending change. */
        data class ApplyAfter(val delayMs: Long) : Decision
    }

    private var enabled = false
    private var aspect: Pair<Int, Int>? = null
    private var lastRatioAt: Long? = null

    fun request(enabled: Boolean, aspect: Pair<Int, Int>?, now: Long): Decision {
        if (enabled == this.enabled && aspect == this.aspect) return Decision.Unchanged

        if (!enabled) {
            // Turning auto-entry off carries no aspect ratio, so it never costs quota.
            this.enabled = false
            this.aspect = null
            return Decision.ApplyNow
        }

        // The system counts a change only when the params it holds and the new ones both carry a
        // ratio and those ratios differ; dropping the ratio or setting the first one is free.
        val changesRatio = aspect != null && this.aspect != null && aspect != this.aspect
        val last = lastRatioAt
        if (changesRatio && last != null) {
            val wait = last + minIntervalMs - now
            if (wait > 0) return Decision.ApplyAfter(wait)
        }

        this.enabled = true
        this.aspect = aspect
        if (aspect != null) lastRatioAt = now
        return Decision.ApplyNow
    }

    /** Records that a deferred request for [aspect] reached the system at [now]. */
    fun applied(aspect: Pair<Int, Int>?, now: Long) {
        enabled = true
        this.aspect = aspect
        if (aspect != null) lastRatioAt = now
    }
}
