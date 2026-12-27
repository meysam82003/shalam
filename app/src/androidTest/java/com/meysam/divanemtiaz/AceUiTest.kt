package com.meysam.divanemtiaz

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AceUiTest {
    private fun all(v:View):Sequence<View> = sequence {
        yield(v)
        if(v is ViewGroup)for(i in 0 until v.childCount)yieldAll(all(v.getChildAt(i)))
    }
    @Test fun panelLedgerAndFirstAce(){
        val old=Api.transport
        Api.transport={_,_,_,_->JSONObject().put("ok",true).put("data",JSONObject())}
        try{
            ActivityScenario.launch(MainActivity::class.java).use{scenario->
                val loaded=java.util.concurrent.CountDownLatch(4)
                scenario.onActivity{h->
                    for(face in 10001..10004){
                        val sample=AvatarImages.sample((93*h.resources.displayMetrics.density).toInt())
                        val image=AvatarImages.get(h,face,sample){if(it!=null)loaded.countDown()}
                        if(image!=null)loaded.countDown()
                    }
                }
                check(loaded.await(40,java.util.concurrent.TimeUnit.SECONDS))
                scenario.onActivity{h->
                    val saved=h.settings
                    try{
                        Notices.markAsked(h)
                        h.updateSettings{it.copy(general=it.general.copy(theme="ivory",animations=false))}
                        h.resetTo(HomeScreen(h))
                        for(page in TableGame.values().map{TableSetup(h,it)}+listOf(DoloSetup(h),HezarSetup(h))){
                            val v=page.build()
                            val names=all(v).map{it.contentDescription?.toString().orEmpty()+" "+((it as? TextView)?.text?:"")}.joinToString(" ")
                            for(label in listOf("بلوتوث","وای‌فای","هات‌اسپات","ساخت اتاق","پیوستن"))
                                check(label in names){"missing $label in ${page.javaClass.simpleName}"}
                        }
                        for(game in listOf(GameType.MENFI,GameType.SHALAM)){
                            val s=GameSession(77,game,listOf(Side("ما",1),Side("اونا",2)),
                                List(24){Round(RoundKind.FIXED,listOf(it,-it))},GameRules())
                            var edited=-1
                            val ledger=ScorePaper(h.current!!,ScoreDesign.CHALK,s,false,onRow={edited=it})
                            val rows=all(ledger).filter{it.tag?.toString()?.startsWith("ledger-row-")==true}.toList()
                            check(rows.size==24 && rows.last().tag=="ledger-row-0")
                            rows.last().performClick()
                            check(edited==0)
                        }
                        val names=listOf("آوا","رضا","سارا","نیما")
                        val avatars=(10001..10004).toList()
                        val draw=listOf(1,8,12)
                        val m=TableMatch(TableRules(TableGame.HOKM),names,List(4){false},false,
                            first=2,opening=draw,avatars=avatars)
                        check(TableScreen(h,m).build() !is CourtScene)
                        h.updateSettings{it.copy(general=it.general.copy(animations=true))}
                        if(h.current!!.motionAllowed()){
                            check(TableScreen(h,m).build() is CourtScene)
                            check(TableScreen(h,m,true).build() !is CourtScene)
                            val cues=listOf(aceCue(draw,names,avatars,1),CourtCue("حاکم","۱۲۰",10001),
                                CourtCue("پخش","سارا",10001,dealer=true))+(0..3).map{resultCue(it,names.take(2))}
                            for((index,cue) in cues.withIndex()){
                                val v=CourtScene(h.current!!,cue,SystemClock.elapsedRealtime()-if(index==0)2020L else 1320L)
                                v.layout(0,0,360,600)
                                val b=Bitmap.createBitmap(360,600,Bitmap.Config.ARGB_8888)
                                v.draw(Canvas(b))
                                check(b.getPixel(180,300)!=0)
                                h.openFileOutput("cue$index.png",0).use{b.compress(Bitmap.CompressFormat.PNG,100,it)}
                                b.recycle()
                            }
                        }
                    }finally{h.updateSettings{saved};h.resetTo(HomeScreen(h))}
                }
            }
        }finally{Api.transport=old}
    }
}
