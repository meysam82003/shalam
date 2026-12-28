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
                            val ground=ThemeEngine.spec.bg.first()
                            if(index>=7)b.eraseColor(ground)
                            v.draw(Canvas(b))
                            if(index<7)check(b.getPixel(w/2,height/2)!=0)
                            else check((1 until w step 8).any{x->(1 until height step 8).any{y->b.getPixel(x,y)!=ground}})
                            h.openFileOutput("felt$index.png",0).use{b.compress(Bitmap.CompressFormat.PNG,100,it)}
                            b.recycle()
                        }
                        fun now()=SystemClock.uptimeMillis()
                        for(i in listOf(0,1,2,4,5,6)){
                            motion.moment=when(i){
                                0->TableMoment(now()-2350L,2,draw)
                                1->TableMoment(now()-4520L,2,draw)
                                2->TableMoment(now()-1390L,1,bid="۱۲۰")
                                else->TableMoment(now()-2010L,outcome=i-3)
                            }
                            shot(view,i,360,240)
                        }
                        val s=GameSession(h.repo.newSessionId(),GameType.MENFI,listOf(Side("ما",10001,listOf("آوا","رضا"),-1L),Side("اونا",10002,listOf("میثم","نیما"),-1L)),
                            emptyList(),GameRules(menfi=MenfiRules(hidden=true)))
                        try {
                            h.updateSettings{it.copy(general=it.general.copy(animations=false))}
                            val board=MenfiBoardScreen(h,s)
                            h.push(board)
                            h.push(MenfiHandScreen(h,s,null))
                            fun currentViews()=all(h.findViewById<View>(android.R.id.content))
                            for(n in listOf(6,7)) check(currentViews().first{it.contentDescription==h.kit.n(n)}.performClick())
                            // Team B bids first in this setup. The result columns stay in A, B order.
                            check(MenfiDeal.default.biddingOrder(0)==listOf(1,0))
                            MenfiEngine.outcomes(7,6,s.rules.menfi).forEachIndexed { index,result ->
                                val row=currentViews().single{it.tag=="outcome-$index"}
                                val scores=all(row).filterIsInstance<MotionNumber>().map{it.contentDescription.toString()}.toList()
                                check(scores==listOf(result.teamAScore,result.teamBScore).map{h.kit.signed(it)})
                            }
                            check(currentViews().first{it.tag=="outcome-0"}.performClick())
                            h.updateSettings{it.copy(general=it.general.copy(animations=true))}
                            check(currentViews().first{it.contentDescription=="ثبت این دست"}.performClick())
                            check(h.current===board && s.rounds.single().publicOutcome()==MenfiEngine.BOTH)
                            check(s.rounds.first().duelOutcome()==null)
                            check(currentViews().none{it is RoundBanner})
                            val sheet0=currentViews().filterIsInstance<ScorePaper>().last()
                            val pen=ScorePaper::class.java.getDeclaredField("animator").apply{isAccessible=true}
                            (pen.get(sheet0) as? android.animation.ValueAnimator)?.let{check(it.isStarted);it.end()}
                            h.updateSettings{it.copy(general=it.general.copy(animations=false))}
                            h.resetTo(board)
                            val dealer=currentViews().single{it.tag=="dealer-name"} as TextView
                            check(dealer.text.toString()==MenfiDeal.default.dealerName(s.sides,1))
                            check(dealer.textSize>h.kit.text("نام",TextStyle.HEADING).textSize)
                            val row=currentViews().single{it.tag=="dealer-row"}
                            check(row.background==null && !row.hasOnClickListeners())
                            shot(row.parent.parent.parent.parent as View,18,h.kit.dp(360),h.kit.dp(640))
                            val hiddenRow=currentViews().single{it.tag=="ledger-row-0"}
                            val codes=all(hiddenRow).mapNotNull{it.contentDescription?.toString()}.toList()
                            val labels=MenfiMask(s.id,1)
                            check(codes==listOf(h.kit.n(labels.code(0,0)!!),h.kit.n(labels.code(0,1)!!)))
                            check(currentViews().first{it.contentDescription=="نمایش جمع"}.performClick())
                            val dialogs=RoyalKit::class.java.getDeclaredField("openDialogs").apply { isAccessible=true }
                            val dialog=(dialogs.get(h.kit) as List<*>).last() as android.app.Dialog
                            h.updateSettings{it.copy(general=it.general.copy(animations=true))}
                            check(all(dialog.window!!.decorView).first{it.contentDescription=="نمایش"}.performClick())
                            val wipes=currentViews().filterIsInstance<MenfiWipe>().toList()
                            check(wipes.size==2)
                            val clockWipe=MenfiWipe::class.java.getDeclaredField("animator").apply{isAccessible=true}
                            val clocks=wipes.map{clockWipe.get(it) as android.animation.ValueAnimator}
                            clocks.forEach{it.currentPlayTime=310}
                            shot(currentViews().first{it.tag=="dealer-row"}.parent.parent.parent.parent as View,19,h.kit.dp(360),h.kit.dp(640))
                            clocks.forEach{it.end()}
                            check(wipes.all{it.childCount==1})
                            check(currentViews().single{it.contentDescription=="پنهان کردن جمع"}.performClick())
                            check(all(currentViews().single{it.tag=="ledger-row-0"}).mapNotNull{it.contentDescription?.toString()}.toList()==codes)
                            h.updateSettings{it.copy(general=it.general.copy(animations=false))}
                            check(s.rules.menfi.hidden)
                            h.resetTo(board)
                            h.push(MenfiHandScreen(h,s,null))
                            check(currentViews().single{it.tag=="dealer-name"}.let{it as TextView}.text==dealer.text)
                            for(n in listOf(6,7)) check(currentViews().first{it.contentDescription==h.kit.n(n)}.performClick())
                            check(currentViews().first{it.tag=="outcome-1"}.performClick())
                            h.updateSettings{it.copy(general=it.general.copy(animations=true))}
                            check(currentViews().first{it.contentDescription=="ثبت این دست"}.performClick())
                            check(h.current===board && s.rounds.size==2)
                            val banner=currentViews().filterIsInstance<RoundBanner>().first{it.result==MenfiEngine.A_ONLY}
                            check(s.rounds.last().scores[0]>=0 && s.rounds.last().scores[1]<0)
                            check(banner.hasOnClickListeners())
                            check(banner.background==null && banner.getChildAt(0).background==null)
                            val clock=RoundBanner::class.java.getDeclaredField("animator").apply{isAccessible=true}
                            val scene=clock.get(banner) as android.animation.ValueAnimator
                            check(scene.isStarted && scene.duration==banner.delay && banner.delay==DuelArt.LENGTH)
                            val sheet=currentViews().filterIsInstance<ScorePaper>().last()
                            check((pen.get(sheet) as? android.animation.ValueAnimator)?.isStarted!=true)
                            val body=banner.parent.parent.parent as View
                            // The test seeks the clock without releasing the main thread. Finish
                            // the separate page entrance before sampling the ledger.
                            val column=sheet.parent as ViewGroup
                            for(j in 0 until column.childCount)column.getChildAt(j).apply {
                                alpha=1f;scaleX=1f;scaleY=1f;translationY=0f
                            }
                            currentViews().last{it.tag=="ledger-row-1"}.apply{alpha=1f;translationX=0f}
                            check(s.sides.map{h.repo.currentAvatar(it)}==listOf(10001,10002))
                            var height=0
                            for((i,at) in listOf(490L,1350L,2010L,2430L,3010L,banner.delay).withIndex()){
                                scene.currentPlayTime=at
                                shot(body,7+i,h.kit.dp(360),h.kit.dp(640))
                                if(i==0)height=banner.height
                                check(banner.height==height && height>0)
                                check((pen.get(sheet) as? android.animation.ValueAnimator)?.isStarted!=true)
                            }
                            scene.end()
                            check(clock.get(banner)==null)
                            val rowWriter=pen.get(sheet) as? android.animation.ValueAnimator
                            if(rowWriter!=null){
                                check(rowWriter.isStarted)
                                rowWriter.end()
                            }
                            shot(body,17,h.kit.dp(360),h.kit.dp(640))
                            check(banner.performClick())
                            check(s.rounds.size==2 && h.current===board)
                            for(o in 1..3){
                                val v=RoundBanner(board,s.sides,o,View(h),false)
                                val ms=RoundBanner::class.java.getDeclaredField("elapsed").apply{isAccessible=true}
                                ms.setLong(v,1940L)
                                shot(v,13+o,h.kit.dp(650),h.kit.dp(288))
                            }
                            h.updateSettings{it.copy(general=it.general.copy(animations=false))}
                            h.resetTo(HomeScreen(h))
                            val ended=s.copy().apply{
                                finished=true
                                rules=rules.copy(menfi=rules.menfi.copy(hidden=true))
                            }
                            h.updateSettings{it.copy(general=it.general.copy(animations=true))}
                            val result=ResultScreen(h,ended,1).build()
                            check(all(result).filterIsInstance<MenfiWipe>().count()==4)
                            check(all(result).filterIsInstance<RoundBanner>().single().delay==DuelArt.LENGTH)
                            h.updateSettings{it.copy(general=it.general.copy(animations=false))}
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
