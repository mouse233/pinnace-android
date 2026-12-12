package app.pinnace.android.ui.remote

import kotlin.math.abs

/** What a two-finger gesture on the remote picture turned out to be. */
internal enum class TwoFingerIntent {
    Pending,
    Pan,
    Pinch,
}

/**
 * Tells a two-finger pan from a pinch.
 *
 * The host injects each as a separate macOS gesture. Sending scroll and zoom events together makes
 * AppKit keep the scroll and drop the zoom, which is why a pinch used to do nothing. The first
 * change that is clearly one or the other settles the whole gesture: a pinch by the distance
 * between the fingers changing ([zoom] away from 1), a pan by the centroid travelling past the
 * touch slop. Until then neither is sent, and the accumulated change is available as
 * [pendingZoom] / [pendingPan] so the gesture still starts where the fingers are.
 */
internal class TwoFingerIntentTracker(
    private val pinchThreshold: Float = DefaultPinchThreshold,
) {
    var intent: TwoFingerIntent = TwoFingerIntent.Pending
        private set

    /** Spread change accumulated before the gesture was recognised, as `zoom - 1` per event. */
    var pendingZoom = 0f
        private set

    /** Spread change accumulated before the gesture was recognised, in pixels. */
    var pendingSpreadPx = 0f
        private set

    /** Centroid travel accumulated before the gesture was recognised, in pixels. */
    var pendingPan = 0f
        private set

    fun observe(
        zoom: Float,
        centroidTravel: Float,
        slop: Float,
        spreadDelta: Float = 0f,
        spreadSlop: Float = 0f,
    ): TwoFingerIntent {
        if (intent != TwoFingerIntent.Pending) return intent
        if (zoom.isFinite()) pendingZoom += zoom - 1f
        if (spreadDelta.isFinite()) pendingSpreadPx += spreadDelta
        pendingPan += centroidTravel
        val pinchByRatio = abs(pendingZoom) >= pinchThreshold
        val pinchByPixels = spreadSlop > 0f && abs(pendingSpreadPx) >= spreadSlop
        intent = when {
            pinchByRatio || pinchByPixels -> TwoFingerIntent.Pinch
            pendingPan >= slop && (spreadSlop <= 0f || pendingPan > abs(pendingSpreadPx)) ->
                TwoFingerIntent.Pan
            else -> TwoFingerIntent.Pending
        }
        return intent
    }

    private companion object {
        /** A 4.5% change in the fingers' spread is a deliberate pinch, not jitter. */
        const val DefaultPinchThreshold = 0.045f
    }
}
