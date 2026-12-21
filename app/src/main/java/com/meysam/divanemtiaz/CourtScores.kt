package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

internal fun Screen.pickSeat(i:Int,count:Int,names:MutableList<String>,avatars:MutableList<Int>):View =
    kit.iconButton(RoyalIcon.USER,"از فهرست • "+names[i],ButtonKind.CHIP,38) {
        val used=names.take(count).filterIndexed { index,_ -> index!=i }
        rosterPicker(false,unavailable=used.toSet()) { entry ->
            val name=entry.name.trim()
            if(name.length !in 1..32 || used.any{TeamIdentity.person(it)==TeamIdentity.person(name)}) {
                kit.toast("نام تکراری یا بلند است")
            } else {
                names[i]=name
                avatars[i]=entry.avatar
                host.refresh()
            }
        }
    }

internal fun Screen.resetSeat(i:Int,robot:Boolean,names:MutableList<String>,avatars:MutableList<Int>) {
    val prefix=if(robot) "ربات " else "بازیکن "
    val other=names.filterIndexed{index,_->index!=i}
    names[i]=generateSequence(i+1){it+1}.map{prefix+kit.n(it)}.first { it !in other }
    avatars[i]=10001+i
}

internal fun Screen.trickReview(cards:List<Played>,winner:Int,names:List<String>,art:DeckArt) {
    val body=kit.grid(if(cards.size>4) 3 else cards.size,cards.mapIndexed { i,p ->
        kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
            addView(CourtCardView(host,p.card,art,chosen=p.seat==winner,limit=if(cards.size>6)42 else 56))
            addView(kit.text(kit.n(i+1)+" • "+names[p.seat],TextStyle.LABEL_BOLD,
                if(p.seat==winner) Royal.turquoiseLight else Royal.ivory,Gravity.CENTER))
        }
    })
    kit.dialog("دور قبلی","برنده • "+names[winner],body,listOf(DialogAction("بستن"))).show()
}

internal fun Screen.refereeLine(style:PanelStyle,compact:Boolean=false)=kit.horizontal().apply {
    background=PanelDrawable(kit.density,style,14f)
    val side=kit.dp(if(compact)4 else 10)
    setPadding(side,kit.dp(5),side,kit.dp(if(compact)6 else 8))
    layoutParams=kit.spaced(4)
}

internal fun Screen.scoreSheet(names:List<String>,avatars:List<Int>,bots:List<Boolean>,
                               columns:List<String>,heading:String="بازیکن",values:(Int)->List<String>):View =
    kit.panel(PanelStyle.RAISED,5).apply {
        fun line(name:String,avatar:Int?,cells:List<String>,robot:Boolean=false) =
            refereeLine(if(avatar==null)PanelStyle.SELECTED else PanelStyle.FLAT,true).apply {
                val header=avatar==null
                addView(kit.weight(kit.horizontal().apply {
                    if(avatar!=null) {
                        addView(kit.avatar(avatar,24))
                        addView(kit.hgap(3))
                    }
                    addView(kit.weight(kit.text(if(robot) "$name • ربات" else name,
                        TextStyle.LABEL_BOLD,if(header)Royal.goldLight else Royal.ivory)))
                },2.3f))
                cells.forEachIndexed { index,c ->
                    addView(View(host).apply { setBackgroundColor(Royal.alpha(Royal.gold,.35f)) },
                        LinearLayout.LayoutParams(kit.dp(1),kit.dp(24)))
                    addView(kit.weight(kit.text(c,if(header)TextStyle.LABEL_BOLD else TextStyle.BODY_BOLD,
                        if(header)Royal.goldLight else if(index==cells.lastIndex)Royal.turquoiseLight else Royal.ivory,
                        Gravity.CENTER),if(index==cells.lastIndex)1.24f else 1f))
                }
            }
        addView(line(heading,null,columns),kit.spaced(3))
        names.indices.forEach { i -> addView(line(names[i],avatars[i],values(i),bots[i]),kit.spaced(if(names.size>10)0 else 2)) }
    }
