package app.pinnace.android.ui.remote

/** How the remote picture sits behind the launcher at [progress] from 0 (closed) to 1 (open). */
internal data class LauncherBackdrop(
    /** The picture's scale. Below 1 it recedes behind the launcher. */
    val scale: Float,
    /** A black scrim's opacity, so the launcher reads as the thing in front. */
    val dim: Float,
)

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
