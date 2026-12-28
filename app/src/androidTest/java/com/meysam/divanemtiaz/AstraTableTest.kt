package com.meysam.divanemtiaz

import android.graphics.Bitmap
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

/** Run in an isolated direct-debug emulator profile. Synthetic names and reproducible deals. */
@RunWith(AndroidJUnit4::class)
class AstraTableTest {
    private val ins=InstrumentationRegistry.getInstrumentation()
    private val names=listOf("آوا","نیما","سارا","رضا","بهار","آرش","مینا","آزاد","امیر","النا","ماهان","مریم")
    private fun list(v:View):Sequence<View> = sequence {
        yield(v)
        if(v is ViewGroup)for(i in 0 until v.childCount)yieldAll(list(v.getChildAt(i)))
    }
    private fun views(h:MainActivity)=list(h.findViewById(android.R.id.content))
    private fun tap(h:MainActivity,title:String) {
        check(views(h).lastOrNull{it.contentDescription==title}?.performClick()==true){"Missing $title"}
    }
    private fun shot(file:String,wait:Long=1500) {
        if(file!="raid-flight")ins.waitForIdleSync()
        Thread.sleep(wait)
        val pic=checkNotNull(ins.uiAutomation.takeScreenshot())
        ins.targetContext.openFileOutput("$file.png",0).use {pic.compress(Bitmap.CompressFormat.PNG,100,it)}
        pic.recycle()
    }
    private lateinit var scenario:ActivityScenario<MainActivity>
    private fun ui(f:(MainActivity)->Unit) { scenario.onActivity { f(it) } }
    private fun offline(block:()->Unit) {
        val prior=Api.transport
        Api.transport={_,_,_,_->JSONObject().put("ok",true).put("data",JSONObject())}
        try {
            ActivityScenario.launch(MainActivity::class.java).use { sc->
                scenario=sc
                ui { h->
                    Notices.markAsked(h)
                    h.updateSettings{it.copy(general=it.general.copy(animations=true))}
                    h.resetTo(HomeScreen(h))
                }
                block()
            }
        } finally {Api.transport=prior}
    }
    private fun match(game:TableGame,min:Int=100,first:Int=0)=TableMatch(
        TableRules(game,shalam=ShalamTable(minimum=min)),names.take(4),listOf(false,true,true,true),
        false,first=first,initialDeck=(0..51).toList().shuffled(kotlin.random.Random(42)))
    @Test fun homeFive()=offline {
        // resetTo animates the previous home out. Wait for detachment before counting tiles.
        val until=android.os.SystemClock.uptimeMillis()+12000
        var settled=false
        while(!settled && android.os.SystemClock.uptimeMillis()<until){
            ui { h->settled=views(h).count{it.contentDescription=="بازی‌ساز"}==1 }
            if(!settled)Thread.sleep(100)
        }
        ui { h->
            val home=h.current as HomeScreen
            val titles=listOf("شلم","منفی","هزارتایی","دو لو گشنیز","حکم")
            fun modes(v:View)=list(v).filter {
                val label=it.contentDescription?.toString().orEmpty()
                label.startsWith("بازی • ") || label.startsWith("داوری و ثبت امتیاز • ")
            }.toList()
            check(modes(h.findViewById(android.R.id.content)).isEmpty())
            check(views(h).count{it.contentDescription=="بازی‌ساز"}==1)
            for(title in titles) {
                check(views(h).single{it.contentDescription=="شروع $title"}.performClick())
                val dialog=checkNotNull(home.modeDialog)
                check(dialog.isShowing)
                val entries=modes(dialog.window!!.decorView)
                check(entries.map{it.contentDescription}.toSet()==setOf("بازی • $title","داوری و ثبت امتیاز • $title"))
                if(title=="حکم")check(entries.single{it.contentDescription=="بازی • $title"}.performClick())
                else dialog.dismiss()
            }
            check(h.current is TableSetup)
        }
    }
    // The felt and score header now share a CourtViewport throughout the deal and bidding.
    private fun activeTable(h:MainActivity):ViewGroup {
        val felt=views(h).filterIsInstance<TrickTableView>().last()
        val viewport=generateSequence(felt.parent){it.parent}.filterIsInstance<CourtViewport>().first()
        val board=viewport.parent as ViewGroup
        val frame=board.parent as ViewGroup
        return if(frame.childCount==2 && frame.getChildAt(0)===board &&
            list(frame.getChildAt(1)).any{it.tag=="bid"})frame else board
    }
    @Test fun bidsAndTrump()=offline {
        fun bid(file:String,m:TableMatch) {
            var started=0L
            ui { h ->
                started=android.os.SystemClock.uptimeMillis()
                h.push(TableScreen(h,m))
                val page=activeTable(h)
                check(list(page).any{it.tag=="bid"} == (m.table.revision>0))
            }
            if (m.table.revision==0) {
                Thread.sleep(500)
                ui { h ->
                    val page=activeTable(h)
                    if (android.os.SystemClock.uptimeMillis()-started < 1680) {
                        check(list(page).none{it.tag=="bid"})
                    }
                    check(m.table.revision==0)
                }
            }
            shot(file,2400)
            ui { h->
                check(views(h).none{it is ScrollView})
                val fan=views(h).filterIsInstance<CourtFan>().single()
                val rect=Rect()
                check(fan.getGlobalVisibleRect(rect)&&rect.height()==fan.height&&fan.height>0)
                val page=activeTable(h)
                val pane=page.getChildAt(1)
                val felt=views(h).filterIsInstance<TrickTableView>().single()
                if(page.height>=page.width && page.height>=h.kit.dp(720)) {
                    val bounds=Rect()
                    check(felt.getGlobalVisibleRect(bounds) && pane.getGlobalVisibleRect(rect))
                    check(bounds.top+h.kit.dp(48)<=rect.top){"$file covers every seat"}
                }
                check(kotlin.math.abs(pane.top+pane.bottom-page.height)<=1) {"$file not centered vertically"}
                check(kotlin.math.abs(pane.left+pane.right-page.width)<=1) {"$file not centered horizontally"}
                check(views(h).count{it.tag=="bid"&&it.getGlobalVisibleRect(rect)&&rect.height()==it.height}==m.table.view(0).legal.size)
                val before=m.table.revision
                check(views(h).first{it.tag=="bid"}.performClick())
                check(m.table.revision==before+1)
            }
        }
        bid("shalam100",match(TableGame.SHALAM))
        bid("shalam50",match(TableGame.SHALAM,50))
        val raised=match(TableGame.SHALAM)
        listOf(100,105,0,110).forEach { raised.move(raised.table.turn,raised.table.revision,it) }
        bid("shalam-raises",raised)
        bid("menfi",match(TableGame.MENFI))
        val partner=match(TableGame.MENFI,first=2)
        partner.move(2,0,6)
        bid("menfi-partner",partner)
        ui { h ->
            val saved=TableMatch.decode(match(TableGame.SHALAM).encode())
            h.push(TableScreen(h,saved,restored=true))
            val restored=activeTable(h)
            check(list(restored).any{it.tag=="bid"})
            h.updateSettings{it.copy(general=it.general.copy(animations=false))}
            h.push(TableScreen(h,match(TableGame.MENFI)))
            check(views(h).any{it.tag=="bid"})
            h.updateSettings{it.copy(general=it.general.copy(animations=true))}
        }
        val hk=match(TableGame.HOKM)
        ui{it.push(TableScreen(it,hk))}
        shot("hokm-select",2200)
        ui{tap(it,"گشنیز")}
        check(hk.table.view(0).trump==3)
        shot("hokm",2400)
        ui { h->
            val hand=views(h).filterIsInstance<CourtFan>().single()
            val rect=Rect()
            check(hand.getGlobalVisibleRect(rect) && rect.height()>=hand.height*hand.boardScale()-2) {
                "Hokm hand clipped to ${rect.height()} of ${hand.height}"
            }
        }
    }
    @Test fun doloTricks()=offline {
        for(n in listOf(4,12)) {
            val roster=DoloRoster(names.take(n),List(n){10001+it},List(n){false})
            val m=DoloMatch(roster,firstDeck=DoloDeck.cards(n).shuffled(kotlin.random.Random(124)))
            m.chooseTrump(m.turn,m.rev,3)
            repeat(n){m.declare(m.turn,m.rev,m.minimum)}
            fun advance() { m.play(m.turn,m.rev,m.view(m.turn).legal.first()) }
            if(n==4) {
                ui{it.push(DoloDigitalScreen(it,m))}
                Thread.sleep(2000)
                repeat(4) { index->
                    val seat=m.turn
                    val card=m.view(seat).legal.first()
                    val revision=m.rev
                    ui{h->tap(h,"نمایش دست "+names[seat])}
                    Thread.sleep(1200)
                    ins.waitForIdleSync()
                    if(index==0)shot("real-hand")
                    ui { h->
                        val fan=views(h).filterIsInstance<CourtFan>().single()
                        val(x,y)=checkNotNull(fan.onScreen(card)).corner()
                        val origin=IntArray(2)
                        fan.getLocationOnScreen(origin)
                        val t=android.os.SystemClock.uptimeMillis()
                        for(action in 0..1) {
                            val e=MotionEvent.obtain(t,t+action*48L,action,x-origin[0],y-origin[1],0)
                            check(fan.dispatchTouchEvent(e))
                            e.recycle()
                        }
                        check(m.rev==revision+1)
                    }
                    shot("play-"+(index+1),if(index==3)2200L else 1300L)
                }
                ui{tap(it,"دور قبلی")}
                shot("four-review")
                ui{it.kit.dismissDialogs()}
            } else {
                repeat(n-1){advance()}
                ui{it.push(DoloDigitalScreen(it,m))}
                shot("dolo-$n")
                advance()
                ui{it.refresh()}
                shot("winner-$n")
            }
            while(m.phase==DoloPhase.PLAY)advance()
            ui{it.refresh()}
            shot("scores-$n")
        }
    }
    @Test fun publicCapture()=offline {
        val roster=HezarRoster(names.take(4),List(4){10001+it},List(4){false})
        val first=listOf(0,1,2,3,4,5,13,6,7,8,9,10,26,11,12,14,15,16,17,18,19,20,21,22,39)
        val hz=HezarMatch(roster,initialDeck=((0..51)-first.toSet())+first.reversed())
        hz.move(hz.turn,hz.rev,HezarMove(0,HezarAction.MIDDLE))
        check(hz.view(-1).exposed[1]==listOf(0,39))
        ui{it.push(HezarScreen(it,hz))}
        shot("before-raid")
        ui{tap(it,"گوشی را به "+names[2]+" بدهید • نمایش ورق")}
        Thread.sleep(1000)
        fun drag(id:Int,front:Boolean,filename:String) {
            var start=0L
            var endX=0f
            var endY=0f
            fun dispatch(h:MainActivity,action:Int,x:Float,y:Float) {
                val e=MotionEvent.obtain(start,android.os.SystemClock.uptimeMillis(),action,x,y,0)
                check(h.window.decorView.dispatchTouchEvent(e)){"Gesture failed at $action"}
                e.recycle()
            }
            ui { h->
                check(views(h).none{it is ScrollView})
                val court=views(h).filterIsInstance<HezarCourt>().single()
                val card=views(h).first { it.contentDescription?.startsWith(TableDesign.spoken(id))==true && it.isClickable }
                val rect=Rect()
                check(court.getGlobalVisibleRect(rect))
                endX=rect.exactCenterX()
                endY=rect.top+rect.height()*(if(front).73f else .5f)
                check(card.getGlobalVisibleRect(rect))
                start=android.os.SystemClock.uptimeMillis()
                dispatch(h,0,rect.exactCenterX(),rect.exactCenterY())
                dispatch(h,2,endX,endY)
            }
            shot(filename,300)
            ui { h->dispatch(h,1,endX,endY) }
        }
        drag(13,true,"raid-selected")
        shot("raid-flight",700)
        shot("raid-result",1900)
        check(hz.view(-1).exposed[2]==listOf(13,0,39))
        check(hz.view(-1).exposed[1].isEmpty())
        ui{tap(it,"گوشی را به "+names[3]+" بدهید • نمایش ورق")}
        Thread.sleep(950)
        drag(26,false,"middle-selected")
        check(hz.view(-1).middleTop==26)
        check(hz.view(-1).exposed[2]==listOf(13,0,39))
        shot("middle-result",1200)
    }
    @Test fun discardAndAgreement()=offline {
        val m=match(TableGame.SHALAM)
        listOf(100,0,0,0,TAKE_KITTY).forEach { m.move(m.table.turn,m.table.revision,it) }
        ui { it.push(TableScreen(it,m)) }
        shot("discard-start")
        val revision=m.table.revision
        val ids=TableDesign.tableOrder(m.table.view(0).hand,-1,false)
        fun select(id:Int) {
            ui { h->
                check(views(h).none{it is ScrollView})
                val fan=views(h).filterIsInstance<CourtFan>().single()
                val (x,y)=checkNotNull(fan.onScreen(id)).corner()
                val t=android.os.SystemClock.uptimeMillis()
                for(action in 0..1) {
                    val e=MotionEvent.obtain(t,t+action*42L,action,x,y,0)
                    check(h.window.decorView.dispatchTouchEvent(e))
                    e.recycle()
                }
                check(m.table.revision==revision)
            }
            ins.waitForIdleSync()
        }
        select(ids[0]);select(ids[0])
        ids.take(4).forEach(::select)
        shot("discard-four",500)
        ui { h->
            val fan=views(h).filterIsInstance<CourtFan>().single()
            check(fan.marked==ids.take(4).toSet()){"${fan.marked} != ${ids.take(4)}"}
            val button=views(h).single {it.tag=="discard"}
            check(button.isEnabled && button.performClick())
            check(m.table.view(0).phase==Phase.TRUMP)
            check(m.table.view(0).hand.size==12)
        }
        val a=match(TableGame.MENFI,first=2)
        a.move(2,0,7);a.move(0,1,4)
        ui { it.push(TableScreen(it,a)) }
        shot("agreement",1300)
        ui { h->
            check(views(h).none { it is ScrollView })
            check(views(h).count{it.tag=="bid" && it.getGlobalVisibleRect(Rect())}==11)
            tap(h,"اصلاح تخمین")
        }
        shot("amend",600)
        ui { h->
            tap(h,"انصراف")
            val btn=views(h).first{it.tag=="bid"}
            check(btn.performClick())
        }
        shot("call",300)
        val active=match(TableGame.MENFI)
        listOf(4,7,5,5,5,7,6,6).forEach { active.move(active.table.turn,active.table.revision,it) }
        check(active.table.view(0).phase==Phase.PLAY)
        ui { it.push(TableScreen(it,active)) }
        shot("menfi-in-play")
        ui { h->
            check(views(h).none{it is ScrollView})
            val rect=Rect()
            val fan=views(h).filterIsInstance<CourtFan>().single()
            check(fan.getGlobalVisibleRect(rect) && rect.height()>=fan.height*fan.boardScale()-2)
            val (x,y)=checkNotNull(fan.onScreen(active.table.view(0).hand.first())).corner()
            val t=android.os.SystemClock.uptimeMillis()
            for(action in 0..1) {
                val e=MotionEvent.obtain(t,t+action*42L,action,x,y,0)
                check(h.window.decorView.dispatchTouchEvent(e))
                e.recycle()
            }
        }
        ins.waitForIdleSync()
        ui { h->
            val button=views(h).first { it.contentDescription?.startsWith("تأیید  ")==true }
            val bounds=Rect()
            check(button.isEnabled && button.getGlobalVisibleRect(bounds))
            check(button.performClick())
            check(active.table.revision==9)
            val attached=views(h).single { it.tag=="choose-card" }
            check(attached===button && !attached.isEnabled && attached.isAttachedToWindow)
            val after=Rect()
            check(attached.getGlobalVisibleRect(after) && bounds==after)
        }
        while(m.table.view(0).phase!=Phase.END) {
            val v=m.table.view(m.table.turn)
            m.move(v.turn,v.revision,TableBot.choose(v))
        }
        ui { it.push(TableScreen(it,m)) }
        shot("team-score")
        ui { h->
            check(views(h).none{it is ScrollView})
            check(views(h).filterIsInstance<android.widget.TextView>().any{it.text=="تیم"})
        }
    }

    @Test fun referee()=offline {
        var oldRoster=emptyList<RosterEntry>()
        var id:Long?=null
        try {
            ui{h->
                oldRoster=h.repo.roster()
                h.repo.saveRoster(names.take(4).mapIndexed{i,n->RosterEntry(500L+i,n,10001+i,false)})
                h.resetTo(HomeScreen(h),TableSetup(h,TableGame.SHALAM))
            }
            Thread.sleep(1800)
            ui{h->views(h).first{it.contentDescription?.startsWith("از فهرست •")==true}.performClick()}
            shot("picker",2000)
            var node=ins.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText(names[2]).first()
            while(!node.isClickable)node=checkNotNull(node.parent)
            check(node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
            shot("picked",2000)
            lateinit var game:GameSession
            ui{h->
                check(views(h).any{it.contentDescription=="از فهرست • "+names[2]})
                game=GameSession(h.repo.newSessionId(),GameType.DOLO,names.take(4).mapIndexed{i,n->Side(n,10001+i)},rules=GameRules())
                id=game.id
                h.resetTo(HomeScreen(h),DoloBoardScreen(h,game),DoloHandScreen(h,game,null))
            }
            Thread.sleep(1600)
            ui{h->tap(h,"همه حداقل به جز…");tap(h,"همه گرفتند");tap(h,"ثبت این دست")}
            shot("judge-before",2000)
            val old=game.rounds.single().numbers.first()
            ui{h->h.push(DoloHandScreen(h,game,0))}
            Thread.sleep(1500)
            ui{h->
                tap(h,"همه حداقل به جز…")
                views(h).filter{it.contentDescription=="افزایش"}.toList().takeLast(4).first().performClick()
            }
            Thread.sleep(750)
            ui{h->views(h).filterIsInstance<ScrollView>().firstOrNull()?.scrollTo(0,h.kit.dp(175))}
            shot("judge-change")
            ui{tap(it,"ذخیرهٔ تغییرات")}
            shot("judge-after",2000)
            check(game.rounds.single().numbers.first()==old+1)
        } finally {
            ui{h->h.repo.saveRoster(oldRoster);id?.let{h.repo.delete(it)}}
        }
    }

    @Test fun doloBids()=offline {
        val roster=DoloRoster(names.take(4),List(4){10001+it},List(4){false})
        val m=DoloMatch(roster,firstDeck=DoloDeck.cards(4).shuffled(kotlin.random.Random(124)))
        ui{it.push(DoloDigitalScreen(it,m))}
        Thread.sleep(1500)
        ui{tap(it,"نمایش دست "+names[m.turn])}
        shot("dolo-trump")
        ui{tap(it,"گشنیز")}
        check(m.view(-1).trump==3)
        Thread.sleep(2000)
        ui{tap(it,"نمایش دست "+names[m.turn])}
        shot("dolo-bid")
        ui{h->
            check(views(h).none{it is ScrollView})
            check(views(h).count{it.tag=="bid"}==m.view(-1).handSize-m.minimum+1)
            tap(h,h.kit.n(m.minimum))
        }
        check(m.view(-1).bids.count{it>=0}==1)
    }
}
