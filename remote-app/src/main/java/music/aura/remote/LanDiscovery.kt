package music.aura.remote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo

data class DiscoveredTv(
    val serviceName: String,
    val displayName: String,
    val host: String,
    val port: Int,
    val partyMode: Boolean,
)

class LanDiscovery(
    context: Context,
    private val onUpdated: (List<DiscoveredTv>) -> Unit,
) {
    private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val found = LinkedHashMap<String, DiscoveredTv>()
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    fun start() {
        stop()
        val manager = nsd ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onServiceFound(service: NsdServiceInfo) {
                if (service.serviceType != SERVICE_TYPE && !service.serviceType.startsWith("_auramusic._tcp")) return
                runCatching {
                    @Suppress("DEPRECATION")
                    manager.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            @Suppress("DEPRECATION")
                            val host = resolved.host?.hostAddress ?: return
                            val port = resolved.port
                            if (port !in 1..65535) return
                            val attrs = resolved.attributes
                            val model = attrs["device"]?.toString(Charsets.UTF_8)?.takeIf { it.isNotBlank() }
                                ?: resolved.serviceName.removePrefix("AuraMusic-").ifBlank { "极光音乐电视" }
                            val party = attrs["party"]?.toString(Charsets.UTF_8) == "1"
                            synchronized(found) {
                                found[resolved.serviceName] = DiscoveredTv(
                                    serviceName = resolved.serviceName,
                                    displayName = model,
                                    host = host,
                                    port = port,
                                    partyMode = party,
                                )
                                onUpdated(found.values.toList())
                            }
                        }
                    })
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                synchronized(found) {
                    if (found.remove(service.serviceName) != null) {
                        onUpdated(found.values.toList())
                    }
                }
            }

            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                stop()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        discoveryListener = listener
        runCatching {
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            discoveryListener = null
        }
    }

    fun stop() {
        val current = discoveryListener ?: return
        discoveryListener = null
        runCatching { nsd?.stopServiceDiscovery(current) }
    }

    companion object {
        const val SERVICE_TYPE = "_auramusic._tcp."
    }
}
