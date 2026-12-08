package app.pinnace.android.ui.remote

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.pinnace.android.R
import app.pinnace.core.ffi.WireRect
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal data class CloseControlBounds(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)

/**
 * The traffic-light cluster's tap target in pixels, in a video content area of [containerWidth] by
 * [containerHeight]. The host sends the cluster as fractions of its display; the client makes it at
 * least [minTouch] so it can be hit, then keeps it inside the picture.
 */
internal fun closeControlBounds(
    rect: WireRect?,
    containerWidth: Float,
    containerHeight: Float,
    minTouch: Float,
): CloseControlBounds? {
    if (rect == null || containerWidth <= 0f || containerHeight <= 0f) return null
    val x = rect.x.toFloat()
    val y = rect.y.toFloat()
    val width = rect.width.toFloat()
    val height = rect.height.toFloat()
    if (!x.isFinite() || !y.isFinite() || !width.isFinite() || !height.isFinite()) return null
    if (width <= 0f || height <= 0f) return null

    val touchWidth = max(width * containerWidth, minTouch).coerceAtMost(containerWidth)
    val touchHeight = max(height * containerHeight, minTouch).coerceAtMost(containerHeight)
    val centreX = (x + width / 2f) * containerWidth
    val centreY = (y + height / 2f) * containerHeight
    val left = (centreX - touchWidth / 2f).coerceIn(0f, containerWidth - touchWidth)
    val top = (centreY - touchHeight / 2f).coerceIn(0f, containerHeight - touchHeight)
    return CloseControlBounds(left, top, touchWidth, touchHeight)
}

/**
 * The iOS client's two-step close control, as the host's `closeButton` message describes it: the
 * traffic-light cluster is blocked and its tap opens a larger close button drawn by the client;
 * a second tap closes the active window. The cluster itself is never forwarded to the host, whose
 * pointer avoids every title-bar button anyway.
 */
@Composable
internal fun CloseButtonOverlay(
    rect: WireRect?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (rect == null) return
    val label = stringResource(R.string.launcher_close_window)
    val density = LocalDensity.current
    var armed by remember(rect) { mutableStateOf(false) }

    LaunchedEffect(armed) {
        if (armed) {
            delay(ARMED_TIMEOUT_MS)
            armed = false
        }
    }

    BoxWithConstraints(modifier = modifier) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val bounds = closeControlBounds(rect, width, height, with(density) { 44.dp.toPx() })
            ?: return@BoxWithConstraints

        // The hit target is invisible but blocks the traffic lights, as the host expects.
        Box(
            modifier = Modifier
                .offset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
                .size(
                    width = with(density) { bounds.width.toDp() },
                    height = with(density) { bounds.height.toDp() },
                )
                .semantics { contentDescription = label }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { armed = true },
        )

        if (armed) {
            // Any other tap puts the control away instead of reaching the Mac.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures { armed = false }
                    },
            )

            val button = with(density) { 56.dp.toPx() }
            val cx = (rect.x + rect.width / 2.0).toFloat() * width
            val cy = (rect.y + rect.height / 2.0).toFloat() * height
            val left = (cx - button / 2f).coerceIn(0f, (width - button).coerceAtLeast(0f))
            val top = (cy - button / 2f).coerceIn(0f, (height - button).coerceAtLeast(0f))
            Box(
                modifier = Modifier
                    .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                    .size(56.dp)
                    .shadow(10.dp, CircleShape)
                    .clip(CircleShape)
                    .background(CLOSE_RED)
                    .clickable {
                        armed = false
                        onClose()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
    }
}

private val CLOSE_RED = Color(0xFFE5484D)
private const val ARMED_TIMEOUT_MS = 4_000L
