package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress

class ConnectRouteTest {
    private fun ip(text: String) = InetAddress.getByName(text)
    private fun route(text: String, prefix: Int) = checkNotNull(WifiRoute.candidate(ip(text), prefix))

    @Test fun nonByteAlignedSubnetRejectsBroadcastNetworkSelfAndOtherDevicesOutside() {
        val route = route("192.168.10.130", 26)
        assertTrue(route.includes(ip("192.168.10.129")))
        assertTrue(route.includes(ip("192.168.10.190")))
        listOf("192.168.10.128", "192.168.10.191", "192.168.10.130", "192.168.10.192",
            "192.168.10.127", "192.168.11.129", "127.0.0.1", "::1").forEach {
            assertFalse(it, route.includes(ip(it)))
        }
    }

    @Test fun excludesMalformedOrNonPrivateRoutes() {
        for ((addr, prefix) in listOf("192.168.1.1" to 15, "172.20.1.1" to 11, "10.1.1.3" to 7,
            "10.1.1.0" to 24, "10.1.1.255" to 24, "172.32.0.1" to 24, "10.0.0.1" to 31,
            "192.168.1.1" to -1, "10.1.1.1" to 32, "127.0.0.1" to 8, "169.254.1.1" to 16,
            "0.0.0.0" to 24, "224.1.2.3" to 24, "8.8.8.8" to 24, "fd00::1" to 24)) {
            assertNull(addr, WifiRoute.candidate(ip(addr), prefix))
        }
        assertTrue(route("172.16.0.1", 12).includes(ip("172.31.255.254")))
        assertTrue(route("10.0.0.1", 8).includes(ip("10.250.0.1")))
    }

    @Test fun selectPeerBySubnetEvenWhenMultipleInterfacesAreActive() {
        val broad = route("10.1.1.2", 16)
        val narrow = route("10.1.2.2", 24)
        val ap = route("192.168.43.1", 24)
        val managed = listOf(broad, narrow)
        fun select(peer: String?) = WifiRoute.choose(managed, listOf(ap), peer?.let { ip(it) }, false)
        assertSame(narrow, select("10.1.2.3"))
        assertSame(broad, select("10.1.8.2"))
        assertSame(ap, select(null))
        assertSame(broad, WifiRoute.choose(managed, emptyList(), null, false))
        assertThrows(IllegalArgumentException::class.java) { select("10.1.2.2") }
        assertThrows(IllegalStateException::class.java) { select("192.168.43.7") }
        assertThrows(IllegalStateException::class.java) { select("192.168.1.2") }
        assertThrows(IllegalStateException::class.java) { WifiRoute.choose(managed, emptyList(), null, true) }
        assertThrows(IllegalStateException::class.java) { ap.socket() }
    }

    @Test fun listenerRejectsClaimedAndUnrelatedInterfaces() {
        val claimed = setOf("wlan0", "p2p0")
        listOf("ap0", "wlan1", "softap0", "ap_br_wlan1", "ap_br_ap0", "br-ap0", "bridge_wlan1", "p2p-wlan0-0", "swlan0").forEach {
            assertTrue(it, WifiRoute.mayListen(it, claimed))
        }
        listOf("wlan0", "p2p0", "lo", "tun0", "rmnet0", "eth0", "wlan0:1", "apbridge", "ap_br_tun0", "bt-pan").forEach {
            assertFalse(it, WifiRoute.mayListen(it, claimed))
        }
    }

    @Test fun hotspotPermissionsAreLimitedToThePlatformRequirement() {
        for (sdk in 21..25) assertTrue(ConnectHotspot.permissions(sdk).isEmpty())
        for (sdk in 26..30) assertEquals(
            listOf("android.permission.ACCESS_FINE_LOCATION"),
            ConnectHotspot.permissions(sdk).toList()
        )
        for (sdk in 31..32) assertEquals(
            listOf("android.permission.ACCESS_COARSE_LOCATION", "android.permission.ACCESS_FINE_LOCATION"),
            ConnectHotspot.permissions(sdk).toList()
        )
        for (sdk in 33..35) assertEquals(
            listOf("android.permission.NEARBY_WIFI_DEVICES"),
            ConnectHotspot.permissions(sdk).toList()
        )
    }
}
