package com.meysam.divanemtiaz

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

internal enum class Implement { PEN, CHALK, STAMP, PLAIN }

// RGB without alpha, so the catalogue remains usable in local JVM rules tests.
internal enum class ScoreDesign(val key:String,val title:String,val tool:Implement) {
    PAPER("paper","دفتر و خودکار",Implement.PEN),
    CHALK("chalk","تخته‌گچی",Implement.CHALK),
    SEAL("seal","مهر دیوان",Implement.STAMP),
    CLASSIC("classic","کلاسیک",Implement.PLAIN),
    GRID("grid","دفتر شطرنجی",Implement.PEN),
    TICKET("ticket","بلیت سینما",Implement.STAMP),
    STARS("stars","آسمان شب",Implement.CHALK),
    NEWS("news","روزنامه",Implement.STAMP),
    BLOOM("bloom","شکوفه",Implement.PEN),
    PLAN("plan","نقشهٔ مهندسی",Implement.CHALK),
    WOOD("wood","چوب گردو",Implement.STAMP),
    PALACE("palace","کاخ فیروزه",Implement.PEN),
    DOTS("dots","دفتر نقطه‌ای",Implement.PEN),
    TARTAN("tartan","چهارخانه",Implement.STAMP),
    OCEAN("ocean","موج دریا",Implement.PEN),
    NEON("neon","نئون",Implement.CHALK),
    HONEY("honey","کندوی عسل",Implement.STAMP),
    INK("ink","طومار",Implement.PEN),
    COURT("court","زمین بازی",Implement.CHALK),
    POST("post","کارت پستال",Implement.STAMP),
    LEATHER("leather","چرم زرشکی",Implement.PEN),
    TILE("tile","کاشی هشت‌پر",Implement.STAMP),
    MOUNTAIN("peak","کوهستان",Implement.CHALK),
    TAPE("tape","نوار کاغذی",Implement.PEN);

    // Keep saved effect keys independent from the current app theme.
    val ground get()=Royal.panelTop
    val accent get()=Royal.goldLight
    val text get()=Royal.ivory
    val red get()=Royal.crimsonLight
    val green get()=Royal.turquoiseLight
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
    host.returnFromScore(session,index,ended,editIndex!=null)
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
                background=style.face(kit.density,if (isSelected) style.mix(style.accent,.12f) else style.ground,if(isSelected)style.accent else style.mix(style.text,.25f))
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

internal fun BoardScreen.designedScore(parent:LinearLayout,hidden:Boolean=false,detail:((Round)->String)?=null,
    summary:LinearLayout?=null,afterScene:Long=0L,reveal:Boolean=false):Boolean {
    val style=host.design(session.game)
    val index=newEntry
    newEntry=null
    if(style==ScoreDesign.CLASSIC && !session.usesMasks) {
        parent.addView(designButton(session.game),kit.spaced(8))
        return false
    }
    parent.addView(ScorePaper(this,style,session,hidden,index,onRow={ openRecord(it) },description=detail,summary=summary,afterScene=afterScene,reveal=reveal),kit.spaced(7))
    return true
}
