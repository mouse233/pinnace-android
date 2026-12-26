package app.pinnace.android.ui.devices

import app.pinnace.android.connection.HostReachability
import app.pinnace.android.data.HostProfile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DevicesStatusViewModelTest {

    private val online = HostReachability.Online(12L, null, "LAN")
    private val timedOut = HostReachability.TimedOut(2_000)

    @Test
    fun `cold Tailnet results appear before a slow peer and queued hosts get a full budget`() = runTest {
        val model = DevicesStatusViewModel()
        val hosts = (1..6).map { HostProfile(id = "$it", name = "mac", tailnetIp = "100.64.0.$it") }
        val restored = CompletableDeferred<Boolean>()
        var active = 0
        var peak = 0
        val round = launch {
            model.probeHosts(hosts, false, { restored.await() }) { host ->
                active++
                peak = maxOf(peak, active)
                try {
                    delay(if (host.id == "1") 1 else 14_000)
                    online
                } finally {
                    active--
                }
            }
        }
        restored.complete(true)
        delay(2)
        assertEquals(online, model.statuses["1"])
        assertEquals(HostReachability.Checking, model.statuses["2"])
        round.join()
        assertEquals(4, peak)
        assertEquals(6, model.statuses.values.count { it == online })
    }

    @Test
    fun `a timed out peer only clears its own result`() = runTest {
        val model = DevicesStatusViewModel()
        val hosts = listOf("mac", "studio").map { HostProfile(id = it, name = it, hostKey = it) }
        model.probeHosts(hosts, false, { true }) {
            if (it.id == "mac") delay(16_000)
            online
        }
        assertEquals(HostReachability.Unknown, model.statuses["mac"])
        assertEquals(online, model.statuses["studio"])
    }

    @Test
    fun `returning to the list keeps the previous result instead of checking again`() {
        val model = DevicesStatusViewModel()
        model.beginProbe(setOf("mac"), setOf("mac"))
        assertEquals(HostReachability.Checking, model.statuses["mac"])
        model.publish("mac", online)
        assertEquals(online, model.statuses["mac"])

        // A new foreground visit starts another round while the old result is still on screen.
        model.beginProbe(setOf("mac"), setOf("mac"))
        assertEquals(online, model.statuses["mac"])
    }

    @Test
    fun `a newly added host starts checking while known hosts keep their result`() {
        val model = DevicesStatusViewModel()
        model.publish("mac", online)

        model.beginProbe(setOf("mac", "studio"), setOf("mac", "studio"))

        assertEquals(online, model.statuses["mac"])
        assertEquals(HostReachability.Checking, model.statuses["studio"])
    }

    @Test
    fun `a host that cannot be probed now is no longer online`() {
        val model = DevicesStatusViewModel()
        model.publish("mac", online)

        model.beginProbe(setOf("mac"), emptySet())

        assertEquals(HostReachability.Unknown, model.statuses["mac"])
    }

    @Test
    fun `hosts removed from the list and hosts without a result are not left online`() {
        val model = DevicesStatusViewModel()
        model.publish("mac", online)
        model.publish("studio", online)

        model.beginProbe(setOf("mac"), setOf("mac"))
        assertEquals(setOf("mac"), model.statuses.keys)

        model.publish("mac", HostReachability.Unknown)
        assertEquals(HostReachability.Unknown, model.statuses["mac"])
    }

    @Test
    fun `a host that ended unknown starts checking again`() {
        val model = DevicesStatusViewModel()
        model.publish("mac", HostReachability.Unknown)
        assertEquals(HostReachability.Unknown, model.statuses["mac"])

        model.beginProbe(setOf("mac"), setOf("mac"))

        assertEquals(HostReachability.Checking, model.statuses["mac"])
    }

    @Test
    fun `later results replace earlier ones`() {
        val model = DevicesStatusViewModel()
        model.publish("mac", online)

        model.publish("mac", timedOut)

        assertEquals(timedOut, model.statuses["mac"])
    }
}
