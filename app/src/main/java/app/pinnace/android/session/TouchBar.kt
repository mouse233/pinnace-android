package app.pinnace.android.session

import app.pinnace.core.ffi.TouchBarButton
import app.pinnace.core.ffi.TouchBarItem
import app.pinnace.core.ffi.TouchBarSlider

/**
 * The frontmost Mac app's Touch Bar, which the iOS client shows as its Actions panel. The host
 * answers with an empty list when the app has no Touch Bar, so the Actions button can be hidden.
 */
data class TouchBarInfo(
    val pid: Int,
    val items: List<TouchBarEntry>,
) {
    val isEmpty: Boolean get() = items.isEmpty()
}

sealed interface TouchBarEntry {
    data class Buttons(val buttons: List<TouchBarButtonInfo>) : TouchBarEntry
    data class Scrubber(val id: List<Int>, val items: List<TouchBarButtonInfo>) : TouchBarEntry
    data class Slider(val slider: TouchBarSliderInfo) : TouchBarEntry
}

data class TouchBarButtonInfo(
    val path: List<Int>,
    val title: String?,
    val symbol: String?,
    /** 24-bit sRGB (`0xRRGGBB`) for a color swatch, when the control is one. */
    val color: Long?,
    val enabled: Boolean,
    val selected: Boolean,
)

data class TouchBarSliderInfo(
    val path: List<Int>,
    val title: String?,
    val symbol: String?,
    /** Normalized to `0...1`, as the protocol sends it. */
    val value: Double,
    val color: Long?,
    val enabled: Boolean,
)

fun List<TouchBarItem>.toTouchBarEntries(): List<TouchBarEntry> = map { it.toEntry() }

private fun TouchBarItem.toEntry(): TouchBarEntry = when (this) {
    is TouchBarItem.Buttons -> TouchBarEntry.Buttons(v1.map { it.toInfo() })
    is TouchBarItem.Scrubber -> TouchBarEntry.Scrubber(
        id = id.map { it.toInt() },
        items = items.map { it.toInfo() },
    )

    is TouchBarItem.Slider -> TouchBarEntry.Slider(v1.toInfo())
}

private fun TouchBarButton.toInfo(): TouchBarButtonInfo = TouchBarButtonInfo(
    path = path.map { it.toInt() },
    title = title,
    symbol = symbol,
    color = color?.toLong(),
    enabled = isEnabled,
    selected = isSelected,
)

private fun TouchBarSlider.toInfo(): TouchBarSliderInfo = TouchBarSliderInfo(
    path = path.map { it.toInt() },
    title = title,
    symbol = symbol,
    value = value.coerceIn(0.0, 1.0),
    color = color?.toLong(),
    enabled = isEnabled,
)
