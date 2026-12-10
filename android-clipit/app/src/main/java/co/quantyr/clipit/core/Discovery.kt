package co.quantyr.clipit.core

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Log

/**
 * mDNS / DNS-SD via Android's NsdManager: advertises `_clipit._tcp` with our id
 * in the TXT record and browses for other devices. Resolves are serialized,
 * because older Android versions only allow one resolve at a time.
 */
class Discovery(
    context: Context,
    private val myId: String,
    private val myName: String,
    private val onEvent: (Event) -> Unit,
) {
    sealed class Event {
        data class Found(val serviceName: String, val id: String, val name: String, val platform: String, val host: String) : Event()
        data class Lost(val serviceName: String) : Event()
    }

    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private var multicastLock: WifiManager.MulticastLock? = null
    private var registered = false
    private var browsing = false

    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    private val registrationListener = object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(info: NsdServiceInfo) { registered = true; Log.i(TAG, "registered as ${info.serviceName}") }
        override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) { Log.w(TAG, "register failed $errorCode") }
        override fun onServiceUnregistered(info: NsdServiceInfo) { registered = false }
        override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
    }

    private val discoveryListener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) { browsing = true }
        override fun onDiscoveryStopped(serviceType: String) { browsing = false }
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { Log.w(TAG, "discovery failed $errorCode") }
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        override fun onServiceFound(info: NsdServiceInfo) = enqueueResolve(info)
        override fun onServiceLost(info: NsdServiceInfo) = onEvent(Event.Lost(info.serviceName))
    }

    fun start() {
        multicastLock = wifi.createMulticastLock("clipit-mdns").apply { setReferenceCounted(false); acquire() }

        val info = NsdServiceInfo().apply {
            serviceName = "${myName.replace('.', '-')}-${myId.take(8)}"
            serviceType = SERVICE_TYPE
            port = PORT
            setAttribute("id", myId)
            setAttribute("name", myName)
            setAttribute("platform", PLATFORM)
        }
        try {
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, registrationListener)
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        } catch (e: SecurityException) {
            // Local network permission missing: clean up and let SyncEngine handle it.
            stop()
            throw e
        }
    }

    fun stop() {
        runCatching { if (browsing) nsd.stopServiceDiscovery(discoveryListener) }
        runCatching { if (registered) nsd.unregisterService(registrationListener) }
        multicastLock?.release()
        multicastLock = null
    }

    private fun enqueueResolve(info: NsdServiceInfo) {
        synchronized(resolveQueue) {
            resolveQueue.addLast(info)
            if (resolving) return
            resolving = true
        }
        resolveNext()
    }

    private fun resolveNext() {
        val next = synchronized(resolveQueue) {
            resolveQueue.removeFirstOrNull() ?: run { resolving = false; return }
        }
        @Suppress("DEPRECATION") // still works on API 34+; the replacement needs API 34
        nsd.resolveService(next, object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "resolve ${info.serviceName} failed $errorCode")
                resolveNext()
            }

            override fun onServiceResolved(info: NsdServiceInfo) {
                val attrs = info.attributes
                val id = attrs["id"]?.let { String(it, Charsets.UTF_8) }
                @Suppress("DEPRECATION")
                val host = info.host?.hostAddress
                if (id != null && id != myId && host != null) {
                    onEvent(
                        Event.Found(
                            serviceName = info.serviceName,
                            id = id,
                            name = attrs["name"]?.let { String(it, Charsets.UTF_8) } ?: info.serviceName,
                            platform = attrs["platform"]?.let { String(it, Charsets.UTF_8) } ?: "?",
                            host = host.substringBefore('%'),
                        )
                    )
                }
                resolveNext()
            }
        })
    }

    private companion object {
        const val TAG = "ClipIt/Discovery"
    }
}
