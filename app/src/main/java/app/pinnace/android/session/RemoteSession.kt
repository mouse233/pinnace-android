package app.pinnace.android.session

import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.os.Trace
import android.view.Surface
import app.pinnace.android.data.LauncherIconCache
import app.pinnace.android.input.InputSender
import app.pinnace.android.input.KeySyms
import app.pinnace.android.media.AudioCodecs
import app.pinnace.android.media.AudioPlayer
import app.pinnace.android.media.CodecCapabilities
import app.pinnace.android.media.ReceiverStats
import app.pinnace.android.media.VideoDecoder
import app.pinnace.android.media.reportedBitsPerSecond
import app.pinnace.android.media.VideoPacket
import app.pinnace.core.ffi.AudioCodec
import app.pinnace.core.ffi.Blob
import app.pinnace.core.ffi.CaptureFailure
import app.pinnace.core.ffi.CaptureSource
import app.pinnace.core.ffi.Channel
import app.pinnace.core.ffi.ControlRequest
import app.pinnace.core.ffi.ControlResponse
import app.pinnace.core.ffi.Controller
import app.pinnace.core.ffi.DisplayRequest
import app.pinnace.core.ffi.DisplaySize
import app.pinnace.core.ffi.Frame
import app.pinnace.core.ffi.HostFeature
import app.pinnace.core.ffi.MacUser
import app.pinnace.core.ffi.MenuSource
import app.pinnace.core.ffi.PinnaceException
import app.pinnace.core.ffi.SessionOptions
import app.pinnace.core.ffi.SessionRole
import app.pinnace.core.ffi.MagnifyPhase
import app.pinnace.core.ffi.ScrollGesturePhase
import app.pinnace.core.ffi.StreamOptions
import app.pinnace.core.ffi.StreamQuality
import app.pinnace.core.ffi.TextInputState
import app.pinnace.core.ffi.TouchBarAction
import app.pinnace.core.ffi.UnlockFailure
import app.pinnace.core.ffi.UnlockTarget
import app.pinnace.core.ffi.VideoCodec
import app.pinnace.core.ffi.WireRect
import app.pinnace.core.ffi.decodeBlob
import app.pinnace.core.ffi.decodeResponse
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

sealed interface RemoteSessionState {
    data object Starting : RemoteSessionState
    data class Streaming(
        val display: DisplaySize,
        val videoCodec: VideoCodec,
        val audioCodec: AudioCodec,
    ) : RemoteSessionState

    data class Failed(val failure: SessionFailure) : RemoteSessionState
    data object Ended : RemoteSessionState
}

/** A transport failure the session is trying to outlast. Nil while the connection is healthy. */
data class ReconnectStatus(
    /** One-based, so the first retry reads "1 of 5". */
    val attempt: Int,
    val maxAttempts: Int,
    /** How long the session waits before this attempt, so the banner can count down. */
    val retryInMillis: Long,
)

/**
 * Distinct focus transition from the host (`TextInputFocus`), tagged with [sequence] so tapping an
 * already-focused field again still triggers auto-keyboard even when [state] is unchanged.
 */
data class TextInputFocusEvent(
    val sequence: Long,
    val state: TextInputState?,
)

/**
 * Runs [beginSession] on an admitted connection and turns the host's video into a Surface. A
 * [SessionRole.CONTROL] session asks to operate the Mac; a [SessionRole.OBSERVE] one watches until
 * it sends `takeControl`.
 *
 * The decoder is fed one validated access unit per picture; nothing is drawn unless a decoded frame
 * actually arrives, so a failed session never shows a placeholder.
 */
class RemoteSession(
    private var connected: ConnectedHost,
    private val scope: CoroutineScope,
    display: DisplayRequest,
    private val audioEnabled: Boolean = false,
    private val initialMaxBitrate: Long? = null,
    maxFps: Long? = null,
    /** Whether HDR may be used; the decoder's own capability is still required. */
    private val hdrAllowed: Boolean = false,
    initialFitsContent: Boolean = true,
    /** `OBSERVE` watches without operating the Mac until it sends `takeControl`. */
    private val role: SessionRole = SessionRole.CONTROL,
    /**
     * Admits a fresh connection to the same host after the transport fails. Nil disables
     * reconnection. The first session is still the caller's to drive; this is only used to
     * rebuild it, so it must not prompt for anything a session cannot answer in place.
     */
    private val reconnect: (suspend () -> ConnectedHost)? = null,
    /**
     * Icons this host sent in earlier sessions. They are offered in `fetchLauncher` so the host
     * skips the whole app library, and each arriving icon is kept for the next session.
     */
    private val iconCache: LauncherIconCache? = null,
) {

    // The viewport the host fits content into. It can change while the session runs, as when the
    // phone rotates or an unfolded screen changes size.
    @Volatile
    private var display: DisplayRequest = display

    private val stateFlow = MutableStateFlow<RemoteSessionState>(RemoteSessionState.Starting)
    val state: StateFlow<RemoteSessionState> = stateFlow.asStateFlow()

    private val linkFlow = MutableStateFlow(connected)

    /** The connection in use now; it changes identity when a session reconnects. */
    val link: StateFlow<ConnectedHost> = linkFlow.asStateFlow()

    private val qualityFlow = MutableStateFlow<StreamQuality?>(null)
    val quality: StateFlow<StreamQuality?> = qualityFlow.asStateFlow()

    // The video actually arriving, smoothed across the receiver's report intervals. `quality`
    // says what the host aims for; this is what the link is delivering right now.
    private val liveBitrateFlow = MutableStateFlow(0L)
    val liveBitrate: StateFlow<Long> = liveBitrateFlow.asStateFlow()

    private val encodedSizeFlow = MutableStateFlow<DisplaySize?>(null)
    val encodedSize: StateFlow<DisplaySize?> = encodedSizeFlow.asStateFlow()

    // `hello` already says whether the screen is locked; later changes come as `screenLock` once
    // the session is ready.
    private val lockedUserFlow = MutableStateFlow<MacUser?>(connected.host.locked)
    val lockedUser: StateFlow<MacUser?> = lockedUserFlow.asStateFlow()

    private val unlockFailureFlow = MutableStateFlow<UnlockFailure?>(null)
    val unlockFailure: StateFlow<UnlockFailure?> = unlockFailureFlow.asStateFlow()

    private val authPromptFlow = MutableStateFlow<String?>(null)

    /** Text of the Mac's authentication prompt awaiting authorization, or null when none. */
    val authPrompt: StateFlow<String?> = authPromptFlow.asStateFlow()

    private val previewFlow = MutableStateFlow<ByteArray?>(null)

    /** The host's screen as a JPEG from `fetchPreview`, kept only in memory. */
    val preview: StateFlow<ByteArray?> = previewFlow.asStateFlow()

    private val showsWindowFlow = MutableStateFlow<Boolean?>(null)

    /**
     * Whether the operating session's display currently shows a window, as `controller` reports it
     * for this session. Nil until the host says.
     */
    val showsWindow: StateFlow<Boolean?> = showsWindowFlow.asStateFlow()

    private val closeButtonFlow = MutableStateFlow<WireRect?>(null)

    /** Where the active window's traffic-light cluster is, in fractions of the display. */
    val closeButton: StateFlow<WireRect?> = closeButtonFlow.asStateFlow()

    @Volatile
    private var maxFps: Long? = maxFps?.takeIf { it > 0 }

    private val maxBitrateFlow = MutableStateFlow(
        (initialMaxBitrate ?: DEFAULT_MAX_BITRATE_BPS)
            .coerceIn(MIN_MAX_BITRATE_BPS, MAX_MAX_BITRATE_BPS),
    )
    val maxBitrate: StateFlow<Long> = maxBitrateFlow.asStateFlow()

    private val fitsContentFlow = MutableStateFlow(initialFitsContent)

    /** Whether the host lays the Mac's content out for this viewport or keeps its original size. */
    val fitsContent: StateFlow<Boolean> = fitsContentFlow.asStateFlow()

    private val controllerFlow = MutableStateFlow<Controller?>(null)
    val controller: StateFlow<Controller?> = controllerFlow.asStateFlow()

    private val isControllerFlow = MutableStateFlow(false)
    val isController: StateFlow<Boolean> = isControllerFlow.asStateFlow()

    private val textInputFlow = MutableStateFlow<TextInputState?>(null)
    val textInput: StateFlow<TextInputState?> = textInputFlow.asStateFlow()

    private var textInputFocusSeq = 0L
    private val textInputFocusFlow = MutableStateFlow<TextInputFocusEvent?>(null)
    val textInputFocus: StateFlow<TextInputFocusEvent?> = textInputFocusFlow.asStateFlow()

    private var input = InputSender(connected.connection, scope).apply { enabled = false }

    private val reconnectStatusFlow = MutableStateFlow<ReconnectStatus?>(null)

    /** Set while the session waits out a dropped connection; the last picture stays on screen. */
    val reconnecting: StateFlow<ReconnectStatus?> = reconnectStatusFlow.asStateFlow()

    private val audioUnavailableFlow = MutableStateFlow<String?>(null)
    val audioUnavailable: StateFlow<String?> = audioUnavailableFlow.asStateFlow()

    private val modeFlow = MutableStateFlow(
        if (HostFeature.LAUNCHER in connected.host.features) {
            RemoteMode.LAUNCHER
        } else {
            RemoteMode.REMOTE
        },
    )
    val mode: StateFlow<RemoteMode> = modeFlow.asStateFlow()

    private val launcherFlow = MutableStateFlow<LauncherSnapshot?>(null)
    val launcher: StateFlow<LauncherSnapshot?> = launcherFlow.asStateFlow()

    private val iconsFlow = MutableStateFlow<Map<String, ByteArray>>(emptyMap())
    val icons: StateFlow<Map<String, ByteArray>> = iconsFlow.asStateFlow()

    private val thumbnailsFlow = MutableStateFlow<Map<Long, ByteArray>>(emptyMap())
    val thumbnails: StateFlow<Map<Long, ByteArray>> = thumbnailsFlow.asStateFlow()

    // The host sends one blob per app and per window; one state update per blob would recompose
    // the launcher once per icon while its list streams in. Hold a burst for a couple of frames
    // and publish it as one map.
    private val blobs = BlobBatch(
        scope = scope,
        batchMillis = 32L,
        onIcons = { batch ->
            iconsFlow.update { it + batch }
            iconCache?.let { cache -> scope.launch { cache.store(connected.profileId, batch) } }
        },
        onThumbnails = { batch -> thumbnailsFlow.update { it + batch } },
    )

    private val launchingFlow = MutableStateFlow<Launching?>(null)
    val launching: StateFlow<Launching?> = launchingFlow.asStateFlow()

    private val activeWindowFlow = MutableStateFlow<ActiveWindow?>(null)
    val activeWindow: StateFlow<ActiveWindow?> = activeWindowFlow.asStateFlow()

    private val launcherProblemFlow = MutableStateFlow<LauncherProblem?>(null)
    val launcherProblem: StateFlow<LauncherProblem?> = launcherProblemFlow.asStateFlow()

    private val menuBarFlow = MutableStateFlow<MenuBarInfo?>(null)
    val menuBar: StateFlow<MenuBarInfo?> = menuBarFlow.asStateFlow()

    private val menuFlow = MutableStateFlow<MenuInfo?>(null)
    val menu: StateFlow<MenuInfo?> = menuFlow.asStateFlow()

    private val dockMenuFlow = MutableStateFlow<DockMenuInfo?>(null)
    val dockMenu: StateFlow<DockMenuInfo?> = dockMenuFlow.asStateFlow()

    private val menuFailedFlow = MutableStateFlow(false)
    val menuFailed: StateFlow<Boolean> = menuFailedFlow.asStateFlow()

    private val touchBarFlow = MutableStateFlow<TouchBarInfo?>(null)
    val touchBar: StateFlow<TouchBarInfo?> = touchBarFlow.asStateFlow()

    private val touchBarPreviewsFlow = MutableStateFlow<Map<String, ByteArray>>(emptyMap())
    val touchBarPreviews: StateFlow<Map<String, ByteArray>> = touchBarPreviewsFlow.asStateFlow()

    private val touchBarFailedFlow = MutableStateFlow(false)
    val touchBarFailed: StateFlow<Boolean> = touchBarFailedFlow.asStateFlow()

    @Volatile
    private var audioPlayer: AudioPlayer? = null

    // The host's sound can be turned on after the session started, so the player is created when
    // it is first wanted rather than only before beginSession.
    @Volatile
    private var audioWanted: Boolean = audioEnabled

    /** The audio codecs this device can decode; offered in beginSession. */
    @Volatile
    private var supportedAudioCodecs: List<AudioCodec> = emptyList()

    /** The codec the host chose in `sessionReady`; nil until then. */
    @Volatile
    private var chosenAudioCodec: AudioCodec? = null

    private val renderedFrames = AtomicLong()
    private val receivedKeyframes = AtomicLong()
    private var decoderFailures = 0
    private var lastKeyframeRequestMs: Long? = null
    private val recoveryRequestFor = AtomicReference<VideoDecoder?>()
    private val terminal = AtomicBoolean(false)
    @Volatile
    private var leavingDeliberately = false
    private val stats = ReceiverStats()

    @Volatile
    private var decoder: VideoDecoder? = null
    private var videoThread: HandlerThread? = null

    @Volatile
    private var chosenCodec: VideoCodec? = null

    /** Whether the current session reached `sessionReady`; decides how reconnect attempts count. */
    private var readyThisRun = false

    @Volatile
    private var surface: Surface? = null

    private var pumpJob: Job? = null
    private var reportJob: Job? = null
    private var launcherTimeoutJob: Job? = null
    private var launchReplyJob: Job? = null
    private var launchFrameJob: Job? = null
    private var recoveringLaunchConnection = false
    private var nextLaunchId = 0L
    private val launchRequests = LaunchRequests()
    private val launchReveal = LaunchReveal()

    @Volatile
    private var presentedDecoder: VideoDecoder? = null

    val framesRendered: Long get() = renderedFrames.get()
    val keyframesReceived: Long get() = receivedKeyframes.get()

    // Input coordinates are fractions of the display, 0 at its top-left. They are only sent while
    // this session operates the host.
    fun pointer(x: Double, y: Double, buttons: Int) = input.pointer(x, y, buttons)
    fun scroll(x: Double, y: Double, dx: Double, dy: Double, phase: ScrollGesturePhase) =
        input.scroll(x, y, dx, dy, phase)

    fun magnify(x: Double, y: Double, amount: Double, phase: MagnifyPhase) =
        input.magnify(x, y, amount, phase)

    fun key(keyCode: Int, unicodeChar: Int, down: Boolean) {
        val keysym = KeySyms.keysymFor(keyCode, unicodeChar) ?: return
        input.key(keysym, down)
    }

    fun text(text: String) = input.text(text)
    fun leaveTextInput() = input.leaveTextInput()

    /**
     * Unlocks the Mac's lock screen or answers its authentication prompt with its login password.
     * The host checks it as its login window would; only valid once the session is ready.
     */
    fun unlock(password: String, target: UnlockTarget = UnlockTarget.SCREEN) {
        if (terminal.get() || password.isEmpty()) return
        if (stateFlow.value !is RemoteSessionState.Streaming) return
        unlockFailureFlow.value = null
        sendControl(ControlRequest.Unlock(password, target))
    }

    fun clearUnlockFailure() {
        unlockFailureFlow.value = null
    }

    /** Changes the host's bitrate cap while keeping the session's frame rate cap; no effect before `sessionReady`. */
    fun setMaxBitrate(bitsPerSecond: Long) = setStreamLimits(bitsPerSecond, maxFps)

    /**
     * Changes the host's bitrate and frame rate caps while the session runs; no effect before
     * `sessionReady`.
     */
    fun setStreamLimits(bitsPerSecond: Long, nextMaxFps: Long?) {
        if (terminal.get()) return
        val value = bitsPerSecond.coerceIn(MIN_MAX_BITRATE_BPS, MAX_MAX_BITRATE_BPS)
        val fps = nextMaxFps?.takeIf { it > 0 }
        if (maxBitrateFlow.value == value && maxFps == fps) return
        maxBitrateFlow.value = value
        maxFps = fps
        if (stateFlow.value !is RemoteSessionState.Streaming) return
        sendControl(ControlRequest.SetStream(currentStreamOptions()))
    }

    /**
     * Switches between fitted and original-size layout while the session runs. The host reflows its
     * content and answers with a fresh keyframe; before `sessionReady` the value only seeds
     * `SessionOptions.stream.fitsContent`.
     */
    fun setFitsContent(fits: Boolean) {
        if (terminal.get()) return
        if (fitsContentFlow.value == fits) return
        fitsContentFlow.value = fits
        if (stateFlow.value !is RemoteSessionState.Streaming) return
        sendControl(ControlRequest.SetStream(currentStreamOptions()))
        requestKeyframe(force = true)
    }

    /** Mutes or unmutes the host's sound for this session. */
    fun setAudio(on: Boolean) {
        if (terminal.get()) return
        audioWanted = on
        // A session that started muted has no player yet; make one before asking for packets.
        if (on && stateFlow.value is RemoteSessionState.Streaming) startAudio()
        if (stateFlow.value !is RemoteSessionState.Streaming) return
        sendControl(ControlRequest.SetStream(currentStreamOptions()))
    }

    private fun currentStreamOptions(): StreamOptions = StreamOptions(
        maxBitrate = maxBitrateFlow.value.toInt(),
        maxFps = maxFps?.toInt(),
        frameSpread = FRAME_SPREAD,
        fitsContent = fitsContentFlow.value,
        audio = audioWanted && supportedAudioCodecs.isNotEmpty(),
    )

    /** Asks to become the session that operates the host; the host answers with `controller`. */
    fun takeControl() = sendControl(ControlRequest.TakeControl)

    /**
     * Changes the display the host fits content into, as when the viewport changes with rotation,
     * a fold, or a split-screen resize. The host answers with `display` and a fresh keyframe.
     */
    fun resizeDisplay(next: DisplayRequest) {
        if (terminal.get() || next.size.width <= 0 || next.size.height <= 0 || next == display) return
        display = next
        if (stateFlow.value !is RemoteSessionState.Streaming) return
        scope.launch {
            try {
                connected.connection.send(
                    Frame(Channel.CONTROL, ControlRequest.ResizeDisplay(next).encode()),
                )
            } catch (_: PinnaceException) {
                return@launch
            }
            requestKeyframe(force = true)
        }
    }

    /** Asks the host for its windows, Dock and installed apps, reusing icons already decoded. */
    fun fetchLauncher() {
        if (terminal.get() || HostFeature.LAUNCHER !in connected.host.features) return
        launcherProblemFlow.value = null
        // Icons still waiting for their batch have been received too; do not ask for them again.
        val known = iconsFlow.value.keys + blobs.pendingIconPaths()
        sendControl(ControlRequest.FetchLauncher(known.toList()))
        if (launcherFlow.value == null) scheduleLauncherTimeout()
    }

    /**
     * Fills the icon table from earlier sessions before the first request, so the host can skip
     * icons this phone already has. A new session starts with an empty launcher; without this the
     * host spends seconds encoding and sending the whole app library before any preview.
     */
    private suspend fun seedLauncherIcons() {
        val cache = iconCache ?: return
        if (iconsFlow.value.isNotEmpty()) return
        val saved = cache.load(connected.profileId)
        if (saved.isNotEmpty()) iconsFlow.update { saved + it }
    }

    /** Drops icons of apps the Mac no longer lists; an incomplete list leaves the cache alone. */
    private fun pruneLauncherIcons(snapshot: LauncherSnapshot) {
        val cache = iconCache ?: return
        if (snapshot.apps.isEmpty()) return
        val keep = buildSet {
            snapshot.windows.forEach { window -> window.appPath?.let { add(it) } }
            snapshot.dock.forEach { add(it.path) }
            snapshot.apps.forEach { add(it.path) }
        }
        val profileId = connected.profileId
        scope.launch { cache.prune(profileId, keep) }
    }

    /** Leaves the remote picture for the launcher and refreshes the host's window list. */
    fun showLauncher() {
        if (terminal.get() || HostFeature.LAUNCHER !in connected.host.features) return
        cancelLaunch()
        menuBarFlow.value = null
        menuFlow.value = null
        touchBarFlow.value = null
        touchBarFailedFlow.value = false
        closeButtonFlow.value = null
        modeFlow.value = RemoteMode.LAUNCHER
        fetchLauncher()
    }

    /**
     * Puts the picture back without changing anything at the host: the launcher is drawn by this
     * client, so closing its drawer only needs the display's own details again.
     */
    fun hideLauncher() {
        if (terminal.get() || modeFlow.value != RemoteMode.LAUNCHER) return
        cancelLaunch()
        modeFlow.value = RemoteMode.REMOTE
        if (HostFeature.MENU_BAR in connected.host.features) fetchMenuBar()
        if (HostFeature.TOUCH_BAR in connected.host.features) fetchTouchBar()
    }

    fun openApp(path: String, name: String) {
        if (!canLaunch()) return
        beginLaunch(
            Launching(title = name, appName = name, appPath = path, windowId = null),
            ControlRequest.OpenApp(path),
        )
    }

    fun showWindow(window: LauncherWindowInfo) {
        if (!canLaunch()) return
        beginLaunch(
            Launching(
                title = window.title,
                appName = window.appName,
                appPath = window.appPath,
                windowId = window.id,
            ),
            ControlRequest.ShowWindow(window.id.toUInt()),
        )
    }

    /** Closes the window on the session display, as its close button would. */
    fun closeActiveWindow() {
        if (!canLaunch()) return
        sendControl(ControlRequest.CloseWindow(activeWindowFlow.value?.windowId?.toUInt()))
    }

    /**
     * Closes the active window from the close control drawn over the traffic lights. The host only
     * sends `closeButton` to the operating session, and an absent id means "the active window on
     * the display", which also covers a window that was already on the stage when we connected.
     */
    fun closeWindowFromButton() {
        if (terminal.get() || !isControllerFlow.value) return
        sendControl(ControlRequest.CloseWindow(activeWindowFlow.value?.windowId?.toUInt()))
    }

    fun closeWindow(window: LauncherWindowInfo) {
        if (!canLaunch()) return
        sendControl(ControlRequest.CloseWindow(window.id.toUInt()))
    }

    fun fetchMenuBar() {
        if (terminal.get() || HostFeature.MENU_BAR !in connected.host.features) return
        if (stateFlow.value !is RemoteSessionState.Streaming) return
        menuFailedFlow.value = false
        sendControl(ControlRequest.FetchMenuBar)
    }

    /** Asks for top-level menu [index] of the frontmost app, answered with `menu`. */
    fun fetchMenu(index: Int) {
        val bar = menuBarFlow.value ?: return
        menuFailedFlow.value = false
        menuFlow.value = null
        sendControl(ControlRequest.FetchMenu(MenuSource.Bar(bar.pid, index)))
    }

    /** Chooses the item at [path] of [menu], as if clicked. The path is within that menu. */
    fun pressMenuItem(menu: MenuInfo, path: List<Int>) {
        if (terminal.get()) return
        sendControl(
            ControlRequest.PressMenuItem(
                MenuSource.Bar(menu.pid, menu.index),
                path,
            ),
        )
    }

    /** Asks for the frontmost app's Touch Bar; the host pushes a new one when the app changes. */
    fun fetchTouchBar() {
        if (terminal.get() || HostFeature.TOUCH_BAR !in connected.host.features) return
        if (stateFlow.value !is RemoteSessionState.Streaming) return
        touchBarFailedFlow.value = false
        sendControl(ControlRequest.FetchTouchBar)
    }

    fun pressTouchBarItem(pid: Int, path: List<Int>) {
        if (terminal.get()) return
        touchBarFailedFlow.value = false
        sendControl(ControlRequest.TouchBarItem(pid, path, TouchBarAction.Press))
    }

    fun setTouchBarValue(pid: Int, path: List<Int>, value: Double) {
        if (terminal.get()) return
        sendControl(
            ControlRequest.TouchBarItem(
                pid,
                path,
                TouchBarAction.SetValue(value.coerceIn(0.0, 1.0)),
            ),
        )
    }

    fun clearTouchBarFailure() {
        touchBarFailedFlow.value = false
    }

    /** Asks for the menu of the Dock tile of the app at [path], as a right-click opens it. */
    fun fetchDockMenu(path: String) {
        if (terminal.get()) return
        menuFailedFlow.value = false
        dockMenuFlow.value = null
        sendControl(ControlRequest.FetchMenu(MenuSource.Dock(path)))
    }

    fun pressDockMenuItem(path: String, item: List<Int>) {
        if (terminal.get()) return
        sendControl(ControlRequest.PressMenuItem(MenuSource.Dock(path), item))
    }

    fun dismissDockMenu() {
        dockMenuFlow.value = null
    }

    fun clearMenuFailure() {
        menuFailedFlow.value = false
    }

    private fun canLaunch(): Boolean =
        !terminal.get() &&
            isControllerFlow.value &&
            lockedUserFlow.value == null &&
            reconnectStatusFlow.value == null &&
            !recoveringLaunchConnection &&
            HostFeature.LAUNCHER in connected.host.features

    private fun beginLaunch(info: Launching, request: ControlRequest) {
        if (launchRequests.replyExpired) {
            recoverLaunchConnection()
            return
        }
        val id = ++nextLaunchId
        val currentDecoder = decoder
        launchReveal.hold(id)
        launchingFlow.value = info.copy(
            id = id,
            hasPreviousPicture = currentDecoder != null && presentedDecoder === currentDecoder,
        )
        launcherProblemFlow.value = null
        modeFlow.value = RemoteMode.REMOTE
        launchRequests.queue(LaunchRequests.Command(id, request))
        sendNextLaunch()
    }

    private fun sendNextLaunch() {
        val command = launchRequests.takeNext() ?: return
        val connection = connected.connection
        launchReplyJob = scope.launch {
            delay(LAUNCH_REPLY_TIMEOUT_MS)
            if (connection !== connected.connection || !launchRequests.expireReply(command)) return@launch
            // A cancelled launch can still receive a reply. Leave a healthy viewing session
            // online until the next launch needs to recover the control connection.
            if (launchingFlow.value != null) recoverLaunchConnection()
        }
        scope.launch {
            try {
                connection.send(Frame(Channel.CONTROL, command.request.encode()))
            } catch (_: PinnaceException) {
                if (connection !== connected.connection || !launchRequests.failSend(command)) return@launch
                cancelLaunchReplyTimer()
                if (recoveringLaunchConnection) return@launch
                failLaunch(command.id, LauncherProblem.LAUNCH_FAILED)
                sendNextLaunch()
            }
        }
    }

    private fun cancelLaunchReplyTimer() {
        launchReplyJob?.cancel()
        launchReplyJob = null
    }

    private fun finishLaunchReply(): LaunchRequests.Command? {
        val command = launchRequests.finish()
        if (command != null) cancelLaunchReplyTimer()
        return command
    }

    private fun recoverLaunchConnection() {
        recoveringLaunchConnection = true
        cancelLaunch()
        launcherProblemFlow.value = LauncherProblem.LAUNCH_TIMEOUT
        modeFlow.value = RemoteMode.LAUNCHER
        // A reply carries no ID. Only a new connection can make it safe to send another
        // command after expiry. Let the normal reconnect path re-admit the same host.
        connected.connection.shutdown()
    }

    private fun watchLaunchFrame(id: Long) {
        launchFrameJob?.cancel()
        launchFrameJob = scope.launch {
            delay(LAUNCH_FRAME_TIMEOUT_MS)
            failLaunch(id, LauncherProblem.LAUNCH_TIMEOUT)
        }
    }

    private fun failLaunch(id: Long, problem: LauncherProblem) {
        if (launchingFlow.value?.id != id) return
        cancelLaunch()
        launcherProblemFlow.value = problem
        modeFlow.value = RemoteMode.LAUNCHER
    }

    private fun cancelLaunch() {
        launchFrameJob?.cancel()
        launchFrameJob = null
        launchRequests.cancelQueued()
        launchReveal.cancel()
        launchingFlow.value = null
    }

    fun holdsLaunchPicture(id: Long): Boolean = launchReveal.holdsPreviousPicture(id)

    fun finishLaunchAnimation(id: Long) {
        if (launchingFlow.value?.takeIf { it.revealing }?.id == id) launchingFlow.value = null
    }

    private fun targetPicturePresented(id: Long) {
        val launch = launchingFlow.value?.takeIf { it.id == id } ?: return
        if (!launchReveal.finish(id)) return
        launchFrameJob?.cancel()
        launchFrameJob = null
        activeWindowFlow.value = ActiveWindow(launch.windowId, launch.title, launch.appName, launch.appPath)
        launchingFlow.value = launch.copy(revealing = true)
        fetchMenuBar()
        fetchTouchBar()
    }

    private fun onHostLaunched() {
        val command = finishLaunchReply()
        if (command == null) {
            // The host can also bring a window forward on its own or through the Dock menu.
            // Its reply has no window ID, so later Close Window must address the active window.
            if (launchingFlow.value == null) {
                activeWindowFlow.value = null
                menuBarFlow.value = null
                menuFlow.value = null
                touchBarFlow.value = null
            }
            if (modeFlow.value == RemoteMode.LAUNCHER) {
                modeFlow.value = RemoteMode.REMOTE
                requestKeyframe(force = true)
            }
            fetchMenuBar()
            fetchTouchBar()
        } else if (launchingFlow.value?.id == command.id) {
            menuBarFlow.value = null
            menuFlow.value = null
            touchBarFlow.value = null
            closeButtonFlow.value = null
            launchReveal.confirm(command.id, arrivalUs())
            watchLaunchFrame(command.id)
            // Protocol v1 has no window ID on video. Ask for a fresh decode boundary once the
            // host confirms placement, then wait for its picture to go through the Surface.
            requestKeyframe(force = true)
        }
        sendNextLaunch()
    }

    private fun onHostLaunchFailed(problem: LauncherProblem) {
        val command = finishLaunchReply()
        if (command != null) {
            failLaunch(command.id, problem)
            sendNextLaunch()
        } else if (launchingFlow.value == null) {
            launcherProblemFlow.value = problem
            modeFlow.value = RemoteMode.LAUNCHER
        }
    }

    private fun sendControl(request: ControlRequest) {
        if (terminal.get()) return
        scope.launch {
            try {
                connected.connection.send(Frame(Channel.CONTROL, request.encode()))
            } catch (_: PinnaceException) {
            }
        }
    }

    private fun scheduleLauncherTimeout() {
        launcherTimeoutJob?.cancel()
        launcherTimeoutJob = scope.launch {
            delay(LAUNCHER_TIMEOUT_MS)
            if (launcherFlow.value == null && modeFlow.value == RemoteMode.LAUNCHER) {
                launcherProblemFlow.value = LauncherProblem.UNAVAILABLE
                modeFlow.value = RemoteMode.REMOTE
                fetchMenuBar()
                fetchTouchBar()
            }
        }
    }

    /**
     * Starts the session without a Surface. The launcher is drawn before any window is on the
     * display, so the control session must begin before a video Surface exists.
     */
    fun start() {
        if (terminal.get() || pumpJob != null) return
        pumpJob = scope.launch {
            val codecs = withContext(Dispatchers.IO) { CodecCapabilities.videoCodecs() }
            if (codecs.isEmpty()) {
                end(RemoteSessionState.Failed(
                    SessionFailure.VideoUnavailable("This device has no H.264 or HEVC decoder."),
                ))
                return@launch
            }
            pump(codecs)
        }
    }

    fun start(surface: Surface) {
        if (terminal.get()) return
        if (pumpJob != null) {
            updateSurface(surface)
            return
        }
        this.surface = surface
        start()
    }

    private fun startAudio(codec: AudioCodec? = chosenAudioCodec) {
        if (!audioWanted || audioPlayer != null) return
        if (codec == null) return
        if (codec !in supportedAudioCodecs) {
            audioUnavailableFlow.value = "This device has no ${codecName(codec)} decoder."
            return
        }
        lateinit var player: AudioPlayer
        player = AudioPlayer(
            codec = codec,
            listener = object : AudioPlayer.Listener {
                override fun onAudioFailed(detail: String) {
                    scope.launch {
                        if (audioPlayer === player) {
                            audioPlayer = null
                            audioUnavailableFlow.value = detail
                        }
                    }
                }
            },
        )
        audioUnavailableFlow.value = null
        audioPlayer = player
        player.start()
    }

    private fun codecName(codec: AudioCodec): String = when (codec) {
        AudioCodec.AAC_ELD -> "AAC-ELD"
        AudioCodec.OPUS -> "Opus"
    }

    /**
     * Moves decoding to a new Surface, as when Android recreates the SurfaceView after a rotation.
     * The session and the host's display stay as they were; a fresh keyframe is requested.
     */
    fun updateSurface(next: Surface) {
        if (terminal.get() || pumpJob == null) return
        if (surface === next) return
        surface = next
        val codec = chosenCodec ?: return
        stopDecoder()
        startDecoder(codec, next)
        requestKeyframe(force = true)
    }

    /**
     * Releases the decoder when the SurfaceView is destroyed. The session keeps running; the
     * next Surface restarts decoding with a fresh keyframe.
     */
    fun detachSurface(leaving: Surface) {
        if (surface !== leaving) return
        surface = null
        stopDecoder()
    }

    /**
     * Tells the host this session is ending on purpose (so it restores windows and re-locks at
     * once instead of holding the stage for 60 s) and closes the connection once the frame has
     * had a moment to go out, while leaving what the screen shows as it is during the exit
     * transition.
     */
    fun endQuietly() {
        if (!terminal.compareAndSet(false, true)) return
        leavingDeliberately = true
        release(closeConnection = false)
        val closing = connected
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            sendLeaveAndClose(
                sendLeave = {
                    closing.connection.send(
                        Frame(Channel.CONTROL, ControlRequest.Leave.encode()),
                    )
                },
                close = { closing.close() },
            )
        }
    }

    fun stop() {
        if (!terminal.compareAndSet(false, true)) {
            if (!leavingDeliberately) connected.close()
            return
        }
        release()
        if (stateFlow.value is RemoteSessionState.Starting ||
            stateFlow.value is RemoteSessionState.Streaming
        ) {
            stateFlow.value = RemoteSessionState.Ended
        }
    }

    private fun release(closeConnection: Boolean = true) {
        pumpJob?.cancel()
        reportJob?.cancel()
        launcherTimeoutJob?.cancel()
        cancelLaunchReplyTimer()
        cancelLaunch()
        reconnectStatusFlow.value = null
        input.close()
        audioPlayer?.stop()
        audioPlayer = null
        closeVideoThread()
        if (closeConnection) connected.close()
    }

    /**
     * Runs one session, and after a transport failure admits a fresh connection and runs another,
     * backing off between attempts. A session that ends because the host said so, or because the
     * person closed it, is final.
     */
    private suspend fun pump(codecs: List<VideoCodec>) {
        var attempt = 0
        while (!terminal.get()) {
            readyThisRun = false
            try {
                runSession(codecs)
                return
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                // The session was ended elsewhere (a decoder gave up, or the person left); the
                // closed connection is a consequence, not something to reconnect.
                if (terminal.get()) return
                val failure = error.asFailure()
                cancelLaunchReplyTimer()
                if (launchingFlow.value != null) {
                    cancelLaunch()
                    modeFlow.value = RemoteMode.LAUNCHER
                }
                if (error is PinnaceException.Closed && reconnect == null) {
                    end(RemoteSessionState.Ended)
                    return
                }
                if (!ReconnectPolicy.shouldRetry(failure) || reconnect == null) {
                    end(RemoteSessionState.Failed(failure))
                    return
                }
                // A session that had been ready falls back to the first attempt; one that failed
                // before it could start keeps counting towards the budget.
                attempt = if (readyThisRun) 1 else attempt + 1
                if (attempt > ReconnectPolicy.MAX_ATTEMPTS) {
                    end(RemoteSessionState.Failed(SessionFailure.ReconnectFailed(failure)))
                    return
                }
                if (!retryAfter(attempt, failure)) return
            }
        }
    }

    /**
     * Waits out the backoff for [attempt] and rebuilds the connection. Returns false when the
     * attempts ran out, admission says retrying is pointless, or the person stopped the session.
     */
    private suspend fun retryAfter(attempt: Int, firstFailure: SessionFailure): Boolean {
        var current = attempt
        var failure = firstFailure
        while (true) {
            if (current > ReconnectPolicy.MAX_ATTEMPTS) return failReconnect(failure)
            val wait = ReconnectPolicy.delayMillis(current)
            reconnectStatusFlow.value =
                ReconnectStatus(current, ReconnectPolicy.MAX_ATTEMPTS, wait)
            delay(wait)
            if (terminal.get()) return false
            val next = try {
                reconnect?.invoke() ?: return false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                failure = error.asFailure()
                current++
                if (!ReconnectPolicy.shouldRetry(failure)) return failReconnect(failure)
                continue
            }
            if (terminal.get()) {
                next.close()
                return false
            }
            adopt(next)
            reconnectStatusFlow.value = null
            return true
        }
    }

    private fun failReconnect(failure: SessionFailure): Boolean {
        end(RemoteSessionState.Failed(SessionFailure.ReconnectFailed(failure)))
        return false
    }

    private fun Throwable.asFailure(): SessionFailure = when (this) {
        is PinnaceException -> asSessionFailure()
        is SessionException -> failure
        else -> SessionFailure.Unknown(message ?: "The session ended unexpectedly.")
    }

    /** Moves the session onto [next], releasing everything that belonged to the old connection. */
    private fun adopt(next: ConnectedHost) {
        val previous = connected
        connected = next
        linkFlow.value = next
        lockedUserFlow.value = next.host.locked
        authPromptFlow.value = null
        unlockFailureFlow.value = null
        // The host answers this new session with its own controller broadcast and a keyframe.
        isControllerFlow.value = false
        showsWindowFlow.value = null
        textInputFlow.value = null
        textInputFocusFlow.value = null
        input.close()
        input = InputSender(next.connection, scope).apply { enabled = false }
        reportJob?.cancel()
        reportJob = null
        launcherTimeoutJob?.cancel()
        // A launch belongs to the connection that was lost; its reply will not arrive here.
        launchRequests.reset()
        recoveringLaunchConnection = false
        cancelLaunch()
        audioPlayer?.stop()
        audioPlayer = null
        chosenAudioCodec = null
        audioUnavailableFlow.value = null
        // A new connection starts a new sequence and may use different parameter sets.
        stopDecoder()
        chosenCodec = null
        lastKeyframeRequestMs = null
        if (previous !== next) previous.close()
    }

    private suspend fun runSession(codecs: List<VideoCodec>) {
        val connection = connected.connection
        stats.reset(arrivalUs())
        decoderFailures = 0
        // Advertise 4:4:4 and HDR only when an offered HEVC decoder reports that it can
        // decode them; the host then decides whether to send them.
        val (support, audioCodecs) = withContext(Dispatchers.IO) {
            CodecCapabilities.videoSupport(codecs) to AudioCodecs.available()
        }
        supportedAudioCodecs = audioCodecs
        val options = SessionOptions(
            display = display,
            stream = currentStreamOptions(),
            fullChroma = support.fullChroma,
            hdr = support.hdr && hdrAllowed,
            videoCodecs = codecs,
            // Only codecs this device can play. PinnaceHost refuses a session unless AAC-ELD is
            // offered, so it stays first when available; Opus follows when the platform decoder
            // accepts it too.
            audioCodecs = audioCodecs,
        )
        // Allowed in the admitted phase, so the host can draw a still of its screen while the
        // session starts. The blob is cached only in memory.
        connection.send(
            Frame(Channel.CONTROL, ControlRequest.FetchPreview.encode()),
        )
        connection.send(
            Frame(
                Channel.CONTROL,
                ControlRequest.BeginSession(options, role).encode(),
            ),
        )
        // Keep the one recv consumer and the ordering of control messages. The high-rate
        // UniFFI lift, packet validation and media dispatch all stay off Compose's dispatcher.
        withContext(Dispatchers.Default) {
            while (!terminal.get()) {
                val frame = connection.recv()
                when (frame.channel) {
                    Channel.VIDEO -> receiveVideo(frame, arrivalUs())
                    Channel.CONTROL -> {
                        val response = decodeResponse(frame.payload)
                        withContext(Dispatchers.Main.immediate) {
                            // A callback already queued from an expired connection can arrive
                            // while its close is being processed.
                            if (!terminal.get() && !recoveringLaunchConnection) onControl(response)
                        }
                    }

                    Channel.AUDIO -> audioPlayer?.feed(frame.payload)
                    Channel.BLOB -> onBlob(frame)
                    else -> Unit
                }
            }
        }
    }

    private fun receiveVideo(frame: Frame, arrivalUs: Long) {
        Trace.beginSection("Pinnace receive video")
        try {
            val packet = VideoPacket.parse(frame.payload)
            if (packet == null) {
                requestKeyframe()
                return
            }
            if (packet.keyframe) {
                receivedKeyframes.incrementAndGet()
                launchReveal.onKeyframe(arrivalUs)
            }
            stats.onFrame(frame.payload.size, frame.tookUs, packet.sentAt, arrivalUs)
            decoder?.feed(packet, presentationTimeUs = arrivalUs, arrivalUs = arrivalUs)
        } finally {
            Trace.endSection()
        }
    }

    private fun onBlob(frame: Frame) {
        when (val blob = decodeBlob(frame.payload)) {
            is Blob.AppIcon -> blobs.icon(blob.path, blob.png)
            is Blob.WindowThumbnail -> blobs.thumbnail(blob.id.toLong(), blob.jpeg)

            is Blob.TouchBarPreview ->
                touchBarPreviewsFlow.update { it + (blob.title to blob.jpeg) }

            // An empty preview means the host could not capture its screen; keep no stale picture.
            is Blob.Preview -> if (blob.jpeg.isNotEmpty()) previewFlow.value = blob.jpeg
            is Blob.AgentImage -> Unit
            // Direct touch has no local pointer cursor overlay yet.
            is Blob.Cursor -> Unit
            null -> Unit
        }
    }

    private suspend fun onControl(response: ControlResponse?) {
        when (response) {
            is ControlResponse.SessionReady -> {
                readyThisRun = true
                chosenCodec = response.videoCodec
                surface?.let { target ->
                    stopDecoder()
                    startDecoder(response.videoCodec, target)
                    requestKeyframe(force = true)
                }
                chosenAudioCodec = response.audioCodec
                if (response.audioCodec !in supportedAudioCodecs) {
                    audioPlayer?.stop()
                    audioPlayer = null
                    audioUnavailableFlow.value =
                        "The host chose ${codecName(response.audioCodec)} audio, which this device cannot decode."
                } else if (audioWanted) {
                    // The host chose a codec this device offered, so the player can be made now.
                    startAudio(response.audioCodec)
                }
                connected.connection.enterSession()
                stateFlow.value = RemoteSessionState.Streaming(
                    display = response.display,
                    videoCodec = response.videoCodec,
                    audioCodec = response.audioCodec,
                )
                startReports()

                // The viewport may have been measured after beginSession was sent. Tell the host
                // the size the picture is actually shown in before any window is launched.
                if (display.size != response.display) {
                    try {
                        connected.connection.send(
                            Frame(
                                Channel.CONTROL,
                                ControlRequest.ResizeDisplay(display).encode(),
                            ),
                        )
                    } catch (_: PinnaceException) {
                    }
                    requestKeyframe(force = true)
                }

                if (HostFeature.LAUNCHER in connected.host.features) {
                    // Offer the icons earlier sessions kept, so the host sends only what is new
                    // before it gets to the window previews.
                    seedLauncherIcons()
                    modeFlow.value = RemoteMode.LAUNCHER
                    fetchLauncher()
                } else {
                    modeFlow.value = RemoteMode.REMOTE
                    fetchMenuBar()
                    fetchTouchBar()
                }
            }

            is ControlResponse.SessionFailed -> end(
                RemoteSessionState.Failed(SessionFailure.HostFailed(response.failure)),
            )

            is ControlResponse.Display -> {
                val current = stateFlow.value
                if (current is RemoteSessionState.Streaming) {
                    stateFlow.value = current.copy(display = response.v1)
                }
            }

            is ControlResponse.Launcher -> {
                val snapshot = response.contents.toSnapshot()
                launcherFlow.value = snapshot
                if (launcherProblemFlow.value == LauncherProblem.UNAVAILABLE) launcherProblemFlow.value = null
                launcherTimeoutJob?.cancel()
                pruneLauncherIcons(snapshot)
            }

            ControlResponse.Launched -> onHostLaunched()
            is ControlResponse.LaunchFailed -> onHostLaunchFailed(LauncherProblem.LAUNCH_FAILED)

            is ControlResponse.AwaitingWindow -> {
                val id = launchRequests.activeId
                launchingFlow.update { if (it?.id == id) it?.copy(awaitingWindow = true) else it }
            }

            ControlResponse.NoWindowOpened -> onHostLaunchFailed(LauncherProblem.NO_WINDOW_OPENED)

            ControlResponse.WindowClosed -> {
                activeWindowFlow.value = null
                menuBarFlow.value = null
                menuFlow.value = null
                touchBarFlow.value = null
                closeButtonFlow.value = null
                if (launchRequests.activeId == null || launchingFlow.value?.revealing != false) {
                    cancelLaunch()
                    modeFlow.value = RemoteMode.LAUNCHER
                    fetchLauncher()
                }
            }

            is ControlResponse.CloseFailed ->
                launcherProblemFlow.value = LauncherProblem.CLOSE_FAILED

            is ControlResponse.MenuBar -> {
                val info = response.v1.toInfo()
                menuBarFlow.value = info
                // The Touch Bar belongs to the same frontmost app; a new app means its controls
                // may be entirely different, or absent.
                if (touchBarFlow.value?.pid != info.pid) {
                    touchBarFlow.value = null
                    touchBarFailedFlow.value = false
                    fetchTouchBar()
                }
            }

            // One message answers every menu: its source says which was asked for, a menu of the
            // frontmost app's bar or of a Dock tile.
            is ControlResponse.Menu -> when (val source = response.source) {
                is MenuSource.Bar -> menuFlow.value = MenuInfo(
                    pid = source.pid,
                    index = source.index,
                    items = response.items.toMenuItems(),
                )

                is MenuSource.Dock -> dockMenuFlow.value = DockMenuInfo(
                    path = source.path,
                    items = response.items.toMenuItems(),
                )
            }

            is ControlResponse.MenuFailed -> menuFailedFlow.value = true
            is ControlResponse.TouchBar -> {
                touchBarFlow.value = TouchBarInfo(
                    pid = response.pid,
                    items = response.items.toTouchBarEntries(),
                )
                touchBarFailedFlow.value = false
            }

            is ControlResponse.TouchBarFailed -> touchBarFailedFlow.value = true

            is ControlResponse.Quality -> qualityFlow.value = response.v1
            is ControlResponse.Controller -> {
                controllerFlow.value = response.controller
                showsWindowFlow.value = response.showsWindow
                val operates = response.controller == Controller.You
                isControllerFlow.value = operates
                input.enabled = operates
                if (!operates) {
                    authPromptFlow.value = null
                    if (launchingFlow.value != null) showLauncher()
                }
            }

            is ControlResponse.TextInputFocus -> {
                textInputFlow.value = response.state
                textInputFocusFlow.value = TextInputFocusEvent(++textInputFocusSeq, response.state)
            }
            is ControlResponse.TextInputMoved -> textInputFlow.value = response.state
            // Sent as the session starts and whenever the screen locks or unlocks, at the Mac or
            // answering `unlock`; a nil user means the screen is unlocked.
            is ControlResponse.ScreenLock -> {
                lockedUserFlow.value = response.user
                unlockFailureFlow.value = null
                if (response.user != null && launchingFlow.value != null) showLauncher()
            }

            is ControlResponse.UnlockFailed -> {
                unlockFailureFlow.value = response.reason
                if (response.reason == UnlockFailure.PROMPT_GONE) {
                    authPromptFlow.value = null
                }
            }

            is ControlResponse.AuthPrompt -> {
                if (authPromptFlow.value != response.text) {
                    unlockFailureFlow.value = null
                }
                authPromptFlow.value = response.text
            }
            is ControlResponse.CloseButton -> closeButtonFlow.value = response.rect

            // Text copied on the Mac. Clipboard sync is not offered yet, so the text is left unread.
            is ControlResponse.Pasteboard -> Unit

            // This client does not capture its camera or microphone. Answer requests for either
            // with `captureFailed(off)` so the host stops waiting instead of leaving them unanswered.
            is ControlResponse.CaptureWanted -> {
                if (response.camera != null) {
                    sendControl(ControlRequest.CaptureFailed(CaptureSource.CAMERA, CaptureFailure.OFF))
                }
                if (response.microphone) {
                    sendControl(ControlRequest.CaptureFailed(CaptureSource.MICROPHONE, CaptureFailure.OFF))
                }
            }

            // No camera video is ever sent, so a camera keyframe request needs no answer; the
            // branch exists so the message is handled rather than dropped as unknown.
            ControlResponse.RequestCameraKeyframe -> Unit
            else -> Unit
        }
    }

    private fun startReports() {
        if (reportJob != null) return
        stats.reset(arrivalUs())
        liveBitrateFlow.value = 0
        reportJob = scope.launch {
            while (isActive) {
                delay(REPORT_INTERVAL_MS)
                val report = stats.report(arrivalUs())
                val bitsPerSecond = reportedBitsPerSecond(report.bytes.toLong(), report.milliseconds.toLong())
                // Halve the jump between intervals: frames arrive in bursts, and the overlay is
                // read by a person, not a graph.
                liveBitrateFlow.value = (liveBitrateFlow.value + bitsPerSecond) / 2
                val sent = runCatching {
                    connected.connection.send(Frame(Channel.REPORT, report.encode()))
                }
                if (sent.isFailure) return@launch
            }
        }
    }

    private fun startDecoder(codec: VideoCodec, surface: Surface) {
        val thread = videoThread ?: HandlerThread("pinnace-video-decoder").also {
            it.start()
            videoThread = it
        }
        lateinit var created: VideoDecoder
        val listener = object : VideoDecoder.Listener {
            private var pictureSize: DisplaySize? = null
            private var reportedSize: DisplaySize? = null

            override fun onOutputFormatChanged(width: Int, height: Int) {
                pictureSize = DisplaySize(width, height)
                if (!launchReveal.isHolding) publishPicture()
            }

            override fun shouldRenderFrame(presentationTimeUs: Long): Boolean =
                decoder === created && launchReveal.canSubmit(presentationTimeUs)

            override fun onFrameSubmitted(presentationTimeUs: Long) {
                // Older Android versions may omit presentation callbacks. The output buffer
                // submitted to the Surface is the readiness signal on those devices.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    onPicturePresented(presentationTimeUs)
                }
            }

            override fun onFrameRendered(presentationTimeUs: Long) {
                if (decoder !== created) return
                renderedFrames.incrementAndGet()
                onPicturePresented(presentationTimeUs)
            }

            private fun onPicturePresented(presentationTimeUs: Long) {
                if (decoder !== created) return
                presentedDecoder = created
                val id = launchReveal.onPresented(presentationTimeUs)
                if (id != null || !launchReveal.isHolding) publishPicture(id)
            }

            private fun publishPicture(launchId: Long? = null) {
                val changedSize = pictureSize?.takeIf { it != reportedSize }
                if (changedSize == null && launchId == null) return
                if (changedSize != null) reportedSize = changedSize
                scope.launch {
                    if (decoder !== created) {
                        if (launchId != null && launchReveal.retryPresentation(launchId)) {
                            requestKeyframe(force = true)
                        }
                        return@launch
                    }
                    if (changedSize != null) encodedSizeFlow.value = changedSize
                    if (launchId != null) targetPicturePresented(launchId)
                }
            }

            override fun onKeyframeNeeded() {
                if (decoder === created) requestKeyframe(expected = created)
            }

            override fun onDecoderFailed(detail: String) {
                scope.launch {
                    if (decoder !== created || terminal.get()) return@launch
                    stopDecoder()
                    if (++decoderFailures > MAX_DECODER_RESTARTS) {
                        end(RemoteSessionState.Failed(SessionFailure.VideoUnavailable(detail)))
                        return@launch
                    }
                    val target = this@RemoteSession.surface ?: return@launch
                    startDecoder(codec, target)
                    requestKeyframe()
                }
            }
        }
        val size = encodedSizeFlow.value
        created = VideoDecoder(
            codec, surface, Handler(thread.looper),
            initialWidth = size?.width ?: 1920,
            initialHeight = size?.height ?: 1080,
            listener = listener,
        )
        decoder = created
    }

    private fun stopDecoder() {
        val previous = decoder ?: return
        decoder = null
        presentedDecoder = null
        recoveryRequestFor.compareAndSet(previous, null)
        previous.stop()
    }

    private fun closeVideoThread() {
        stopDecoder()
        videoThread?.quitSafely()
        videoThread = null
    }

    private fun requestKeyframe(force: Boolean = false, expected: VideoDecoder? = decoder) {
        if (terminal.get()) return
        if (!force && (expected == null || !recoveryRequestFor.compareAndSet(null, expected))) return
        val keyframes = receivedKeyframes.get()
        scope.launch {
            try {
                if (!force) {
                    while (decoder === expected) {
                        val last = lastKeyframeRequestMs ?: break
                        val remaining = KEYFRAME_REQUEST_INTERVAL_MS - (SystemClock.elapsedRealtime() - last)
                        if (remaining <= 0) break
                        delay(remaining)
                    }
                }
                if (terminal.get() || decoder !== expected) return@launch
                if (!force && receivedKeyframes.get() != keyframes && expected?.needsKeyframe() == false) {
                    return@launch
                }
                lastKeyframeRequestMs = SystemClock.elapsedRealtime()
                connected.connection.send(
                    Frame(Channel.CONTROL, ControlRequest.RequestKeyframe.encode()),
                )
            } catch (_: PinnaceException) {
            } finally {
                if (!force) recoveryRequestFor.compareAndSet(expected, null)
            }
        }
    }

    private fun end(state: RemoteSessionState) {
        if (!terminal.compareAndSet(false, true)) return
        stateFlow.value = state
        reconnectStatusFlow.value = null
        reportJob?.cancel()
        launcherTimeoutJob?.cancel()
        cancelLaunchReplyTimer()
        cancelLaunch()
        input.close()
        audioPlayer?.stop()
        audioPlayer = null
        closeVideoThread()
        connected.connection.shutdown()
    }

    private fun arrivalUs(): Long = System.nanoTime() / 1_000

    private companion object {
        const val REPORT_INTERVAL_MS = 250L
        // One frame interval at most per picture: a sudden scroll stays on time and blurs until it
        // settles rather than arriving late and sharp. Changing it replaces the host's encoder.
        const val FRAME_SPREAD = 1
        const val KEYFRAME_REQUEST_INTERVAL_MS = 1_000L
        const val MAX_DECODER_RESTARTS = 3
        const val LAUNCHER_TIMEOUT_MS = 6_000L
        const val LAUNCH_REPLY_TIMEOUT_MS = 30_000L
        const val LAUNCH_FRAME_TIMEOUT_MS = 6_000L
    }
}

private const val LEAVE_FLUSH_TIMEOUT_MS = 250L
private const val LEAVE_DRAIN_DELAY_MS = 50L

/**
 * Sends `leave` before closing the connection on a deliberate disconnect so the host tears down
 * the virtual stage and re-locks immediately rather than holding for 60 s. Always invokes
 * [close], even when sending fails or exceeds [timeoutMs].
 */
internal suspend fun sendLeaveAndClose(
    sendLeave: suspend () -> Unit,
    close: () -> Unit,
    timeoutMs: Long = LEAVE_FLUSH_TIMEOUT_MS,
    drainMs: Long = LEAVE_DRAIN_DELAY_MS,
) {
    try {
        withTimeoutOrNull(timeoutMs) {
            val sent = try {
                sendLeave()
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                false
            }
            if (sent && drainMs > 0L) delay(drainMs)
        }
    } finally {
        close()
    }
}
