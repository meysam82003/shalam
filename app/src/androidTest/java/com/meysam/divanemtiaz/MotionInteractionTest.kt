package com.meysam.divanemtiaz

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MotionInteractionTest {
    private fun all(v:View):Sequence<View> = sequence {
        yield(v)
        if(v is ViewGroup)for(i in 0 until v.childCount)yieldAll(all(v.getChildAt(i)))
    }
    @Test fun stageFramesAndLiveNumbers(){
        val prior=Api.transport
        Api.transport={_,_,_,_->JSONObject().put("ok",true).put("data",JSONObject())}
        try{
            ActivityScenario.launch(MainActivity::class.java).use { scenario->
                scenario.onActivity { h->
                    Notices.markAsked(h)
                    val preferences=h.scorePrefs
                    val studioLook=preferences.getString("builder",null)
                    val key=GameType.MENFI.key
                    val previous=preferences.getString(key,null)
                    val settings=h.settings
                    val s=GameSession(h.repo.newSessionId(),GameType.MENFI,listOf(Side("ما",0),Side("اونا",1)),
                        listOf(Round(RoundKind.FIXED,listOf(7,6)),Round(RoundKind.FIXED,listOf(6,-8))),
                        rules=GameRules(menfi=MenfiRules(hidden=false)))
                    try{
                        val sample=Bitmap.createBitmap(154,52,Bitmap.Config.ARGB_8888)
                        val canvas=Canvas(sample)
                        val owner=MenfiBoardScreen(h,s)
                        if(owner.motionAllowed()) {
                            val waiting=AwardView(owner,true,delay=5000L)
                            waiting.layout(0,0,154,52)
                            waiting.draw(canvas)
                            val pixels=IntArray(154*52)
                            sample.getPixels(pixels,0,154,0,0,154,52)
                            check(pixels.none { it ushr 24 != 0 }) { "Crown leaked during duel" }
                            val finished=AwardView(owner,false)
                            finished.layout(0,0,154,52)
                            finished.draw(canvas)
                            sample.getPixels(pixels,0,154,0,0,154,52)
                            check(pixels.any { it ushr 24 != 0 })
                        }
                        for(look in ScoreDesign.values()){
                            val stage=Stage(look,1f)
                            for(progress in listOf(0f,.19f,.56f,.91f,1f)){
                                sample.eraseColor(Color.TRANSPARENT)
                                stage.render(canvas,154f,52f,progress){canvas.drawColor(Color.WHITE)}
                                check(canvas.saveCount==1)
                                if(progress==1f)check(sample.getPixel(70,23)==Color.WHITE)
                                if(progress==0f)check(sample.getPixel(70,23)==Color.TRANSPARENT)
                            }
                        }
                        sample.recycle()
                        h.updateSettings { it.copy(general=it.general.copy(animations=false)) }
                        preferences.edit().putString(key,"paper").apply()
                        h.resetTo(HomeScreen(h))
                        h.push(h.boardFor(s))
                        fun views()=all(h.findViewById(android.R.id.content))
                        val info=views().single { it.tag=="round-info" }
                        check(generateSequence(info.parent){it.parent}.none{it is ScrollView})
                        val words=all(info).filterIsInstance<TextView>().joinToString(" "){it.text.toString()}
                        check("اختلاف" in words && "دست‌دهنده" in words && "اعلام اول" in words)
                        check(views().any{it.tag=="ledger-row-0"} && views().any{it.tag=="ledger-row-1"})
                        fun inspect(page:View,label:String){
                            for((w,height) in listOf(320 to 640,360 to 736)){
                                page.measure(View.MeasureSpec.makeMeasureSpec(h.kit.dp(w),View.MeasureSpec.EXACTLY),
                                    View.MeasureSpec.makeMeasureSpec(h.kit.dp(height),View.MeasureSpec.EXACTLY))
                                page.layout(0,0,page.measuredWidth,page.measuredHeight)
                                val b=Bitmap.createBitmap(page.width,page.height,Bitmap.Config.ARGB_8888)
                                page.draw(Canvas(b))
                                if(label=="board"){
                                    val pinned=all(page).single{it.tag=="round-info"}
                                    val first=all(page).single{it.tag=="ledger-row-1"}
                                    val second=all(page).single{it.tag=="ledger-row-0"}
                                    fun area(v:View)=android.graphics.Rect(0,0,v.width,v.height).also{
                                        (page as ViewGroup).offsetDescendantRectToMyCoords(v,it)
                                    }
                                    check(area(pinned).bottom<=area(first).top)
                                    check(area(first).bottom<=area(second).top)
                                } else if(label=="entry"){
                                    val scroller=all(page).filterIsInstance<ScrollView>().first()
                                    val finalChoice=all(page).single{it.tag=="outcome-2"}
                                    val box=android.graphics.Rect(0,0,finalChoice.width,finalChoice.height)
                                    scroller.offsetDescendantRectToMyCoords(finalChoice,box)
                                    check(box.bottom<=scroller.height){"Last choice ${box.bottom} outside ${scroller.height}"}
                                }
                                if(androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("captureSheet")=="yes"){
                                    java.io.File(h.cacheDir,"test-$label-$w.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
                                }
                                b.recycle()
                            }
                        }
                        inspect(MenfiBoardScreen(h,s).build(),"board")
                        h.push(MenfiHandScreen(h,s,null))
                        for(n in listOf(6,7)){
                            check(views().first{it.contentDescription==h.kit.n(n)}.performClick())
                            check(views().any{it is MotionNumber && it.contentDescription==h.kit.n(n)})
                            check(s.rounds.size==2)
                        }
                        check(views().filterIsInstance<MotionNumber>().count()>2)
                        inspect(h.current!!.build(),"entry")
                        val entrants=listOf(Contestant("آوا",10001),Contestant("سارا",10002))
                        val game=MatchSession(GameDefinition(players=2,high=true),entrants)
                        preferences.edit().putString("builder","neon").apply()
                        check(h.skin("builder")==ScoreDesign.NEON)
                        h.resetTo(StudioRoom(h,game,true))
                        check(views().first{it.contentDescription=="امتیاز"}.performClick())
                        val dialogs=RoyalKit::class.java.getDeclaredField("openDialogs").apply{isAccessible=true}
                        val picker=(dialogs.get(h.kit) as List<*>).last() as android.app.Dialog
                        h.updateSettings{it.copy(general=it.general.copy(animations=true))}
                        check(all(picker.window!!.decorView).first{it.contentDescription=="معکوس گام"}.performClick())
                        check(game.state.value(0)==-1.0)
                        check(views().filterIsInstance<RoundBanner>().single().result==MenfiEngine.B_ONLY)
                        h.refresh()
                        check(views().none{it is RoundBanner})
                        h.updateSettings{it.copy(general=it.general.copy(animations=false))}
                        val room=StudioRoom(h,game,true).build()
                        check(all(room).count{it.tag=="studio-score"}==2)
                        check(all(room).none{it is RoundBanner})
                        inspect(room,"studio")
                        game.record(GameEvent(Move.END))
                        val report=StudioReport(h,game,true).build()
                        check(all(report).any{it is AwardView})
                        inspect(report,"result")
                    }finally{
                        preferences.edit().putString(key,previous).putString("builder",studioLook).apply()
                        h.resetTo(HomeScreen(h))
                        h.repo.delete(s.id)
                        h.updateSettings{settings}
                    }
                }
            }
        }finally{Api.transport=prior}
    }
}
