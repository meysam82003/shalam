package com.meysam.divanemtiaz

import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Test
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import java.io.File

/** Opt in with -e seat host / guest. Relay only the single-use QR through the two app-private caches. */
@RunWith(AndroidJUnit4::class)
class TwoDeviceRoomTest {
    private fun all(v:View):Sequence<View> = sequence {
        yield(v)
        if(v is ViewGroup)for(i in 0 until v.childCount)yieldAll(all(v.getChildAt(i)))
    }
    @Test fun inviteAndPlay() {
        val role=InstrumentationRegistry.getArguments().getString("seat")
        assumeTrue(role=="host" || role=="guest")
        val file=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"seat-qr")
        val old=Api.transport
        Api.transport={_,_,_,_->JSONObject().put("ok",true).put("data",JSONObject())}
        val game=TableGame.HOKM
        try {
            ActivityScenario.launch(MainActivity::class.java).use { sc ->
                fun until(stage:String, check:(MainActivity,List<View>)->Boolean) {
                    repeat(240) {
                        var done=false
                        sc.onActivity { h->done=check(h,all(h.findViewById(android.R.id.content)).toList()) }
                        if(done)return
                        Thread.sleep(350)
                    }
                    error("Timed out at "+stage)
                }
                fun press(name:String)=until(name) { _,views->
                    views.firstOrNull { it.contentDescription==name && it.isEnabled }?.performClick()==true
                }
                sc.onActivity { h->Notices.markAsked(h);h.resetTo(HomeScreen(h)) }
                if(role=="host") {
                    val m=TableMatch(TableRules(game,fixedSpades=false),listOf("اول","دوم","سوم","چهارم"),
                        listOf(false,false,true,true),false,first=1,network=true)
                    sc.onActivity { h->BoardNetwork.hostTable(h,m) }
                    press("دعوت دوم با QR")
                    until("qr") { _,views->
                        val image=views.filterIsInstance<ImageView>().firstOrNull { it.contentDescription=="کد دعوت صندلی" }
                        if(image==null)false else {
                            file.writeText(RoomQr.read((image.drawable as BitmapDrawable).bitmap))
                            true
                        }
                    }
                    press("تأیید هویت و ارسال قوانین برای دوم")
                    press("پذیرش دوم")
                    press("قفل اتاق و ادامهٔ میز")
                    until("guest trump on host") { _,_->m.table.view(0).let{it.phase==Phase.PLAY && it.trump==1} }
                    Thread.sleep(6000)
                    sc.onActivity { h->h.pop();LocalTables(h).removeSingle(m.id) }
                } else {
                    sc.onActivity { h->BoardNetwork.joinTable(h,game) }
                    until("ticket") { h,_->
                        if(!file.isFile)false else {
                            (h.current as ConnectBrowser).open(Invite.parse(file.readText(),tableTopic(game,1)))
                            true
                        }
                    }
                    press("قوانین را خواندم و آماده‌ام")
                    press("دل")
                    until("server confirmed play") { _,views->views.any { it.contentDescription=="انتخاب ورق" } }
                }
            }
        } finally {file.delete();Api.transport=old}
    }
}
