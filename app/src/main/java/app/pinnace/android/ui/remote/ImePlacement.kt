package app.pinnace.android.ui.remote

import app.pinnace.core.ffi.CgRect

/** Where the text row goes and how wide it is, in window pixels from the top-left corner. */
internal data class ImeRowPlacement(val x: Float, val y: Float, val width: Float)

/**
 * Places the IME row next to the host's focused text field, the way the host reports it through
 * `textInputFocus` / `textInputMoved`. [frame] and [caret] are fractions of the host's stage, which
 * the phone draws at [videoLeft], [videoTop] with [videoWidth] × [videoHeight]. The row goes below
 * the field, or above it when the keyboard is in the way, and never leaves the window or crosses
 * [safeTop]. Without a field it sits centered just above the keyboard.
 *
 * Returns null when the keyboard leaves no room for the row at all.
 */
internal fun imeRowPlacement(
    frame: CgRect?,
    caret: CgRect?,
    videoLeft: Float,
    videoTop: Float,
    videoWidth: Float,
    videoHeight: Float,
    rootWidth: Float,
    rootHeight: Float,
    imeBottom: Float,
    rowWidth: Float,
    rowHeight: Float,
    margin: Float,
    safeTop: Float,
): ImeRowPlacement? {
    if (rootWidth <= 0f || rootHeight <= 0f) return null
    val width = rowWidth.coerceAtMost((rootWidth - 2f * margin).coerceAtLeast(1f))
    val top = safeTop.coerceIn(0f, rootHeight)
    // The keyboard covers the bottom [imeBottom] pixels; stay above it.
    val bottom = rootHeight - imeBottom.coerceAtLeast(0f) - margin
    if (bottom - rowHeight < top) return null

    // Prefer the caret over the field's centre: it is where the person is looking.
    val anchorX = when {
        caret != null -> videoLeft + (caret.x + caret.width / 2.0).toFloat() * videoWidth
        frame != null -> videoLeft + (frame.x + frame.width / 2.0).toFloat() * videoWidth
        else -> rootWidth / 2f
    }
    val maxX = (rootWidth - width - margin).coerceAtLeast(margin)
    val x = (anchorX - width / 2f).coerceIn(margin, maxX)

    if (frame == null) {
        return ImeRowPlacement(x, bottom - rowHeight, width)
    }

    val fieldTop = videoTop + frame.y.toFloat() * videoHeight
    val fieldBottom = videoTop + (frame.y + frame.height).toFloat() * videoHeight
    val below = fieldBottom + margin
    val y = if (below + rowHeight <= bottom) {
        below
    } else {
        fieldTop - margin - rowHeight
    }
    return ImeRowPlacement(x, y.coerceIn(top, bottom - rowHeight), width)
}
