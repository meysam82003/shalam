package com.meysam.divanemtiaz

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HokmMatchboxUiTest {
    private fun all(view:View):Sequence<View> = sequence {
        yield(view)
        if(view is ViewGroup) for(i in 0 until view.childCount)yieldAll(all(view.getChildAt(i)))
    }
    @Test fun refereeFromHomeKeepsItsViewsAndSavesTheLastTrick() {
        val prior=Api.transport
        Api.transport={_,_,_,_->JSONObject().put("ok",true).put("data",JSONObject())}
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario->
                fun onUi(f:(MainActivity,List<View>)->Unit) {
                    scenario.onActivity { h-> f(h,all(h.findViewById(android.R.id.content)).toList()) }
                }
                fun settle() {
                    Thread.sleep(950)
                    InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                }
                onUi { h,_->
                    Notices.markAsked(h)
                    h.updateSettings { it.copy(general=it.general.copy(theme="ivory",animations=false)) }
                    h.resetTo(HomeScreen(h))
                }
                onUi { h,views->
                    check(views.single { it.contentDescription=="شروع حکم" }.performClick())
                    val dialog=checkNotNull((h.current as HomeScreen).modeDialog)
                    check(all(dialog.window!!.decorView).single { it.contentDescription=="داوری و ثبت امتیاز • حکم" }.performClick())
                }
                onUi { h,views->
                    check(h.current is TableSetup)
                    check(views.count{it.contentDescription?.startsWith("از فهرست •")==true}==4)
                    check(views.single { it.contentDescription=="چیدمان و انتخاب حاکم" }.performClick())
                }
                onUi { _,views->
                    check(views.count{it.tag?.toString()?.startsWith("order-")==true}==4)
                    check(views.single { it.contentDescription=="تأیید و شروع داوری" }.performClick())
                }
                settle()
                onUi { h,views->
                    check(h.current is HokmRefereeScreen && views.none{it is ScrollView})
                    val left=views.single { it.tag=="win-0" }
                    val right=views.single { it.tag=="win-1" }
                    val undo=views.single { it.tag=="undo-result" }
                    val next=views.single { it.tag=="results" }
                    val location=Rect()
                    check(left.getGlobalVisibleRect(location) && location.height()==left.height && left.left<right.left)
                    check(!undo.isEnabled && next.isEnabled)
                    check(ThemeEngine.spec.light)
                    val sweep=views.single{it.tag=="sweep-0"}
                    val reverse=views.single{it.tag=="sweep-1"}
                    check("پرکوت" !in sweep.contentDescription && "پرکوت" in reverse.contentDescription)
                    repeat(6) { check(left.performClick()) }
                    check(next.isEnabled && undo.isEnabled)
                    check(right.performClick())
                    check("پرکوت" in sweep.contentDescription && "پرکوت" !in reverse.contentDescription)
                    check(sweep.performClick())
                    check(left.visibility==View.INVISIBLE && next.isEnabled)
                    check(undo.performClick())
                    check(left.visibility==View.VISIBLE && left.isAttachedToWindow)
                    val after=Rect()
                    check(left.getGlobalVisibleRect(after) && after==location)
                    val id=LocalTables(h).entries().first { it.type=="hokm" && !it.end }.id
                    val prefs=h.getSharedPreferences("divan_tables_v1",0)
                    val saved=TableMatch.decode(requireNotNull(prefs.getString("play_"+id,null)))
                    check(saved.totals==listOf(6,1) && saved.table.leader==1 && !saved.complete)
                    check(views.single{it.contentDescription=="گزارش حکم"}.performClick())
                }
                onUi { h,views->
                    check(h.current is HokmReportScreen)
                    check(views.any{it.tag=="score-row-7"})
                    h.updateSettings { it.copy(general=it.general.copy(animations=true)) }
                }
            }
        } finally { Api.transport=prior }
    }
}
