package com.meysam.divanemtiaz

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StudioUiTest {
    private fun all(v:View):Sequence<View> = sequence {
        yield(v)
        if(v is ViewGroup)for(i in 0 until v.childCount)yieldAll(all(v.getChildAt(i)))
    }
    private fun launch(test:(MainActivity)->Unit){
        val old=Api.transport
        Api.transport={_,_,_,_->JSONObject().put("ok",true).put("data",JSONObject())}
        try{
            ActivityScenario.launch(MainActivity::class.java).use{scenario->
                // Capture on the main thread only after the actual async artwork has decoded.
                val ready=java.util.concurrent.CountDownLatch(4)
                scenario.onActivity{h->
                    for(face in 10001..10004){
                        val image=AvatarImages.get(h,face,4){if(it!=null)ready.countDown()}
                        if(image!=null)ready.countDown()
                    }
                }
                check(ready.await(40,java.util.concurrent.TimeUnit.SECONDS))
                scenario.onActivity{h->
                    val saved=h.settings
                    try{
                        Notices.markAsked(h)
                        h.updateSettings{it.copy(general=it.general.copy(theme="ivory",animations=false))}
                        h.resetTo(HomeScreen(h))
                        test(h)
                    }finally{h.updateSettings{saved};h.resetTo(HomeScreen(h))}
                }
            }
        }finally{Api.transport=old}
    }
    private fun capture(h:MainActivity,key:String,w:Int){
        val view=h.current!!.build()
        val width=h.kit.dp(w);val height=h.kit.dp(if(w==320)640 else 780)
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY))
        view.layout(0,0,width,height)
        val b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        val c=Canvas(b)
        BackdropDrawable(h.kit.density).apply{setBounds(0,0,width,height);draw(c)}
        view.draw(c)
        java.io.File(h.cacheDir,"studio-$key.png").outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)}
        b.recycle()
    }
    @Test fun leagueUsesOneForm()=launch{h->
        val page=LeagueSetupScreen(h)
        h.push(page)
        check(h.current===page)
        fun views()=all(h.findViewById(android.R.id.content))
        fun tap(name:String){check(views().lastOrNull{it.contentDescription==name}?.performClick()==true){name}}
        tap("افزودن تیم");tap("حکم")
        check(h.current===page)
        check(views().any{it.contentDescription=="از فهرست تیم‌ها"})
        check(views().filterIsInstance<TextView>().any{it.text=="پرکوت"})
        tap("افزودن تیم");tap("شلم");tap("حکم")
        check(views().filterIsInstance<android.widget.EditText>().count()>=3)
        capture(h,"league",360)
        h.replace(LeagueListScreen(h))
        check(views().none{it.contentDescription in listOf("جام هزارتایی","لیگ و جام دولو")})
    }
    @Test fun playReportAndExport()=launch{h->
        fun tap(name:String){check(all(h.findViewById(android.R.id.content)).lastOrNull{it.contentDescription==name}?.performClick()==true){name}}
        tap("بازی‌ساز")
        check(h.current is BuilderHome)
        capture(h,"home",360)
        tap("ساخت بازی")
        check(h.current is StudioDesign)
        tap("قوانین")
        capture(h,"rules",320)
        tap("آزمایش");tap("آغاز مسابقه")
        check(h.current is StudioRoom)
        tap("پایان دور");tap("برگشت")
        val m=MatchSession(GameDefinition(),listOf(Contestant("سارا"),Contestant("علی")))
        m.record(GameEvent(raw=435.0))
        h.replace(StudioRoom(h,m,true))
        capture(h,"room",320)
        m.record(GameEvent(raw=70.0))
        val r=ReportSnapshot(m)
        check(m.state.finished && r.losers().rows.size==1)
        val data=r.pdf()
        check(String(data.take(4).toByteArray())=="%PDF")
        java.io.File(h.cacheDir,"studio-test.pdf").writeBytes(data)
        check(r.csv().contains("505"))
        h.push(StudioReport(h,m,true))
        tap("باخت‌ها")
        capture(h,"loss",360)
        tap("نمودارها")
        capture(h,"graph",360)
        tap("رویدادها");tap("دورها");tap("جزئیات")
    }
    @Test fun partyRoundAndHistory()=launch{h->
        fun views()=all(h.findViewById(android.R.id.content))
        fun tap(name:String){check(views().lastOrNull{it.contentDescription==name}?.performClick()==true){name}}
        tap("بازی‌ساز")
        tap("ساخت دورهمی و قرعه‌کشی")
        check(h.current is StudioDesign)
        check(views().any{it.contentDescription=="ساخت دسته"})
        capture(h,"designer",320)
        h.replace(StudioDesign(h,partyIdeas().first()))
        tap("آزمایش");tap("آغاز مسابقه")
        check(h.current is StudioRoom)
        check(views().any{it is GameLogoView})
        capture(h,"wheel",360)
        tap("چرخاندن گردونه")
        tap("حقیقت")
        capture(h,"question",320)
        tap("انجام داد")
        tap("برگشت")
        check(views().any{it.contentDescription=="رد کرد"})
        tap("رد کرد")
        tap("گزارش زنده")
        capture(h,"participation",360)
        tap("نوبت‌ها")
        capture(h,"story",360)
        val book=StudioBook(h.repo.store)
        val m=MatchSession(partyIdeas()[1],listOf(Contestant("ماه",10001),Contestant("مهر",10002)))
        m.record(m.state.party!!.draw(m.state,m.time+100))
        try{
            book.store(m)
            h.replace(HistoryScreen(h))
            val tile=views().first{it.tag=="record-builder"}
            check(all(tile).any{it is GameLogoView})
            check(all(tile).count{it is EmblemAvatarView}==2)
            capture(h,"archive",360)
            check(tile.performClick() && h.current is StudioReport)
        }finally{book.delete(m.id)}
    }
    @Test fun hokmLeagueToReferee()=launch{h->
        val storage=h.repo.store
        val before=storage.get("hokm_leagues")
        val league=HokmLeague("لیگ دورهمی",listOf(CupEntry("آبی",listOf("سارا","رضا")),
            CupEntry("قرمز",listOf("مریم","علی"))),TableRules(TableGame.HOKM),knockout=true,wins=2,modern=true)
        fun views()=all(h.findViewById(android.R.id.content))
        try{
            HokmLeagues(storage).create(league)
            h.push(HokmLeagueScreen(h,league.id))
            capture(h,"cup",360)
            check(views().count{it is EmblemAvatarView}>=4)
            check(views().first{it.contentDescription==h.kit.n("شروع بازی 1")}.performClick())
            check(h.current is TableSetup)
            capture(h,"cupplayers",360)
            check(views().count{it is EmblemAvatarView}>=4)
        }finally{
            storage.write(mapOf("hokm_leagues" to before,"hokm_league_"+league.id to null))
        }
    }
}
