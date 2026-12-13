package app.pinnace.android.ui.navigation

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import app.pinnace.android.session.ConnectedHost
import app.pinnace.android.session.RemoteSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel

// Layer numbers used by the transition layer. They describe the visual hierarchy, not the array
// position, so replacing Connect with Remote still counts as moving one level deeper.
internal const val DepthRoot = 0
internal const val DepthChild = 1
internal const val DepthDetail = 2
internal const val DepthSession = 2
internal const val DepthLeaf = 3

/**
 * A live session prepared during [Route.Connect] and handed off to [Route.Remote] so starting the
 * session and preloading launcher assets finish before entering the remote view.
 */
@Stable
class ActiveRemoteSession(
    val connected: ConnectedHost,
    val session: RemoteSession,
    val launcherPrepared: Boolean,
    private val sessionScope: CoroutineScope,
) {
    fun close() {
        session.stop()
        sessionScope.cancel()
    }
}

/**
 * The single owner of the app back stack and of the live session that is not saveable.
 *
 * Navigation 3 keeps the keys; an [ActiveRemoteSession] holds Rust handles, a socket, and the
 * running [RemoteSession] coroutine tree, so it lives here for as long as the Remote entry is on
 * screen. [sessionFor] is snapshot state, and [releaseSession] is called when the Remote entry
 * leaves the composition, after the pop transition.
 */
@Stable
class PinnaceNavigator(
    val backStack: NavBackStack<NavKey>,
) {
    private val sessions = mutableStateMapOf<String, ActiveRemoteSession>()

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

    fun openDataUsage() {
        if (backStack.lastOrNull() !is Route.Settings) return
        backStack.add(Route.DataUsage)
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
     * Leaves the host editor for the device list once a host is saved. When opened from the Add
     * device flow (manual entry, discovered nearby host, or discovered tailnet host), the scan page
     * behind the form has nothing left to offer, so both leave the stack together instead of
     * revealing a stale scan on back.
     */
    fun finishEditingHost() {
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

    fun openDiscoveredTailnetHost(profileId: String, isPaired: Boolean, hostName: String = "") {
        if (backStack.lastOrNull() !is Route.AddDevice) return
        if (isPaired) {
            backStack.add(Route.EditHost(profileId))
        } else {
            backStack[backStack.lastIndex] = Route.Connect(profileId, hostName)
        }
    }

    fun connect(profileId: String, hostName: String = "") {
        if (backStack.lastOrNull() !is Route.Devices) return
        backStack.add(Route.Connect(profileId, hostName))
    }

    fun goBack() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    /**
     * The Connect entry is transient: replace it, so system back from the session returns to the
     * device list instead of reconnecting. A late session ready after the person left is closed
     * cleanly rather than leaking a session.
     */
    fun onSessionReady(active: ActiveRemoteSession) {
        if (backStack.lastOrNull() !is Route.Connect) {
            active.session.endQuietly()
            active.close()
            return
        }
        val profileId = active.connected.profileId
        val previous = sessions.put(profileId, active)
        if (previous != null && previous !== active) {
            previous.close()
        }
        backStack[backStack.lastIndex] = Route.Remote(profileId)
    }

    fun sessionFor(profileId: String): ActiveRemoteSession? = sessions[profileId]

    /** Removes and closes only the session instance that the disposed entry owned. */
    fun releaseSession(profileId: String, active: ActiveRemoteSession) {
        if (sessions[profileId] === active) {
            sessions.remove(profileId)
        }
        active.close()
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
