package app.pinnace.android.ui.navigation

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation3.runtime.NavMetadataKey
import androidx.navigation3.runtime.get
import androidx.navigation3.runtime.metadata
import androidx.navigation3.scene.Scene

/** Metadata attached to every entry so the transition layer can tell levels apart. */
private object RouteDepthKey : NavMetadataKey<Int>

/** Attaches the visual layer of the destination to its [androidx.navigation3.runtime.NavEntry]. */
internal fun routeDepthMetadata(depth: Int): Map<String, Any> = metadata {
    put(RouteDepthKey, depth)
}

private fun Scene<*>.depth(): Int? = entries.lastOrNull()?.metadata?.get(RouteDepthKey)

/**
 * All navigation motion lives here. Screens never declare their own navigation animation.
 *
 * Material 3's ready-made [androidx.compose.material3.HorizontalSharedAxisNavigationTransitions] and
 * [androidx.compose.material3.FadeThroughNavigationTransitions] only exist in material3
 * 1.6.0-alpha02 (December 2026, alpha). They are not used yet for two reasons:
 *
 * 1. They are preview APIs, while this app pins the stable Compose BOM (material3 1.5.0).
 * 2. Their gesture phase returns `MutableContentTransform`, which NavDisplay 1.2.2 cannot consume;
 *    Google's own sample carries a TODO to replace that manual setup once NavDisplay adopts
 *    `MutableContentTransform` (b/561731740). NavDisplay needs plain [ContentTransform] specs and
 *    drives the predictive-back progress itself.
 *
 * The two patterns below follow the same Material 3 definitions, but take every duration, easing
 * and spring from [MotionScheme], so the theme's expressive motion stays the single source of
 * truth. Compose also scales these specs with the system animator duration setting, including
 * "remove animations".
 */
@Immutable
class PinnaceNavigationTransitions(
    private val motionScheme: MotionScheme,
    private val layoutDirection: LayoutDirection,
) {
    // Horizontal slide offsets are absolute, so mirror the whole axis in right-to-left locales.
    private val axis: Int get() = if (layoutDirection == LayoutDirection.Rtl) -1 else 1

    /** Adding an entry: deeper levels slide in from the trailing edge, peers cross-fade. */
    fun enter(initial: Scene<*>, target: Scene<*>): ContentTransform =
        transition(initial, target, defaultForward = true)

    /** Removing an entry: the reverse of [enter]. */
    fun pop(initial: Scene<*>, target: Scene<*>): ContentTransform =
        transition(initial, target, defaultForward = false)

    /**
     * The predictive-back commit transform. NavDisplay seeks this transform by the gesture
     * progress and cancels or completes the pop itself; the swipe edge does not change the
     * direction because this app only navigates back the way it came.
     */
    fun predictivePop(initial: Scene<*>, target: Scene<*>): ContentTransform =
        pop(initial, target)

    private fun transition(
        initial: Scene<*>,
        target: Scene<*>,
        defaultForward: Boolean,
    ): ContentTransform {
        val from = initial.depth()
        val to = target.depth()
        return when {
            from != null && to != null && from == to -> fadeThrough()
            from != null && to != null -> sharedAxis(forward = to > from)
            else -> sharedAxis(forward = defaultForward)
        }
    }

    /** Material 3 horizontal shared axis: a short shared slide plus a cross-fade. */
    private fun sharedAxis(forward: Boolean): ContentTransform {
        val spatial = spatialSpec<IntOffset>()
        val effects = effectsSpec<Float>()
        val enter = slideInHorizontally(animationSpec = spatial) { fullWidth ->
            val offset = if (forward) fullWidth else -fullWidth
            (offset * SharedAxisSlideFraction * axis).toInt()
        } + fadeIn(animationSpec = effects)
        val exit = slideOutHorizontally(animationSpec = spatial) { fullWidth ->
            val offset = if (forward) -fullWidth else fullWidth
            (offset * SharedAxisSlideFraction * axis).toInt()
        } + fadeOut(animationSpec = effects)
        return (enter togetherWith exit).apply {
            if (!forward) targetContentZIndex = BackwardTargetContentZIndex
        }
    }

    /** Material 3 fade through: peers fade while scaling a little, never sliding sideways. */
    private fun fadeThrough(): ContentTransform {
        val effects = effectsSpec<Float>()
        val scale = spatialSpec<Float>()
        return (
            fadeIn(animationSpec = effects) +
                scaleIn(animationSpec = scale, initialScale = FadeThroughInitialScale)
            ) togetherWith (
            fadeOut(animationSpec = effects) +
                scaleOut(animationSpec = scale, targetScale = FadeThroughTargetScale)
            )
    }

    private fun <T> spatialSpec(): FiniteAnimationSpec<T> = motionScheme.defaultSpatialSpec()

    private fun <T> effectsSpec(): FiniteAnimationSpec<T> = motionScheme.defaultEffectsSpec()

    private companion object {
        const val SharedAxisSlideFraction = 0.2f
        const val BackwardTargetContentZIndex = -10f
        const val FadeThroughInitialScale = 0.8f
        const val FadeThroughTargetScale = 1.05f
    }
}
