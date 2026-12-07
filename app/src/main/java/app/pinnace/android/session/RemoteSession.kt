package app.pinnace.android.session

import android.os.SystemClock
import android.view.Surface
import app.pinnace.android.input.InputSender
import app.pinnace.android.input.KeySyms
import app.pinnace.android.media.AudioPlayer
import app.pinnace.android.media.CodecCapabilities
import app.pinnace.android.media.ReceiverStats
import app.pinnace.android.media.VideoDecoder
import app.pinnace.android.media.VideoPacket
import app.pinnace.core.ffi.AudioCodec
import app.pinnace.core.ffi.Channel
import app.pinnace.core.ffi.ControlRequest
import app.pinnace.core.ffi.ControlResponse
import app.pinnace.core.ffi.Controller
import app.pinnace.core.ffi.DisplaySize
import app.pinnace.core.ffi.Frame
import app.pinnace.core.ffi.MacUser
import app.pinnace.core.ffi.PinnaceException
import app.pinnace.core.ffi.SessionOptions
import app.pinnace.core.ffi.SessionRole
import app.pinnace.core.ffi.MagnifyPhase
import app.pinnace.core.ffi.ScrollGesturePhase
import app.pinnace.core.ffi.StreamQuality
import app.pinnace.core.ffi.TextInputState
import app.pinnace.core.ffi.VideoCodec
import app.pinnace.core.ffi.decodeResponse
import app.pinnace.core.ffi.encodeReceiverReport
import app.pinnace.core.ffi.encodeRequest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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

/**
 * Runs [beginSession] on an admitted connection and turns the host's video into a Surface. Control
 * ownership starts with this client ([SessionRole.CONTROL]); input, audio and product UI follow in
 * M4 and M5.
 *
 * The decoder is fed one validated access unit per picture; nothing is drawn unless a decoded frame
 * actually arrives, so a failed session never shows a placeholder.
 */
class RemoteSession(
    private val connected: ConnectedHost,
    private val scope: CoroutineScope,
    private val display: DisplaySize,
    private val audioEnabled: Boolean = false,
    private val maxBitrate: Long? = null,
    private val maxFps: Long? = null,
) {

    private val stateFlow = MutableStateFlow<RemoteSessionState>(RemoteSessionState.Starting)
    val state: StateFlow<RemoteSessionState> = stateFlow.asStateFlow()

    private val qualityFlow = MutableStateFlow<StreamQuality?>(null)
    val quality: StateFlow<StreamQuality?> = qualityFlow.asStateFlow()

    private val encodedSizeFlow = MutableStateFlow<DisplaySize?>(null)
    val encodedSize: StateFlow<DisplaySize?> = encodedSizeFlow.asStateFlow()

    private val lockedUserFlow = MutableStateFlow<MacUser?>(null)
    val lockedUser: StateFlow<MacUser?> = lockedUserFlow.asStateFlow()

    private val controllerFlow = MutableStateFlow<Controller?>(null)
    val controller: StateFlow<Controller?> = controllerFlow.asStateFlow()

    private val isControllerFlow = MutableStateFlow(false)
    val isController: StateFlow<Boolean> = isControllerFlow.asStateFlow()

    private val textInputFlow = MutableStateFlow<TextInputState?>(null)
    val textInput: StateFlow<TextInputState?> = textInputFlow.asStateFlow()

    private val input = InputSender(connected.connection, scope).apply { enabled = false }

    private val audioUnavailableFlow = MutableStateFlow<String?>(null)
    val audioUnavailable: StateFlow<String?> = audioUnavailableFlow.asStateFlow()

    @Volatile
    private var audioPlayer: AudioPlayer? = null

    private val renderedFrames = AtomicLong()
    private val receivedKeyframes = AtomicLong()
    private val decoderFailures = AtomicInteger()
    private val lastKeyframeRequest = AtomicLong(0)
    private val terminal = AtomicBoolean(false)
    private val stats = ReceiverStats()

    @Volatile
    private var decoder: VideoDecoder? = null

    @Volatile
    private var chosenCodec: VideoCodec? = null

    @Volatile
    private var surface: Surface? = null

    private var pumpJob: Job? = null
    private var reportJob: Job? = null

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

    /** Mutes or unmutes the host's sound for this session. */
    fun setAudio(on: Boolean) {
        if (terminal.get()) return
        scope.launch {
            try {
                connected.connection.send(
                    Frame(Channel.CONTROL, encodeRequest(ControlRequest.SetAudio(on))),
                )
            } catch (_: PinnaceException) {
            }
        }
    }

    /** Asks to become the session that operates the host; the host answers with `controller`. */
    fun takeControl() {
        if (terminal.get()) return
        scope.launch {
            try {
                connected.connection.send(
                    Frame(Channel.CONTROL, encodeRequest(ControlRequest.TakeControl)),
                )
            } catch (_: PinnaceException) {
            }
        }
    }

    fun start(surface: Surface) {
        if (terminal.get()) return
        if (pumpJob != null) {
            updateSurface(surface)
            return
        }
        val codecs = CodecCapabilities.videoCodecs()
        if (codecs.isEmpty()) {
            stateFlow.value = RemoteSessionState.Failed(
                SessionFailure.VideoUnavailable("This device has no H.264 or HEVC decoder."),
            )
            terminal.set(true)
            return
        }
        this.surface = surface
        startAudio()
        pumpJob = scope.launch { pump(codecs) }
    }

    private fun startAudio() {
        if (!audioEnabled) return
        val player = AudioPlayer(
            codec = AudioCodec.AAC_ELD,
            listener = object : AudioPlayer.Listener {
                override fun onAudioFailed(detail: String) {
                    audioUnavailableFlow.value = detail
                }
            },
        )
        if (!player.canStart()) {
            audioUnavailableFlow.value = "This device has no AAC-ELD decoder."
            return
        }
        audioPlayer = player
        player.start()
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
        decoder?.stop()
        startDecoder(codec, next)
        requestKeyframe(force = true)
    }

    fun stop() {
        if (!terminal.compareAndSet(false, true)) {
            connected.close()
            return
        }
        pumpJob?.cancel()
        reportJob?.cancel()
        input.close()
        audioPlayer?.stop()
        audioPlayer = null
        decoder?.stop()
        decoder = null
        connected.close()
        if (stateFlow.value is RemoteSessionState.Starting ||
            stateFlow.value is RemoteSessionState.Streaming
        ) {
            stateFlow.value = RemoteSessionState.Ended
        }
    }

    private suspend fun pump(codecs: List<VideoCodec>) {
        val connection = connected.connection
        try {
            stats.reset(arrivalUs())
            val options = SessionOptions(
                display = display,
                maxBitrate = maxBitrate ?: DEFAULT_MAX_BITRATE_BPS,
                fullChroma = false,
                hdr = false,
                maxFps = maxFps,
                fitsContent = true,
                videoCodecs = codecs,
                // PinnaceHost v0.1.5 refuses a session unless AAC-ELD is offered, even while audio
                // is off; the list describes codecs we could take, and `audio` says whether to send.
                audioCodecs = listOf(AudioCodec.AAC_ELD, AudioCodec.OPUS),
                audio = audioPlayer != null,
            )
            connection.send(
                Frame(
                    Channel.CONTROL,
                    encodeRequest(ControlRequest.BeginSession(options, SessionRole.CONTROL)),
                ),
            )
            while (!terminal.get()) {
                val frame = connection.recv()
                when (frame.channel) {
                    Channel.VIDEO -> onVideo(frame)
                    Channel.CONTROL -> onControl(frame)
                    Channel.AUDIO -> audioPlayer?.feed(frame.payload)
                    else -> Unit
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: PinnaceException.Closed) {
            end(RemoteSessionState.Ended)
        } catch (error: PinnaceException) {
            end(RemoteSessionState.Failed(error.asSessionFailure()))
        } catch (error: Throwable) {
            end(
                RemoteSessionState.Failed(
                    SessionFailure.Unknown(error.message ?: "The session ended unexpectedly."),
                ),
            )
        } finally {
            reportJob?.cancel()
            input.close()
            audioPlayer?.stop()
            audioPlayer = null
            decoder?.stop()
            decoder = null
        }
    }

    private fun onVideo(frame: Frame) {
        val packet = VideoPacket.parse(frame.payload)
        if (packet == null) {
            // The host and client disagree about the packet layout; ask for a fresh keyframe rather
            // than feeding a partial picture to the decoder.
            requestKeyframe()
            return
        }
        if (packet.keyframe) receivedKeyframes.incrementAndGet()
        val arrival = arrivalUs()
        stats.onFrame(frame.payload.size, frame.tookUs, packet.sentAt, arrival)
        decoder?.feed(packet, arrival)
    }

    private suspend fun onControl(frame: Frame) {
        when (val response = decodeResponse(frame.payload)) {
            is ControlResponse.SessionReady -> {
                // The host chooses the codec from the list we offered, so the decoder is built
                // from its answer, not from our own preference.
                chosenCodec = response.videoCodec
                surface?.let { startDecoder(response.videoCodec, it) }
                if (response.audioCodec != AudioCodec.AAC_ELD) {
                    audioPlayer?.stop()
                    audioPlayer = null
                    audioUnavailableFlow.value = "The host chose ${response.audioCodec} audio."
                }
                connected.connection.enterSession()
                stateFlow.value = RemoteSessionState.Streaming(
                    display = response.display,
                    videoCodec = response.videoCodec,
                    audioCodec = response.audioCodec,
                )
                startReports()
            }

            is ControlResponse.SessionFailed -> end(
                RemoteSessionState.Failed(SessionFailure.HostFailed(response.failure)),
            )

            is ControlResponse.Quality -> qualityFlow.value = response.v1
            is ControlResponse.Controller -> {
                controllerFlow.value = response.controller
                val operates = response.controller == Controller.You
                isControllerFlow.value = operates
                input.enabled = operates
            }

            is ControlResponse.TextInputFocus -> textInputFlow.value = response.state
            is ControlResponse.TextInputMoved -> textInputFlow.value = response.state
            is ControlResponse.ScreenLocked -> lockedUserFlow.value = response.user
            ControlResponse.ScreenUnlocked -> lockedUserFlow.value = null
            else -> Unit
        }
    }

    private fun startReports() {
        if (reportJob != null) return
        stats.reset(arrivalUs())
        reportJob = scope.launch {
            while (isActive) {
                delay(REPORT_INTERVAL_MS)
                val report = stats.report(arrivalUs())
                val sent = runCatching {
                    connected.connection.send(Frame(Channel.REPORT, encodeReceiverReport(report)))
                }
                if (sent.isFailure) return@launch
            }
        }
    }

    private fun startDecoder(codec: VideoCodec, surface: Surface) {
        val listener = object : VideoDecoder.Listener {
            override fun onOutputFormatChanged(width: Int, height: Int) {
                encodedSizeFlow.value = DisplaySize(width.toLong(), height.toLong())
            }

            override fun onFrameRendered(presentationTimeUs: Long) {
                renderedFrames.incrementAndGet()
            }

            override fun onFramesDropped() {
                requestKeyframe()
            }

            override fun onDecoderFailed(detail: String) {
                if (terminal.get()) return
                if (decoderFailures.incrementAndGet() > MAX_DECODER_RESTARTS) {
                    end(
                        RemoteSessionState.Failed(
                            SessionFailure.VideoUnavailable(detail),
                        ),
                        close = true,
                    )
                    return
                }
                scope.launch {
                    requestKeyframe()
                    val target = this@RemoteSession.surface ?: return@launch
                    val codecToUse = chosenCodec ?: return@launch
                    // The failed thread has already left its codec; make a fresh one.
                    decoder = null
                    startDecoder(codecToUse, target)
                }
            }
        }
        val created = VideoDecoder(codec, surface, listener = listener)
        decoder = created
        created.start()
    }

    private fun requestKeyframe(force: Boolean = false) {
        if (terminal.get()) return
        val now = SystemClock.elapsedRealtime()
        if (!force) {
            val last = lastKeyframeRequest.get()
            if (now - last < KEYFRAME_REQUEST_INTERVAL_MS) return
            if (!lastKeyframeRequest.compareAndSet(last, now)) return
        } else {
            lastKeyframeRequest.set(now)
        }
        scope.launch {
            try {
                connected.connection.send(
                    Frame(Channel.CONTROL, encodeRequest(ControlRequest.RequestKeyframe)),
                )
            } catch (_: PinnaceException) {
            }
        }
    }

    private fun end(state: RemoteSessionState, close: Boolean = true) {
        if (!terminal.compareAndSet(false, true)) return
        stateFlow.value = state
        reportJob?.cancel()
        if (close) connected.connection.close()
    }

    private fun arrivalUs(): Long = SystemClock.elapsedRealtimeNanos() / 1_000

    private companion object {
        const val DEFAULT_MAX_BITRATE_BPS = 20_000_000L
        const val REPORT_INTERVAL_MS = 250L
        const val KEYFRAME_REQUEST_INTERVAL_MS = 1_000L
        const val MAX_DECODER_RESTARTS = 3
    }
}
