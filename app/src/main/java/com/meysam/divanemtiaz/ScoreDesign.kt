package com.meysam.divanemtiaz

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

internal enum class Implement { PEN, CHALK, STAMP, PLAIN }

// RGB without alpha, so the catalogue remains usable in local JVM rules tests.
internal enum class ScoreDesign(val key:String,val title:String,val tool:Implement,
    val rgb:Int,val pigment:Int,val light:Boolean=false) {
    PAPER("paper","دفتر و خودکار",Implement.PEN,0xfff8e6,0x174d9b,true),
    CHALK("chalk","تخته‌گچی",Implement.CHALK,0x133e36,0x94f8cb),
    SEAL("seal","مهر دیوان",Implement.STAMP,0x11223c,0xf5cc81),
    CLASSIC("classic","کلاسیک",Implement.PLAIN,0xfafafa,0x264676,true),
    GRID("grid","دفتر شطرنجی",Implement.PEN,0xf0f7ff,0x185287,true),
    TICKET("ticket","بلیت سینما",Implement.STAMP,0xffe6b9,0x743c1b,true),
    STARS("stars","آسمان شب",Implement.CHALK,0x121632,0xb5cdff),
    NEWS("news","روزنامه",Implement.STAMP,0xf2eee3,0x29343b,true),
    BLOOM("bloom","شکوفه",Implement.PEN,0xffedf1,0x88376c,true),
    PLAN("plan","نقشهٔ مهندسی",Implement.CHALK,0x103860,0x9befff),
    WOOD("wood","چوب گردو",Implement.STAMP,0x43291c,0xffda93),
    PALACE("palace","کاخ فیروزه",Implement.PEN,0x07343c,0x95ead7),
    DOTS("dots","دفتر نقطه‌ای",Implement.PEN,0xeff4e8,0x21644b,true),
    TARTAN("tartan","چهارخانه",Implement.STAMP,0x3f1427,0xffda9b),
    OCEAN("ocean","موج دریا",Implement.PEN,0xdef5f4,0x005f7c,true),
    NEON("neon","نئون",Implement.CHALK,0x170e2f,0x60ffe8),
    HONEY("honey","کندوی عسل",Implement.STAMP,0xffefbf,0x774108,true),
    INK("ink","طومار",Implement.PEN,0xecd4aa,0x673923,true),
    COURT("court","زمین بازی",Implement.CHALK,0x123928,0xc0f7a8),
    POST("post","کارت پستال",Implement.STAMP,0xfff9ea,0x1d5276,true),
    LEATHER("leather","چرم زرشکی",Implement.PEN,0x401923,0xfbd1a2),
    TILE("tile","کاشی هشت‌پر",Implement.STAMP,0x0b2548,0xffcf73),
    MOUNTAIN("peak","کوهستان",Implement.CHALK,0x1d3145,0xa9e7ff),
    TAPE("tape","نوار کاغذی",Implement.PEN,0xf7f2fe,0x61419a,true);

    val ground get()=rgb or -0x1000000
    val accent get()=pigment or -0x1000000
    val text get()=if(light)0xff202d39.toInt() else 0xfffcf6e8.toInt()
    val red get()=if(light)0xffa41e36.toInt() else 0xffff9f9e.toInt()
    val green get()=if(light)0xff00684e.toInt() else 0xff90efd2.toInt()
    companion object {
        fun resolve(game:GameType,key:String?)=values().firstOrNull { it.key==key } ?: when(game) {
            GameType.SHALAM,GameType.MENFI -> PAPER
            GameType.HEZARTAII -> SEAL
            GameType.DOLO -> CHALK
        }
    }
}

internal val Context.scorePrefs get() = getSharedPreferences("divan_score_designs_v1", Context.MODE_PRIVATE)
internal fun Context.design(game:GameType)=ScoreDesign.resolve(game,scorePrefs.getString(game.key,null))

internal data class EntryRow(val side:Side,val points:Int?,val total:Int?,val rank:Int?=null,
    val stage:Int?=null, val leading:Boolean=false,val failed:Boolean?=null)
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
            if(st!=null && rules.dolo.resetAfterElimination && !hidden)st.stageTotals[k] else null,k in leaders,if(game==GameType.MENFI)round?.let { it.score(k)<0 } else null)
    }
    return ScoreSheet(rows,label,hidden,round!=null)
}

internal fun Screen.commitEntry(session:GameSession,editIndex:Int?):Boolean {
    val ended=SessionOps.commitAndCheck(host,session)
    val index=editIndex ?: session.rounds.lastIndex
    host.returnFromScore(session,index,ended)
    return ended
}

internal fun Screen.chooseDesign(game:GameType)=chooseLook(game.key,game.title)
internal fun Screen.designButton(game:GameType)=designButton(game.key,game.title)
internal fun Screen.designButton(key:String,title:String):View {
    val label=if(key in partyGames)"طرح بازی" else "طرح ثبت امتیاز"
    return kit.button(label+"  •  "+host.skin(key).delivery.label,ButtonKind.SECONDARY,RoyalIcon.EDIT,42) {
        chooseLook(key,title)
    }.apply { tag="score-design";contentDescription="$label $title" }
}
internal fun Screen.chooseLook(key:String,title:String):android.app.Dialog {
    val party=key in partyGames
    val choices=if(party)partyDesigns else ScoreDesign.values().toList()
    var choice=host.skin(key)
    var page=choices.indexOf(choice).coerceAtLeast(0)/6
    val pages=(choices.size+5)/6
    val preview=kit.vertical(Gravity.CENTER_VERTICAL).apply { tag="design-preview";minimumHeight=kit.dp(155) }
    val controls=kit.vertical().apply { tag="skin-grid" }
    val sample=GameSession(0,GameType.SHALAM,listOf(Side("آوا",0),Side("نیما",6)),
        listOf(Round(RoundKind.FIXED,listOf(25,-15))),GameRules())
    val picked=kit.text("",TextStyle.CAPTION,Royal.muted,Gravity.CENTER)
    fun play() {
        picked.text=choice.delivery.label+"   •   تکرار پیش‌نمایش"
        preview.removeAllViews()
        preview.background=null
        when {
            choice==ScoreDesign.CLASSIC -> preview.addView(kit.horizontal().apply {
                sample.sides.forEachIndexed { i,side->
                    if(i>0)addView(kit.hgap(6))
                    addView(kit.weight(sideScoreCard(side,kit.signed(sample.rounds[0].score(i)),null,false,null)))
                }
            })
            party -> {
                preview.background=LedgerStock(choice,kit.density)
                val demo=when(key){"panto"->"برج میلاد";"spy"->"کتابخانه";else->"کارآگاه"}
                val prompt=when(key){"panto"->"واژهٔ اجرا";"spy"->"کلمهٔ مخفی";else->"نقش شما"}
                preview.addView(kit.text(prompt,TextStyle.LABEL_BOLD,choice.accent,Gravity.CENTER))
                preview.addView(present(kit.text(demo,TextStyle.DISPLAY,choice.text,Gravity.CENTER),
                    100,true,choice,1600),LinearLayout.LayoutParams(-1,kit.dp(70)))
                if(key=="panto")preview.addView(MotionNumber(this,choice).display(6,true,620),-1,kit.dp(40))
            }
            else -> {
                preview.background=LedgerStock(choice,kit.density)
                preview.addView(ScorePaper(this,choice,sample,false,0,preview=true))
            }
        }
    }
    fun display() {
        controls.removeAllViews()
        val cards=choices.drop(page*6).take(6).map { style ->
            kit.chip((if(style==choice)"✓ " else "")+style.delivery.label,false) {
                choice=style;play();display()
            }.apply {
                tag="choose-"+style.key
                isSelected=choice==style
                setTextColor(style.text)
                background=style.face(kit.density,style.ground,if(isSelected)style.accent else style.mix(style.text,.25f))
                if(isSelected)(background as android.graphics.drawable.GradientDrawable).setStroke(kit.dp(2),style.accent)
            }
        }
        controls.addView(kit.grid(2,cards,5))
        controls.addView(kit.grid(3,listOf(
            kit.button("قبلی",ButtonKind.SECONDARY,height=39){page=(page+pages-1)%pages;display()}.apply {tag="design-prev"},
            kit.text(kit.n("${page+1} از $pages"),TextStyle.LABEL_BOLD,Royal.ivory,Gravity.CENTER),
            kit.button("بعدی",ButtonKind.SECONDARY,height=39){page=(page+1)%pages;display()}.apply {tag="design-next"}
        )),kit.fill().apply { topMargin=kit.dp(7) })
    }
    picked.setOnClickListener { play() }
    preview.setOnClickListener { play() }
    play();display()
    val body=kit.vertical().apply {
        tag="look-chooser"
        addView(preview,kit.spaced(9));addView(controls,kit.spaced(5))
        addView(picked)
    }
    return kit.dialog((if(party)"طرح بازی" else "طرح ثبت امتیاز")+" • "+title,body=body,actions=listOf(
        DialogAction("انتخاب برای "+title,ButtonKind.PRIMARY) {
            host.scorePrefs.edit().putString(key,choice.key).apply()
            host.refresh()
        },DialogAction("انصراف",ButtonKind.GHOST))).also { it.show() }
}

internal fun BoardScreen.designedScore(parent:LinearLayout,hidden:Boolean=false,detail:((Round)->String)?=null):Boolean {
    val style=host.design(session.game)
    val index=newEntry
    newEntry=null
    if(style==ScoreDesign.CLASSIC) {
        parent.addView(designButton(session.game),kit.spaced(8))
        return false
    }
    parent.addView(ScorePaper(this,style,session,hidden,index,onRow={ openRecord(it) },description=detail),kit.spaced(7))
    return true
}
