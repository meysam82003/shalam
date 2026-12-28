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
                        fun table(screen:TableScreen)=all(screen.build()).filterIsInstance<TrickTableView>().single()
                        check(all(TableScreen(h,m).build()).filterIsInstance<TrickTableView>().none{it.event!=null})
                        h.updateSettings{it.copy(general=it.general.copy(animations=true))}
                        check(h.current!!.motionAllowed())
                        val page=TableScreen(h,m)
                        val first=table(page).event
                        check(first?.cards==draw && first.seat==2)
                        check(table(page).event===first)
                        check(all(TableScreen(h,m,true).build()).filterIsInstance<TrickTableView>().none{it.event!=null})
                        val look=TableLook(page)
                        val motion=CourtMotion()
                        val view=TrickTableView(h,look.art,0,2,names,List(4){false},List(4){5},emptyList(),-1,
                            look,motion,1,2,-1,avatars,List(4){0},Phase.TRUMP)
                        fun shot(v:View,index:Int,w:Int,height:Int){
                            v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY))
                            v.layout(0,0,w,height)
                            val b=Bitmap.createBitmap(w,height,Bitmap.Config.ARGB_8888)
                            v.draw(Canvas(b))
                            check(b.getPixel(w/2,height/2)!=0)
                            h.openFileOutput("felt$index.png",0).use{b.compress(Bitmap.CompressFormat.PNG,100,it)}
                            b.recycle()
                        }
                        fun now()=SystemClock.uptimeMillis()
                        for(i in 0..6){
                            motion.moment=when(i){
                                0->TableMoment(now()-2350L,2,draw)
                                1->TableMoment(now()-4520L,2,draw)
                                2->TableMoment(now()-1390L,1,bid="۱۲۰")
                                else->TableMoment(now()-2010L,outcome=i-3)
                            }
                            shot(view,i,360,240)
                        }
                        val s=GameSession(h.repo.newSessionId(),GameType.MENFI,listOf(Side("ما",10001),Side("اونا",10002)),
                            emptyList(),GameRules(menfi=MenfiRules(hidden=true)))
                        try {
                            h.updateSettings{it.copy(general=it.general.copy(animations=false))}
                            val board=MenfiBoardScreen(h,s)
                            h.push(board)
                            h.push(MenfiHandScreen(h,s,null))
                            fun currentViews()=all(h.findViewById<View>(android.R.id.content))
                            for(n in listOf(6,7)) check(currentViews().first{it.contentDescription==h.kit.n(n)}.performClick())
                            check(currentViews().first{it.tag=="outcome-0"}.performClick())
                            h.updateSettings{it.copy(general=it.general.copy(animations=true))}
                            check(currentViews().first{it.contentDescription=="ثبت این دست"}.performClick())
                            check(h.current===board && s.rounds.single().publicOutcome()==MenfiEngine.BOTH)
                            val banner=currentViews().filterIsInstance<RoundBanner>().first{it.result==MenfiEngine.BOTH}
                            check(banner.hasOnClickListeners())
                            val clock=RoundBanner::class.java.getDeclaredField("started").apply{isAccessible=true}
                            check(clock.getLong(banner)!=0L)
                            clock.setLong(banner,now()-2010L)
                            shot(banner,7,h.kit.dp(320),h.kit.dp(115))
                            h.updateSettings{it.copy(general=it.general.copy(animations=false))}
                            h.resetTo(HomeScreen(h))
                            val shalam=GameSession(h.repo.newSessionId(),GameType.SHALAM,s.sides,rules=GameRules())
                            h.push(ShalamHandScreen(h,shalam,null))
                            for(button in listOf("حاکم ما","شلم")) {
                                check(currentViews().first{it.contentDescription==button}.performClick())
                            }
                            h.updateSettings{it.copy(general=it.general.copy(animations=true))}
                            check(currentViews().first{it.contentDescription=="مرحلهٔ بعد: امتیاز حریف"}.performClick())
                            check(currentViews().single{it.tag=="bid-portrait"} is ContractPortrait)
                            check(shalam.rounds.isEmpty())
                        } finally { h.resetTo(HomeScreen(h));h.repo.delete(s.id) }
                    }finally{h.updateSettings{saved};h.resetTo(HomeScreen(h))}
                }
            }
        }finally{Api.transport=old}
    }
}
