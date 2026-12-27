package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View

internal data class HokmReportRow(val number:Int,val ruler:String,val team:Int,val kind:String,
    val points:Int,val total:List<Int>)

/** One cumulative row per actual result. Legacy results without a trace have no invented ruler. */
internal fun CourtReview.hokmReportRows():List<HokmReportRow> {
    val deals=rounds.associateBy { it.number }
    val sum=IntArray(2)
    return scores.mapIndexed { i,delta->
        val deal=deals[i+1]
        val team=if(delta[0]>delta[1])0 else 1
        for(t in 0..1)sum[t]+=delta[t]
        val type=when {
            deal?.manualSweep!=null -> hokmWinName(deal.first,team,deal.manualSweep)
            deal!=null && delta[team]>1 -> hokmWinName(deal.first,team,true)
            else -> "برد"
        }
        HokmReportRow(i+1,deal?.let { names[it.first] }?:"—",team,type,delta[team],sum.toList())
    }
}

internal class HokmReportScreen(host:MainActivity,private val review:CourtReview,
    private val finished:Boolean):PlayScreen(host) {
    override val fitCourt get()=true
    override val adTarget get()="hokm"
    private val rows=review.hokmReportRows()
    private val pages=maxOf(1,(rows.size+5)/6)
    private var page=pages-1
    private fun divider()=View(host).apply {
        setBackgroundColor(ThemeEngine.spec.borderLow)
        layoutParams=android.widget.LinearLayout.LayoutParams(-1,kit.dp(1))
    }
    private val weights=floatArrayOf(.62f,1.43f,1.7f,.82f,.82f)
    private fun line(cells:List<String>,header:Boolean=false,marked:Int=-1)=kit.horizontal(Gravity.CENTER).apply {
        if(header)setBackgroundColor(ThemeEngine.spec.lapis)
        minimumHeight=kit.dp(if(header)38 else 47)
        for(i in cells.indices) {
            if(i!=0)addView(View(host).apply {setBackgroundColor(ThemeEngine.spec.borderLow)},kit.dp(1),-1)
            val color=when { header->Royal.goldLight;marked==i ->Royal.turquoiseLight;else->Royal.ivory }
            val style=if(header || i>=3)TextStyle.LABEL_BOLD else TextStyle.CAPTION
            addView(kit.weight(kit.text(kit.n(cells[i]),style,color,Gravity.CENTER,2).apply {
                setPadding(kit.dp(1),kit.dp(4),kit.dp(1),kit.dp(4))
            },weights[i]))
        }
    }
    private fun switch(label:String,step:Int)=kit.button(label,ButtonKind.SECONDARY,height=42){
        if(page+step in 0 until pages){page+=step;host.refresh()}
    }.apply { isEnabled=page+step in 0 until pages;alpha=if(isEnabled)1f else .38f }

    override fun build():View=scaffold("گزارش حکم",if(finished)"نتیجهٔ نهایی" else "در جریان",
        bottom=kit.button(if(finished)"بستن گزارش" else "بازگشت به میز",ButtonKind.PRIMARY,RoyalIcon.BACK){host.pop()}) {
        val total=rows.lastOrNull()?.total?:listOf(0,0)
        val winner=when {
            total[0]==total[1] -> -1
            (total[0]>total[1])==review.highWins -> 0
            else -> 1
        }
        addView(kit.panel(PanelStyle.FLAT,8).apply {
            for(i in 0..1) {
                val status=when {
                    !finished -> ""
                    winner==i -> "برنده"
                    else -> "بازنده"
                }
                addView(kit.horizontal().apply {
                    for(seat in listOf(i,i+2))addView(kit.avatar(review.avatars.getOrNull(seat)?:knownAvatar(review.names[seat]),24))
                    addView(kit.weight(kit.vertical().apply{
                        addView(kit.text(courtTeams(review.id,review.names).getOrElse(i){kit.n("تیم ${i+1}")},TextStyle.LABEL_BOLD,Royal.goldLight,maxLines=1))
                        addView(kit.text(review.names[i]+" و "+review.names[i+2],TextStyle.CAPTION,Royal.ivory,maxLines=2))
                    }))
                    addView(kit.text(status,TextStyle.LABEL_BOLD,if(winner==i)Royal.turquoiseLight else Royal.muted))
                    addView(kit.text(kit.n(total[i]),TextStyle.NUMBER_L,Royal.title,Gravity.CENTER),kit.dp(44),-2)
                },kit.fill())
            }
            val end=rows.lastOrNull()
            if(end!=null) {
                val note=if(!review.highWins)"تیم ${end.team+1} از هدف گذشت و باخت."
                    else "دور آخر  •  تیم ${end.team+1}  •  ${end.kind}  •  ${end.points} امتیاز"
                addView(divider())
                addView(kit.text(kit.n(note),TextStyle.LABEL_BOLD,if(review.highWins)Royal.goldLight else Royal.crimsonLight,Gravity.CENTER))
            }
        },kit.spaced(9))
        addView(kit.panel(PanelStyle.FLAT,4).apply {
            addView(line(listOf("دور","حاکم","نتیجه","تیم ۱","تیم ۲"),true))
            for(row in rows.drop(page*6).take(6)) {
                addView(divider())
                addView(line(listOf(row.number.toString(),row.ruler,"تیم ${row.team+1} • ${row.kind}\n${row.points} امتیاز",
                    row.total[0].toString(),row.total[1].toString()),marked=3+row.team).apply { tag="score-row-${row.number}" })
            }
            if(rows.isEmpty()) addView(kit.text("هنوز امتیازی ثبت نشده است.",TextStyle.BODY,Royal.muted,Gravity.CENTER),kit.spaced())
        },kit.spaced(8))
        if(pages>1)addView(kit.grid(3,listOf(switch("قبلی",-1),
            kit.text(kit.n("صفحه ${page+1} از $pages"),TextStyle.LABEL_BOLD,Royal.ivory,Gravity.CENTER),switch("بعدی",1))))
        if(rows.isNotEmpty())addView(kit.text("امتیاز هر تیم، جمع تا پایان همان دور است.",TextStyle.CAPTION,Royal.muted,Gravity.CENTER))
    }
}

internal fun MainActivity.archivedCourt(review:CourtReview):PlayScreen =
    if(review.game==TableGame.HOKM && review.rounds.all { it.tricks.isEmpty() })
        HokmReportScreen(this,review,true)
    else CourtReviewScreen(this,review)
