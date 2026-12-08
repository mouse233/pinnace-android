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
