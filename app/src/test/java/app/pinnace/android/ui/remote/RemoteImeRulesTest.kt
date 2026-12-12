package app.pinnace.android.ui.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteImeRulesTest {

    @Test
    fun `committed length sends entire buffer when not composing`() {
        assertEquals(2, RemoteImeRules.committedLength(length = 2, composingStart = -1, composingEnd = -1))
        assertEquals(0, RemoteImeRules.committedLength(length = 0, composingStart = -1, composingEnd = -1))
    }

    @Test
    fun `committed length holds active composing text until space or selection`() {
        assertEquals(0, RemoteImeRules.committedLength(length = 5, composingStart = 0, composingEnd = 5))
    }

    @Test
    fun `committed length flushes committed prefix before new composing span`() {
        assertEquals(2, RemoteImeRules.committedLength(length = 5, composingStart = 2, composingEnd = 5))
    }

    @Test
    fun `backward delete with empty buffer forwards all taps to host`() {
        assertEquals(
            RemoteImeRules.DeleteSplit(inBuffer = 0, toHost = 1),
            RemoteImeRules.splitBackwardDelete(beforeLength = 1, bufferAvailable = 0),
        )
    }

    @Test
    fun `backward delete consumes local composing buffer before sending backspace to host`() {
        assertEquals(
            RemoteImeRules.DeleteSplit(inBuffer = 2, toHost = 0),
            RemoteImeRules.splitBackwardDelete(beforeLength = 2, bufferAvailable = 3),
        )
        assertEquals(
            RemoteImeRules.DeleteSplit(inBuffer = 2, toHost = 1),
            RemoteImeRules.splitBackwardDelete(beforeLength = 3, bufferAvailable = 2),
        )
    }
}
