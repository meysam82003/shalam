package com.meysam.divanemtiaz

import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomQrSmokeTest {
    private fun all(v:View):Sequence<View> = sequence {
        yield(v)
        if(v is ViewGroup)for(i in 0 until v.childCount)yieldAll(all(v.getChildAt(i)))
    }
    @Test fun wifiAndRadioImagesReadBackExactly(){
        val samples=List(12) { i ->
            Invite.issue(java.net.InetAddress.getByName("192.168.43.1") as java.net.Inet4Address,
                39000+i,tableTopic(TableGame.values()[i%3],i%3+1)).qr()
        }
        for(value in samples+listOf(RoomWifi("دیوان;_91","aa7dXB47",false).qr(),
            Invite.bluetooth(tableTopic(TableGame.HOKM,1)).qr())){
            val b=TransferPlatform.bitmap(value)
            try { check(RoomQr.read(b)==value) } finally { b.recycle() }
        }
    }

    /** Exercise the real WLAN interface when the test device is connected. */
    @Test fun openNetworkSeatAndReadQr(){
        val old=Api.transport
        Api.transport={_,_,_,_->JSONObject().put("ok",true).put("data",JSONObject())}
        try{
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val game=TableGame.MENFI
                val m=TableMatch(TableRules(game),listOf("اول","دوم","سوم","چهارم"),listOf(false,false,true,true),false,network=true)
                scenario.onActivity { h->
                    Notices.markAsked(h)
                    h.resetTo(HomeScreen(h))
                    // Build every lobby before its view is attached, which used to dereference
                    // View.handler instead of the room's Handler on the three shared tables.
                    val rooms=TableGame.values().map { kind ->
                        val match=TableMatch(TableRules(kind),m.names,m.bots,false,network=true)
                        WifiTable(h,kind,match,null)
                    } + listOf(
                        WifiHezar(h,HezarMatch(HezarRoster(m.names,m.avatars,m.bots,HezarLocalRules(),"network",dealer=3)),null),
                        WifiDolo(h,DoloMatch(DoloRoster(m.names,m.avatars,m.bots,DoloRules(0,0,0,handsPerRound=1),"network",finalTwoMinimum=0)),null)
                    )
                    for(room in rooms)check(all(room.build()).any {
                        it.contentDescription?.toString()?.startsWith("دعوت دوم")==true
                    }) { room.javaClass.name }
                    BoardNetwork.joinTable(h,game)
                    check(h.current is ConnectBrowser)
                    check(all(h.findViewById(android.R.id.content)).any{it.contentDescription=="خواندن QR از عکس"})
                    h.pop()
                    BoardNetwork.hostTable(h,m)
                    check(h.current is WifiTable)
                    check(all(h.findViewById(android.R.id.content)).first{it.contentDescription=="دعوت دوم با QR"}.performClick())
                }
                var invitation:Invite?=null
                for(attempt in 0..55) {
                    Thread.sleep(250)
                    scenario.onActivity { h->
                        val v=all(h.findViewById(android.R.id.content)).filterIsInstance<ImageView>()
                            .firstOrNull{it.contentDescription=="کد دعوت صندلی"}
                        if(v!=null){
                            val qr=RoomQr.read((v.drawable as BitmapDrawable).bitmap)
                            invitation=Invite.parse(qr,tableTopic(game,1))
                            check(invitation?.radio==false)
                        }
                    }
                    if(invitation!=null)break
                }
                val ticket=checkNotNull(invitation){"Connect test device to a local Wi-Fi network before running this test"}
                java.net.Socket().use { socket ->
                    socket.connect(java.net.InetSocketAddress(ticket.address,ticket.port),4000)
                    check(socket.isConnected)
                }
                val loaded=java.util.concurrent.CountDownLatch(1)
                val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
                val directory=java.io.File(context.cacheDir, ShareProvider.DIR).apply { mkdirs() }
                val photo=java.io.File.createTempFile("room_", ".png", directory)
                val encoded=TransferPlatform.bitmap(ticket.qr())
                try {
                    photo.outputStream().use { encoded.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
                    val uri=android.net.Uri.parse("content://${ShareProvider.authority(context.packageName)}/${photo.name}")
                    scenario.onActivity { h->
                        RoomQr.photo(checkNotNull(h.current),uri) {
                            if(it==ticket.qr())loaded.countDown()
                        }
                    }
                    check(loaded.await(45,java.util.concurrent.TimeUnit.SECONDS)) { "Saved QR could not be decoded" }
                } finally {
                    encoded.recycle()
                    photo.delete()
                }
                scenario.onActivity { h->
                    h.pop()
                    LocalTables(h).removeSingle(m.id)
                }
            }
        }finally{Api.transport=old}
    }
}
