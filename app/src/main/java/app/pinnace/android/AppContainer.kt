package app.pinnace.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import app.pinnace.android.connection.HostProbe
import app.pinnace.android.connection.LocalNetworkPermission
import app.pinnace.android.connection.NearbyDiscovery
import app.pinnace.android.connection.SavedRouteProvider
import app.pinnace.android.data.CredentialStore
import app.pinnace.android.data.DataUsageRecorder
import app.pinnace.android.data.DataUsageRepository
import app.pinnace.android.data.HostRepository
import app.pinnace.android.data.IdentityStorage
import app.pinnace.android.data.LauncherIconCache
import app.pinnace.android.data.PreviewCache
import app.pinnace.android.data.SettingsRepository
import app.pinnace.android.data.WireGuardConfigStore
import app.pinnace.android.data.WireGuardRepository
import app.pinnace.android.remote.CloudflareManager
import app.pinnace.android.remote.TailnetManager
import app.pinnace.android.session.HostConnector
import app.pinnace.wireguard.WireGuardTunnelManager
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Process-wide dependencies; there is no DI framework for an app of this size. */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val hosts = HostRepository(context)
    val settings = SettingsRepository(context)
    val identity = IdentityStorage(context)
    val previews = PreviewCache()
    // App icons are reusable UI resources, unlike host previews, so they survive a process death.
    val launcherIcons = LauncherIconCache(File(appContext.filesDir, "launcher-icons"))
    val credentials = CredentialStore(context)
    val dataUsage = DataUsageRepository(appContext)
    val dataUsageRecorder = DataUsageRecorder(appContext, dataUsage, scope)
    val wireGuardSecrets = WireGuardConfigStore(context)
    val wireGuard = WireGuardRepository(context, wireGuardSecrets)
    val tunnels = WireGuardTunnelManager()
    val tailnet = TailnetManager(appContext)
    val cloudflare = CloudflareManager(
        appContext,
        identity,
        BuildConfig.PINNACE_CLOUDFLARE_CLIENT_ID,
    )
    private val routes = SavedRouteProvider(tunnels, wireGuard, tailnet, cloudflare) {
        LocalNetworkPermission.isGranted(appContext)
    }
    val connector = HostConnector(
        identityStorage = identity,
        hosts = hosts,
        dataUsage = dataUsageRecorder,
        routeProvider = routes,
    )
    val probe = HostProbe(
        identityStorage = identity,
        routeProvider = routes,
        tailnet = tailnet,
        cloudflare = cloudflare,
        tunnels = tunnels,
        wireGuardRepository = wireGuard,
    )
    val nearby = NearbyDiscovery(context)

    init {
        watchNetworkChanges()
    }

    /**
     * Wi-Fi to cellular changes which interface the WireGuard device's UDP socket
     * should use. Rebind every running tunnel; the Rust core re-races its own
     * paths separately when a session notices the same change. The callback is
     * registered once with the process and needs only ACCESS_NETWORK_STATE.
     */
    private fun watchNetworkChanges() {
        val manager = appContext.getSystemService(ConnectivityManager::class.java) ?: return
        var pending: Job? = null
        val callback = object : ConnectivityManager.NetworkCallback() {
            private fun changed() {
                pending?.cancel()
                pending = scope.launch {
                    delay(NETWORK_CHANGE_DEBOUNCE_MS)
                    tunnels.refreshAll()
                }
            }

            override fun onAvailable(network: Network) = changed()

            override fun onLost(network: Network) = changed()
        }
        try {
            manager.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
            // Without the callback a tunnel still fails visibly through its next send.
        }
    }

    private companion object {
        const val NETWORK_CHANGE_DEBOUNCE_MS = 1_000L
    }
}
