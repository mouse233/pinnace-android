package app.pinnace.android.input

import app.pinnace.core.ffi.Channel
import app.pinnace.core.ffi.Connection
import app.pinnace.core.ffi.ControlRequest
import app.pinnace.core.ffi.Frame
import app.pinnace.core.ffi.InputEvent
import app.pinnace.core.ffi.MagnifyPhase
import app.pinnace.core.ffi.ScrollGesturePhase
import app.pinnace.core.ffi.encodeInput
import app.pinnace.core.ffi.encodeRequest
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel as EventChannel
import kotlinx.coroutines.launch

/**
 * Sends pointer, scroll, magnify and key events on the input channel, and text on control. Events
 * queue on one coroutine so callers never block the UI; the core decides whether a pointer move is
 * a QUIC datagram or goes on the control stream.
 *
 * While another session operates the host the protocol ignores these; [enabled] mirrors whether this
 * session is the controller, so the UI can also show the truth.
 */
class InputSender(
    private val connection: Connection,
    scope: CoroutineScope,
) {

    private sealed interface Outgoing {
        data class Event(val payload: ByteArray) : Outgoing
        data class Control(val request: ControlRequest) : Outgoing
    }

    private val queue = EventChannel<Outgoing>(EventChannel.UNLIMITED)
    private val open = AtomicBoolean(true)
    private val job: Job = scope.launch {
        for (item in queue) {
            val frame = when (item) {
                is Outgoing.Event -> Frame(Channel.INPUT, item.payload)
                is Outgoing.Control -> Frame(Channel.CONTROL, encodeRequest(item.request))
            }
            try {
                connection.send(frame)
            } catch (_: Exception) {
                return@launch
            }
        }
    }

    @Volatile
    var enabled: Boolean = true

    fun pointer(x: Double, y: Double, buttons: Int) = event(
        InputEvent.Pointer(x.fraction(), y.fraction(), buttons.toUByte()),
    )

    fun scroll(x: Double, y: Double, dx: Double, dy: Double, phase: ScrollGesturePhase) = event(
        InputEvent.Scroll(x.fraction(), y.fraction(), dx, dy, phase),
    )

    fun magnify(x: Double, y: Double, amount: Double, phase: MagnifyPhase) = event(
        InputEvent.Magnify(x.fraction(), y.fraction(), amount, phase),
    )

    fun key(keysym: UInt, down: Boolean) = event(InputEvent.Key(keysym, down))

    /** Types [text] as if it were typed on the host's keyboard; used for IME commits. */
    fun text(text: String) {
        if (text.isEmpty() || !enabled) return
        offer(Outgoing.Control(ControlRequest.Text(text)))
    }

    fun leaveTextInput() {
        offer(Outgoing.Control(ControlRequest.LeaveTextInput))
    }

    fun close() {
        open.set(false)
        queue.close()
        job.cancel()
    }

    private fun event(payload: InputEvent) {
        if (!enabled) return
        offer(Outgoing.Event(encodeInput(payload)))
    }

    private fun offer(item: Outgoing) {
        if (!open.get()) return
        queue.trySend(item)
    }

    private fun Double.fraction(): Double = coerceIn(0.0, 1.0)
}
