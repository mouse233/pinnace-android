package app.pinnace.android.ui.navigation

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import app.pinnace.android.session.ConnectedHost

// Layer numbers used by the transition layer. They describe the visual hierarchy, not the array
// position, so replacing Connect with Remote still counts as moving one level deeper.
internal const val DepthRoot = 0
internal const val DepthChild = 1
internal const val DepthDetail = 2
internal const val DepthSession = 2

/**
 * The single owner of the app back stack and of the live session that is not saveable.
 *
 * Navigation 3 keeps the keys; a `ConnectedHost` holds Rust handles and a socket, so it lives here
 * for exactly as long as the Remote entry is on screen. [hostFor] is snapshot state, and
 * [releaseHost] is called when the Remote entry leaves the composition, after the pop transition.
 */
@Stable
class PinnaceNavigator(
    val backStack: NavBackStack<NavKey>,
) {
    private val hosts = mutableStateMapOf<String, ConnectedHost>()

    fun openSettings() {
        // Only the device list offers these actions. Rejecting taps from a screen that is already
        // leaving keeps a fast double tap from stacking a second destination mid-transition.
        if (backStack.lastOrNull() !is Route.Devices) return
        backStack.add(Route.Settings)
    }

    fun openLegalDocument(kind: LegalDocumentKind) {
        if (backStack.lastOrNull() !is Route.Settings) return
        backStack.add(Route.LegalDocument(kind))
    }

    fun openDiagnostics() {
        if (backStack.lastOrNull() !is Route.Settings) return
        backStack.add(Route.Diagnostics)
    }

    fun openWireGuard() {
        if (backStack.lastOrNull() !is Route.Settings) return
        backStack.add(Route.WireGuardTunnels)
    }

    fun openTailscale() {
        if (backStack.lastOrNull() !is Route.Settings) return
        backStack.add(Route.TailscaleSettings)
    }

    fun openCloudflare() {
        if (backStack.lastOrNull() !is Route.Settings) return
        backStack.add(Route.CloudflareSettings)
    }

    fun editWireGuardTunnel(tunnelId: String?) {
        if (backStack.lastOrNull() !is Route.WireGuardTunnels) return
        backStack.add(Route.WireGuardEdit(tunnelId))
    }

    fun editHost(profileId: String?) {
        if (backStack.lastOrNull() !is Route.Devices) return
        backStack.add(Route.EditHost(profileId))
    }

    /** Opens the unified Add device page from the device list's FAB. */
    fun addDevice() {
        if (backStack.lastOrNull() !is Route.Devices) return
        backStack.add(Route.AddDevice)
    }

    /** Adds the manual form on top of Add device, keeping discovery behind it. */
    fun addHostManually() {
        if (backStack.lastOrNull() !is Route.AddDevice) return
        backStack.add(Route.EditHost())
    }

    /**
     * Leaves the manual form for the device list once its new profile is saved. The scan page
     * behind the form has nothing left to offer at that point, so both leave the stack together
     * instead of revealing a stale scan on back.
     */
    fun finishAddingManually() {
        if (backStack.lastOrNull() !is Route.EditHost) return
        while (backStack.size > 1 && backStack.lastOrNull() !is Route.Devices) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    /** Opens the host editor prefilled with a discovered host's name and address. */
    fun configureDiscovered(name: String, host: String, port: Int) {
        if (backStack.lastOrNull() !is Route.AddDevice) return
        backStack.add(
            Route.EditHost(draftName = name, draftHost = host, draftPort = port),
        )
    }

    fun openDiscoveredTailnetHost(profileId: String, isPaired: Boolean) {
        if (backStack.lastOrNull() !is Route.AddDevice) return
        if (isPaired) {
            backStack.add(Route.EditHost(profileId))
        } else {
            backStack[backStack.lastIndex] = Route.Connect(profileId)
        }
    }

    fun connect(profileId: String) {
        if (backStack.lastOrNull() !is Route.Devices) return
        backStack.add(Route.Connect(profileId))
    }

    fun goBack() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    /**
     * The Connect entry is transient: replace it, so system back from the session returns to the
     * device list instead of reconnecting. A late admission after the person left is closed rather
     * than leaking a session.
     */
    fun onAdmitted(host: ConnectedHost) {
        if (backStack.lastOrNull() !is Route.Connect) {
            host.close()
            return
        }
        hosts[host.profileId] = host
        backStack[backStack.lastIndex] = Route.Remote(host.profileId)
    }

    fun hostFor(profileId: String): ConnectedHost? = hosts[profileId]

    /** Removes only the session instance that the disposed entry owned. */
    fun releaseHost(profileId: String, host: ConnectedHost) {
        if (hosts[profileId] === host) hosts.remove(profileId)
    }

    /**
     * A process can be restored with a Remote key but no live session. The session cannot survive
     * process death, so fall back to the device list instead of rendering a blank destination.
     */
    fun discardRestoredRemote() {
        while (backStack.size > 1 && backStack.lastOrNull() is Route.Remote) {
            backStack.removeAt(backStack.lastIndex)
        }
    }
}
