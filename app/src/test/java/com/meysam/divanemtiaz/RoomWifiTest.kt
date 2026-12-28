package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test

class RoomWifiTest {
    @Test fun wifiQrPreservesExactCredentials() {
        val wifi=RoomWifi("AndroidAP_203", "q7AD8-Pk",false)
        assertEquals("WIFI:T:WPA;S:AndroidAP_203;P:q7AD8-Pk;;",wifi.qr())
        for(sae in listOf(false,true)){
            val raw=RoomWifi("دیوان;:,\\\"1","Q:8a;5,\\\"Z",sae)
            val parsed=requireNotNull(RoomWifi.parse(raw.qr()))
            assertEquals(sae,parsed.sae)
            assertEquals(raw.ssid,parsed.ssid)
            assertEquals(raw.password,parsed.password)
        }
    }

    @Test fun refuseMalformedNetworksAndSeatInvitations() {
        for(qr in listOf("WIFI:T:WPA;S:one;S:two;P:password;;","WIFI:T:WPA;S:one;P:short;;",
            "WIFI:T:SAE;S:ssid;P:password\\","WIFI:T:WPA;S:bad\nname;P:password;;",Invite.bluetooth("COURT2.HOKM.1").qr()))
            assertNull(RoomWifi.parse(qr))
    }
}
