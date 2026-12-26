package com.meysam.divanemtiaz

import android.view.View
import android.view.ViewGroup
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PartyReturnTest {
    private fun all(v:View):Sequence<View> = sequence {
        yield(v)
        if(v is ViewGroup)for(i in 0 until v.childCount)yieldAll(all(v.getChildAt(i)))
    }
    @Test fun restoredEntriesAndDesigns(){
        val prior=Api.transport
        Api.transport={_,_,_,_->JSONObject().put("ok",true).put("data",JSONObject())}
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario->
                scenario.onActivity {h->
                    Notices.markAsked(h)
                    val before=h.settings
                    h.updateSettings { it.copy(general=it.general.copy(animations=false)) }
                    val prefs=h.getSharedPreferences("divan_score_designs_v1",0)
                    val saved=partyGames.keys.associateWith { prefs.getString(it,null) }
                    try {
                        val pixels=Bitmap.createBitmap(320,640,Bitmap.Config.ARGB_8888)
                        for(look in ScoreDesign.values().filter { it!=ScoreDesign.CLASSIC }){
                            val stock=LedgerStock(look,1f)
                            stock.setBounds(0,0,320,640);stock.draw(Canvas(pixels))
                            check(pixels.getPixel(96,210)!=0)
                        }
                        pixels.recycle()
                        for((key,name) in partyGames) {
                            h.resetTo(HomeScreen(h))
                            val home=h.current!!
                            val dialog=home.chooseLook(key,name)
                            val controls=all(dialog.window!!.decorView)
                            val choices=mutableSetOf<String>()
                            repeat(2){
                                controls.mapNotNull { it.tag as? String }.filter { it.startsWith("choose-") }.forEach { choices+=it }
                                controls.single { it.tag=="design-next" }.performClick()
                            }
                            check(choices.size==10)
                            val beforeLook=partyGames.keys.associateWith { h.skin(it) }
                            val target=partyDesigns.first { it!=h.skin(key) && choices.contains("choose-"+it.key) }
                            if(controls.none { it.tag=="choose-"+target.key })controls.single { it.tag=="design-next" }.performClick()
                            check(controls.single { it.tag=="choose-"+target.key }.performClick())
                            check(controls.first {it.contentDescription=="انتخاب برای "+name}.performClick())
                            check(h.skin(key)==target && beforeLook.all { it.key==key || h.skin(it.key)==it.value })
                            val views=all(h.findViewById(android.R.id.content))
                            check(views.first { it.contentDescription==name }.performClick())
                            when(key){
                                "panto"->check(h.current is PantoHomeScreen)
                                "spy"->check(h.current is SpyHomeScreen)
                                "mafia"->check(if(ProState.mafiaAllowed)h.current is MafiaHomeScreen else h.current is ProScreen)
                            }
                            if(h.current !is ProScreen)check(views.any { it.tag=="score-design" })
                        }
                    }finally {
                        saved.forEach { prefs.edit().putString(it.key,it.value).apply() }
                        h.updateSettings { before }
                    }
                }
            }
        }finally{Api.transport=prior}
    }
}
