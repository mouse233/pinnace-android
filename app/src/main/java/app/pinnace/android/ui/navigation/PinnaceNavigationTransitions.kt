package app.pinnace.android.ui.navigation

import androidx.compose.animation.ContentTransform
import androidx.compose.material3.FadeThroughNavigationTransitions
import androidx.compose.material3.HorizontalSharedAxisNavigationTransitions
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

private fun Scene<*>.isPeerOf(other: Scene<*>): Boolean {
    val from = depth()
    val to = other.depth()
    return from != null && from == to
}

/**
 * The only place that chooses navigation motion. Screens and the navigator never declare motion
 * themselves, and this object defines none: every transform is one of the ready-made Material 3
 * navigation presets.
 *
 * - Moving to a deeper visual level uses [HorizontalSharedAxisNavigationTransitions.forwardTransform].
 * - Moving back uses [HorizontalSharedAxisNavigationTransitions.backwardTransform].
 * - Destinations on the same visual level use [FadeThroughNavigationTransitions.transform].
 *
 * Predictive back is deliberately not specified here. Material 3's gesture phase returns
 * `MutableContentTransform`, and NavDisplay 1.3.0-alpha06's predictive-pop spec still takes a
 * `ContentTransform`, so the preset still cannot be supplied directly. NavDisplay's own official
 * default predictive-back transform handles the gesture; its `DeferredAnimatedContent` handoff
 * then carries that progress into the cancel and commit animations (b/430807423).
 */
internal object PinnaceNavigationTransitions {

    /** A new scene is being pushed. */
    fun forward(initial: Scene<*>, target: Scene<*>): ContentTransform =
        if (target.isPeerOf(initial)) {
            FadeThroughNavigationTransitions.transform()
        } else {
            HorizontalSharedAxisNavigationTransitions.forwardTransform()
        }

    /** A scene is being popped. */
    fun backward(initial: Scene<*>, target: Scene<*>): ContentTransform =
        if (target.isPeerOf(initial)) {
            FadeThroughNavigationTransitions.transform()
        } else {
            HorizontalSharedAxisNavigationTransitions.backwardTransform()
        }
}
