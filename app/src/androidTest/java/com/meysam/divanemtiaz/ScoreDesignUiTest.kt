package com.meysam.divanemtiaz

import android.view.View
import android.view.ViewGroup
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScoreDesignUiTest {
    private fun all(v:View):Sequence<View> = sequence {
        yield(v)
        if(v is ViewGroup)for(i in 0 until v.childCount)yieldAll(all(v.getChildAt(i)))
    }
    @Test fun chooserIsPerGameAndSavingUsesComputedScores() {
        val prior=Api.transport
        Api.transport={_,_,_,_->JSONObject().put("ok",true).put("data",JSONObject())}
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario->
                scenario.onActivity { h->
                    Notices.markAsked(h)
                    h.updateSettings { it.copy(general=it.general.copy(theme="ivory",animations=false)) }
                    h.resetTo(HomeScreen(h))
                    val prefs=h.getSharedPreferences("divan_score_designs_v1",0)
                    val previous=GameType.values().associateWith { prefs.getString(it.key,null) }
                    val ids=mutableListOf<Long>()
                    try {
                        for(g in GameType.values()){
                            val s=GameSession(h.repo.newSessionId(),g,List(if(g.isTeamGame)2 else 4){Side("بازیکن $it",it)},rules=GameRules())
                            ids+=s.id
                            h.push(h.boardFor(s))
                            val other=GameType.values().filter { it!=g }.associateWith { h.design(it) }
                            for(choice in ScoreDesign.values()) {
                                val dialog=h.current!!.chooseDesign(g)
                                val views=all(dialog.window!!.decorView)
                                check(views.single { it.tag=="choose-"+choice.key }.performClick())
                                check(views.first { it.contentDescription=="انتخاب برای "+g.title }.performClick())
                                check(h.design(g)==choice && other.all { h.design(it.key)==it.value })
                                check(s.rounds.isEmpty())
                            }
                            prefs.edit().remove(g.key).apply()
                            h.refresh()
                            val entry=when(g){
                                GameType.SHALAM->ShalamHandScreen(h,s,null)
                                GameType.MENFI->MenfiHandScreen(h,s,null)
                                GameType.HEZARTAII->HezarRoundScreen(h,s,null)
                                GameType.DOLO->DoloHandScreen(h,s,null)
                            }
                            h.push(entry)
                            s.rounds+=when(g){
                                GameType.SHALAM->Round(RoundKind.FIXED,listOf(125,-40))
                                GameType.MENFI->Round(RoundKind.MENFI_HAND,emptyList(),outcome=MenfiEngine.MANUAL,raw=listOf(-5,9))
                                GameType.HEZARTAII->Round(RoundKind.HEZAR_ROUND,emptyList(),raw=listOf(0,20,45,10))
                                GameType.DOLO->Round(RoundKind.DOLO_HAND,emptyList(),numbers=listOf(3,5,4,3),raw=listOf(1,0,1,1))
                            }
                            entry.commitEntry(s,null)
                            val table=all(h.findViewById(android.R.id.content)).filterIsInstance<ScorePaper>().single()
                            if(g==GameType.MENFI)check(table.contentDescription.contains("پنهان"))
                            check(h.repo.session(s.id)?.rounds?.single()?.scores==s.rounds.single().scores)
                            val height=table.layoutParams.height
                            for(width in listOf(295,380)){
                                table.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                                    View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY))
                                table.layout(0,0,width,height)
                                val b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                                table.draw(Canvas(b))
                                check(b.getPixel(width/2,height/2)!=0)
                                b.recycle()
                            }
                            h.pop()
                        }
                    } finally {
                        previous.forEach { prefs.edit().putString(it.key.key,it.value).apply() }
                        ids.forEach { h.repo.delete(it) }
                        h.updateSettings { it.copy(general=it.general.copy(animations=true)) }
                    }
                }
            }
        }finally { Api.transport=prior }
    }
}
