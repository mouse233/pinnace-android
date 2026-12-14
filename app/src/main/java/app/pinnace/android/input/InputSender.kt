package app.pinnace.android.input

import app.pinnace.core.ffi.Channel
import app.pinnace.core.ffi.ConnectionInterface
import app.pinnace.core.ffi.ControlRequest
import app.pinnace.core.ffi.Frame
import app.pinnace.core.ffi.InputEvent
import app.pinnace.core.ffi.MagnifyPhase
import app.pinnace.core.ffi.ScrollGesturePhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel as EventChannel
import kotlinx.coroutines.launch

/**
 * Sends pointer, scroll, magnify and key events on the input channel, and text on control. Events
 * queue on one background coroutine. The core decides whether a pointer move or a scroll's
 * `changed` goes in a QUIC datagram or on the control stream.
 *
 * A scroll's [scroll] takes each event's own distance; what goes out is the distance since the
 * scroll began, as [ScrollTravel] keeps it.
 *
 * While another session operates the host the protocol ignores these; [enabled] mirrors whether this
 * session is the controller, so the UI can also show the truth.
 */
class InputSender(
    private val connection: ConnectionInterface,
    scope: CoroutineScope,
) {

    private val lock = Any()
    private val pending = PendingInput()
    private val travel = ScrollTravel()
    private val wake = EventChannel<Unit>(EventChannel.CONFLATED)
    private var open = true
    private val job: Job = scope.launch(Dispatchers.Default) {
        try {
            for (signal in wake) {
                while (true) {
                    val item = synchronized(lock) { pending.poll() } ?: break
                    val frame = when (item) {
                        is OutgoingInput.Event -> Frame(Channel.INPUT, item.event.encode())
                        is OutgoingInput.Control -> Frame(Channel.CONTROL, item.request.encode())
                    }
                    connection.send(frame)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A disconnected sender belongs to the old session. Reconnect creates a new one.
        } finally {
            clear()
        }
    }

    @Volatile
    var enabled: Boolean = true

    fun pointer(x: Double, y: Double, buttons: Int) = event(
        InputEvent.Pointer(x.fraction(), y.fraction(), buttons.toUByte()),
    )

    /** [dx] and [dy] are this event's own distance, in fractions of the displayed area. */
    fun scroll(x: Double, y: Double, dx: Double, dy: Double, phase: ScrollGesturePhase) {
        synchronized(lock) {
            // Nothing goes out while this session does not operate the host, so the running total
            // does not move either.
            if (!enabled || !open) return
            val (travelX, travelY) = travel.sinceBegan(dx, dy, phase)
            pending.add(
                OutgoingInput.Event(
                    InputEvent.Scroll(x.fraction(), y.fraction(), travelX, travelY, phase),
                ),
            )
        }
        wake.trySend(Unit)
    }

    fun magnify(x: Double, y: Double, amount: Double, phase: MagnifyPhase) = event(
        InputEvent.Magnify(x.fraction(), y.fraction(), amount, phase),
    )

    fun key(keysym: UInt, down: Boolean) = event(InputEvent.Key(keysym, down))

    /** Types [text] as if it were typed on the host's keyboard; used for IME commits. */
    fun text(text: String) {
        if (text.isEmpty() || !enabled) return
        offer(OutgoingInput.Control(ControlRequest.Text(text)))
    }

    fun leaveTextInput() {
        offer(OutgoingInput.Control(ControlRequest.LeaveTextInput))
    }

    fun close() {
        clear()
        job.cancel()
    }

    private fun clear() {
        synchronized(lock) {
            open = false
            pending.clear()
        }
        wake.close()
    }

    private fun event(event: InputEvent) {
        if (!enabled) return
        offer(OutgoingInput.Event(event))
    }

    private fun offer(item: OutgoingInput) {
        synchronized(lock) {
            if (!open) return
            pending.add(item)
        }
        wake.trySend(Unit)
    }

    private fun Double.fraction(): Double = coerceIn(0.0, 1.0)
}
