package app.pinnace.android.ui.remote

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.pinnace.android.R
import app.pinnace.android.session.Launching

/**
 * The launch screen: a black stage with the app's icon and progress prompt.
 *
 * The remote picture stays hidden behind that black until the host's new window has been
 * confirmed and a picture from its keyframe has reached the display; only then does the black
 * fade away. A launch therefore never shows the previous app's content, and it looks the same
 * whether or not a window was on screen before.
 */
@Composable
internal fun WindowLaunchTransition(
    launch: Launching,
    icon: ByteArray?,
    onFinished: (Long) -> Unit,
    modifier: Modifier = Modifier,
    drawerTopInRoot: Float = Float.POSITIVE_INFINITY,
) = key(launch.id) {
    val entrance = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    val motion = MaterialTheme.motionScheme
    val latestFinished by rememberUpdatedState(onFinished)
    var promptBottomInRoot by remember { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
    val promptUncovered = promptBottomInRoot.isFinite() && drawerTopInRoot >= promptBottomInRoot

    LaunchedEffect(launch.revealing) {
        if (launch.revealing) {
            reveal.animateTo(1f, motion.fastEffectsSpec())
            latestFinished(launch.id)
        }
    }
    LaunchedEffect(launch.revealing, promptUncovered) {
        // Give the prompt its own visible entrance. The host can finish while the drawer
        // still covers the center, in which case the prompt stays out of the transition.
        if (!launch.revealing && promptUncovered) entrance.animateTo(1f, motion.fastEffectsSpec())
    }

    val glow = MaterialTheme.colorScheme.primary
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { alpha = 1f - reveal.value }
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
