package app.pinnace.android.ui.remote

import android.view.KeyEvent
import android.view.SurfaceHolder
import androidx.activity.compose.BackHandler
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.pinnace.android.R
import app.pinnace.android.session.ConnectedHost
import app.pinnace.android.session.RemoteSession
import app.pinnace.android.session.RemoteSessionState
import app.pinnace.android.ui.sessionFailureText
import app.pinnace.core.ffi.AudioCodec
import app.pinnace.core.ffi.Carrier
import app.pinnace.core.ffi.Controller
import app.pinnace.core.ffi.DisplaySize
import app.pinnace.core.ffi.MagnifyPhase
import app.pinnace.core.ffi.PathKind
import app.pinnace.core.ffi.ScrollGesturePhase
import app.pinnace.core.ffi.StreamQuality
import app.pinnace.core.ffi.VideoCodec
import java.util.Locale
import kotlinx.coroutines.delay
import androidx.compose.runtime.collectAsState

private const val BUTTON_LEFT = 1
private const val BUTTON_RIGHT = 2

/**
 * The remote screen: the host's pictures on a SurfaceView, with direct touch, trackpad-style
 * two-finger scrolling and pinch zoom, a text row for the IME, and a floating toolbar.
 *
 * A tap only reveals the toolbar while it is hidden, so a stray tap from a pocket or a sleeping
 * thumb never clicks on the Mac. The toolbar hides itself after a few idle seconds.
 */
@Composable
fun RemoteScreen(
    connected: ConnectedHost,
    hostName: String,
    onLeave: () -> Unit,
) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val view = LocalView.current
    val metrics = resources.displayMetrics
    val session = remember(connected) {
        RemoteSession(
            connected = connected,
            scope = scope,
            // The host fits its content into the display the client asks for, so the session display
            // is this screen's native pixel size.
            display = DisplaySize(metrics.widthPixels.toLong(), metrics.heightPixels.toLong()),
            audioEnabled = true,
        )
    }

    val state by session.state.collectAsState()
    val quality by session.quality.collectAsState()
    val encodedSize by session.encodedSize.collectAsState()
    val controller by session.controller.collectAsState()
    val isController by session.isController.collectAsState()
    val audioUnavailable by session.audioUnavailable.collectAsState()

    var toolbarVisible by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var keyboardOpen by remember { mutableStateOf(false) }
    var statsVisible by remember { mutableStateOf(false) }
    var soundOn by remember { mutableStateOf(true) }
    var draft by remember { mutableStateOf("") }
    var framesPerSecond by remember { mutableLongStateOf(0) }
    var confirmLeave by remember { mutableStateOf(false) }
    val textField = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun leave() {
        session.stop()
        onLeave()
    }

    fun sendDraft() {
        if (draft.isEmpty()) return
        session.text(draft)
        draft = ""
    }

    // Back closes the IME, then the toolbar, and only then offers to end the session; it never
    // drops a running session on one stray press.
    BackHandler {
        when {
            keyboardOpen -> {
                keyboardOpen = false
                draft = ""
                session.leaveTextInput()
            }

            toolbarVisible -> toolbarVisible = false
            else -> confirmLeave = true
        }
    }

    DisposableEffect(session) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            session.stop()
        }
    }

    LaunchedEffect(toolbarVisible, interaction, keyboardOpen) {
        if (toolbarVisible && !keyboardOpen) {
            delay(5_000)
            toolbarVisible = false
        }
    }

    LaunchedEffect(keyboardOpen) {
        if (keyboardOpen) {
            textField.requestFocus()
            keyboard?.show()
        } else {
            keyboard?.hide()
        }
    }

    LaunchedEffect(statsVisible, state) {
        if (!statsVisible) return@LaunchedEffect
        var last = session.framesRendered
        while (true) {
            delay(1_000)
            val now = session.framesRendered
            framesPerSecond = now - last
            last = now
        }
    }

    val streaming = state as? RemoteSessionState.Streaming

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (keyboardOpen) return@onPreviewKeyEvent false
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
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            // `start` moves an already-running session to the new surface, as when
                            // the view is recreated.
                            session.start(holder.surface)
                        }

                        override fun surfaceChanged(
                            holder: SurfaceHolder,
                            format: Int,
                            width: Int,
                            height: Int,
                        ) = Unit

                        override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
                    })
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(session, toolbarVisible) {
                    awaitEachGesture {
                        val first = awaitFirstDown(requireUnconsumed = false)
                        val size = this.size
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val height = size.height.toFloat().coerceAtLeast(1f)
                        fun fx(p: Offset) = (p.x / width).toDouble()
                        fun fy(p: Offset) = (p.y / height).toDouble()

                        // Revealing hidden controls never clicks on the Mac.
                        var acting = toolbarVisible
                        if (!acting) {
                            toolbarVisible = true
                            interaction++
                        }
                        var last = first.position
                        var multi = false
                        var multiMoved = false
                        var scrollBegun = false
                        var magnifyBegun = false
                        var previousCentroid: Offset? = null
                        if (acting) session.pointer(fx(last), fy(last), BUTTON_LEFT)

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            interaction++
                            if (pressed.size >= 2) {
                                if (!multi) {
                                    if (acting) session.pointer(fx(last), fy(last), 0)
                                    acting = true
                                    multi = true
                                    previousCentroid = null
                                }
                                val centroid = event.calculateCentroid(useCurrent = true)
                                val zoom = event.calculateZoom()
                                if (!scrollBegun) {
                                    session.scroll(
                                        fx(centroid), fy(centroid), 0.0, 0.0,
                                        ScrollGesturePhase.BEGAN,
                                    )
                                    scrollBegun = true
                                    previousCentroid = centroid
                                } else {
                                    val previous = previousCentroid
                                    if (previous != null) {
                                        val pan = centroid - previous
                                        if (pan != Offset.Zero) {
                                            multiMoved = true
                                            session.scroll(
                                                fx(centroid),
                                                fy(centroid),
                                                (pan.x / density).toDouble(),
                                                (pan.y / density).toDouble(),
                                                ScrollGesturePhase.CHANGED,
                                            )
                                        }
                                    }
                                    if (zoom != 1f) {
                                        multiMoved = true
                                        if (!magnifyBegun) {
                                            session.magnify(
                                                fx(centroid), fy(centroid), 0.0,
                                                MagnifyPhase.BEGAN,
                                            )
                                            magnifyBegun = true
                                        }
                                        session.magnify(
                                            fx(centroid), fy(centroid), (zoom - 1f).toDouble(),
                                            MagnifyPhase.CHANGED,
                                        )
                                    }
                                    previousCentroid = centroid
                                }
                                last = centroid
                                pressed.forEach { it.consume() }
                            } else if (!multi) {
                                val change = pressed.first()
                                if (change.positionChanged()) {
                                    session.pointer(fx(change.position), fy(change.position), BUTTON_LEFT)
                                    last = change.position
                                }
                                change.consume()
                            } else {
                                break
                            }
                        }

                        if (scrollBegun) {
                            session.scroll(fx(last), fy(last), 0.0, 0.0, ScrollGesturePhase.ENDED)
                        }
                        if (magnifyBegun) {
                            session.magnify(fx(last), fy(last), 0.0, MagnifyPhase.ENDED)
                        }
                        if (acting) {
                            session.pointer(fx(last), fy(last), 0)
                            // A two-finger tap with no motion is a right click, as on a trackpad.
                            if (multi && !multiMoved) {
                                session.pointer(fx(last), fy(last), BUTTON_RIGHT)
                                session.pointer(fx(last), fy(last), 0)
                            }
                        }
                    }
                },
        )

        if (state is RemoteSessionState.Starting) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                Text(
                    text = stringResource(R.string.remote_starting),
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

        if (toolbarVisible && streaming != null) {
            RemoteToolbar(
                hostName = hostName,
                controller = controller,
                isController = isController,
                soundOn = soundOn,
                statsVisible = statsVisible,
                onLeave = { confirmLeave = true },
                onKeyboard = { keyboardOpen = !keyboardOpen },
                onSound = {
                    soundOn = !soundOn
                    session.setAudio(soundOn)
                },
                onTakeControl = { session.takeControl() },
                onStats = { statsVisible = !statsVisible },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }

        if (statsVisible) {
            StatsCard(
                state = streaming,
                quality = quality,
                encodedSize = encodedSize,
                connected = connected,
                frames = session.framesRendered,
                framesPerSecond = framesPerSecond,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 72.dp, end = 12.dp),
            )
        }

        if (keyboardOpen && streaming != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(8.dp),
                shape = RoundedCornerShape(28.dp),
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text(stringResource(R.string.ime_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendDraft() }),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(textField),
                    )
                    IconButton(onClick = { sendDraft() }, enabled = draft.isNotEmpty()) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.send),
                        )
                    }
                    IconButton(onClick = {
                        keyboardOpen = false
                        draft = ""
                        session.leaveTextInput()
                    }) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.close_keyboard),
                        )
                    }
                }
            }
        }

        audioUnavailable?.let { detail ->
            Text(
                text = stringResource(R.string.audio_unavailable, detail),
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }

        if (confirmLeave) {
            AlertDialog(
                onDismissRequest = { confirmLeave = false },
                title = { Text(stringResource(R.string.remote_disconnect)) },
                text = { Text(stringResource(R.string.disconnect_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmLeave = false
                        leave()
                    }) {
                        Text(stringResource(R.string.remote_disconnect))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmLeave = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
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
                body = stringResource(R.string.remote_ended_body),
                onLeave = ::leave,
            )

            else -> Unit
        }
    }
}

@Composable
private fun RemoteToolbar(
    hostName: String,
    controller: Controller?,
    isController: Boolean,
    soundOn: Boolean,
    statsVisible: Boolean,
    onLeave: () -> Unit,
    onKeyboard: () -> Unit,
    onSound: () -> Unit,
    onTakeControl: () -> Unit,
    onStats: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onLeave) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.remote_disconnect),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = hostName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (controller != null) {
                    val status = when {
                        isController -> stringResource(R.string.operating)
                        controller is Controller.Other -> stringResource(
                            R.string.watching_hint,
                        )

                        else -> stringResource(R.string.watching)
                    }
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!isController) {
                IconButton(onClick = onTakeControl) {
                    Icon(
                        Icons.Default.TouchApp,
                        contentDescription = stringResource(R.string.take_control),
                    )
                }
            }
            IconButton(onClick = onKeyboard) {
                Icon(
                    Icons.Default.Keyboard,
                    contentDescription = stringResource(R.string.remote_keyboard),
                )
            }
            IconButton(onClick = onSound) {
                Icon(
                    if (soundOn) {
                        Icons.AutoMirrored.Filled.VolumeUp
                    } else {
                        Icons.AutoMirrored.Filled.VolumeOff
                    },
                    contentDescription = stringResource(
                        if (soundOn) R.string.sound_on else R.string.sound_off,
                    ),
                )
            }
            IconButton(onClick = onStats) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = stringResource(
                        if (statsVisible) R.string.hide_stats else R.string.show_stats,
                    ),
                )
            }
        }
    }
}

@Composable
private fun StatsCard(
    state: RemoteSessionState.Streaming?,
    quality: StreamQuality?,
    encodedSize: DisplaySize?,
    connected: ConnectedHost,
    frames: Long,
    framesPerSecond: Long,
    modifier: Modifier = Modifier,
) {
    val size = encodedSize ?: quality?.size ?: state?.display
    val rtt = connected.rttMs
    val codec = state?.videoCodec?.let {
        when (it) {
            VideoCodec.HEVC -> "HEVC"
            VideoCodec.H264 -> "H.264"
        }
    }
    val audio = state?.audioCodec?.let {
        when (it) {
            AudioCodec.AAC_ELD -> "AAC-ELD"
            AudioCodec.OPUS -> "Opus"
        }
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.stats_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(Modifier.size(8.dp))
            StatsRow(stringResource(R.string.stats_codec), codec?.let { video ->
                if (audio != null) "$video / $audio" else video
            })
            StatsRow(
                stringResource(R.string.stats_resolution),
                size?.let { "${it.width} × ${it.height}" },
            )
            StatsRow(stringResource(R.string.stats_fps), framesPerSecond.toString())
            StatsRow(stringResource(R.string.stats_frames), frames.toString())
            StatsRow(
                stringResource(R.string.stats_bitrate),
                quality?.let { formatBitrate(it.bitrate) },
            )
            StatsRow(
                stringResource(R.string.stats_rtt),
                if (rtt == 0u) null else "$rtt ms",
            )
            StatsRow(
                stringResource(R.string.stats_path),
                pathLabel(connected.pathKind) + " · " + carrierLabel(connected.carrier),
            )
        }
    }
}

@Composable
private fun StatsRow(label: String, value: String?) {
    Row(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = value ?: stringResource(R.string.not_available),
            style = MaterialTheme.typography.bodySmall,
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

private fun pathLabel(path: PathKind): String = when (path) {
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
