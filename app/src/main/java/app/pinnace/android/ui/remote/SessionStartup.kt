package app.pinnace.android.ui.remote

import android.content.Context
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import app.pinnace.android.connection.isMeteredNetwork
import app.pinnace.android.data.LauncherIconCache
import app.pinnace.android.session.ConnectedHost
import app.pinnace.android.session.RemoteSession
import app.pinnace.android.session.streamLimits
import app.pinnace.core.ffi.HostFeature
import app.pinnace.core.ffi.SessionRole
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope

internal data class LauncherDecodeTargets(
    val iconTargetPx: Int,
    val thumbnailTargetPx: Int,
    val initialWidth: Int,
    val initialHeight: Int,
    val density: Float,
)

/**
 * Measures the window viewport and launcher decode buckets shared by the connect flow (preloading
 * the launcher before entering the session) and the remote screen itself.
 */
@Composable
internal fun rememberLauncherDecodeTargets(): LauncherDecodeTargets {
    val resources = LocalResources.current
    val density = LocalDensity.current
    val metrics = resources.displayMetrics
    val container = LocalWindowInfo.current.containerSize
    val initialWidth = container.width.takeIf { it > 0 } ?: metrics.widthPixels
    val initialHeight = container.height.takeIf { it > 0 } ?: metrics.heightPixels
    val iconTargetPx = with(density) { ICON_TARGET_DP.dp.toPx() }.roundToInt()
    val layoutDirection = LocalLayoutDirection.current
    val thumbnailTargetPx = with(density) {
        val safe = WindowInsets.safeDrawing.getLeft(this, layoutDirection) +
            WindowInsets.safeDrawing.getRight(this, layoutDirection)
        launcherCardHeight((initialWidth - safe).coerceAtLeast(1).toDp()).toPx()
    }.roundToInt()
    return LauncherDecodeTargets(
        iconTargetPx = iconTargetPx,
        thumbnailTargetPx = thumbnailTargetPx,
        initialWidth = initialWidth,
        initialHeight = initialHeight,
        density = density.density,
    )
}

/**
 * Constructs a [RemoteSession] for an admitted [connected] host using the current window viewport
 * and network metering policy.
 */
internal fun createRemoteSession(
    connected: ConnectedHost,
    scope: CoroutineScope,
    context: Context,
    targets: LauncherDecodeTargets,
    iconCache: LauncherIconCache,
    reconnect: (suspend () -> ConnectedHost)?,
): RemoteSession {
    val metered = isMeteredNetwork(context)
    val limits = streamLimits(
        automatic = connected.automaticPerformance,
        customMaxBitrateBps = connected.maxBitrate,
        customMaxFps = connected.maxFps,
        metered = metered,
    )
    return RemoteSession(
        connected = connected,
        scope = scope,
        display = displayRequestOf(
            targets.initialWidth,
            targets.initialHeight,
            targets.density,
            connected.desktopSize,
        ),
        audioEnabled = connected.audioEnabled && HostFeature.AUDIO in connected.host.features,
        initialMaxBitrate = limits.maxBitrateBps,
        maxFps = limits.maxFps,
        hdrAllowed = connected.hdrEnabled,
        initialFitsContent = connected.fitsContent,
        role = if (connected.observeOnly) SessionRole.OBSERVE else SessionRole.CONTROL,
        reconnect = reconnect,
        iconCache = iconCache,
    )
}
