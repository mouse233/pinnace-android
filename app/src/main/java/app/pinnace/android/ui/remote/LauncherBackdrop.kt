package app.pinnace.android.ui.remote

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp

/** How the remote picture sits behind the launcher at [progress] from 0 (closed) to 1 (open). */
internal data class LauncherBackdrop(
    /** The picture's scale. Below 1 it recedes behind the launcher. */
    val scale: Float,
    /** A black scrim's opacity, so the launcher reads as the thing in front. */
    val dim: Float,
) {
    /** Applies the picture layer's centred scale to the PiP source bounds. */
    fun pictureBounds(bounds: Rect): Rect {
        if (scale == 1f) return bounds
        val horizontal = bounds.width * (1f - scale) / 2f
        val vertical = bounds.height * (1f - scale) / 2f
        return Rect(
            left = bounds.left + horizontal,
            top = bounds.top + vertical,
            right = bounds.right - horizontal,
            bottom = bounds.bottom - vertical,
        )
    }
}

/** The identity backdrop for a closed launcher. */
internal val NoLauncherBackdrop = LauncherBackdrop(scale = 1f, dim = 0f)

/** The scale the remote picture reaches when the launcher is open. */
internal const val LAUNCHER_BACKDROP_SCALE = 0.92f

/** The scrim opacity when the launcher is open. */
internal const val LAUNCHER_BACKDROP_DIM = 0.38f

/** Maps the launcher's open progress to the picture's scale and scrim. */
internal fun launcherBackdrop(progress: Float): LauncherBackdrop {
    val fraction = progress.coerceIn(0f, 1f)
    return LauncherBackdrop(
        scale = 1f - (1f - LAUNCHER_BACKDROP_SCALE) * fraction,
        dim = LAUNCHER_BACKDROP_DIM * fraction,
    )
}

/** Keeps the SurfaceView at its fitted size so resizing and recentering cannot present separately. */
@Composable
internal fun LauncherPicture(
    width: Dp,
    height: Dp,
    backdrop: () -> LauncherBackdrop,
    onBounds: (Rect) -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(width, height)
            .onGloballyPositioned { onBounds(it.boundsInWindow()) },
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    val scale = backdrop().scale
                    scaleX = scale
                    scaleY = scale
                },
        ) {
            content()
        }
    }
}
