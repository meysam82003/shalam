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
}
