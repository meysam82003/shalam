package com.meysam.divanemtiaz

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

internal enum class ScoreDesign(val key:String, val title:String) {
    PAPER("paper","دفتر و خودکار"), CHALK("chalk","تخته‌گچی"),
    SEAL("seal","مهر دیوان"), CLASSIC("classic","کلاسیک");

    companion object {
        fun resolve(game:GameType,key:String?) = values().firstOrNull { it.key==key } ?: when(game) {
            GameType.SHALAM,GameType.MENFI -> PAPER
            GameType.HEZARTAII -> SEAL
            GameType.DOLO -> CHALK
        }
    }
}

private val Context.scorePrefs get() = getSharedPreferences("divan_score_designs_v1", Context.MODE_PRIVATE)
internal fun Context.design(game:GameType)=ScoreDesign.resolve(game,scorePrefs.getString(game.key,null))

internal data class EntryRow(val side:Side,val points:Int?,val total:Int?,val rank:Int?=null,
    val stage:Int?=null, val leading:Boolean=false)
internal data class ScoreSheet(val rows:List<EntryRow>,val caption:String,val hidden:Boolean=false,val hasEntry:Boolean=true)

// Read the recomputed result. Never infer a hand from the gap between two cumulative totals.
internal fun GameSession.sheet(hidden:Boolean,index:Int?=null):ScoreSheet {
    val totals=GameEngine.totals(this)
    val st=if(game==GameType.DOLO) DoloEngine.state(this) else null
    val order=when {
        game.isTeamGame -> sides.indices.toList()
        st!=null -> GameEngine.ranking(this).filter { it in st.active }
        else -> GameEngine.ranking(this)
    }
    val i=index ?: rounds.indexOfLast { it.kind!=RoundKind.DOLO_ELIM }
    val round=rounds.getOrNull(i)
    val num=rounds.take((i+1).coerceIn(0,rounds.size)).count {
        it.kind!=RoundKind.DOLO_ELIM && it.kind!=RoundKind.PENALTY && it.kind!=RoundKind.ADJUST
    }
    val label=when(round?.kind) {
        null -> if(hidden)"پنهان" else if(game==GameType.HEZARTAII)"امتیاز دور" else "امتیاز دست"
        RoundKind.PENALTY -> "ثبت دستی"
        RoundKind.ADJUST -> "اصلاح"
        RoundKind.HEZAR_ROUND -> "دور $num"
        RoundKind.SHALAM_PASS -> "پاس $num"
        else -> "دست $num"
    }
    val leaders=when {
        hidden || order.map { totals[it] }.distinct().size<=1 -> emptySet()
        game.isTeamGame -> GameEngine.winners(this).toSet()
        else -> order.filter { totals[it]==totals[order.first()] }.toSet()
    }
    val rows=order.mapIndexed { pos,k->
        val points=when {
            hidden || round==null -> null
            round.kind==RoundKind.DOLO_HAND && round.numbers.getOrNull(k)==-1 -> null
            round.kind==RoundKind.HEZAR_ROUND && k>=round.raw.size -> null
            else -> round.scores.getOrNull(k)
        }
        EntryRow(sides[k],points,if(hidden)null else totals[k],if(game.isTeamGame)null else pos+1,
            if(st!=null && rules.dolo.resetAfterElimination && !hidden)st.stageTotals[k] else null,k in leaders)
    }
    return ScoreSheet(rows,label,hidden,round!=null)
}

internal fun Screen.chooseDesign(game:GameType):android.app.Dialog {
    var choice=host.design(game)
    val frame=kit.vertical(Gravity.CENTER_VERTICAL).apply { minimumHeight=kit.dp(192) }
    val controls=kit.vertical()
    val sample=ScoreSheet(listOf(EntryRow(Side("آوا",0),25,75),EntryRow(Side("نیما",6),-15,30)),"نمونه")
    fun show() {
        frame.removeAllViews()
        if(choice==ScoreDesign.CLASSIC) {
            frame.addView(kit.horizontal().apply {
                sample.rows.forEachIndexed { i,row->
                    if(i>0)addView(kit.hgap(6))
                    addView(kit.weight(sideScoreCard(row.side,kit.signed(row.total!!),null,false,null)))
                }
            })
        } else frame.addView(ScorePaper(host,choice,sample,true,true))
        controls.removeAllViews()
        controls.addView(kit.grid(2,ScoreDesign.values().map { style->
            kit.chip(style.title,style==choice) { choice=style;show() }.apply {
                tag="choose-"+style.key
                isSelected=choice==style
            }
        }))
    }
    show()
    val body=kit.vertical().apply {
        addView(frame,kit.spaced(9))
        addView(controls,kit.spaced(5))
        val hint=if(settings.general.animations)"برای تکرار پیش‌نمایش، دوباره روی طرح بزنید."
            else "انیمیشن‌ها در تنظیمات برنامه خاموش‌اند."
        addView(kit.text(hint,TextStyle.CAPTION,Royal.muted,Gravity.CENTER))
    }
    return kit.dialog("طرح ثبت امتیاز • "+game.title,body=body,actions=listOf(
        DialogAction("انتخاب برای "+game.title,ButtonKind.PRIMARY) {
            host.scorePrefs.edit().putString(game.key,choice.key).apply()
            host.refresh()
        },DialogAction("انصراف",ButtonKind.GHOST))).also { it.show() }
}

internal fun Screen.designButton(game:GameType):View =
    kit.button("طرح ثبت امتیاز  •  "+host.design(game).title,ButtonKind.SECONDARY,RoyalIcon.EDIT,42) {
        chooseDesign(game)
    }.apply { tag="score-design";contentDescription="طرح ثبت امتیاز "+game.title }

// Kept outside GameSession: choosing a look or replaying a sample must never write a game.
internal fun BoardScreen.designedScore(parent:LinearLayout,hidden:Boolean=false):Boolean {
    val style=host.design(session.game)
    val change=newEntry
    newEntry=null
    if(style==ScoreDesign.CLASSIC) {
        parent.addView(designButton(session.game),kit.spaced(8))
        return false
    }
    val sheet=session.sheet(hidden,change)
    parent.addView(ScorePaper(host,style,sheet,change!=null).apply {
        setOnClickListener { chooseDesign(session.game) }
    },kit.spaced(7).apply { height=ScorePaper.height(kit,sheet) })
    return true
}

internal fun Screen.commitEntry(session:GameSession,editIndex:Int?):Boolean {
    val ended=SessionOps.commitAndCheck(host,session)
    val index=editIndex ?: session.rounds.lastIndex
    host.returnFromScore(session,index,ended)
    return ended
}
