package com.meysam.divanemtiaz

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.net.Inet4Address
import java.util.concurrent.atomic.AtomicBoolean

/** An untrusted directory entry, never proof of seat ownership. No TXT, user name, match id or key. */
internal class ConnectListing private constructor(val label:String, val topic:String) {
    val name = "Divan2-$label-" + topic.replace('.', '-')

    companion object {
        const val TYPE = "_divan2._tcp."
        private val digits = Regex("[0-9]{6}")
        private val topics = Regex("COURT2\\.(HOKM|MENFI|SHALAM)\\.[1-3]|(DOLO1|HEZAR1)\\.(?:[1-9]|1[01])")
        fun create(label:String, topic:String):ConnectListing {
            require(digits.matches(label) && topics.matches(topic))
            return ConnectListing(label,topic)
        }

        fun parse(type:String?, name:String?):ConnectListing? {
            // Different platform versions report the service type with leading/trailing dots.
            if (type?.trim('.') != TYPE.trim('.') || name == null || name.length !in 18..40 ||
                !name.startsWith("Divan2-") || name[13] != '-') return null
            val label = name.substring(7,13)
            val topic = name.substring(14).replace('-','.')
            if (!digits.matches(label) || !topics.matches(topic)) return null
            return ConnectListing(label,topic).takeIf { it.name == name }
        }
    }
}

/** Android 5 supports one resolution at a time. Bound total work even if names repeatedly disappear and return. */
internal class ConnectQueue<T:Any> {
    private val seen = mutableSetOf<String>()
    private var attempts = 0
    private val pending = linkedMapOf<String,T>()
    private var current:String? = null
    private var lost = false

    fun offer(room:ConnectListing, data:T) {
        if (attempts < 24 && seen.add(room.name)) {
            attempts++
            pending[room.name] = data
        }
    }

    fun lost(name:String) {
        seen.remove(name)
        pending.remove(name)
        if (name == current) lost = true
    }

    fun next():T? {
        if (current != null) return null
        val name = pending.keys.firstOrNull() ?: return null
        current = name
        lost = false
        return pending.remove(name)
    }

    fun finish(resolvedName:String?):Boolean {
        val valid = !lost && current != null && resolvedName == current
        current = null
        return valid
    }
}

/** Best effort LAN discovery. Connection always checks the local Wi-Fi route and a private invite. */
@Suppress("DEPRECATION")
internal object ConnectDiscovery {
    fun advertise(ctx:Context,label:String,topic:String,port:Int,local:Inet4Address?=null):()->Unit {
        val room = ConnectListing.create(label,topic)
        require(port in 1024..65535)
        val app = ctx.applicationContext
        val ui = Handler(Looper.getMainLooper())
        val closed = AtomicBoolean()
        val manager = app.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return {}
        val listener = object:NsdManager.RegistrationListener {
            fun stop() {
                if (closed.compareAndSet(false,true)) {
                    ui.removeCallbacksAndMessages(null)
                    runCatching { manager.unregisterService(this) }
                }
            }

            override fun onServiceRegistered(info:NsdServiceInfo) {
                // A registration may complete after the invitation was consumed or cancelled.
                if (closed.get() || info.serviceName != room.name) {
                    closed.set(true)
                    runCatching { manager.unregisterService(this) }
                }
            }
            override fun onRegistrationFailed(info:NsdServiceInfo,errorCode:Int) { closed.set(true) }
            override fun onServiceUnregistered(info:NsdServiceInfo) {}
            override fun onUnregistrationFailed(info:NsdServiceInfo,errorCode:Int) {}
        }
        runCatching {
            val info = NsdServiceInfo()
            info.serviceName = room.name
            info.serviceType = ConnectListing.TYPE
            info.port = port
            if (Build.VERSION.SDK_INT >= 33 && local != null) {
                val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                cm.allNetworks.firstOrNull { net ->
                    cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true &&
                        cm.getLinkProperties(net)?.linkAddresses?.any { it.address == local } == true
                }?.let { info.network = it }
            }
            manager.registerService(info,NsdManager.PROTOCOL_DNS_SD,listener)
            ui.postDelayed({ listener.stop() },90_000L)
        }.onFailure { listener.stop() }
        return { listener.stop() }
    }

    fun discover(ctx:Context,topics:Set<String>,found:(String,String,Inet4Address,Int)->Unit,
                 removed:(String,String)->Unit,failed:()->Unit):()->Unit {
        val manager = runCatching { ctx.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager }.getOrNull()
        val scan = Scan(manager,topics.toSet(),found,removed,failed)
        scan.start()
        return { scan.cancel() }
    }

    private class Scan(
        private val manager:NsdManager?,
        private val topics:Set<String>,
        private var report:((String,String,Inet4Address,Int)->Unit)?,
        private var removed:((String,String)->Unit)?,
        private var failed:(()->Unit)?
    ):NsdManager.DiscoveryListener {
        private val ui = Handler(Looper.getMainLooper())
        private val closed = AtomicBoolean()
        private val queue = ConnectQueue<NsdServiceInfo>()
        private var started = false
        private var resolver:NsdManager.ResolveListener? = null

        fun start() {
            ui.post {
                if (closed.get()) return@post
                runCatching {
                    requireNotNull(manager).discoverServices(ConnectListing.TYPE,NsdManager.PROTOCOL_DNS_SD,this)
                    started = true
                    ui.postDelayed({ cancel() },15_000L)
                }.onFailure { cancel(true) }
            }
        }

        fun cancel(error:Boolean=false) {
            if (!closed.compareAndSet(false,true)) return
            ui.post {
                ui.removeCallbacksAndMessages(null)
                if (started) runCatching { manager?.stopServiceDiscovery(this) }
                if (Build.VERSION.SDK_INT >= 34) resolver?.let { runCatching { manager?.stopServiceResolution(it) } }
                resolver = null
                val notify = failed
                report = null
                removed = null
                failed = null
                if (error) notify?.invoke()
            }
        }

        override fun onDiscoveryStarted(type:String) {}
        override fun onDiscoveryStopped(type:String) { cancel() }
        override fun onStartDiscoveryFailed(type:String,errorCode:Int) { cancel(true) }
        override fun onStopDiscoveryFailed(type:String,errorCode:Int) { cancel(true) }
        override fun onServiceLost(info:NsdServiceInfo) {
            val room = ConnectListing.parse(info.serviceType,info.serviceName) ?: return
            if (room.topic !in topics) return
            ui.post {
                if (!closed.get()) {
                    queue.lost(room.name)
                    removed?.invoke(room.label,room.topic)
                }
            }
        }

        override fun onServiceFound(info:NsdServiceInfo) {
            val room = ConnectListing.parse(info.serviceType,info.serviceName) ?: return
            if (room.topic !in topics) return
            ui.post {
                if (!closed.get()) {
                    queue.offer(room,info)
                    resolveNext()
                }
            }
        }

        private fun resolveNext() {
            if (closed.get()) return
            val entry = queue.next() ?: return
            val listener = object:NsdManager.ResolveListener {
                override fun onResolveFailed(info:NsdServiceInfo,errorCode:Int) = finish(null)
                override fun onServiceResolved(info:NsdServiceInfo) = finish(info)
                fun finish(info:NsdServiceInfo?) {
                    ui.post {
                        if (closed.get() || resolver !== this) return@post
                        resolver = null
                        if (queue.finish(info?.serviceName) && info != null && info.port in 1024..65535) {
                            val addresses = runCatching {
                                if (Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(info.host)
                            }.getOrDefault(emptyList())
                            val ip = addresses.filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }
                            val room = ConnectListing.parse(entry.serviceType,entry.serviceName)
                            if (room != null && ip != null) report?.invoke(room.label,room.topic,ip,info.port)
                        }
                        resolveNext()
                    }
                }
            }
            resolver = listener
            runCatching { requireNotNull(manager).resolveService(entry,listener) }
                .onFailure { listener.finish(null) }
        }
    }
}
