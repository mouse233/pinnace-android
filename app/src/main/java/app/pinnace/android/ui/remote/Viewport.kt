package app.pinnace.android.ui.remote

import app.pinnace.core.ffi.DisplaySize
import kotlin.math.roundToInt

/**
 * The session viewport the host lays its display out in. The protocol's `DisplaySize` is in
 * points, the unit macOS sizes windows and text in; Compose measures in physical pixels, which
 * are 2.75–3× larger on a phone. Reporting pixels as points made the Mac host a stage that many
 * times too wide, so its text reached the phone at a fraction of the intended size.
 */
internal fun viewportOf(widthPx: Int, heightPx: Int, density: Float): DisplaySize {
    val scale = density.takeIf { it.isFinite() && it > 0f } ?: 1f
    return DisplaySize(
        width = (widthPx / scale).roundToInt().coerceAtLeast(1).toLong(),
        height = (heightPx / scale).roundToInt().coerceAtLeast(1).toLong(),
    )
}
