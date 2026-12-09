package app.pinnace.android.ui.remote

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.pinnace.android.R
import app.pinnace.android.session.Launching
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Composites the previous Surface picture over the live video during the reveal. A single
 * readback is optional, so a fast switch can present the target without waiting for PixelCopy.
 */
@Composable
internal fun WindowLaunchTransition(
    launch: Launching,
    icon: ByteArray?,
    surfaceView: SurfaceView?,
    pictureScale: Float,
    canCapture: () -> Boolean,
    onFinished: (Long) -> Unit,
    modifier: Modifier = Modifier,
    drawerTopInRoot: Float = Float.POSITIVE_INFINITY,
) = key(launch.id) {
    val entrance = remember { Animatable(0f) }
    val dim = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    val motion = MaterialTheme.motionScheme
    val latestCapture by rememberUpdatedState(canCapture)
    val latestFinished by rememberUpdatedState(onFinished)
    var previousPicture by remember { mutableStateOf<ImageBitmap?>(null) }
    var promptBottomInRoot by remember { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
    val promptUncovered = promptBottomInRoot.isFinite() && drawerTopInRoot >= promptBottomInRoot

    LaunchedEffect(surfaceView) {
        if (surfaceView != null && launch.hasPreviousPicture && latestCapture()) {
            val copy = surfaceView.copyPicture()
            if (latestCapture()) previousPicture = copy?.asImageBitmap() else copy?.recycle()
        }
    }
    LaunchedEffect(launch.revealing) {
        if (launch.revealing) {
            // An already-visible warm window can complete immediately if no overlay was drawn.
            if (!launch.hasPreviousPicture || previousPicture != null || dim.value > 0f || entrance.value > 0f) {
                reveal.animateTo(1f, motion.fastEffectsSpec())
            }
            latestFinished(launch.id)
        } else {
            dim.animateTo(1f, motion.fastEffectsSpec())
        }
    }
    LaunchedEffect(launch.revealing, promptUncovered) {
        // Give the prompt its own visible entrance. The host can finish while the drawer
        // still covers the center, in which case the prompt stays out of the transition.
        if (!launch.revealing && promptUncovered) entrance.animateTo(1f, motion.fastEffectsSpec())
    }

    val glow = MaterialTheme.colorScheme.primary
    Box(modifier, contentAlignment = Alignment.Center) {
        val picture = previousPicture
        if (picture != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = 1f - reveal.value }
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = picture,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(pictureScale),
                )
            }
        }

        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    val opacity = if (launch.hasPreviousPicture) 0.48f * dim.value else 1f
                    alpha = opacity * (1f - reveal.value)
                }
                .background(Color.Black),
        )

        Column(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .padding(horizontal = 24.dp)
                .onGloballyPositioned { promptBottomInRoot = it.boundsInRoot().bottom }
                .then(if (promptUncovered) Modifier else Modifier.clearAndSetSemantics {})
                .graphicsLayer { alpha = entrance.value * (1f - reveal.value) }
                .testTag("window-launch-transition"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(glow.copy(alpha = 0.26f), Color.Transparent),
                                center = center,
                                radius = size.minDimension / 2,
                            ),
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.blur(6.dp * reveal.value)) {
                    AppAvatar(icon, launch.appName, size = 62.dp)
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (launch.revealing) {
                    Box(Modifier.size(14.dp))
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        color = Color.White.copy(alpha = 0.84f),
                        strokeWidth = 1.5.dp,
                    )
                }
                Text(
                    text = stringResource(
                        if (launch.awaitingWindow) R.string.launcher_waiting_window else R.string.launcher_opening,
                        launch.appName,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.9f),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private suspend fun SurfaceView.copyPicture(): Bitmap? {
    if (width == 0 || height == 0 || !holder.surface.isValid) return null
    val scale = (960f / maxOf(width, height)).coerceAtMost(1f)
    val bitmap = Bitmap.createBitmap(
        (width * scale).roundToInt().coerceAtLeast(1),
        (height * scale).roundToInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
    )
    return suspendCancellableCoroutine { continuation ->
        try {
            PixelCopy.request(this, bitmap, { status ->
                if (status == PixelCopy.SUCCESS && continuation.isActive) {
                    continuation.resume(bitmap) { _, copy, _ -> copy.recycle() }
                } else {
                    bitmap.recycle()
                    if (continuation.isActive) continuation.resume(null)
                }
            }, Handler(Looper.getMainLooper()))
        } catch (_: IllegalArgumentException) {
            bitmap.recycle()
            continuation.resume(null)
        }
    }
}
