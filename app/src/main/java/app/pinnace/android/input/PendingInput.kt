package app.pinnace.android.input

import app.pinnace.core.ffi.ControlRequest
import app.pinnace.core.ffi.InputEvent

internal sealed interface OutgoingInput {
    data class Event(val event: InputEvent) : OutgoingInput
    data class Control(val request: ControlRequest) : OutgoingInput
}

/** Preserves transitions and ordering while replacing a run of queued pointer moves. */
internal class PendingInput {
    private class Entry(val item: OutgoingInput, val isMove: Boolean)

    private val entries = ArrayDeque<Entry>()
    private var lastButtons: UByte? = null

    fun add(item: OutgoingInput) {
        val pointer = (item as? OutgoingInput.Event)?.event as? InputEvent.Pointer
        val isMove = pointer != null && pointer.buttons == lastButtons
        if (pointer != null) lastButtons = pointer.buttons
        if (isMove && entries.lastOrNull()?.isMove == true) entries.removeLast()
        entries.addLast(Entry(item, isMove))
    }

    fun poll(): OutgoingInput? = entries.removeFirstOrNull()?.item

    fun clear() {
        entries.clear()
        lastButtons = null
    }
}
