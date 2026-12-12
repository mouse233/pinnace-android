package app.pinnace.android.ui.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import org.junit.Assert.assertEquals
import org.junit.Test

class PinnaceNavigatorTest {

    private fun newNavigator(): PinnaceNavigator =
        PinnaceNavigator(NavBackStack<NavKey>(Route.Devices))

    @Test
    fun `saving a discovered nearby host returns to device list instead of scan page`() {
        val navigator = newNavigator()

        navigator.addDevice()
        navigator.configureDiscovered(name = "Studio Mac", host = "192.168.1.42", port = 7979)
        assertEquals(
            listOf(
                Route.Devices,
                Route.AddDevice,
                Route.EditHost(draftName = "Studio Mac", draftHost = "192.168.1.42", draftPort = 7979),
            ),
            navigator.backStack.toList(),
        )

        navigator.finishEditingHost()

        assertEquals(listOf<NavKey>(Route.Devices), navigator.backStack.toList())
    }

    @Test
    fun `saving a manual host returns to device list instead of scan page`() {
        val navigator = newNavigator()

        navigator.addDevice()
        navigator.addHostManually()
        navigator.finishEditingHost()

        assertEquals(listOf<NavKey>(Route.Devices), navigator.backStack.toList())
    }

    @Test
    fun `saving a paired tailnet host opened from add device returns to device list`() {
        val navigator = newNavigator()

        navigator.addDevice()
        navigator.openDiscoveredTailnetHost(profileId = "host-1", isPaired = true, hostName = "Mac mini")
        navigator.finishEditingHost()

        assertEquals(listOf<NavKey>(Route.Devices), navigator.backStack.toList())
    }

    @Test
    fun `saving an existing host edited from device list returns to device list`() {
        val navigator = newNavigator()

        navigator.editHost("host-1")
        navigator.finishEditingHost()

        assertEquals(listOf<NavKey>(Route.Devices), navigator.backStack.toList())
    }

    @Test
    fun `data usage opens only from settings`() {
        val navigator = newNavigator()

        navigator.openDataUsage()
        assertEquals(listOf<NavKey>(Route.Devices), navigator.backStack.toList())

        navigator.openSettings()
        navigator.openDataUsage()
        assertEquals(
            listOf<NavKey>(Route.Devices, Route.Settings, Route.DataUsage),
            navigator.backStack.toList(),
        )
    }

    @Test
    fun `backing out of discovered host editor without saving returns to add device scan page`() {
        val navigator = newNavigator()

        navigator.addDevice()
        navigator.configureDiscovered(name = "Studio Mac", host = "192.168.1.42", port = 7979)
        navigator.goBack()

        assertEquals(listOf<NavKey>(Route.Devices, Route.AddDevice), navigator.backStack.toList())
    }
}
