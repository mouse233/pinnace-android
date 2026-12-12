package app.pinnace.android.connection

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

/**
 * Keeps the active network's metering verdict available without a binder round trip on every media
 * frame. It uses the same `NET_CAPABILITY_NOT_METERED` rule as [isMeteredNetwork], so a Wi-Fi
 * network the system marks as metered is counted as metered, and a hotspot is not assumed to be
 * either.
 */
class MeteredNetworkMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(ConnectivityManager::class.java)

    @Volatile
    private var metered = isMeteredNetwork(appContext)

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            metered = !networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        }

        override fun onAvailable(network: Network) {
            // The capabilities callback carries the authoritative answer, but refresh now so a new
            // default network never inherits the previous one's verdict for a few frames.
            metered = isMeteredNetwork(appContext)
        }

        override fun onLost(network: Network) {
            // With no default network, marker traffic cannot flow; treat the next sample as metered
            // for the same conservative reason as isMeteredNetwork.
            metered = true
        }
    }

    init {
        try {
            manager?.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
            // Without the callback the initial verdict still works; it just goes stale on a switch.
        }
    }

    /** Whether the active network is metered at this moment. */
    val isMetered: Boolean get() = metered
}
