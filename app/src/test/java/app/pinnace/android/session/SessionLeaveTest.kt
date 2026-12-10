package app.pinnace.android.session

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionLeaveTest {

    @Test
    fun sendsLeaveBeforeClosingConnection() = runTest {
        val events = mutableListOf<String>()

        sendLeaveAndClose(
            sendLeave = { events += "send" },
            close = { events += "close" },
            timeoutMs = 250L,
            drainMs = 10L,
        )

        assertEquals(listOf("send", "close"), events)
    }

    @Test
    fun stillClosesConnectionWhenSendFails() = runTest {
        val events = mutableListOf<String>()

        sendLeaveAndClose(
            sendLeave = {
                events += "send_attempt"
                throw IllegalStateException("broken pipe")
            },
            close = { events += "close" },
            timeoutMs = 250L,
            drainMs = 10L,
        )

        assertEquals(listOf("send_attempt", "close"), events)
    }

    @Test
    fun closesConnectionWhenSendTimesOut() = runTest {
        var closed = false

        sendLeaveAndClose(
            sendLeave = { awaitCancellation() },
            close = { closed = true },
            timeoutMs = 50L,
            drainMs = 10L,
        )

        assertTrue(closed)
    }
}
