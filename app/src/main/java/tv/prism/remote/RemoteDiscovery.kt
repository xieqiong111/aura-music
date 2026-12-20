package tv.prism.remote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import java.net.URI

/**
 * Advertises the active TV remote session on the LAN via mDNS (`_auramusic._tcp.`).
 * Never includes the secret URL token in TXT records; phones still need to scan or enter the link.
 */
internal class RemoteDiscovery(private val context: Context) {
    private val nsd by lazy { context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager }
    private var listener: NsdManager.RegistrationListener? = null

    fun start(url: String, partyMode: Boolean) {
        stop()
        val manager = nsd ?: return
        val port = runCatching { URI(url).port }.getOrDefault(-1)
        if (port !in 1..65535) return
        val serviceName = ("AuraMusic-" + Build.MODEL.replace(Regex("[^A-Za-z0-9-]"), "")).take(32)
        val info = NsdServiceInfo().apply {
            this.serviceName = serviceName
            this.serviceType = SERVICE_TYPE
            this.port = port
            runCatching {
                setAttribute("device", Build.MODEL.take(32))
                setAttribute("party", if (partyMode) "1" else "0")
                setAttribute("v", "1")
            }
        }
        val regListener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                if (listener === this) listener = null
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        listener = regListener
        runCatching {
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, regListener)
        }.onFailure {
            listener = null
        }
    }

    fun stop() {
        val current = listener ?: return
        listener = null
        runCatching { nsd?.unregisterService(current) }
    }

    internal companion object {
        const val SERVICE_TYPE = "_auramusic._tcp."
    }
}
