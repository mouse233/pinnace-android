package app.pinnace.android.input

import app.pinnace.core.ffi.ControlRequest
import app.pinnace.core.ffi.InputEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingInputTest {
    @Test
    fun keepsTheLatestMotionAndPreservesTheButtonTransitions() {
        val pending = PendingInput()
        val first = pointer(0.1, 0u)
        val down = pointer(0.4, 1u)
        val lastDrag = pointer(0.6, 1u)
        val up = pointer(0.7, 0u)

        listOf(first, pointer(0.2, 0u), pointer(0.3, 0u), down, pointer(0.5, 1u), lastDrag, up)
            .forEach(pending::add)

        assertEquals(listOf(first, pointer(0.3, 0u), down, lastDrag, up), drain(pending))
        assertNull(pending.poll())
    }

    @Test
    fun neverCoalescesMotionAcrossAnotherEvent() {
        val pending = PendingInput()
        pending.add(pointer(0.0, 0u))
        pending.poll()
        val key = OutgoingInput.Event(InputEvent.Key(0x61u, true))
        val text = OutgoingInput.Control(ControlRequest.Text("a"))
        val beforeKey = pointer(0.1, 0u)
        val beforeText = pointer(0.2, 0u)
        val afterText = pointer(0.4, 0u)

        listOf(beforeKey, key, beforeText, text, pointer(0.3, 0u), afterText).forEach(pending::add)

        assertEquals(listOf(beforeKey, key, beforeText, text, afterText), drain(pending))
    }

    private fun pointer(x: Double, buttons: UByte) =
        OutgoingInput.Event(InputEvent.Pointer(x, 0.0, buttons))

    private fun drain(pending: PendingInput): List<OutgoingInput> =
        generateSequence(pending::poll).toList()
}
