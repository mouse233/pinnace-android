package app.pinnace.android.ui.remote

import app.pinnace.android.data.DesktopSizeMode
import app.pinnace.core.ffi.DisplayMode
import app.pinnace.core.ffi.DisplayRequest
import app.pinnace.core.ffi.DisplaySize
import kotlin.math.roundToInt

/** The width of the [DesktopSizeMode.Large] desktop, chosen for common 500–660 pt windows. */
private const val LARGE_DESKTOP_WIDTH = 660f

/**
 * The session viewport the host lays its display out in. The protocol's `DisplaySize` is in
 * points, the unit macOS sizes windows and text in; Compose measures in physical pixels, which
 * are 2.75–3× larger on a phone. Reporting pixels as points made the Mac host a stage that many
 * times too wide, so its text reached the phone at a fraction of the intended size.
 *
 * [DesktopSizeMode] can ask for a larger logical desktop. A larger desktop keeps big-minimum
 * windows (QQ, Photos, Music) from growing the whole stage, at the cost of smaller Mac text.
 */
internal fun viewportOf(
    widthPx: Int,
    heightPx: Int,
    density: Float,
    desktopSize: DesktopSizeMode = DesktopSizeMode.Native,
): DisplaySize {
    if (widthPx <= 0 || heightPx <= 0) return DisplaySize(width = 1, height = 1)
    val scale = density.takeIf { it.isFinite() && it > 0f } ?: 1f
    val nativeWidth = widthPx / scale
    val nativeHeight = heightPx / scale
    return when (desktopSize) {
        DesktopSizeMode.Native -> displaySize(nativeWidth, nativeHeight)

        DesktopSizeMode.PixelPerfect -> {
            // The host's virtual display is HiDPI @2x, so half the picture's pixels is the size
            // that maps one stream pixel to one screen pixel. Never go below the native size:
            // that would grow the host's stage and shrink its text without gaining sharpness.
            val factor = (scale / 2f).coerceAtLeast(1f)
            displaySize(nativeWidth * factor, nativeHeight * factor)
        }

        DesktopSizeMode.Large -> {
            val width = nativeWidth.coerceAtLeast(LARGE_DESKTOP_WIDTH)
            displaySize(width, width * (heightPx.toFloat() / widthPx))
        }
    }
}

/**
 * Wraps [viewportOf] in the protocol's [DisplayRequest]. Keeps [DisplayMode.WINDOWED] (the stage
 * below the menu bar) and reports the screen's actual pixels per point of the requested viewport so
 * the host draws and captures no finer than this display shows.
 */
internal fun displayRequestOf(
    widthPx: Int,
    heightPx: Int,
    density: Float,
    desktopSize: DesktopSizeMode = DesktopSizeMode.Native,
): DisplayRequest {
    val size = viewportOf(widthPx, heightPx, density, desktopSize)
    val scale = if (widthPx > 0 && size.width > 0) {
        widthPx.toDouble() / size.width.toDouble()
    } else {
        density.takeIf { it.isFinite() && it > 0f }?.toDouble() ?: 1.0
    }
    return DisplayRequest(
        size = size,
        mode = DisplayMode.WINDOWED,
        scale = scale,
    )
}

private fun displaySize(width: Float, height: Float): DisplaySize = DisplaySize(
    width = width.roundToInt().coerceAtLeast(1),
    height = height.roundToInt().coerceAtLeast(1),
)
