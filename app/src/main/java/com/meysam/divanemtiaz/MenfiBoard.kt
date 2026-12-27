package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View

/** Uses only public events, so the same panel and replay are safe on guest phones. */
internal fun PlayScreen.menfiBoard(v:SeatView,names:List<String>,totals:List<Int>,viewer:Int,
    round:Int,art:DeckArt,declared:List<Estimate?> = emptyList(),compact:Boolean=false,concealed:Boolean=false):View=kit.vertical().apply {
    val seats=v.bySeat
    val diff=if(concealed)"•••" else kotlin.math.abs(totals[0]-totals[1])
    val remaining=13-v.archive.size
    val order=listOf(viewer%2,1-viewer%2)
    if(!compact || v.archive.isNotEmpty() || v.phase!=Phase.PLAY) {
        addView(kit.grid(2,order.map { team ->
            val n=v.needed(team)
            val state=when {
                n==null -> "در انتظار تعهد"
                n==0 -> "تعهد محقق شد"
                v.unreachable(team) -> "تعهد ناممکن"
                else -> "$n دست لازم"
            }
            val success=n==0
            kit.text(kit.n(state),TextStyle.BODY_BOLD,if(success) Royal.turquoiseLight else Royal.goldLight,Gravity.CENTER)
        }))
        addView(kit.text(kit.n("دور $round   •   اختلاف $diff   •   $remaining دست مانده   •   پیک"),TextStyle.LABEL,Royal.ivory,Gravity.CENTER))
    }
    if(v.phase==Phase.END) {
        for(team in order) {
            val a=team
            val b=team+2
            val result=if(v.needed(team)==0) "موفق" else "ناموفق"
            addView(kit.panel(PanelStyle.FLAT,8).apply {
                addView(kit.grid(2,listOf(a,b).map { seat ->
                    kit.text(kit.n("${names[seat]} • ${seats[seat]} دست"),TextStyle.BODY_BOLD,Royal.ivory,Gravity.CENTER)
                }))
                addView(kit.text(kit.n("جمع ${v.wins[team]} از تعهد ${v.commitments[team]}   •   $result"),TextStyle.LABEL,Royal.goldLight,Gravity.CENTER))
                if(!concealed){
                    val score=requireNotNull(v.scores)[team]
                    addView(kit.text(kit.n("قبلی ${totals[team]-score}   •   این دور ${kit.signed(score)}   •   کل ${totals[team]}"),TextStyle.BODY_BOLD,Royal.turquoiseLight,Gravity.CENTER))
                }
            },kit.spaced(5))
        }
    }
    if(v.archive.isEmpty() && v.phase==Phase.PLAY) {
        val opponent=1-viewer%2
        val total=v.commitments[opponent]
        if(total!=null) addView(kit.panel(PanelStyle.SELECTED,5).apply {
            addView(kit.text(kit.n("تیم حریف گفته $total دست"),TextStyle.HEADING,Royal.goldLight,Gravity.CENTER))
            val details=listOf(opponent,opponent+2).mapNotNull { i ->
                declared.getOrNull(i)?.let { "${names[i]} گفت ${it.label()}" }
            }
            if(details.size==2) addView(kit.text(kit.n(details.joinToString("   •   ")),TextStyle.LABEL_BOLD,Royal.ivory,Gravity.CENTER))
        })
    }
    if(v.archive.isNotEmpty()) {
        val label=kit.n("مرور ${v.archive.size} دست   •   برندهٔ آخر  ${names[v.archive.last().winner]}")
        addView(kit.button(label,ButtonKind.GHOST,height=40) {
            val body=kit.vertical()
            for(i in v.archive.indices.reversed()) {
                val row=v.archive[i]
                body.addView(kit.section(kit.n("دست ${i+1}   •   برنده  ${names[row.winner]}")))
                body.addView(kit.grid(4,row.cards.mapIndexed { index,play ->
                    kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
                        addView(CourtCardView(host,play.card,art))
                        val name=kit.n("${index+1}  ${names[play.seat]}")
                        addView(kit.text(name,TextStyle.LABEL,if(play.seat==row.winner) Royal.turquoiseLight else Royal.ivory,Gravity.CENTER))
                    }
                }))
            }
            kit.dialog("مرور دست‌های این دور",body=body,actions=listOf(DialogAction("بستن"))).show()
        })
    }
}
