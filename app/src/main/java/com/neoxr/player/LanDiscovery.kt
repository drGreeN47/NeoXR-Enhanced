package com.neoxr.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** mDNS plus a bounded port-445 scan of local Wi-Fi/Ethernet /24 segments. */
class LanDiscovery(private val context: Context, private val found: (String,String?) -> Unit,
    private val finished: () -> Unit) {
    private val stopped = AtomicBoolean(false)
    private val pool = Executors.newFixedThreadPool(16)
    private val seen = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private fun report(host: String,name:String?=null) {
        if(stopped.get())return
        val url="smb://${if(host.contains(':')) "[$host]" else host}/"
        if(seen.add(host))found(url,ServerNames.cached(context,host))
        ServerNames.lookup(context.applicationContext,host,name){resolved->if(!stopped.get())found(url,resolved)}
    }
    private val listener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(type: String) {}
        override fun onDiscoveryStopped(type: String) {}
        override fun onStartDiscoveryFailed(type: String, code: Int) {}
        override fun onStopDiscoveryFailed(type: String, code: Int) {}
        override fun onServiceLost(info: NsdServiceInfo) {}
        override fun onServiceFound(info: NsdServiceInfo) {
            if (stopped.get()) return
            @Suppress("DEPRECATION")
            runCatching { nsd.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(service: NsdServiceInfo, code: Int) {}
                override fun onServiceResolved(service: NsdServiceInfo) {
                    service.host?.hostAddress?.let { report(it,service.serviceName) }
                }
            }) }
        }
    }
    fun start() {
        runCatching { nsd.discoverServices("_smb._tcp.", NsdManager.PROTOCOL_DNS_SD, listener) }
        Thread {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val prefixes = cm.allNetworks.filter { network ->
                cm.getNetworkCapabilities(network)?.let {
                    it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                } == true
            }.flatMap { cm.getLinkProperties(it)?.linkAddresses.orEmpty() }
                .map { it.address }.filterIsInstance<Inet4Address>()
                .filter { !it.isLinkLocalAddress && !it.isLoopbackAddress }
                .mapNotNull { it.hostAddress?.substringBeforeLast('.') }.distinct().take(2)
            for (prefix in prefixes) for (last in 1..254) {
                if (stopped.get()) break
                runCatching { pool.execute {
                    if (!stopped.get()) runCatching {
                        Socket().use { socket ->
                            socket.connect(InetSocketAddress("$prefix.$last", 445), 220)
                            report("$prefix.$last")
                        }
                    }
                } }
            }
            pool.shutdown()
            runCatching { pool.awaitTermination(25, java.util.concurrent.TimeUnit.SECONDS) }
            if (!stopped.get()) finished()
        }.start()
    }
    fun stop() {
        stopped.set(true)
        pool.shutdownNow()
        runCatching { nsd.stopServiceDiscovery(listener) }
    }
}
