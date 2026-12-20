package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View

internal class SevenReviewScreen(host:MainActivity,private val m:SevenMatch):PlayScreen(host) {
    private var cursor=0
    private val last=m.rev
    private val look=TableLook(this)
    private fun seek(next:Int) {
        cursor=next.coerceIn(0,last)
        host.refresh()
    }
    private fun describe(a:SevenPublicAction?,r:SevenRoster):String {
        if(a==null) return "پخش اولیه"
        if(a.kind=="next") return "پخش دور بعد"
        if(a.kind=="cover") return "ربات جایگزین "+r.names[a.seat]
        if(a.kind!="move") return "ثبت نتیجه"
        val player=r.names[a.seat]
        if(a.card==-1) return player+" • گرفتن ورق"
        if(a.card==-2) return player+" • رد نوبت"
        return player+" • "+TableDesign.spoken(a.card%52)+
            (if(a.suit in 0..3) " • خال "+TableDesign.suits[a.suit] else "")+
            (if(a.target in r.names.indices) " • جریمهٔ "+r.names[a.target] else "")+
            (if(a.call) " • اعلام تک" else "")
    }
    override fun build():View {
        val frame=m.reviewFrame(cursor)
        val v=frame.view
        return scaffold("مرور هفت‌خبیث",kit.n("حرکت "+cursor+" از "+last),
            bottom=kit.grid(2,listOf(
                kit.button("حرکت قبل",ButtonKind.SECONDARY) { seek(cursor-1) },
                kit.button("حرکت بعد") { seek(cursor+1) }
            ))) {
            addView(kit.text(describe(frame.action,v.roster),TextStyle.HEADING,Royal.goldLight,Gravity.CENTER),kit.spaced())
            addView(kit.grid(2,listOf(
                kit.button("آغاز",ButtonKind.GHOST) { seek(0) },
                kit.button("پایان",ButtonKind.GHOST) { seek(last) }
            )),kit.spaced())
            if(v.ended) addView(sevenResult(v.roster,v.totals,v.out,v.last,v.winners),kit.spaced())
            addView(sevenTable(v,look,false,null,false){})
        }
    }
}
