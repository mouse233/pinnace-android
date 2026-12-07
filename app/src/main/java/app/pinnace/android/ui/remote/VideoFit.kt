package app.pinnace.android.ui.remote

internal data class FitSize(val width: Float, val height: Float)

/**
 * Fits a picture with [aspect] (width / height) inside a container, preserving its shape. The
 * remaining space is black letterboxing; touching it must not reach the host.
 */
internal fun fitAspect(
    containerWidth: Float,
    containerHeight: Float,
    aspect: Float?,
): FitSize {
    val width = containerWidth.coerceAtLeast(1f)
    val height = containerHeight.coerceAtLeast(1f)
    val ratio = aspect?.takeIf { it.isFinite() && it > 0f } ?: (width / height)
    return if (width / height > ratio) {
        // The container is wider than the picture: bars on the left and right.
        FitSize(height * ratio, height)
    } else {
        // The container is taller than the picture: bars on the top and bottom.
        FitSize(width, width / ratio)
    }
}
