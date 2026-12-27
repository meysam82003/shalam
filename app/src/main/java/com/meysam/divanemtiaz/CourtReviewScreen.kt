package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View

internal fun CourtReview.summary():String {
    val total=total(scores.size)
    return (0..1).joinToString("\n") { "${names[it]} و ${names[it+2]}   ${total[it]}" }
}

/** Read-only timeline. No match controller or private checkpoint is opened here. */
internal class CourtReviewScreen(host:MainActivity,private val review:CourtReview):PlayScreen(host) {
    override val adTarget get()=review.game.name.lowercase()
    override val fitCourt get() = true
    private val art=TableLook(this).art
    private var round=review.scores.size
    private var cursor=0
    private val taken=review.taken
    private fun change(n:Int) {
        round=n
        cursor=0
        host.refresh()
    }
    private fun nav(title:String,enabled:Boolean,act:()->Unit)=
        kit.button(title,ButtonKind.SECONDARY,height=44) { if(enabled) act() }.apply { isEnabled=enabled }

    override fun build():View=scaffold("مرور "+review.game.title,kit.n("دور $round از ${review.scores.size}")) {
        val max=review.scores.size
        val before=review.total(round-1)
        val now=review.total(round)
        val row=review.rounds.find { it.number==round }
        val seats=row?.bySeat
        val delta=review.scores[round-1]
        val gap=kotlin.math.abs(now[0]-now[1])
        val busted=review.game==TableGame.HOKM && !review.highWins && round==max
        val ahead=if(now[0]==now[1]) -1 else if((now[0]>now[1])==(if(review.game==TableGame.HOKM) !busted else review.highWins)) 0 else 1
        if(max>1) addView(kit.grid(3,listOf(
            nav("دور قبل",round>1) { change(round-1) },
            nav(kit.n("دور $round"),true) {
                val choices=kit.vertical()
                lateinit var chooser:android.app.Dialog
                for(i in max downTo 1) {
                    val result=review.scores[i-1]
                    choices.addView(kit.button(kit.n("دور $i   •   ${kit.signed(result[0])}  /  ${kit.signed(result[1])}"),ButtonKind.GHOST) {
                        chooser.dismiss()
                        change(i)
                    })
                }
                chooser=kit.dialog("انتخاب دور",body=choices,actions=listOf(DialogAction("بستن")))
                chooser.show()
            },
            nav("دور بعد",round<max) { change(round+1) }
        )),kit.spaced())
        addView(kit.grid(2,(0..1).map { team ->
            kit.panel(if(team==ahead) PanelStyle.SELECTED else PanelStyle.FLAT,8).apply {
                addView(kit.text(kit.n("تیم ${team+1}   •   ${now[team]}"),TextStyle.HEADING,Royal.ivory,Gravity.CENTER))
                addView(kit.text(kit.n("قبلی ${before[team]}   •   ${kit.signed(delta[team])}"),TextStyle.LABEL,Royal.goldLight,Gravity.CENTER))
                for(i in listOf(team,team+2)) {
                    val amount=if(seats==null || row.tricks.isEmpty()) "" else " • ${seats[i]} دست"
                    addView(participant(ParticipantLine(kit.n(review.names[i]+amount),listOf(review.avatars.getOrNull(i)?:knownAvatar(review.names[i])))))
                }
                if(row!=null && seats!=null && row.tricks.isNotEmpty()) {
                    val won=seats[team]+seats[team+2]
                    val result=when(review.game) {
                        TableGame.MENFI -> "$won از ${row.bids[team]} • "+if(won>=row.bids[team]) "موفق" else "ناموفق"
                        TableGame.HOKM -> "$won دست"
                        TableGame.SHALAM -> "${row.points[team]} امتیاز ورق"
                    }
                    addView(kit.text(kit.n(result),TextStyle.LABEL_BOLD,Royal.turquoiseLight,Gravity.CENTER))
                }
            }
        }),kit.spaced(5))
        val lead=if(busted) "تیم ${ahead+1} برنده شد چون حریف از هدف عبور کرد" else if(gap==0) "مساوی" else "تیم ${ahead+1} با اختلاف $gap پیشتاز است"
        addView(kit.text(kit.n(lead),TextStyle.BODY_BOLD,Royal.goldLight,Gravity.CENTER))
        when {
            row==null -> addView(kit.text("این دور پیش از فعال شدن مرور دست‌ها ذخیره شده است."))
            row.tally!=null -> {
                val result=row.tally.result(row.first)
                addView(kit.text(kit.n("$result   •   تیم ۱  ${row.tally.count(0)}   |   تیم ۲  ${row.tally.count(1)}"),
                    TextStyle.BODY_BOLD,Royal.goldLight,Gravity.CENTER))
                addView(kit.text("حاکم  "+review.names[row.first],TextStyle.LABEL,Royal.ivory,Gravity.CENTER))
            }
            row.manualSweep!=null -> {
                val team=delta.indexOfFirst { it>0 }
                if(team>=0) addView(kit.text(kit.n("تیم ${team+1}  •  "+hokmWinName(row.first,team,row.manualSweep)+"  •  ${delta[team]} امتیاز"),
                    TextStyle.BODY_BOLD,Royal.goldLight,Gravity.CENTER))
                addView(kit.text("حاکم  "+review.names[row.first],TextStyle.LABEL,Royal.ivory,Gravity.CENTER))
            }
            row.tricks.isEmpty() -> addView(kit.text(if(review.game==TableGame.SHALAM) "همه پاس دادند" else "نتیجهٔ ثبت دستی"))
            else -> {
                val suit=TableDesign.suits[row.trump]
                val role=when(review.game) {
                    TableGame.HOKM -> "حاکم  "+review.names[row.caller]
                    TableGame.MENFI -> "آغاز  "+review.names[row.first]
                    TableGame.SHALAM -> {
                        val maximum=row.points.sum()
                        val contract=when(row.contract) { maximum+10 -> "شلم دوبل"; maximum+5 -> "شلم"; else -> kit.n(row.contract) }
                        review.names[row.caller]+" • "+contract
                    }
                }
                addView(kit.text("$role   •   حکم $suit",TextStyle.LABEL_BOLD,Royal.ivory,Gravity.CENTER))
                val trick=row.tricks[cursor]
                val winner=trick.winner
                val count=row.tricks.size
                addView(kit.grid(3,listOf(
                    nav("دست قبل",cursor>0) { cursor--; host.refresh() },
                    kit.text(kit.n("دست ${cursor+1} از $count"),TextStyle.BODY_BOLD,Royal.goldLight,Gravity.CENTER),
                    nav("دست بعد",cursor+1<count) { cursor++; host.refresh() }
                )),kit.spaced())
                addView(kit.grid(4,trick.cards.mapIndexed { i,play ->
                    val color=if(play.seat==winner) Royal.turquoiseLight else Royal.ivory
                    kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
                        addView(kit.text(kit.n(i+1),TextStyle.LABEL,color,Gravity.CENTER))
                        addView(CourtCardView(host,play.card,art))
                        addView(kit.text(review.names[play.seat],TextStyle.LABEL_BOLD,color,Gravity.CENTER))
                    }
                }),kit.spaced())
                val firstTeam=row.tricks.take(cursor+1).count { it.winner%2==0 }
                addView(kit.text("برندهٔ دست • "+review.names[winner],TextStyle.HEADING,Royal.turquoiseLight,Gravity.CENTER))
                addView(kit.text(kit.n("تا این دست   •   تیم ۱  $firstTeam   •   تیم ۲  ${cursor+1-firstTeam}"),TextStyle.LABEL_BOLD,Royal.ivory,Gravity.CENTER))
                addView(kit.progress((cursor+1f)/count,Royal.turquoiseLight),kit.spaced())
            }
        }
        if(taken.sum()>0) {
            addView(kit.section(kit.n("مجموع دست‌ها در ${review.rounds.size} دور ثبت‌شده")))
            for(s in taken.indices.sortedByDescending { taken[it] }) {
                addView(kit.text(kit.n("${review.names[s]}   •   ${taken[s]} دست"),TextStyle.LABEL_BOLD))
                addView(kit.progress(taken[s].toFloat()/taken.sum(),if(s%2==0) Royal.goldLight else Royal.turquoiseLight),kit.spaced(3))
            }
        }
    }
}
