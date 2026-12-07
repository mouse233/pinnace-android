package app.pinnace.android.ui.remote

import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.pinnace.android.R
import app.pinnace.android.session.ActiveWindow
import app.pinnace.android.session.ConnectedHost
import app.pinnace.android.session.MenuBarInfo
import app.pinnace.android.session.MenuInfo
import app.pinnace.android.session.RemoteMode
import app.pinnace.android.session.RemoteSession
import app.pinnace.android.session.RemoteSessionState
import app.pinnace.android.ui.sessionFailureText
import app.pinnace.core.ffi.AudioCodec
import app.pinnace.core.ffi.Carrier
import app.pinnace.core.ffi.Controller
import app.pinnace.core.ffi.DisplaySize
import app.pinnace.core.ffi.HostFeature
import app.pinnace.core.ffi.MagnifyPhase
import app.pinnace.core.ffi.PathKind
import app.pinnace.core.ffi.ScrollGesturePhase
import app.pinnace.core.ffi.StreamQuality
import app.pinnace.core.ffi.VideoCodec
import java.util.Locale
import kotlinx.coroutines.delay

private const val BUTTON_LEFT = 1
private const val BUTTON_RIGHT = 2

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
    onLeave: () -> Unit,
) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val view = LocalView.current
    val metrics = resources.displayMetrics
    val container = LocalWindowInfo.current.containerSize
    val initialWidth = container.width.takeIf { it > 0 } ?: metrics.widthPixels
    val initialHeight = container.height.takeIf { it > 0 } ?: metrics.heightPixels
    val session = remember(connected) {
        RemoteSession(
            connected = connected,
            scope = scope,
            // The host's stage is measured in points; the phone measures in pixels.
            display = viewportOf(initialWidth, initialHeight, density.density),
            audioEnabled = true,
        )
    }

    val state by session.state.collectAsState()
    val quality by session.quality.collectAsState()
    val encodedSize by session.encodedSize.collectAsState()
    val controller by session.controller.collectAsState()
    val isController by session.isController.collectAsState()
    val audioUnavailable by session.audioUnavailable.collectAsState()
    val mode by session.mode.collectAsState()
    val launcher by session.launcher.collectAsState()
    val icons by session.icons.collectAsState()
    val thumbnails by session.thumbnails.collectAsState()
    val launching by session.launching.collectAsState()
    val activeWindow by session.activeWindow.collectAsState()
    val launcherProblem by session.launcherProblem.collectAsState()
    val menuBar by session.menuBar.collectAsState()
    val menu by session.menu.collectAsState()
    val dockMenu by session.dockMenu.collectAsState()
    val menuFailed by session.menuFailed.collectAsState()

    val launcherSupported = HostFeature.LAUNCHER in connected.host.features
    val menuSupported = HostFeature.MENU_BAR in connected.host.features

    var keyboardOpen by remember { mutableStateOf(false) }
    var statsVisible by remember { mutableStateOf(false) }
    var soundOn by remember { mutableStateOf(true) }
    var draft by remember { mutableStateOf("") }
    var framesPerSecond by remember { mutableLongStateOf(0) }
    var confirmLeave by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var actionsOpen by remember { mutableStateOf(false) }
    var selectedMenu by remember { mutableStateOf<Int?>(null) }
    val textField = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun leave() {
        session.stop()
        onLeave()
    }

    fun closeKeyboard() {
        keyboardOpen = false
        draft = ""
        session.leaveTextInput()
    }

    fun sendDraft() {
        if (draft.isEmpty()) return
        session.text(draft)
        draft = ""
    }

    // Back never drops a running session on one stray press: it closes the IME or a sheet, then
    // returns from a window to the launcher, and only then asks before disconnecting.
    BackHandler {
        when {
            keyboardOpen -> closeKeyboard()
            actionsOpen -> actionsOpen = false
            moreOpen -> moreOpen = false
            statsVisible -> statsVisible = false
            mode == RemoteMode.REMOTE && launcherSupported -> {
                closeKeyboard()
                session.showLauncher()
            }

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

    LaunchedEffect(session) {
        // The launcher needs the control session before any Surface exists; start it now.
        session.start()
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

    LaunchedEffect(actionsOpen, menuSupported) {
        if (actionsOpen) {
            selectedMenu = null
            if (menuSupported) session.fetchMenuBar()
        }
    }

    val streaming = state as? RemoteSessionState.Streaming

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (mode != RemoteMode.REMOTE || keyboardOpen || actionsOpen || moreOpen) {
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
        // While the launcher is showing there is no video viewport, so report the safe content
        // area here. In the remote view the viewport above the bottom bar reports its own size.
        if (streaming == null || mode == RemoteMode.LAUNCHER) {
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .onSizeChanged { size ->
                        if (!keyboardOpen) {
                            session.resizeDisplay(
                                viewportOf(size.width, size.height, density.density),
                            )
                        }
                    },
            )
        }

        if (streaming != null && mode == RemoteMode.LAUNCHER) {
            LauncherScreen(
                hostName = hostName,
                isController = isController,
                controller = controller,
                snapshot = launcher,
                icons = icons,
                thumbnails = thumbnails,
                launching = launching,
                problem = launcherProblem,
                dockMenu = dockMenu,
                onOpenApp = session::openApp,
                onShowWindow = session::showWindow,
                onCloseWindow = session::closeWindow,
                onFetchDockMenu = session::fetchDockMenu,
                onPressDockMenuItem = session::pressDockMenuItem,
                onDismissDockMenu = session::dismissDockMenu,
                onRetry = {
                    if (launcher == null) session.fetchLauncher() else session.showLauncher()
                },
                onTakeControl = session::takeControl,
                onStats = { statsVisible = true },
                onDisconnect = { confirmLeave = true },
            )
        } else if (streaming != null && mode == RemoteMode.REMOTE) {
            Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .onSizeChanged { size ->
                            if (!keyboardOpen) {
                                session.resizeDisplay(
                                    viewportOf(size.width, size.height, density.density),
                                )
                            }
                        },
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
                    AndroidView(
                        factory = { ctx ->
                            SurfaceView(ctx).apply {
                                holder.addCallback(object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(holder: SurfaceHolder) {
                                        session.start(holder.surface)
                                    }

                                    override fun surfaceChanged(
                                        holder: SurfaceHolder,
                                        format: Int,
                                        width: Int,
                                        height: Int,
                                    ) = Unit

                                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                                        session.detachSurface(holder.surface)
                                    }
                                })
                            }
                        },
                        modifier = Modifier
                            .size(
                                width = with(density) { fit.width.toDp() },
                                height = with(density) { fit.height.toDp() },
                            )
                            .pointerInput(session) {
                                awaitEachGesture {
                                    val first = awaitFirstDown(requireUnconsumed = false)
                                    val size = this.size
                                    val width = size.width.toFloat().coerceAtLeast(1f)
                                    val height = size.height.toFloat().coerceAtLeast(1f)
                                    fun fx(p: Offset) = (p.x / width).toDouble()
                                    fun fy(p: Offset) = (p.y / height).toDouble()

                                    var acting = true
                                    var last = first.position
                                    var multi = false
                                    var multiMoved = false
                                    var scrollBegun = false
                                    var magnifyBegun = false
                                    var previousCentroid: Offset? = null
                                    session.pointer(fx(last), fy(last), BUTTON_LEFT)

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.isEmpty()) break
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
                                                            (pan.x / density.density).toDouble(),
                                                            (pan.y / density.density).toDouble(),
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
                                                        fx(centroid),
                                                        fy(centroid),
                                                        (zoom - 1f).toDouble(),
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
                                                session.pointer(
                                                    fx(change.position),
                                                    fy(change.position),
                                                    BUTTON_LEFT,
                                                )
                                                last = change.position
                                            }
                                            change.consume()
                                        } else {
                                            break
                                        }
                                    }

                                    if (scrollBegun) {
                                        session.scroll(
                                            fx(last), fy(last), 0.0, 0.0, ScrollGesturePhase.ENDED,
                                        )
                                    }
                                    if (magnifyBegun) {
                                        session.magnify(
                                            fx(last), fy(last), 0.0, MagnifyPhase.ENDED,
                                        )
                                    }
                                    if (acting) {
                                        session.pointer(fx(last), fy(last), 0)
                                        // A two-finger tap with no motion is a right click, as on a
                                        // trackpad.
                                        if (multi && !multiMoved) {
                                            session.pointer(fx(last), fy(last), BUTTON_RIGHT)
                                            session.pointer(fx(last), fy(last), 0)
                                        }
                                    }
                                }
                            },
                    )
                }

                if (!keyboardOpen) {
                    RemoteBottomBar(
                        title = activeWindow?.title ?: hostName,
                        subtitle = when {
                            activeWindow != null && activeWindow?.title != activeWindow?.appName ->
                                activeWindow?.appName

                            isController -> stringResource(R.string.operating)
                            else -> stringResource(R.string.watching)
                        },
                        icon = activeWindow?.appPath?.let { icons[it] },
                        onActions = { actionsOpen = true },
                        onMore = { moreOpen = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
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
                        .padding(bottom = if (keyboardOpen) 8.dp else 84.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }

            if (keyboardOpen) {
                ImeRow(
                    draft = draft,
                    onDraftChange = { draft = it },
                    onSend = ::sendDraft,
                    onClose = ::closeKeyboard,
                    textField = textField,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .imePadding()
                        .navigationBarsPadding()
                        .padding(8.dp),
                )
            }
        } else if (state is RemoteSessionState.Starting) {
            StartingOverlay(hostName = hostName)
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

        if (moreOpen) {
            MoreSheet(
                active = activeWindow,
                launcherSupported = launcherSupported,
                isController = isController,
                soundOn = soundOn,
                onDismiss = { moreOpen = false },
                onLauncher = { moreOpen = false; session.showLauncher() },
                onCloseWindow = { moreOpen = false; session.closeActiveWindow() },
                onKeyboard = { moreOpen = false; keyboardOpen = true },
                onSound = {
                    moreOpen = false
                    soundOn = !soundOn
                    session.setAudio(soundOn)
                },
                onStats = { moreOpen = false; statsVisible = true },
                onTakeControl = { moreOpen = false; session.takeControl() },
                onDisconnect = { moreOpen = false; confirmLeave = true },
            )
        }

        if (actionsOpen) {
            ActionsSheet(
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
                onDismiss = {
                    actionsOpen = false
                    selectedMenu = null
                    session.clearMenuFailure()
                },
            )
        }

        if (statsVisible) {
            StatsSheet(
                state = streaming,
                quality = quality,
                encodedSize = encodedSize,
                connected = connected,
                frames = session.framesRendered,
                framesPerSecond = framesPerSecond,
                onDismiss = { statsVisible = false },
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
    }
}

@Composable
private fun StartingOverlay(hostName: String) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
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

@Composable
private fun RemoteBottomBar(
    title: String,
    subtitle: String?,
    icon: ByteArray?,
    onActions: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppAvatar(icon = icon, name = title, size = 32.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                subtitle?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            TextButton(onClick = onActions) {
                Text(stringResource(R.string.launcher_actions))
            }
            IconButton(onClick = onMore) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.launcher_more),
                )
            }
        }
    }
}

@Composable
private fun ImeRow(
    draft: String,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onClose: () -> Unit,
    textField: FocusRequester,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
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
                onValueChange = onDraftChange,
                placeholder = { Text(stringResource(R.string.ime_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(textField),
            )
            IconButton(onClick = onSend, enabled = draft.isNotEmpty()) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(R.string.send),
                )
            }
            IconButton(onClick = onClose) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.close_keyboard),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreSheet(
    active: ActiveWindow?,
    launcherSupported: Boolean,
    isController: Boolean,
    soundOn: Boolean,
    onDismiss: () -> Unit,
    onLauncher: () -> Unit,
    onCloseWindow: () -> Unit,
    onKeyboard: () -> Unit,
    onSound: () -> Unit,
    onStats: () -> Unit,
    onTakeControl: () -> Unit,
    onDisconnect: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                text = stringResource(R.string.launcher_more),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            if (launcherSupported) {
                MoreItem(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    label = stringResource(R.string.launcher_back_to_launcher),
                    onClick = onLauncher,
                )
            }
            if (active != null) {
                MoreItem(
                    icon = Icons.Default.Close,
                    label = stringResource(R.string.launcher_close_window),
                    onClick = onCloseWindow,
                )
            }
            MoreItem(
                icon = Icons.Default.Keyboard,
                label = stringResource(R.string.remote_keyboard),
                onClick = onKeyboard,
            )
            MoreItem(
                icon = if (soundOn) {
                    Icons.AutoMirrored.Filled.VolumeUp
                } else {
                    Icons.AutoMirrored.Filled.VolumeOff
                },
                label = stringResource(if (soundOn) R.string.sound_on else R.string.sound_off),
                onClick = onSound,
            )
            MoreItem(
                icon = Icons.Default.Info,
                label = stringResource(R.string.stats_title),
                onClick = onStats,
            )
            if (!isController) {
                MoreItem(
                    icon = Icons.Default.TouchApp,
                    label = stringResource(R.string.take_control),
                    onClick = onTakeControl,
                )
            }
            MoreItem(
                icon = Icons.AutoMirrored.Filled.ExitToApp,
                label = stringResource(R.string.remote_disconnect),
                color = MaterialTheme.colorScheme.error,
                onClick = onDisconnect,
            )
        }
    }
}

@Composable
private fun MoreItem(
    icon: ImageVector,
    label: String,
    color: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(label, color = color) },
        leadingContent = { Icon(icon, contentDescription = null, tint = color) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActionsSheet(
    menuBar: MenuBarInfo?,
    menu: MenuInfo?,
    menuFailed: Boolean,
    menuSupported: Boolean,
    selected: Int?,
    onSelect: (Int) -> Unit,
    onBack: () -> Unit,
    onPress: (pid: Int, path: List<Int>) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selected != null) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                }
                Text(
                    text = menuBar?.titles?.getOrNull(selected ?: -1)
                        ?: stringResource(R.string.launcher_actions),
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
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                    TextButton(onClick = onRetry, modifier = Modifier.padding(horizontal = 12.dp)) {
                        Text(stringResource(R.string.retry))
                    }
                }

                selected == null -> {
                    if (!menuSupported) {
                        Text(
                            text = stringResource(R.string.launcher_no_menu),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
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
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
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
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatsSheet(
    state: RemoteSessionState.Streaming?,
    quality: StreamQuality?,
    encodedSize: DisplaySize?,
    connected: ConnectedHost,
    frames: Long,
    framesPerSecond: Long,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        StatsContent(
            state = state,
            quality = quality,
            encodedSize = encodedSize,
            connected = connected,
            frames = frames,
            framesPerSecond = framesPerSecond,
            modifier = Modifier.padding(24.dp),
        )
    }
}

@Composable
private fun StatsContent(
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
    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.stats_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))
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
