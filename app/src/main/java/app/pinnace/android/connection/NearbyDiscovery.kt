package app.pinnace.android.connection

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Finds hosts that advertise `_pinnace._tcp` while their pairing window is open (protocol v1,
 * section 10). The TXT `key` is a hint, never a reason to trust the host: pairing still decides.
 *
 * Discovery runs only while the returned flow is collected, so closing the sheet stops it.
 */
class NearbyDiscovery(context: Context) {

    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager

    data class Found(
        val serviceName: String,
        val name: String,
        val host: String,
        val port: Int,
        val keyHint: String?,
    )

    /**
     * [onStartFailed] fires when the system refuses to start discovery, so a caller can tell a
     * failed scan apart from a network where nothing is advertising. Collecting the flow is what
     * keeps discovery running; cancelling collection stops it.
     */
    fun discover(onStartFailed: () -> Unit = {}): Flow<List<Found>> = callbackFlow {
        val found = linkedMapOf<String, Found>()
        val resolving = mutableSetOf<String>()

        val discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                onStartFailed()
                close()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

            override fun onServiceFound(info: NsdServiceInfo) {
                if (info.serviceType != SERVICE_TYPE) return
                if (info.serviceName in found || !resolving.add(info.serviceName)) return
                resolve(info)
            }

            override fun onServiceLost(info: NsdServiceInfo) {
                resolving.remove(info.serviceName)
                if (found.remove(info.serviceName) != null) {
                    trySend(found.values.toList())
                }
            }

            @Suppress("DEPRECATION")
            private fun resolve(info: NsdServiceInfo) {
                val listener = object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        resolving.remove(serviceInfo.serviceName)
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        resolving.remove(serviceInfo.serviceName)
                        val host = serviceInfo.host?.hostAddress ?: return
                        val parsed = parse(
                            serviceName = serviceInfo.serviceName,
                            host = host,
                            port = serviceInfo.port,
                            attributes = serviceInfo.attributes,
                        )
                        found[serviceInfo.serviceName] = parsed
                        trySend(found.values.toList())
                    }
                }
                try {
                    nsd.resolveService(info, listener)
                } catch (_: IllegalArgumentException) {
                    resolving.remove(info.serviceName)
                }
            }
        }

        try {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        } catch (_: IllegalArgumentException) {
            onStartFailed()
            close()
        }

        awaitClose {
            try {
                nsd.stopServiceDiscovery(discoveryListener)
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    companion object {
        /** DNS-SD service type the host advertises while pairing is open. */
        const val SERVICE_TYPE = "_pinnace._tcp."

        /**
         * Reads one resolved service. `host` is the host's local name and the display name; the
         * service name is the fallback because some hosts do not send the TXT record.
         */
        internal fun parse(
            serviceName: String,
            host: String,
            port: Int,
            attributes: Map<String, ByteArray>,
        ): Found {
            fun text(key: String): String? = attributes[key]
                ?.toString(Charsets.UTF_8)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

            return Found(
                serviceName = serviceName,
                name = text("host") ?: serviceName,
                host = host,
                port = port,
                keyHint = text("key"),
            )
        }
    }
}
