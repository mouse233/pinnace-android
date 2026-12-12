package app.pinnace.android.ui.devices

import app.pinnace.android.connection.HostReachability
import org.junit.Assert.assertEquals
import org.junit.Test

class DevicesStatusViewModelTest {

    private val online = HostReachability.Online(12L, null, "LAN")
    private val timedOut = HostReachability.TimedOut(2_000)

    @Test
    fun `returning to the list keeps the previous result instead of checking again`() {
        val model = DevicesStatusViewModel()
        model.beginProbe(setOf("mac"), setOf("mac"))
        assertEquals(HostReachability.Checking, model.statuses["mac"])
        model.publish(setOf("mac"), mapOf("mac" to online))
        assertEquals(online, model.statuses["mac"])

        // A new foreground visit starts another round while the old result is still on screen.
        model.beginProbe(setOf("mac"), setOf("mac"))
        assertEquals(online, model.statuses["mac"])
    }

    @Test
    fun `a newly added host starts checking while known hosts keep their result`() {
        val model = DevicesStatusViewModel()
        model.publish(setOf("mac"), mapOf("mac" to online))

        model.beginProbe(setOf("mac", "studio"), setOf("mac", "studio"))

        assertEquals(online, model.statuses["mac"])
        assertEquals(HostReachability.Checking, model.statuses["studio"])
    }

    @Test
    fun `a host that cannot be probed now is no longer online`() {
        val model = DevicesStatusViewModel()
        model.publish(setOf("mac"), mapOf("mac" to online))

        model.beginProbe(setOf("mac"), emptySet())

        assertEquals(HostReachability.Unknown, model.statuses["mac"])
    }

    @Test
    fun `hosts removed from the list and hosts without a result are not left online`() {
        val model = DevicesStatusViewModel()
        model.publish(setOf("mac", "studio"), mapOf("mac" to online, "studio" to online))

        model.beginProbe(setOf("mac"), setOf("mac"))
        assertEquals(setOf("mac"), model.statuses.keys)

        model.publish(setOf("mac"), emptyMap())
        assertEquals(HostReachability.Unknown, model.statuses["mac"])
    }

    @Test
    fun `a host that ended unknown starts checking again`() {
        val model = DevicesStatusViewModel()
        model.publish(setOf("mac"), emptyMap())
        assertEquals(HostReachability.Unknown, model.statuses["mac"])

        model.beginProbe(setOf("mac"), setOf("mac"))

        assertEquals(HostReachability.Checking, model.statuses["mac"])
    }

    @Test
    fun `later results replace earlier ones`() {
        val model = DevicesStatusViewModel()
        model.publish(setOf("mac"), mapOf("mac" to online))

        model.publish(setOf("mac"), mapOf("mac" to timedOut))

        assertEquals(timedOut, model.statuses["mac"])
    }
}
