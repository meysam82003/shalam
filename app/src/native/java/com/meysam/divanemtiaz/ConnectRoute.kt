package com.meysam.divanemtiaz

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

/** A listener may use a soft AP. Local AP clients bind explicitly to the validated AP address. */
internal class WifiRoute private constructor(
    val ip: Inet4Address, private val prefix: Int, private val network: Network?
) {
    private val mask = -1 shl (32 - prefix)
    private fun bits(address: Inet4Address) =
        address.address.fold(0) { n, b -> (n shl 8) or (b.toInt() and 255) }

    private fun usable(address: Inet4Address): Boolean {
        val host = bits(address) and mask.inv()
        return address.isSiteLocalAddress && host != 0 && host != mask.inv()
    }

    fun includes(peer: InetAddress): Boolean =
        peer is Inet4Address && peer != ip && usable(peer) &&
            (bits(ip) xor bits(peer)) and mask == 0

    fun socket(allowAp:Boolean=false): Socket {
        val socket = network?.socketFactory?.createSocket() ?: run { check(allowAp);Socket() }
        try {
            socket.bind(InetSocketAddress(ip, 0))
            return socket
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    companion object {
        // Only accept known local wireless interfaces for addresses
        // Android does not expose as a managed Network (including tethering).
        private val localAp = Regex("(?i)(?:(?:ap|softap|swlan|wlan|wifi|p2p)[0-9]*(?:-[a-z0-9]+)*|ap_br_(?:wlan|ap)[0-9]+|(?:br|bridge)[_-](?:ap|wlan)[0-9]+)")

        internal fun mayListen(name: String, claimed: Set<String>) = name !in claimed && localAp.matches(name)

        internal fun candidate(address: InetAddress, prefix: Int, network: Network? = null): WifiRoute? {
            if (address !is Inet4Address || !address.isSiteLocalAddress) return null
            val minimum = when (address.address[0].toInt() and 255) {
                10 -> 8
                172 -> 12
                else -> 16
            }
            if (prefix !in minimum..30) return null
            return WifiRoute(address, prefix, network).takeIf { it.usable(address) }
        }

        internal fun choose(
            managed: List<WifiRoute>, local: List<WifiRoute>, peer: InetAddress?, hotspotOnly: Boolean, allowAp:Boolean=false, preferWifi:Boolean=false
        ): WifiRoute {
            if (peer == null) {
                if(preferWifi && !hotspotOnly)managed.firstOrNull()?.let{return it}
                local.firstOrNull()?.let { return it }
                check(!hotspotOnly) { "Local access point unavailable" }
                return managed.firstOrNull() ?: error("Wi-Fi unavailable")
            }
            require(!hotspotOnly && managed.none { it.ip == peer } && local.none { it.ip == peer })
            return (managed+if(allowAp)local else emptyList()).filter { it.includes(peer) }.maxByOrNull { it.prefix }
                ?: error("Peer is outside the Wi-Fi subnet")
        }

        @Suppress("DEPRECATION")
        fun find(ctx: Context, peer: InetAddress? = null, hotspotOnly: Boolean = false,allowAp:Boolean=false,preferWifi:Boolean=false): WifiRoute {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val claimed = mutableSetOf<String>()
            val assigned = mutableSetOf<InetAddress>()
            val wifi = mutableListOf<WifiRoute>()
            // Tethering can be usable even while the connectivity service is restarting.
            for (net in runCatching { cm.allNetworks }.getOrDefault(emptyArray())) {
                val properties = runCatching { cm.getLinkProperties(net) }.getOrNull() ?: continue
                properties.interfaceName?.let { claimed.add(it) }
                for (link in properties.linkAddresses) assigned.add(link.address)
                val caps = runCatching { cm.getNetworkCapabilities(net) }.getOrNull() ?: continue
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                    !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) continue
                for (link in properties.linkAddresses) {
                    candidate(link.address, link.prefixLength, net)?.let { wifi.add(it) }
                }
            }
            require(peer == null || peer !in assigned)
            val local = mutableListOf<WifiRoute>()
            val direct = mutableListOf<WifiRoute>()
            // Some Android builds restrict interface enumeration. Managed Wi-Fi
            // remains usable even there, and we never open an unbound listener.
            val devices = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull()
            if (devices != null) for (device in runCatching { devices.toList() }.getOrDefault(emptyList())) {
                if (!mayListen(device.name, claimed)) continue
                runCatching {
                    if (device.isUp && !device.isLoopback && !device.isPointToPoint) {
                        for (link in device.interfaceAddresses) {
                            val ip = link.address ?: continue
                            if (ip !in assigned) candidate(ip, link.networkPrefixLength.toInt())?.let {
                                if(device.name.startsWith("p2p",ignoreCase=true)) direct.add(it) else local.add(it)
                            }
                        }
                    }
                }
            }
            // Tethering may coexist with a station and a Wi-Fi Direct interface.
            local.addAll(direct)
            return choose(wifi, local, peer, hotspotOnly,allowAp,preferWifi)
        }
    }
}
