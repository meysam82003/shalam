package com.meysam.divanemtiaz

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CrestUiTest {
    private fun all(view:View):Sequence<View> = sequence {
        yield(view)
        if(view is ViewGroup) for(i in 0 until view.childCount) yieldAll(all(view.getChildAt(i)))
    }
    @Test fun coverSpyAndQueueOnePenAtATime() {
        val old=Api.transport
        Api.transport={_,_,_,_->JSONObject().put("ok",true).put("data",JSONObject())}
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { h ->
                    val before=h.settings
                    val spy=SpyGame(h.repo.newSessionId()).apply {
                        players.addAll(listOf("سارا","رضا","آوا"))
                        avatars.addAll(listOf(0,1,2))
                        word="کتابخانه"
                        spies.add(0)
                    }
                    val prior=h.scorePrefs.getString("spy",null)
                    try {
                        Notices.markAsked(h)
                        h.updateSettings { it.copy(general=it.general.copy(theme="ivory",animations=false),
                            shalam=it.shalam.copy(keyboardInput=true)) }
                        h.scorePrefs.edit().putString("spy","paper").apply()
                        val history=mutableListOf<String>()
                        fun motion(name:String)=ValueAnimator.ofFloat(0f,1f).apply {
                            duration=2000
                            addListener(object:AnimatorListenerAdapter(){
                                override fun onAnimationStart(animation:Animator){history.add("+$name")}
                                override fun onAnimationEnd(animation:Animator){history.add("-$name")}
                            })
                        }
                        val queue=h.writingQueue
                        val a=motion("number")
                        val removed=motion("stale")
                        val b=motion("verdict")
                        val c=motion("score")
                        listOf(a,removed,b,c).forEach { queue.play(it,true) }
                        check(a.isStarted && !b.isStarted && !c.isStarted)
                        queue.drop(removed)
                        a.end()
                        check(b.isStarted && !c.isStarted)
                        queue.drop(b)
                        check(c.isStarted)
                        c.end()
                        check(history==listOf("+number","-number","+verdict","-verdict","+score","-score")){history.toString()}

                        fun views()=all(h.findViewById(android.R.id.content))
                        fun click(title:String)=check(views().first { it.contentDescription==title }.performClick())
                        fun capture(v:View,name:String) {
                            if(InstrumentationRegistry.getArguments().getString("captureSheet")!="yes")return
                            val w=h.kit.dp(360)
                            val height=h.kit.dp(736)
                            v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY))
                            v.layout(0,0,w,height)
                            val b=Bitmap.createBitmap(w,height,Bitmap.Config.ARGB_8888)
                            val canvas=Canvas(b)
                            BackdropDrawable(h.kit.density).apply {setBounds(0,0,w,height);draw(canvas)}
                            v.draw(canvas)
                            java.io.File(h.cacheDir,"qa-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
                            b.recycle()
                        }
                        h.resetTo(HomeScreen(h))
                        capture(HomeScreen(h).build(),"home")
                        h.spy.save(spy)
                        h.push(SpyRevealScreen(h,spy.id))
                        check(views().none{it.tag=="crest-spy"})
                        click("دیدن نقش")
                        check(views().single{it.tag=="crest-spy"} is GameLogoView)
                        check(views().filterIsInstance<TextView>().none{it.text.contains(spy.word)})
                        capture(h.current!!.build(),"spy")
                        click("دیدم؛ کارت را بپوشان و به نفر بعد بده")
                        check(views().none{it.tag=="crest-spy"})
                        click("دیدن نقش")
                        check(views().none{it.tag=="crest-spy"})
                        check(views().filterIsInstance<TextView>().any{it.text==spy.word})
                        val game=GameSession(h.repo.newSessionId(),GameType.SHALAM,listOf(Side("ما",0),Side("اونا",1)),rules=GameRules())
                        h.resetTo(HomeScreen(h),ShalamHandScreen(h,game,null))
                        click("حاکم ما")
                        views().filterIsInstance<EditText>().single().setText("125")
                        click("مرحلهٔ بعد: امتیاز حریف")
                        views().filterIsInstance<EditText>().single().setText("30")
                        check(views().filterIsInstance<MotionNumber>().count()==3)
                        check(game.rounds.isEmpty())
                        capture(h.current!!.build(),"shalam")
                        h.updateSettings { it.copy(general=it.general.copy(theme="emerald")) }
                        capture(SpyRevealScreen(h,spy.id).build(),"night")
                    } finally {
                        h.spy.delete(spy.id)
                        h.scorePrefs.edit().putString("spy",prior).apply()
                        h.updateSettings{before}
                        h.resetTo(HomeScreen(h))
                    }
                }
            }
        }finally{Api.transport=old}
    }
}
