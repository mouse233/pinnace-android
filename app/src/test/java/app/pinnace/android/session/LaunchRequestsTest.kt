package app.pinnace.android.session

import app.pinnace.core.ffi.ControlRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchRequestsTest {
    @Test
    fun drainsTheCancelledReplyBeforeSendingTheLatestSelection() {
        val requests = LaunchRequests()
        val first = LaunchRequests.Command(1, ControlRequest.OpenApp("/Applications/One.app"))
        val second = LaunchRequests.Command(2, ControlRequest.ShowWindow(2u))
        val latest = LaunchRequests.Command(3, ControlRequest.ShowWindow(3u))

        requests.queue(first)
        assertEquals(first, requests.takeNext())
        requests.queue(second)
        requests.cancelQueued()
        requests.queue(latest)

        assertNull(requests.takeNext())
        assertEquals(first, requests.finish())
        assertEquals(latest, requests.takeNext())
        assertFalse(requests.failSend(first))
        assertEquals(latest, requests.finish())
        assertNull(requests.takeNext())
    }

    @Test
    fun anExpiredReplyKeepsItsSlotUntilTheOldConnectionIsRetired() {
        val requests = LaunchRequests()
        val missing = LaunchRequests.Command(1, ControlRequest.ShowWindow(1u))
        val retry = LaunchRequests.Command(2, ControlRequest.ShowWindow(2u))

        requests.queue(missing)
        assertEquals(missing, requests.takeNext())
        requests.cancelQueued()
        assertTrue(requests.expireReply(missing))
        assertTrue(requests.replyExpired)
        requests.queue(retry)
        assertNull(requests.takeNext())

        requests.reset()
        assertFalse(requests.replyExpired)
        requests.queue(retry)
        assertEquals(retry, requests.takeNext())
        assertFalse(requests.expireReply(missing))
        assertFalse(requests.replyExpired)
    }

    @Test
    fun aLateReplyCanDrainAnExpiredSlotBeforeTheNextLaunch() {
        val requests = LaunchRequests()
        val cancelled = LaunchRequests.Command(1, ControlRequest.ShowWindow(1u))
        requests.queue(cancelled)
        requests.takeNext()
        requests.cancelQueued()
        assertTrue(requests.expireReply(cancelled))

        assertEquals(cancelled, requests.finish())
        assertFalse(requests.replyExpired)
    }

    @Test
    fun reconnectDropsCommandsFromThePreviousConnection() {
        val requests = LaunchRequests()
        requests.queue(LaunchRequests.Command(1, ControlRequest.ShowWindow(1u)))
        requests.takeNext()
        requests.queue(LaunchRequests.Command(2, ControlRequest.ShowWindow(2u)))

        requests.reset()

        assertNull(requests.finish())
        assertNull(requests.takeNext())
    }
}
