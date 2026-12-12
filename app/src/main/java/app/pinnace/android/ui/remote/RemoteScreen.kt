package app.pinnace.android.ui.remote

import android.net.ConnectivityManager
import android.net.Network
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.pinnace.android.R
import app.pinnace.android.connection.ConnectionRoute
import app.pinnace.android.connection.HostProbe
import app.pinnace.android.connection.isMeteredNetwork
import app.pinnace.android.data.CredentialStore
import app.pinnace.android.data.HostRepository
import app.pinnace.android.data.LauncherIconCache
import app.pinnace.android.data.PreviewCache
import app.pinnace.android.data.RemoteSkin
import app.pinnace.android.data.WireGuardRepository
import app.pinnace.android.remote.CloudflareManager
import app.pinnace.android.remote.TailnetManager
import app.pinnace.android.security.BiometricGate
import app.pinnace.android.session.ActiveWindow
import app.pinnace.android.session.ConnectedHost
import app.pinnace.android.session.MenuBarInfo
import app.pinnace.android.session.MenuInfo
import app.pinnace.android.session.RemoteMode
import app.pinnace.android.session.ReconnectStatus
import app.pinnace.android.session.RemoteSession
import app.pinnace.android.session.RemoteSessionState
import app.pinnace.android.session.TouchBarButtonInfo
import app.pinnace.android.session.TouchBarEntry
import app.pinnace.android.session.TouchBarInfo
import app.pinnace.android.session.TouchBarSliderInfo
import app.pinnace.android.session.streamLimits
import app.pinnace.android.ui.edit.EditHostScreen
import app.pinnace.android.ui.sessionFailureText
import app.pinnace.android.ui.theme.PinnaceRemoteTheme
import app.pinnace.android.ui.theme.pinnacePageBackground
import app.pinnace.android.ui.theme.remoteControlIconButtonColors
import app.pinnace.core.ffi.Carrier
import app.pinnace.core.ffi.CgRect
import app.pinnace.core.ffi.Controller
import app.pinnace.core.ffi.DisplaySize
import app.pinnace.core.ffi.HostFeature
import app.pinnace.core.ffi.HostPlatform
import app.pinnace.core.ffi.MagnifyPhase
import app.pinnace.core.ffi.PathKind
import app.pinnace.core.ffi.ScrollGesturePhase
import app.pinnace.core.ffi.SessionRole
import app.pinnace.core.ffi.StreamQuality
import app.pinnace.core.ffi.UnlockFailure
import app.pinnace.core.ffi.UnlockTarget
import app.pinnace.core.ffi.VideoCodec
import java.util.Locale
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val BUTTON_LEFT = 1
private const val BUTTON_RIGHT = 2
private const val NETWORK_CHANGE_DEBOUNCE_MS = 1_000L
private const val VIEWPORT_SETTLE_MS = 120L

/** How long the launcher's first frame may wait for the session to send its contents. */
private const val LAUNCHER_PREPARE_TIMEOUT_MS = 10_000L

/** Factor applied to single-finger touch slop before two-finger travel commits to a pan over a pinch. */
private const val TWO_FINGER_PAN_SLOP_FACTOR = 2.5f

/**
 * The loading indicator's stages, one step for each thing the session finished. The wavy
 * indicator travels to [progress] when the stage advances.
 */
private enum class LauncherLoadingStage(val progress: Float) {
    Connecting(0.08f),
    SessionReady(0.18f),
    Contents(0.32f),
    Icons(0.58f),
    Previews(0.78f),
    Decoding(0.93f),
}

private val BITRATE_OPTIONS = listOf(
    3_000_000L,
    5_000_000L,
    10_000_000L,
    20_000_000L,
    50_000_000L,
)

/** The two More buttons that share one menu; each anchors the DropdownMenu to itself. */
private enum class MoreAnchor { Bar, Header }

/**
 * The Dock tray fill for the OLED skin. The iOS reference tray is a cool grey, which reads blue
 * over a black surface; a neutral white at 10% keeps the same lifted-tray look without the tint.
 */
private val OLED_DOCK_TRAY = Color(0x1AFFFFFF)

/**
 * The remote screen. After a session is ready it shows the host's launcher (windows, Dock, apps);
 * selecting a window shows that window on the display with a bottom bar carrying its title,
 * Actions and More. A host without the launcher feature goes straight to the display.
 *
 * The picture is fitted inside the safe drawing area, so the status bar and gesture area are black
 * and never cover the Mac's own menu bar. Touches on the black bars never reach the host.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteScreen(
    connected: ConnectedHost,
    hostName: String,
    hosts: HostRepository,
    previews: PreviewCache,
    credentials: CredentialStore,
    launcherIcons: LauncherIconCache,
    wireGuard: WireGuardRepository,
    probe: HostProbe,
    onLeave: () -> Unit,
    editingHost: Boolean,
    onEditingHostChange: (Boolean) -> Unit,
    /** How the remote bar and the launcher are painted. */
    remoteSkin: RemoteSkin = RemoteSkin.MatchAppearance,
    /** Open the soft keyboard automatically when the Mac focuses a text input. */
    autoKeyboard: Boolean = false,
    onAutoKeyboardChange: (Boolean) -> Unit = {},
    pip: PipController? = null,
    /** Rebuilds the connection after a transport failure; nil disables reconnection. */
    reconnect: (suspend () -> ConnectedHost)? = null,
    tailnet: TailnetManager? = null,
    cloudflare: CloudflareManager? = null,
) {
    val resources = LocalResources.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val view = LocalView.current
    val metrics = resources.displayMetrics
    val container = LocalWindowInfo.current.containerSize
    val initialWidth = container.width.takeIf { it > 0 } ?: metrics.widthPixels
    val initialHeight = container.height.takeIf { it > 0 } ?: metrics.heightPixels
    // The host advertises whether it can share sound at all; the profile says whether this person
    // wants it by default.
    val audioSupported = connected.audioEnabled && HostFeature.AUDIO in connected.host.features
    // The profile's stream settings are fixed for the life of the connection the host admitted,
    // so they are read once rather than re-keying the session (and leaking it) on recomposition.
    // Automatic mode follows the metering of the network the person is on right now.
    val metered = remember(connected) { isMeteredNetwork(context) }
    val limits = remember(connected, metered) {
        streamLimits(
            automatic = connected.automaticPerformance,
            customMaxBitrateBps = connected.maxBitrate,
            customMaxFps = connected.maxFps,
            metered = metered,
        )
    }
    val session = remember(connected) {
        RemoteSession(
            connected = connected,
            scope = scope,
            // The host's stage is measured in points; the phone measures in pixels.
            display = viewportOf(initialWidth, initialHeight, density.density, connected.desktopSize),
            audioEnabled = connected.audioEnabled &&
                HostFeature.AUDIO in connected.host.features,
            initialMaxBitrate = limits.maxBitrateBps,
            maxFps = limits.maxFps,
            hdrAllowed = connected.hdrEnabled,
            initialFitsContent = connected.fitsContent,
            role = if (connected.observeOnly) SessionRole.OBSERVE else SessionRole.CONTROL,
            reconnect = reconnect,
            iconCache = launcherIcons,
        )
    }

    val state by session.state.collectAsState()
    val quality by session.quality.collectAsState()
    val encodedSize by session.encodedSize.collectAsState()
    val isController by session.isController.collectAsState()
    val controller by session.controller.collectAsState()
    val textInput by session.textInput.collectAsState()
    val textInputFocus by session.textInputFocus.collectAsState()
    val audioUnavailable by session.audioUnavailable.collectAsState()
    val reconnecting by session.reconnecting.collectAsState()
    // The connection can be replaced under the session after a reconnect; live path details
    // must come from the one in use now.
    val link by session.link.collectAsState()
    val mode by session.mode.collectAsState()
    // The drawer reports the finger's own progress, so the picture recedes and returns in exactly
    // the same frame as the sheet instead of chasing it with a second animation.
    var launcherFraction by remember { mutableFloatStateOf(0f) }
    val launcherTop = remember { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
    val backdrop = launcherBackdrop(launcherFraction)
    val launcher by session.launcher.collectAsState()
    val iconBlobs = remember(session) { KeyedBlobs<String>() }
    val thumbnailBlobs = remember(session) { KeyedBlobs<Long>() }
    LaunchedEffect(session) {
        launch { session.icons.collect { iconBlobs.updateFrom(it) } }
        launch { session.thumbnails.collect { thumbnailBlobs.updateFrom(it) } }
    }
    val launching by session.launching.collectAsState()
    // A launch owns the whole transition: no touch, key or bar action belongs to the Mac until
    // the reveal has finished and `launching` clears.
    val launchInProgress = launching != null
    var videoView by remember(session) { mutableStateOf<SurfaceView?>(null) }
    val activeWindow by session.activeWindow.collectAsState()
    val launcherProblem by session.launcherProblem.collectAsState()
    val menuBar by session.menuBar.collectAsState()
    val menu by session.menu.collectAsState()
    val dockMenu by session.dockMenu.collectAsState()
    val menuFailed by session.menuFailed.collectAsState()
    val touchBar by session.touchBar.collectAsState()
    val touchBarPreviews by session.touchBarPreviews.collectAsState()
    val touchBarFailed by session.touchBarFailed.collectAsState()
    val preview by session.preview.collectAsState()
    val closeButton by session.closeButton.collectAsState()
    val lockedUser by session.lockedUser.collectAsState()
    val unlockFailure by session.unlockFailure.collectAsState()
    val authPrompt by session.authPrompt.collectAsState()
    val maxBitrate by session.maxBitrate.collectAsState()
    val fitsContent by session.fitsContent.collectAsState()

    val launcherSupported = HostFeature.LAUNCHER in connected.host.features
    val menuSupported = HostFeature.MENU_BAR in connected.host.features
    val touchBarSupported = HostFeature.TOUCH_BAR in connected.host.features
    val textInputSupported = HostFeature.TEXT_INPUT in connected.host.features

    // The picture sizes the launcher draws at. The drawer's width is the window minus the sides
    // the system reserves; mirroring it here fills the same decode buckets the cards ask for.
    val iconTargetPx = with(density) { ICON_TARGET_DP.dp.toPx() }.roundToInt()
    val layoutDirection = LocalLayoutDirection.current
    val thumbnailTargetPx = with(density) {
        val windowWidth = container.width.takeIf { it > 0 } ?: metrics.widthPixels
        val safe = WindowInsets.safeDrawing.getLeft(this, layoutDirection) +
            WindowInsets.safeDrawing.getRight(this, layoutDirection)
        launcherCardHeight((windowWidth - safe).coerceAtLeast(1).toDp()).toPx()
    }.roundToInt()
    // The launcher's first frame waits for its pictures, so no icon or window preview pops in
    // after the sheet appears. The drawer itself opens underneath the preparing overlay, which
    // also warms its text layout and first-frame composition. Reconnects and later opens keep it.
    var launcherAssetsReady by remember(session) { mutableStateOf(!launcherSupported) }
    var loadingStage by remember(session) { mutableStateOf(LauncherLoadingStage.Connecting) }
    val blobCache = LocalBlobImages.current
    LaunchedEffect(session, launcherSupported, iconTargetPx, thumbnailTargetPx) {
        if (!launcherSupported || launcherAssetsReady) return@LaunchedEffect
        val snapshot = withTimeoutOrNull(LAUNCHER_PREPARE_TIMEOUT_MS) {
            session.launcher.filterNotNull().first()
        }
        if (snapshot == null) {
            // The session's own timeout falls back to the display; do not cover it forever.
            launcherAssetsReady = true
            return@LaunchedEffect
        }
        loadingStage = LauncherLoadingStage.Contents
        val assets = launcherAssets(snapshot)
        loadingStage = LauncherLoadingStage.Icons
        awaitLauncherAssets(
            icons = session.icons,
            thumbnails = session.thumbnails,
            assets = assets,
            onProgress = { iconsReady, previewsReady ->
                loadingStage = when {
                    !iconsReady -> LauncherLoadingStage.Icons
                    !previewsReady -> LauncherLoadingStage.Previews
                    else -> LauncherLoadingStage.Decoding
                }
            },
        )
        loadingStage = LauncherLoadingStage.Decoding
        val iconsNow = session.icons.value
        val thumbnailsNow = session.thumbnails.value
        coroutineScope {
            assets.iconPaths.forEach { path ->
                iconsNow[path]?.let { bytes -> launch { blobCache.load(bytes, iconTargetPx) } }
            }
            assets.windowIds.forEach { id ->
                thumbnailsNow[id]?.let { bytes ->
                    launch { blobCache.load(bytes, thumbnailTargetPx) }
                }
            }
        }
        launcherAssetsReady = true
    }

    val inPip by pip?.inPictureInPicture?.collectAsState() ?: remember { mutableStateOf(false) }
    var keyboardOpen by remember { mutableStateOf(false) }
    var statsVisible by remember { mutableStateOf(false) }
    // Bumped after a path refresh and on the 1 s stats tick so non-state connection getters stay current.
    var statsRefresh by remember { mutableIntStateOf(0) }
    var soundOn by remember { mutableStateOf(audioSupported) }
    // Where the fitted picture sits for the PiP transition (window).
    var videoWindowBounds by remember { mutableStateOf(Rect.Zero) }
    // The remote viewport before the PiP window shrank it; the Mac's display keeps its size while
    // the phone is a small PiP window, and returns to this size afterwards.
    var remoteViewport by remember { mutableStateOf<IntSize?>(null) }
    // The bar's measured height at rest. The launcher sheet is drawn over the picture, outside
    // this column's safe area; it needs the same height so its closed state is exactly the bar.
    var barSurfaceHeight by remember { mutableStateOf(BAR_REST_HEIGHT) }
    var framesPerSecond by remember { mutableLongStateOf(0) }
    var moreOpen by remember { mutableStateOf(false) }
    // Which More button owns the open menu; the other one's DropdownMenu stays collapsed.
    var moreAnchor by remember { mutableStateOf(MoreAnchor.Bar) }
    var bitrateOpen by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    var menuOpen by remember { mutableStateOf(false) }
    var touchBarOpen by remember { mutableStateOf(false) }
    var selectedMenu by remember { mutableStateOf<Int?>(null) }
    var unlockBusy by remember { mutableStateOf(false) }
    var unlockMessage by remember { mutableStateOf<String?>(null) }
    var unlockUsedSaved by remember { mutableStateOf(false) }
    var dismissedAuthPrompt by remember { mutableStateOf<String?>(null) }
    var hasSavedPassword by remember { mutableStateOf(false) }
    var biometricAvailable by remember { mutableStateOf(false) }
    val biometric = remember(context) { BiometricGate(context) }
    var imeView by remember { mutableStateOf<RemoteImeView?>(null) }

    fun leave() {
        // Close the connection as part of the person's decision, not with this screen's disposal.
        // The leaving screen stays composed through the exit transition, and until the connection
        // closes the host keeps the virtual display up for a session nobody is watching. Quietly,
        // so the last picture stays for the fade instead of a "session ended" overlay.
        session.endQuietly()
        onLeave()
    }

    fun closeKeyboard(leaveHostInput: Boolean = true) {
        keyboardOpen = false
        imeView?.hideKeyboard()
        if (leaveHostInput) session.leaveTextInput()
    }

    fun submitUnlock(password: String, target: UnlockTarget = UnlockTarget.SCREEN) {
        if (password.isEmpty()) return
        unlockUsedSaved = false
        unlockBusy = true
        unlockMessage = null
        session.unlock(password, target)
    }

    fun startBiometricUnlock(
        title: String,
        subtitle: String,
        target: UnlockTarget,
    ) {
        unlockMessage = null
        biometric.authenticate(
            title = title,
            subtitle = subtitle,
            onSuccess = {
                scope.launch {
                    unlockBusy = true
                    val saved = withContext(Dispatchers.IO) { credentials.load(connected.profileId) }
                    if (saved == null) {
                        hasSavedPassword = false
                        unlockBusy = false
                        unlockMessage = resources.getString(R.string.unlock_saved_unreadable)
                    } else {
                        unlockUsedSaved = true
                        session.unlock(saved, target)
                    }
                }
            },
            onError = { message ->
                unlockBusy = false
                unlockMessage = message
            },
        )
    }

    // Back never drops a running session on one stray press: it closes the IME or a sheet, then
    // returns from a window to the launcher, and only then asks before disconnecting.
    // In the PiP window Back belongs to the system, which closes the window and finishes.
    BackHandler(enabled = !inPip) {
        when {
            keyboardOpen -> closeKeyboard(leaveHostInput = false)
            touchBarOpen -> touchBarOpen = false
            menuOpen -> menuOpen = false
            bitrateOpen -> bitrateOpen = false
            moreOpen -> moreOpen = false
            statsVisible -> statsVisible = false
            mode == RemoteMode.LAUNCHER && launcherSupported -> session.hideLauncher()
            mode == RemoteMode.REMOTE && launcherSupported -> {
                closeKeyboard()
                session.showLauncher()
            }

            // Leaving needs no second confirmation: the exit actions are already deliberate.
            else -> leave()
        }
    }

    // While the embedded editor is open, Back closes it instead of leaving the session.
    BackHandler(enabled = editingHost) { onEditingHostChange(false) }

    DisposableEffect(session) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            biometric.cancel()
            session.stop()
        }
    }

    // Wi-Fi to cellular leaves the old sockets talking to nothing; the core can confirm its paths
    // again without waiting for a read to time out. The callback's first answer describes the
    // network the session already uses, so only later changes count.
    DisposableEffect(connected) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        var first = true
        var lastAt = 0L
        val callback = object : ConnectivityManager.NetworkCallback() {
            private fun changed() {
                val now = SystemClock.elapsedRealtime()
                if (now - lastAt < NETWORK_CHANGE_DEBOUNCE_MS) return
                lastAt = now
                session.link.value.networkChanged()
                // Automatic quality follows the network: a metered switch lowers the cap, and
                // going back to Wi-Fi raises it. The frame rate and HDR are fixed at beginSession.
                if (connected.automaticPerformance) {
                    val next = streamLimits(
                        automatic = true,
                        customMaxBitrateBps = null,
                        customMaxFps = null,
                        metered = isMeteredNetwork(context),
                    )
                    session.setMaxBitrate(next.maxBitrateBps)
                }
            }

            override fun onAvailable(network: Network) {
                if (first) {
                    first = false
                    return
                }
                changed()
            }

            override fun onLost(network: Network) = changed()
        }
        try {
            manager?.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
            // Without the callback the session still notices a dead path through recv.
        }
        onDispose {
            try {
                manager?.unregisterNetworkCallback(callback)
            } catch (_: Exception) {
            }
        }
    }

    LaunchedEffect(session) {
        // The launcher needs the control session before any Surface exists; start it now.
        session.start()
    }

    // The host's still is sensitive; the whitepaper allows it only in memory, for the device list.
    LaunchedEffect(preview) {
        preview?.let { previews.put(connected.profileId, it) }
    }

    LaunchedEffect(lockedUser) {
        if (lockedUser == null) {
            unlockBusy = false
            unlockMessage = null
            return@LaunchedEffect
        }
        // A locked Mac cannot use anything behind this overlay.
        keyboardOpen = false
        moreOpen = false
        bitrateOpen = false
        menuOpen = false
        touchBarOpen = false
        statsVisible = false
        unlockBusy = false
        unlockMessage = null
    }

    LaunchedEffect(authPrompt) {
        if (authPrompt == null) {
            dismissedAuthPrompt = null
            if (lockedUser == null) {
                unlockBusy = false
                unlockMessage = null
            }
        } else if (authPrompt != dismissedAuthPrompt) {
            dismissedAuthPrompt = null
            unlockBusy = false
            unlockMessage = null
        }
    }

    LaunchedEffect(lockedUser != null || authPrompt != null) {
        if (lockedUser == null && authPrompt == null) return@LaunchedEffect
        hasSavedPassword = withContext(Dispatchers.IO) { credentials.has(connected.profileId) }
        biometricAvailable = biometric.isAvailable
    }

    LaunchedEffect(unlockFailure, lockedUser, authPrompt) {
        if (unlockFailure != null || (lockedUser == null && authPrompt == null)) unlockBusy = false
        when {
            lockedUser == null && authPrompt == null -> unlockUsedSaved = false
            unlockFailure == UnlockFailure.WRONG_PASSWORD && unlockUsedSaved -> {
                // The Mac changed its login password; stop offering the stale saved one.
                unlockUsedSaved = false
                withContext(Dispatchers.IO) { credentials.delete(connected.profileId) }
                hasSavedPassword = false
            }
        }
    }

    LaunchedEffect(keyboardOpen, imeView) {
        val target = imeView ?: return@LaunchedEffect
        if (keyboardOpen) {
            target.showKeyboard()
        } else {
            target.hideKeyboard()
        }
    }

    val imeBottom = WindowInsets.ime.getBottom(density)
    var imeWasVisible by remember(keyboardOpen) { mutableStateOf(false) }
    LaunchedEffect(keyboardOpen, imeBottom) {
        if (!keyboardOpen) {
            imeWasVisible = false
            return@LaunchedEffect
        }
        if (imeBottom > 0) {
            imeWasVisible = true
        } else if (imeWasVisible) {
            keyboardOpen = false
        }
    }

    val latestAutoKeyboard = rememberUpdatedState(autoKeyboard)
    val latestCanAutoOpenKeyboard = rememberUpdatedState(
        isController && mode == RemoteMode.REMOTE && !inPip && lockedUser == null && !launchInProgress,
    )
    LaunchedEffect(textInputFocus) {
        val event = textInputFocus ?: return@LaunchedEffect
        if (!latestAutoKeyboard.value) return@LaunchedEffect
        if (event.state != null) {
            if (latestCanAutoOpenKeyboard.value) {
                keyboardOpen = true
                imeView?.showKeyboard()
            }
        } else if (keyboardOpen) {
            keyboardOpen = false
        }
    }

    // The menu is anchored to a button that belongs to one mode. When the mode changes (a window
    // opens, the launcher comes up, another device closes a window), close it rather than leaving
    // it floating beside a button that is fading away.
    LaunchedEffect(mode) {
        moreOpen = false
        // The menu bar and Actions dropdowns are anchored to the bar, which fades away when the
        // launcher takes over the bottom of the screen.
        menuOpen = false
        selectedMenu = null
        touchBarOpen = false
    }

    LaunchedEffect(statsVisible, state) {
        if (!statsVisible) return@LaunchedEffect
        var last = session.framesRendered
        while (true) {
            delay(1_000)
            val now = session.framesRendered
            framesPerSecond = now - last
            last = now
            statsRefresh++
        }
    }

    // If the frontmost app changes while the Actions sheet is open, its Touch Bar may disappear.
    LaunchedEffect(touchBarOpen, touchBar) {
        if (touchBarOpen && touchBar?.isEmpty == true) touchBarOpen = false
    }

    // A new frontmost app has a different menu bar; drop a submenu opened from the old one.
    LaunchedEffect(menuBar?.pid) {
        if (menuOpen) {
            selectedMenu = null
            session.clearMenuFailure()
        }
    }

    val streaming = state as? RemoteSessionState.Streaming

    // A streaming display can become a PiP window when the person swipes home. The launcher is
    // drawn by this client and has no video to keep, a locked Mac needs the unlock overlay, and no
    // session means nothing to watch.
    val pipWanted = streaming != null && mode == RemoteMode.REMOTE && launching == null && lockedUser == null
    LaunchedEffect(pip, pipWanted, videoWindowBounds, inPip) {
        when {
            !pipWanted -> pip?.setPictureInPicture(false, null)
            // The PiP window already exists; changing its params mid-flight would fight the
            // system's transition.
            inPip -> Unit
            else -> pip?.setPictureInPicture(
                enabled = true,
                sourceRect = videoWindowBounds.takeIf { it.width >= 1f && it.height >= 1f },
            )
        }
    }
    DisposableEffect(pip) {
        onDispose { pip?.setPictureInPicture(false, null) }
    }

    // The PiP window is for watching. Close every control that would not fit, so the small window
    // shows the picture alone.
    LaunchedEffect(inPip) {
        if (!inPip) return@LaunchedEffect
        if (keyboardOpen) closeKeyboard()
        moreOpen = false
        bitrateOpen = false
        menuOpen = false
        touchBarOpen = false
        statsVisible = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (inPip || mode != RemoteMode.REMOTE || launchInProgress || keyboardOpen || touchBarOpen ||
                    menuOpen || moreOpen
                ) {
                    return@onPreviewKeyEvent false
                }
                val native = event.nativeKeyEvent
                if (native.action != KeyEvent.ACTION_DOWN && native.action != KeyEvent.ACTION_UP) {
                    return@onPreviewKeyEvent false
                }
                if (native.keyCode == KeyEvent.KEYCODE_BACK ||
                    native.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
                    native.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                ) {
                    // Back leaves the session, and the volume keys stay the phone's.
                    return@onPreviewKeyEvent false
                }
                session.key(native.keyCode, native.unicodeChar, native.action == KeyEvent.ACTION_DOWN)
                true
            },
    ) {
        if (streaming != null) {
            // The picture reports the viewport in every mode: the launcher is a drawer over this
            // same remote view, so opening it never changes the display the host lays out.
            // Report the viewport once the window settles. Entering PiP animates through
            // intermediate sizes, and reporting those would shrink the Mac's display to the tiny
            // window. This effect lives with the branch, so returning from the launcher reports
            // the display again even when the size did not change. Values are read after the
            // delay because the effect captures the composition that started it.
            val currentInPip = rememberUpdatedState(inPip)
            val latestViewport = rememberUpdatedState(remoteViewport)
            LaunchedEffect(inPip, remoteViewport) {
                if (currentInPip.value) return@LaunchedEffect
                delay(VIEWPORT_SETTLE_MS)
                val size = latestViewport.value ?: return@LaunchedEffect
                if (currentInPip.value) return@LaunchedEffect
                session.resizeDisplay(
                    viewportOf(size.width, size.height, density.density, connected.desktopSize),
                )
            }

            // The bar's content: it names the frontmost app, opens its menu bar and Touch Bar, and
            // offers the rest. The launcher sheet draws it at rest and lets it fade as it opens.
            val target = launching
            val frontApp = target?.appName ?: menuBar?.appName ?: activeWindow?.appName ?: hostName
            // A selected target owns the label while the host brings its window forward.
            val activeIsFront = activeWindow?.appName == frontApp
            val frontWindow = (if (target != null) target.title else activeWindow?.title?.takeIf { activeIsFront })
                ?.takeIf { it.isNotBlank() && it != frontApp }
            val frontAppPath = target?.appPath ?: activeWindow?.appPath?.takeIf { activeIsFront }
                ?: launcher?.windows?.firstOrNull { it.appName == frontApp }?.appPath
                ?: launcher?.apps?.firstOrNull { it.name == frontApp }?.path
            // One menu content, two anchors. The child invokes it beside its own More button, so
            // the official DropdownMenu scales and fades out of that button.
            val moreMenu: @Composable (Boolean) -> Unit = { expanded ->
                MoreMenu(
                    expanded = expanded,
                    onDismissRequest = { moreOpen = false },
                    active = activeWindow,
                    launcherSupported = launcherSupported,
                    textInputSupported = textInputSupported,
                    autoKeyboard = autoKeyboard,
                    isController = isController,
                    soundSupported = audioSupported,
                    soundOn = soundOn,
                    bitrate = formatBitrate(maxBitrate),
                    fitsContent = fitsContent,
                    onLauncher = { moreOpen = false; session.showLauncher() },
                    onCloseWindow = { moreOpen = false; session.closeActiveWindow() },
                    onKeyboard = {
                        moreOpen = false
                        keyboardOpen = true
                        imeView?.showKeyboard()
                    },
                    onAutoKeyboardChange = onAutoKeyboardChange,
                    onSound = {
                        soundOn = !soundOn
                        session.setAudio(soundOn)
                    },
                    onBitrate = { moreOpen = false; bitrateOpen = true },
                    onFit = session::setFitsContent,
                    onEdit = {
                        moreOpen = false
                        onEditingHostChange(true)
                    },
                    onStats = { moreOpen = false; statsVisible = true },
                    onTakeControl = { moreOpen = false; session.takeControl() },
                    onDisconnect = { moreOpen = false; leave() },
                )
            }
            // The Mac's menu bar and the Touch Bar open as anchored dropdowns, exactly like the
            // More menu, so every bar action grows out of the button that owns it.
            val menuBarMenu: @Composable (Boolean) -> Unit = { expanded ->
                MenuBarMenu(
                    expanded = expanded,
                    onDismissRequest = {
                        menuOpen = false
                        selectedMenu = null
                        session.clearMenuFailure()
                    },
                    menuBar = menuBar,
                    menu = menu,
                    menuFailed = menuFailed,
                    menuSupported = menuSupported,
                    selected = selectedMenu,
                    onSelect = {
                        selectedMenu = it
                        session.fetchMenu(it)
                    },
                    onBack = { selectedMenu = null },
                    onPress = { pid, path -> session.pressMenuItem(pid, path) },
                    onRetry = {
                        val index = selectedMenu
                        if (index == null) session.fetchMenuBar() else session.fetchMenu(index)
                    },
                )
            }
            val currentTouchBar = touchBar
            val actionsMenu: @Composable (Boolean) -> Unit = { expanded ->
                currentTouchBar?.let { bar ->
                    TouchBarMenu(
                        expanded = expanded,
                        touchBar = bar,
                        previews = touchBarPreviews,
                        failed = touchBarFailed,
                        onPress = { path -> session.pressTouchBarItem(bar.pid, path) },
                        onSlide = { path, value ->
                            session.setTouchBarValue(bar.pid, path, value)
                        },
                        onDismiss = {
                            touchBarOpen = false
                            session.clearTouchBarFailure()
                        },
                    )
                }
            }
            // The bar is composed twice: once invisibly to reserve its height in the picture's
            // column and once for real inside the draggable surface. Only the real copy is allowed
            // to anchor a popup, or the same menu would open twice.
            val barContent: @Composable (Boolean) -> Unit = { anchored ->
                RemoteBottomBarContent(
                    appName = frontApp,
                    windowTitle = frontWindow,
                    icon = frontAppPath?.let(iconBlobs::get),
                    controlsEnabled = !launchInProgress,
                    menuEnabled = menuSupported && !launchInProgress,
                    onMenu = {
                        selectedMenu = null
                        menuOpen = true
                        if (menuSupported) session.fetchMenuBar()
                    },
                    menuBarExpanded = anchored && menuOpen,
                    menuBarMenu = { expanded -> menuBarMenu(anchored && expanded) },
                    onActions = if (
                        !launchInProgress && touchBarSupported && touchBar?.items?.isNotEmpty() == true
                    ) {
                        {
                            touchBarOpen = true
                            session.clearTouchBarFailure()
                            session.fetchTouchBar()
                        }
                    } else {
                        null
                    },
                    actionsExpanded = anchored && touchBarOpen,
                    actionsMenu = { expanded -> actionsMenu(anchored && expanded) },
                    moreExpanded = anchored && moreOpen && moreAnchor == MoreAnchor.Bar,
                    moreMenu = moreMenu,
                    onMore = {
                        moreAnchor = MoreAnchor.Bar
                        moreOpen = true
                    },
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (inPip) {
                            Modifier
                        } else {
                            Modifier.windowInsetsPadding(WindowInsets.safeDrawing.exclude(WindowInsets.ime))
                        },
                    ),
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        // The LaunchedEffect above reports the settled size; store it here.
                        .onSizeChanged { remoteViewport = it },
                    contentAlignment = Alignment.Center,
                ) {
                    val source = encodedSize ?: streaming.display
                    val aspect = if (source.height > 0L) {
                        source.width.toFloat() / source.height
                    } else {
                        null
                    }
                    val fit = fitAspect(
                        containerWidth = constraints.maxWidth.toFloat(),
                        containerHeight = constraints.maxHeight.toFloat(),
                        aspect = aspect,
                    )
                    val resizeMotion = if (launching?.revealing == true) {
                        MaterialTheme.motionScheme.fastSpatialSpec<Dp>()
                    } else {
                        snap()
                    }
                    val fittedWidth by animateDpAsState(
                        with(density) { fit.width.toDp() }, resizeMotion, label = "Remote window width",
                    )
                    val fittedHeight by animateDpAsState(
                        with(density) { fit.height.toDp() }, resizeMotion, label = "Remote window height",
                    )
                    // The picture keeps the host's viewport (the BoxWithConstraints above) but
                    // its own bounds shrink behind the launcher. Resizing the surface rather
                    // than transforming it keeps the decoded picture sharp; the report above is
                    // unaffected, so the host's display never changes with the launcher.
                    Box(
                        modifier = Modifier
                            .size(
                                width = fittedWidth * backdrop.scale,
                                height = fittedHeight * backdrop.scale,
                            )
                            .onGloballyPositioned {
                                videoWindowBounds = it.boundsInWindow()
                            },
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                SurfaceView(ctx).apply {
                                    val surfaceView = this
                                    holder.addCallback(object : SurfaceHolder.Callback {
                                        override fun surfaceCreated(holder: SurfaceHolder) {
                                            videoView = surfaceView
                                            session.start(holder.surface)
                                        }

                                        override fun surfaceChanged(
                                            holder: SurfaceHolder,
                                            format: Int,
                                            width: Int,
                                            height: Int,
                                        ) = Unit

                                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                                            if (videoView === surfaceView) videoView = null
                                            session.detachSurface(holder.surface)
                                        }
                                    })
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(session, inPip, mode, launchInProgress) {
                                // The PiP window and the launcher are for watching; taps there
                                // should not click into the Mac by accident.
                                if (inPip || mode != RemoteMode.REMOTE || launchInProgress) return@pointerInput
                                awaitEachGesture {
                                    val first = awaitFirstDown(requireUnconsumed = false)
                                    val size = this.size
                                    val width = size.width.toFloat().coerceAtLeast(1f)
                                    val height = size.height.toFloat().coerceAtLeast(1f)
                                    fun fx(p: Offset) = (p.x / width).toDouble()
                                    fun fy(p: Offset) = (p.y / height).toDouble()

                                    // A one-finger drag scrolls, as on a touchscreen Mac: it travels
                                    // as a phased trackpad scroll, so AppKit adds the rubber-band
                                    // bounce at the ends. A tap clicks where it landed, a long
                                    // press or two-finger tap right-clicks, and two fingers pan or
                                    // pinch. A flick hands its velocity to the host, which glides it
                                    // on.
                                    val slop = viewConfiguration.touchSlop
                                    val twoFingerPanSlop = slop * TWO_FINGER_PAN_SLOP_FACTOR
                                    val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
                                    val velocity = VelocityTracker()
                                    velocity.addPosition(first.uptimeMillis, first.position)
                                    // A new touch catches a glide the previous flick left running.
                                    session.scroll(
                                        fx(first.position),
                                        fy(first.position),
                                        0.0,
                                        0.0,
                                        ScrollGesturePhase.MOMENTUM_ENDED,
                                    )
                                    var last = first.position
                                    var multi = false
                                    var multiMoved = false
                                    var singleScrolled = false
                                    var longPressed = false
                                    var scrollBegun = false
                                    var magnifyBegun = false
                                    var twoFingerPanBegun = false
                                    var previousCentroid: Offset? = null
                                    var previousSpread: Float? = null
                                    var previousPosition = first.position
                                    var travel = Offset.Zero
                                    var panSinceStart = Offset.Zero
                                    val twoFinger = TwoFingerIntentTracker()

                                    while (true) {
                                        val event = if (!multi && !singleScrolled && !longPressed) {
                                            val elapsed = (SystemClock.uptimeMillis() - first.uptimeMillis)
                                                .coerceAtLeast(0L)
                                            val remaining = longPressTimeoutMs - elapsed
                                            if (remaining <= 0L) {
                                                null
                                            } else {
                                                withTimeoutOrNull(remaining) { awaitPointerEvent() }
                                            }
                                        } else {
                                            awaitPointerEvent()
                                        }
                                        if (event == null) {
                                            longPressed = true
                                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                            session.pointer(
                                                fx(first.position),
                                                fy(first.position),
                                                BUTTON_RIGHT,
                                            )
                                            session.pointer(
                                                fx(first.position),
                                                fy(first.position),
                                                0,
                                            )
                                            continue
                                        }
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.isEmpty()) break
                                        if (pressed.size >= 2) {
                                            if (!multi) {
                                                multi = true
                                                previousCentroid = null
                                                previousSpread = null
                                                velocity.resetTracking()
                                            }
                                            val centroid = event.calculateCentroid(useCurrent = true)
                                            val spread = pressed.sumOf {
                                                (it.position - centroid).getDistance().toDouble()
                                            }.toFloat() / pressed.size * 2f
                                            velocity.addPosition(
                                                event.changes.first().uptimeMillis,
                                                centroid,
                                            )
                                            val previous = previousCentroid
                                            val prevSpread = previousSpread
                                            if (previous != null && prevSpread != null) {
                                                val pan = centroid - previous
                                                panSinceStart += pan
                                                val spreadDelta = spread - prevSpread
                                                val zoom = if (prevSpread > 1f && spread > 1f) {
                                                    spread / prevSpread
                                                } else {
                                                    1f
                                                }
                                                // The gesture becomes a pan or a pinch once it is
                                                // unambiguous; sending both at once made AppKit
                                                // keep the scroll and drop the zoom.
                                                twoFinger.observe(
                                                    zoom = zoom,
                                                    centroidTravel = pan.getDistance(),
                                                    slop = twoFingerPanSlop,
                                                    spreadDelta = spreadDelta,
                                                    spreadSlop = slop,
                                                )
                                                when (twoFinger.intent) {
                                                    TwoFingerIntent.Pending -> Unit
                                                    TwoFingerIntent.Pan -> {
                                                        if (!scrollBegun) {
                                                            session.scroll(
                                                                fx(centroid), fy(centroid),
                                                                0.0, 0.0,
                                                                ScrollGesturePhase.BEGAN,
                                                            )
                                                            scrollBegun = true
                                                        }
                                                        // Whatever the fingers travelled before
                                                        // the gesture was recognised still counts.
                                                        val delta = if (twoFingerPanBegun) {
                                                            pan
                                                        } else {
                                                            panSinceStart
                                                        }
                                                        panSinceStart = Offset.Zero
                                                        twoFingerPanBegun = true
                                                        multiMoved = true
                                                        // Scroll deltas are fractions of the
                                                        // displayed area, so a finger's travel maps
                                                        // to the same distance on the Mac.
                                                        if (delta != Offset.Zero) {
                                                            session.scroll(
                                                                fx(centroid),
                                                                fy(centroid),
                                                                (delta.x / width).toDouble(),
                                                                (delta.y / height).toDouble(),
                                                                ScrollGesturePhase.CHANGED,
                                                            )
                                                        }
                                                    }
                                                    TwoFingerIntent.Pinch -> {
                                                        // AppKit drops a zoom that arrives inside a
                                                        // scroll gesture, so end one first.
                                                        if (scrollBegun) {
                                                            session.scroll(
                                                                fx(centroid), fy(centroid),
                                                                0.0, 0.0,
                                                                ScrollGesturePhase.ENDED,
                                                            )
                                                            scrollBegun = false
                                                        }
                                                        if (!magnifyBegun) {
                                                            session.magnify(
                                                                fx(centroid), fy(centroid), 0.0,
                                                                MagnifyPhase.BEGAN,
                                                            )
                                                            magnifyBegun = true
                                                            session.magnify(
                                                                fx(centroid),
                                                                fy(centroid),
                                                                twoFinger.pendingZoom.toDouble(),
                                                                MagnifyPhase.CHANGED,
                                                            )
                                                        } else if (zoom.isFinite() && zoom != 1f) {
                                                            session.magnify(
                                                                fx(centroid),
                                                                fy(centroid),
                                                                (zoom - 1f).toDouble(),
                                                                MagnifyPhase.CHANGED,
                                                            )
                                                        }
                                                        multiMoved = true
                                                    }
                                                }
                                            }
                                            previousCentroid = centroid
                                            previousSpread = spread
                                            last = centroid
                                            pressed.forEach { it.consume() }
                                        } else if (!multi) {
                                            val change = pressed.first()
                                            if (longPressed) {
                                                previousPosition = change.position
                                                last = change.position
                                                change.consume()
                                                continue
                                            }
                                            velocity.addPosition(change.uptimeMillis, change.position)
                                            if (!singleScrolled) {
                                                travel += change.position - previousPosition
                                                if (travel.getDistance() > slop) {
                                                    singleScrolled = true
                                                    scrollBegun = true
                                                    session.scroll(
                                                        fx(change.position),
                                                        fy(change.position),
                                                        0.0,
                                                        0.0,
                                                        ScrollGesturePhase.BEGAN,
                                                    )
                                                    session.scroll(
                                                        fx(change.position),
                                                        fy(change.position),
                                                        (travel.x / width).toDouble(),
                                                        (travel.y / height).toDouble(),
                                                        ScrollGesturePhase.CHANGED,
                                                    )
                                                    travel = Offset.Zero
                                                }
                                            } else {
                                                val pan = change.position - previousPosition
                                                if (pan != Offset.Zero) {
                                                    session.scroll(
                                                        fx(change.position),
                                                        fy(change.position),
                                                        (pan.x / width).toDouble(),
                                                        (pan.y / height).toDouble(),
                                                        ScrollGesturePhase.CHANGED,
                                                    )
                                                }
                                            }
                                            previousPosition = change.position
                                            last = change.position
                                            change.consume()
                                        } else {
                                            break
                                        }
                                    }

                                    if (scrollBegun) {
                                        session.scroll(
                                            fx(last), fy(last), 0.0, 0.0, ScrollGesturePhase.ENDED,
                                        )
                                        // Hand the flick's velocity to the host, which glides it
                                        // on with the same decay as a trackpad's momentum.
                                        val fling = velocity.calculateVelocity()
                                        val flingSpeed = hypot(
                                            fling.x.toDouble(),
                                            fling.y.toDouble(),
                                        )
                                        if (flingSpeed >= viewConfiguration.minimumFlingVelocity) {
                                            session.scroll(
                                                fx(last),
                                                fy(last),
                                                (fling.x / width).toDouble(),
                                                (fling.y / height).toDouble(),
                                                ScrollGesturePhase.MOMENTUM_BEGAN,
                                            )
                                        }
                                    }
                                    if (magnifyBegun) {
                                        session.magnify(
                                            fx(last), fy(last), 0.0, MagnifyPhase.ENDED,
                                        )
                                    }
                                    when {
                                        // A two-finger tap with no motion is a right click, as on
                                        // a trackpad.
                                        multi && !multiMoved && !singleScrolled -> {
                                            session.pointer(fx(last), fy(last), BUTTON_RIGHT)
                                            session.pointer(fx(last), fy(last), 0)
                                        }
                                        // A tap presses and releases where it landed.
                                        !multi && !singleScrolled && !longPressed -> {
                                            session.pointer(
                                                fx(first.position),
                                                fy(first.position),
                                                BUTTON_LEFT,
                                            )
                                            session.pointer(
                                                fx(first.position),
                                                fy(first.position),
                                                0,
                                            )
                                        }
                                    }
                                }
                            },
                        )
                        if (isController && !inPip && !launchInProgress && mode == RemoteMode.REMOTE) {
                            CloseButtonOverlay(
                                rect = closeButton,
                                onClose = session::closeWindowFromButton,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        val caret = textInput?.caret
                        if (keyboardOpen && isController && !inPip && caret != null) {
                            CaretIndicator(caret = caret, modifier = Modifier.fillMaxSize())
                        }
                        // Dim the picture while the launcher is in front, so the sheet reads as
                        // the active surface instead of another panel drawn over a lit one.
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = backdrop.dim)),
                        )
                    }

                    if (!inPip && lockedUser == null) launching?.let { launch ->
                        WindowLaunchTransition(
                            launch = launch,
                            icon = launch.appPath?.let(iconBlobs::get),
                            onFinished = session::finishLaunchAnimation,
                            modifier = Modifier.matchParentSize(),
                            drawerTopInRoot = launcherTop.floatValue,
                        )
                    }
                }

                if (!inPip) {
                    // Reserve the bar's height in the picture's column so its viewport, and the
                    // host's display, stay exactly where they were even when the keyboard opens.
                    // bar over this measurement; it is kept out of the way and out of semantics.
                    // The top is flush with the picture: the floating drag pill lives in the
                    // gap the sheet leaves above the bar's container.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, top = 0.dp, bottom = 8.dp)
                            .alpha(0f)
                            .clearAndSetSemantics {},
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged {
                                    barSurfaceHeight = with(density) { it.height.toDp() }
                                },
                        ) {
                            Spacer(Modifier.height(HANDLE_GAP_HEIGHT))
                            barContent(false)
                        }
                    }
                }
            }

            // One surface for both: at rest it is the bar above, and it grows into the host's
            // launcher without a second sheet appearing behind it.
            if (!inPip && (!keyboardOpen || mode == RemoteMode.LAUNCHER)) {
                val oled = remoteSkin == RemoteSkin.Oled
                PinnaceRemoteTheme(oled = oled) {
                    CompositionLocalProvider(
                        LocalLauncherDockColor provides if (oled) {
                            OLED_DOCK_TRAY
                        } else {
                            null
                        },
                    ) {
                        LauncherDrawer(
                            // The drawer only opens once its pictures are loaded; until then
                            // the loading overlay is what the session shows.
                            open = mode == RemoteMode.LAUNCHER && launcherAssetsReady,
                            isController = isController,
                            snapshot = launcher,
                            icons = emptyMap(),
                            thumbnails = emptyMap(),
                            iconLookup = iconBlobs,
                            thumbnailLookup = thumbnailBlobs,
                            problem = launcherProblem,
                            isBusy = launching != null,
                            dockMenu = dockMenu,
                            onOpenApp = session::openApp,
                            onShowWindow = session::showWindow,
                            onCloseWindow = session::closeWindow,
                            onFetchDockMenu = session::fetchDockMenu,
                            onPressDockMenuItem = session::pressDockMenuItem,
                            onDismissDockMenu = session::dismissDockMenu,
                            onRetry = {
                                if (launcher == null) {
                                    session.fetchLauncher()
                                } else {
                                    session.showLauncher()
                                }
                            },
                            onMore = {
                                moreAnchor = MoreAnchor.Header
                                moreOpen = true
                            },
                            onDismiss = { session.hideLauncher() },
                            launcherEnabled = launcherSupported && !launchInProgress,
                            onOpen = {
                                closeKeyboard()
                                session.showLauncher()
                            },
                            barHeight = barSurfaceHeight,
                            moreExpanded = moreOpen && moreAnchor == MoreAnchor.Header,
                            moreMenu = moreMenu,
                            onProgressChange = { launcherFraction = it },
                            onTopChange = { launcherTop.floatValue = it },
                            bar = { barContent(true) },
                        )
                    }
                }
            }

            // The drawer stays closed until its pictures are loaded; this is the session's
            // screen while the launcher is still being prepared. A stage still marked
            // Connecting has passed its handshake by the time this branch runs.
            if (!inPip && mode == RemoteMode.LAUNCHER && !launcherAssetsReady) {
                val stage = if (loadingStage == LauncherLoadingStage.Connecting) {
                    LauncherLoadingStage.SessionReady
                } else {
                    loadingStage
                }
                SessionLoadingOverlay(
                    hostName = hostName,
                    preview = preview,
                    progress = stage.progress,
                    messageRes = R.string.launcher_loading,
                )
            }

            if (!inPip) audioUnavailable?.let { detail ->
                Text(
                    text = stringResource(R.string.audio_unavailable, detail),
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = if (keyboardOpen) 8.dp else 84.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }

            if (keyboardOpen && !inPip) {
                AndroidView(
                    factory = { ctx ->
                        RemoteImeView(
                            context = ctx,
                            onCommitText = session::text,
                            onKeyEvent = session::key,
                        ).also { imeView = it }
                    },
                    update = { target ->
                        target.onCommitText = session::text
                        target.onKeyEvent = session::key
                        if (imeView !== target) imeView = target
                    },
                    onRelease = { target ->
                        target.hideKeyboard()
                        if (imeView === target) imeView = null
                    },
                    modifier = Modifier.size(1.dp).alpha(0f),
                )
            }
        } else if (state is RemoteSessionState.Starting) {
            SessionLoadingOverlay(
                hostName = hostName,
                preview = preview,
                progress = LauncherLoadingStage.Connecting.progress,
                messageRes = R.string.remote_starting,
            )
        }

        // A dropped connection keeps its last picture; say what is happening instead of leaving
        // taps silently unanswered.
        val retry = reconnecting
        val watching = controller
        if (!inPip && streaming != null && retry != null) {
            ReconnectBanner(
                status = retry,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(top = 8.dp, start = 12.dp, end = 12.dp),
            )
        } else if (!inPip && streaming != null && watching != null && watching != Controller.You) {
            // The host tells every session who operates the Mac. Say why taps do nothing, and
            // offer to take over, rather than leaving the picture silently unresponsive.
            ControlBanner(
                controller = watching,
                hostNoun = stringResource(hostNounRes(connected.host.platform)),
                onTakeControl = session::takeControl,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(top = 8.dp, start = 12.dp, end = 12.dp),
            )
        }

        when (val current = state) {
            is RemoteSessionState.Failed -> EndedOverlay(
                title = stringResource(R.string.remote_ended_title),
                body = sessionFailureText(current.failure),
                onLeave = ::leave,
            )

            RemoteSessionState.Ended -> EndedOverlay(
                title = stringResource(R.string.remote_ended_title),
                body = stringResource(
                    R.string.remote_ended_body,
                    stringResource(hostNounRes(connected.host.platform)),
                ),
                onLeave = ::leave,
            )

            else -> Unit
        }

        if (statsVisible) {
            val liveBitrate by session.liveBitrate.collectAsState()
            StatsOverlay(
                state = streaming,
                quality = quality,
                liveBitrate = liveBitrate,
                bitrateCap = maxBitrate,
                encodedSize = encodedSize,
                connected = link,
                refreshTick = statsRefresh,
                hostName = hostName,
                framesPerSecond = framesPerSecond,
                bottomReserved = barSurfaceHeight + 16.dp,
                onRefreshPaths = {
                    session.link.value.refreshPaths()
                    scope.launch {
                        session.link.value.settlePaths()
                        statsRefresh++
                    }
                },
                onDismiss = { statsVisible = false },
            )
        }

        if (bitrateOpen) {
            BitrateSheet(
                current = maxBitrate,
                onSelect = session::setMaxBitrate,
                onDismiss = { bitrateOpen = false },
            )
        }

        // The host said the Mac's screen is locked; nothing else is usable until it is unlocked.
        if (streaming != null) {
            val activePrompt = authPrompt
            val user = lockedUser
            if (user != null) {
                UnlockOverlay(
                    user = user,
                    hostName = hostName,
                    unlockSupported = HostFeature.UNLOCK in connected.host.features,
                    savedPassword = hasSavedPassword,
                    biometricAvailable = biometricAvailable,
                    failure = unlockFailure,
                    busy = unlockBusy,
                    message = unlockMessage,
                    onBiometric = {
                        startBiometricUnlock(
                            title = resources.getString(R.string.unlock_title),
                            subtitle = resources.getString(R.string.unlock_body, user.name, hostName),
                            target = UnlockTarget.SCREEN,
                        )
                    },
                    onSubmitPassword = { submitUnlock(it, UnlockTarget.SCREEN) },
                )
            } else if (!inPip && isController && activePrompt != null && activePrompt != dismissedAuthPrompt) {
                AuthPromptDialog(
                    promptText = activePrompt,
                    unlockSupported = HostFeature.UNLOCK in connected.host.features,
                    savedPassword = hasSavedPassword,
                    biometricAvailable = biometricAvailable,
                    failure = unlockFailure,
                    busy = unlockBusy,
                    message = unlockMessage,
                    onBiometric = {
                        startBiometricUnlock(
                            title = resources.getString(R.string.auth_prompt_title),
                            subtitle = activePrompt.ifBlank { hostName },
                            target = UnlockTarget.PROMPT,
                        )
                    },
                    onSubmitPassword = { submitUnlock(it, UnlockTarget.PROMPT) },
                    onDismiss = {
                        dismissedAuthPrompt = activePrompt
                        session.clearUnlockFailure()
                    },
                )
            }
        }

        // The same host editor as the device list's menu, opened without leaving the session.
        // RemoteScreen stays composed behind it, so the stream keeps running; the new settings
        // apply from the next connection.
        if (editingHost) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = pinnacePageBackground(),
            ) {
                EditHostScreen(
                    hosts = hosts,
                    wireGuard = wireGuard,
                    probe = probe,
                    profileId = connected.profileId,
                    onBack = { onEditingHostChange(false) },
                    onSaved = { onEditingHostChange(false) },
                    tailnet = tailnet,
                    cloudflare = cloudflare,
                    onSessionSettingsChanged = {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                resources.getString(R.string.edit_next_connection_snackbar),
                            )
                        }
                    },
                )
            }
        }

        if (!inPip) {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .safeDrawingPadding()
                    .padding(bottom = barSurfaceHeight + 8.dp),
            )
        }
    }
}

/**
 * Marks the host's insertion point on the picture while this phone types, so the person can see
 * where text will land. The host reports it through `textInputFocus` and `textInputMoved`.
 */
@Composable
private fun CaretIndicator(caret: CgRect, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        if (width <= 0f || height <= 0f) return@BoxWithConstraints
        val density = LocalDensity.current
        val minimum = with(density) { 2.dp.toPx() }
        val caretWidth = (caret.width.toFloat() * width).coerceAtLeast(minimum)
        val caretHeight = (caret.height.toFloat() * height).coerceAtLeast(minimum)
        val left = (caret.x.toFloat() * width)
            .coerceIn(0f, (width - caretWidth).coerceAtLeast(0f))
        val top = (caret.y.toFloat() * height)
            .coerceIn(0f, (height - caretHeight).coerceAtLeast(0f))
        Box(
            modifier = Modifier
                .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                .size(
                    width = with(density) { caretWidth.toDp() },
                    height = with(density) { caretHeight.toDp() },
                )
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(1.dp)),
        )
    }
}

/**
 * Says who operates the Mac when it is not this phone. The host broadcasts the answer to every
 * session whenever ownership changes, including to sessions that only watch.
 */
@Composable
private fun ControlBanner(
    controller: Controller,
    hostNoun: String,
    onTakeControl: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val message = when (controller) {
        is Controller.Other -> if (controller.name.isBlank()) {
            stringResource(R.string.watching_hint)
        } else {
            stringResource(R.string.watching_other, controller.name, hostNoun)
        }

        Controller.Nobody -> stringResource(R.string.watching_nobody)
        Controller.You -> return
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.symbol_touch_app),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            TextButton(onClick = onTakeControl) {
                Text(stringResource(R.string.take_control))
            }
        }
    }
}

/** Says that the last picture is stale while the session rebuilds its connection. */
@Composable
private fun ReconnectBanner(status: ReconnectStatus, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
            )
            Text(
                text = stringResource(
                    R.string.reconnecting,
                    status.attempt,
                    status.maxAttempts,
                ),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

/**
 * The session's loading screen. The connection handshake and the launcher's pictures share it,
 * and the wavy indicator steps forward as each stage completes. It is opaque and swallows
 * pointers, so nothing half-loaded is visible or tappable behind it.
 */
@Composable
private fun SessionLoadingOverlay(
    hostName: String,
    preview: ByteArray?,
    progress: Float,
    messageRes: Int,
) {
    val image = rememberBlobImage(preview)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            },
    ) {
        image?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
        }
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            WavyProgressIndicator(
                progress = progress,
                modifier = Modifier.width(180.dp),
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(messageRes),
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = hostName,
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/**
 * Material 3 expressive's wavy progress indicator: a quiet straight track with a moving wave for
 * the loaded part. It is determinate, so each finished stage travels to its own fraction.
 */
@Composable
private fun WavyProgressIndicator(progress: Float, modifier: Modifier = Modifier) {
    val loaded = animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 450),
        label = "loading progress",
    )
    val transition = rememberInfiniteTransition(label = "wavy progress")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wave phase",
    )
    val waveColor = MaterialTheme.colorScheme.primary
    val trackColor = waveColor.copy(alpha = 0.3f)
    Canvas(
        modifier = modifier
            .height(12.dp)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(loaded.value, 0f..1f) },
    ) {
        val stroke = 4.dp.toPx()
        val mid = size.height / 2f
        val amplitude = 2.5.dp.toPx()
        val wavelength = 12.dp.toPx()
        val tau = (2.0 * PI).toFloat()
        drawLine(
            color = trackColor,
            start = Offset(0f, mid),
            end = Offset(size.width, mid),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        val end = size.width * loaded.value
        if (end <= 0f) return@Canvas
        fun waveY(x: Float): Float =
            mid + sin((x / wavelength * tau + phase).toDouble()).toFloat() * amplitude
        val step = 2.dp.toPx()
        val path = Path()
        path.moveTo(0f, waveY(0f))
        var x = 0f
        while (x < end) {
            path.lineTo(x, waveY(x))
            x += step
        }
        path.lineTo(end, waveY(end))
        drawPath(
            path = path,
            color = waveColor,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun RemoteBottomBarContent(
    appName: String,
    windowTitle: String?,
    icon: ByteArray?,
    controlsEnabled: Boolean,
    menuEnabled: Boolean,
    onMenu: () -> Unit,
    menuBarExpanded: Boolean,
    menuBarMenu: @Composable (Boolean) -> Unit,
    onActions: (() -> Unit)?,
    actionsExpanded: Boolean,
    actionsMenu: @Composable (Boolean) -> Unit,
    onMore: () -> Unit,
    moreExpanded: Boolean,
    moreMenu: @Composable (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val buttonColors = remoteControlIconButtonColors()
    val appMenuContentColor = if (menuEnabled) buttonColors.contentColor else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier.padding(start = 6.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // The chip names the frontmost app and opens its Mac menu bar. The window title stays
        // underneath so the bar still says which window is on screen. Its menu is anchored here,
        // exactly like the More menu, instead of arriving as a bottom sheet.
        Box(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(
                        if (menuEnabled) buttonColors.containerColor else buttonColors.disabledContainerColor,
                    )
                    .clickable(enabled = menuEnabled, onClick = onMenu)
                    .padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppAvatar(icon = icon, name = appName, size = 32.dp)
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = appName,
                        color = appMenuContentColor,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    windowTitle?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = appMenuContentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (menuEnabled) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        painter = painterResource(R.drawable.symbol_expand_less),
                        contentDescription = stringResource(R.string.launcher_menu_bar),
                        tint = appMenuContentColor,
                    )
                }
            }
            menuBarMenu(menuBarExpanded)
        }
        if (onActions != null) {
            Box {
                FilledTonalButton(
                    onClick = onActions,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = buttonColors.containerColor,
                        contentColor = buttonColors.contentColor,
                    ),
                ) {
                    Text(stringResource(R.string.launcher_actions))
                }
                actionsMenu(actionsExpanded)
            }
        }
        Box {
            FilledTonalIconButton(
                enabled = controlsEnabled,
                onClick = onMore,
                colors = buttonColors,
            ) {
                Icon(
                    painter = painterResource(R.drawable.symbol_more_vert),
                    contentDescription = stringResource(R.string.launcher_more),
                )
            }
            moreMenu(moreExpanded)
        }
    }
}

@Composable
private fun MoreMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    active: ActiveWindow?,
    launcherSupported: Boolean,
    textInputSupported: Boolean,
    autoKeyboard: Boolean,
    isController: Boolean,
    soundSupported: Boolean,
    soundOn: Boolean,
    bitrate: String,
    fitsContent: Boolean,
    onLauncher: () -> Unit,
    onCloseWindow: () -> Unit,
    onKeyboard: () -> Unit,
    onAutoKeyboardChange: (Boolean) -> Unit,
    onSound: () -> Unit,
    onBitrate: () -> Unit,
    onFit: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onStats: () -> Unit,
    onTakeControl: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val tiles = mutableListOf<MoreTileSpec>()
    if (textInputSupported) {
        tiles += MoreTileSpec(
            icon = R.drawable.symbol_keyboard,
            label = stringResource(R.string.remote_keyboard),
            onClick = onKeyboard,
        )
    }
    if (active != null) {
        tiles += MoreTileSpec(
            icon = R.drawable.symbol_close,
            label = stringResource(R.string.launcher_close_window),
            onClick = onCloseWindow,
        )
    }
    if (soundSupported) {
        tiles += MoreTileSpec(
            icon = if (soundOn) {
                R.drawable.symbol_volume_up
            } else {
                R.drawable.symbol_volume_off
            },
            label = stringResource(if (soundOn) R.string.sound_on else R.string.sound_off),
            onClick = onSound,
        )
    }
    tiles += MoreTileSpec(
        icon = R.drawable.symbol_info,
        label = stringResource(R.string.stats_title),
        onClick = onStats,
    )
    if (!isController) {
        tiles += MoreTileSpec(
            icon = R.drawable.symbol_touch_app,
            label = stringResource(R.string.take_control),
            onClick = onTakeControl,
        )
    }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = Modifier
            .widthIn(min = 300.dp, max = 360.dp)
            .testTag("more-menu"),
        // Material's menu token is extraSmall (4 dp), which looks square beside this app's
        // 16-32 dp cards and sheets. Keep the official component and transition, but use the
        // theme's large shape so the menu belongs to the same surface family.
        shape = MaterialTheme.shapes.large,
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                tiles.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        row.forEach { tile ->
                            MoreTile(tile = tile, modifier = Modifier.weight(1f))
                        }
                        repeat(3 - row.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                FitPicker(fitsContent = fitsContent, onSelect = onFit)
                if (textInputSupported) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onAutoKeyboardChange(!autoKeyboard) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_keyboard),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.remote_auto_keyboard),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = autoKeyboard,
                            onCheckedChange = onAutoKeyboardChange,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onBitrate)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.symbol_speed),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.remote_bitrate),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = bitrate,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        painter = painterResource(R.drawable.symbol_keyboard_arrow_down),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MorePill(
                        icon = R.drawable.symbol_settings,
                        label = stringResource(R.string.remote_edit_host),
                        onClick = onEdit,
                        modifier = Modifier.weight(1f),
                    )
                    if (launcherSupported) {
                        MorePill(
                            icon = R.drawable.symbol_arrow_back,
                            label = stringResource(R.string.launcher_back_to_launcher),
                            onClick = onLauncher,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    MorePill(
                        icon = R.drawable.symbol_exit_to_app,
                        label = stringResource(R.string.remote_disconnect),
                        onClick = onDisconnect,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
    }
}

private class MoreTileSpec(
    @DrawableRes val icon: Int,
    val label: String,
    val onClick: () -> Unit,
)

@Composable
private fun MoreTile(tile: MoreTileSpec, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = tile.onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(tile.icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = tile.label,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FitPicker(fitsContent: Boolean, onSelect: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.remote_fit),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f),
        )
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .padding(3.dp),
        ) {
            FitOption(
                label = stringResource(R.string.fit_to_screen),
                selected = fitsContent,
                onClick = { onSelect(true) },
            )
            FitOption(
                label = stringResource(R.string.original_size),
                selected = !fitsContent,
                onClick = { onSelect(false) },
            )
        }
    }
}

@Composable
private fun FitOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

@Composable
private fun MorePill(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BitrateSheet(
    current: Long,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                text = stringResource(R.string.remote_bitrate),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            Text(
                text = stringResource(R.string.bitrate_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(8.dp))
            BITRATE_OPTIONS.forEach { option ->
                ListItem(
                    headlineContent = { Text(formatBitrate(option)) },
                    trailingContent = if (option == current) {
                        {
                            Icon(
                                painter = painterResource(R.drawable.symbol_check),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.clickable {
                        onSelect(option)
                        onDismiss()
                    },
                )
            }
        }
    }
}

/**
 * The frontmost app's Touch Bar, which the iOS client calls Actions. Its content is app-specific,
 * so the button that opens it only exists while [touchBar] has items. It is an anchored
 * [DropdownMenu], the same component the More button uses, so every bar menu moves and dismisses
 * alike.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TouchBarMenu(
    expanded: Boolean,
    touchBar: TouchBarInfo,
    previews: Map<String, ByteArray>,
    failed: Boolean,
    onPress: (List<Int>) -> Unit,
    onSlide: (List<Int>, Double) -> Unit,
    onDismiss: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(min = 300.dp, max = 360.dp)
            .testTag("actions-menu"),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            if (failed) {
                Text(
                    text = stringResource(R.string.launcher_touch_bar_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            touchBar.items.forEach { entry ->
                when (entry) {
                    is TouchBarEntry.Buttons -> TouchBarButtons(
                        buttons = entry.buttons,
                        onPress = onPress,
                    )

                    is TouchBarEntry.Scrubber -> TouchBarScrubber(
                        buttons = entry.items,
                        previews = previews,
                        onPress = onPress,
                    )

                    is TouchBarEntry.Slider -> TouchBarSliderRow(
                        slider = entry.slider,
                        onValueChange = { onSlide(entry.slider.path, it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TouchBarButtons(
    buttons: List<TouchBarButtonInfo>,
    onPress: (List<Int>) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        buttons.chunked(3).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { button ->
                    TouchBarButton(
                        button = button,
                        onClick = { onPress(button.path) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TouchBarButton(
    button: TouchBarButtonInfo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = button.selected
    Surface(
        onClick = onClick,
        enabled = button.enabled,
        shape = RoundedCornerShape(14.dp),
        color = when {
            !button.enabled -> MaterialTheme.colorScheme.surfaceContainerLow
            selected -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        modifier = modifier.heightIn(min = 56.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            button.color?.let { rgb ->
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF000000L or rgb)),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = button.title ?: button.symbol ?: "•",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TouchBarScrubber(
    buttons: List<TouchBarButtonInfo>,
    previews: Map<String, ByteArray>,
    onPress: (List<Int>) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(buttons, key = { it.path.joinToString("/") }) { button ->
            val preview = rememberBlobImage(button.title?.let { previews[it] })
            val selected = button.selected
            Surface(
                onClick = { onPress(button.path) },
                enabled = button.enabled,
                shape = RoundedCornerShape(12.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier.size(width = 132.dp, height = 72.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (preview != null) {
                        Image(
                            bitmap = preview,
                            contentDescription = button.title,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Text(
                            text = button.title ?: button.symbol ?: "•",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TouchBarSliderRow(
    slider: TouchBarSliderInfo,
    onValueChange: (Double) -> Unit,
) {
    var value by remember(slider.path, slider.value) {
        mutableStateOf(slider.value.toFloat())
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = slider.title ?: slider.symbol ?: "",
            style = MaterialTheme.typography.labelLarge,
        )
        Slider(
            value = value,
            onValueChange = { value = it },
            onValueChangeFinished = { onValueChange(value.toDouble()) },
            enabled = slider.enabled,
        )
    }
}

/**
 * The frontmost app's Mac menu bar as an anchored [DropdownMenu]. Picking a menu title swaps the
 * list inside the same popup, with a back arrow in its header, so the popup never leaves the chip
 * that opened it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MenuBarMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    menuBar: MenuBarInfo?,
    menu: MenuInfo?,
    menuFailed: Boolean,
    menuSupported: Boolean,
    selected: Int?,
    onSelect: (Int) -> Unit,
    onBack: () -> Unit,
    onPress: (pid: Int, path: List<Int>) -> Unit,
    onRetry: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = Modifier
            .widthIn(min = 300.dp, max = 360.dp)
            .testTag("menu-bar-menu"),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(modifier = Modifier.padding(bottom = 8.dp)) {
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selected != null) {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_arrow_back),
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                } else {
                    Spacer(Modifier.width(12.dp))
                }
                Text(
                    text = menuBar?.titles?.getOrNull(selected ?: -1)
                        ?: menuBar?.appName
                        ?: stringResource(R.string.launcher_menu_bar),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
            }
            when {
                menuFailed -> {
                    Text(
                        text = stringResource(R.string.launcher_menu_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    TextButton(onClick = onRetry, modifier = Modifier.padding(horizontal = 4.dp)) {
                        Text(stringResource(R.string.retry))
                    }
                }

                selected == null -> {
                    if (!menuSupported) {
                        Text(
                            text = stringResource(R.string.launcher_no_menu),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    } else if (menuBar == null) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    } else if (menuBar.titles.isEmpty()) {
                        Text(
                            text = stringResource(R.string.launcher_no_menu),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    } else {
                        menuBar.titles.forEachIndexed { index, title ->
                            ListItem(
                                headlineContent = { Text(title) },
                                modifier = Modifier.clickable { onSelect(index) },
                            )
                        }
                    }
                }

                menu == null -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                else -> {
                    if (menu.items.isEmpty()) {
                        Text(
                            text = stringResource(R.string.launcher_no_menu),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    } else {
                        MenuItems(
                            items = menu.items,
                            onPress = { item -> onPress(menu.pid, item.path) },
                        )
                    }
                }
            }
        }
    }
}

private val STATS_MARGIN = 12.dp
private val STATS_CARD_WIDTH = 288.dp
private val STATS_TILE_HEIGHT = 72.dp

/**
 * The statistics as a small floating card over the picture. It opens in the top-left corner and can
 * be dragged anywhere inside the safe area; the drag is clamped so it never covers the bar. Only
 * the card's own bounds take touches, so the remote view stays usable around it. The card is
 * deliberately terse: live numbers on two tiles, codec and size as pills, and the route underneath.
 */
@Composable
private fun StatsOverlay(
    state: RemoteSessionState.Streaming?,
    quality: StreamQuality?,
    liveBitrate: Long,
    bitrateCap: Long,
    encodedSize: DisplaySize?,
    connected: ConnectedHost,
    refreshTick: Int,
    hostName: String,
    framesPerSecond: Long,
    bottomReserved: Dp,
    onRefreshPaths: () -> Unit,
    onDismiss: () -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
    ) {
        val density = LocalDensity.current
        val marginPx = with(density) { STATS_MARGIN.toPx() }
        val bottomPx = with(density) { bottomReserved.toPx() }.roundToInt()
        val widthPx = constraints.maxWidth
        val heightPx = constraints.maxHeight
        val cardWidth = minOf(STATS_CARD_WIDTH, (maxWidth - STATS_MARGIN * 2).coerceAtLeast(160.dp))
        var cardSize by remember { mutableStateOf(IntSize.Zero) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        var placed by remember { mutableStateOf(false) }

        fun clamp(
            candidate: Offset,
            size: IntSize,
            maxWidthPx: Int = widthPx,
            maxHeightPx: Int = heightPx,
            reservedBottomPx: Int = bottomPx,
        ): Offset {
            val maxX = (maxWidthPx - size.width).coerceAtLeast(0).toFloat()
            val maxY = (maxHeightPx - size.height - reservedBottomPx).coerceAtLeast(0).toFloat()
            return Offset(
                candidate.x.coerceIn(0f, maxX),
                candidate.y.coerceIn(0f, maxY),
            )
        }

        // Top-left, with a margin on both sides; the clamp still keeps it off the bar.
        fun restingOffset(size: IntSize): Offset =
            clamp(Offset(marginPx, marginPx), size)

        val currentWidthPx by rememberUpdatedState(widthPx)
        val currentHeightPx by rememberUpdatedState(heightPx)
        val currentBottomPx by rememberUpdatedState(bottomPx)
        val currentCardSize by rememberUpdatedState(cardSize)

        // The bar's measured height and the window can change under an open card; keep it in
        // bounds instead of leaving it half under the bar.
        LaunchedEffect(widthPx, heightPx, bottomPx, cardSize) {
            if (placed && cardSize != IntSize.Zero) offset = clamp(offset, cardSize)
        }

        Surface(
            modifier = Modifier
                .offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
                .width(cardWidth)
                // Hidden until the first measure, so the card never flashes at the top-left
                // before it is placed in its resting corner.
                .alpha(if (placed) 1f else 0f)
                .testTag("stats-overlay")
                .onSizeChanged { measured ->
                    cardSize = measured
                    offset = if (placed) {
                        clamp(offset, measured)
                    } else {
                        placed = true
                        restingOffset(measured)
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offset = clamp(
                            candidate = offset + dragAmount,
                            size = currentCardSize,
                            maxWidthPx = currentWidthPx,
                            maxHeightPx = currentHeightPx,
                            reservedBottomPx = currentBottomPx,
                        )
                    }
                },
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
            tonalElevation = 6.dp,
            shadowElevation = 16.dp,
        ) {
            StatsContent(
                state = state,
                quality = quality,
                liveBitrate = liveBitrate,
                bitrateCap = bitrateCap,
                encodedSize = encodedSize,
                connected = connected,
                refreshTick = refreshTick,
                hostName = hostName,
                framesPerSecond = framesPerSecond,
                onRefreshPaths = onRefreshPaths,
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun StatsContent(
    state: RemoteSessionState.Streaming?,
    quality: StreamQuality?,
    liveBitrate: Long,
    bitrateCap: Long,
    encodedSize: DisplaySize?,
    connected: ConnectedHost,
    refreshTick: Int,
    hostName: String,
    framesPerSecond: Long,
    onRefreshPaths: () -> Unit,
    onDismiss: () -> Unit,
) {
    val size = encodedSize ?: quality?.size ?: state?.display
    val rtt = remember(refreshTick, liveBitrate, framesPerSecond, connected) { connected.rttMs }
    val pathKind = remember(refreshTick, liveBitrate, framesPerSecond, connected) { connected.pathKind }
    val carrier = remember(refreshTick, liveBitrate, framesPerSecond, connected) { connected.carrier }
    val codec = state?.videoCodec?.let {
        when (it) {
            VideoCodec.HEVC -> "HEVC"
            VideoCodec.H264 -> "H.264"
        }
    }
    val path = statsPathLabel(connected.route, pathKind, carrier)
    val fraction = if (bitrateCap > 0) {
        (liveBitrate.toFloat() / bitrateCap).coerceIn(0f, 1f)
    } else {
        0f
    }

    Column(modifier = Modifier.padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = hostName.ifBlank { stringResource(R.string.stats_title) },
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            StatsIconButton(
                icon = R.drawable.symbol_refresh,
                description = stringResource(R.string.stats_refresh_paths),
                onClick = onRefreshPaths,
            )
            Spacer(Modifier.width(4.dp))
            StatsIconButton(
                icon = R.drawable.symbol_close,
                description = stringResource(R.string.hide_stats),
                onClick = onDismiss,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatsTile(
                label = stringResource(R.string.stats_rtt),
                value = if (rtt == 0u) stringResource(R.string.not_available) else "$rtt ms",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            StatsTile(
                label = stringResource(R.string.stats_bitrate),
                value = if (liveBitrate > 0) formatBitrate(liveBitrate) else "0 Mbps",
                progress = fraction,
                caption = bitrateCap.takeIf { it > 0 }?.let { "/ ${formatBitrate(it)}" },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatsPill(stringResource(R.string.stats_fps, framesPerSecond))
            codec?.let { StatsPill(it) }
            size?.let { StatsPill("${it.width} × ${it.height}") }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = path,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StatsTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    caption: String? = null,
) {
    Column(
        modifier = modifier
            .heightIn(min = STATS_TILE_HEIGHT)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.weight(1f))
        if (progress != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
                caption?.let {
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsPill(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun StatsIconButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            modifier = Modifier.size(17.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatBitrate(bitsPerSecond: Long): String = when {
    bitsPerSecond >= 1_000_000 ->
        String.format(Locale.getDefault(), "%.1f Mbps", bitsPerSecond / 1_000_000.0)

    bitsPerSecond >= 1_000 ->
        String.format(Locale.getDefault(), "%.0f kbps", bitsPerSecond / 1_000.0)
    else -> "$bitsPerSecond bps"
}

internal fun pathLabel(path: PathKind): String = when (path) {
    PathKind.DIRECT -> "Direct"
    PathKind.LAN -> "LAN"
    PathKind.PUNCHED -> "Punched"
    PathKind.PEER_RELAY -> "Peer relay"
    PathKind.RELAYED -> "Relayed"
    PathKind.UNKNOWN -> "Unknown"
}

private fun carrierLabel(carrier: Carrier): String = when (carrier) {
    Carrier.STREAM -> "TCP"
    Carrier.QUIC -> "QUIC"
}

internal fun statsPathLabel(
    route: ConnectionRoute,
    pathKind: PathKind,
    carrier: Carrier,
): String = buildString {
    // A WireGuard session's path group sees 127.0.0.1; name the real tunnel instead.
    val tunnel = route as? ConnectionRoute.WireGuard
    if (tunnel != null) {
        append("WireGuard · ${tunnel.tunnelName}")
    } else {
        append(pathLabel(pathKind))
    }
    append(" · ")
    append(carrierLabel(carrier))
}

/** What the session copy calls the host: a Mac, a PC, or a computer. */
internal fun hostNounRes(platform: HostPlatform): Int = when (platform) {
    HostPlatform.MACOS -> R.string.host_noun_macos
    HostPlatform.WINDOWS -> R.string.host_noun_windows
    HostPlatform.LINUX -> R.string.host_noun_linux
}

@Composable
private fun EndedOverlay(title: String, body: String, onLeave: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            tonalElevation = 6.dp,
            modifier = Modifier.padding(32.dp),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(text = title, style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                Button(onClick = onLeave) {
                    Text(stringResource(R.string.back_to_devices))
                }
            }
        }
    }
}
