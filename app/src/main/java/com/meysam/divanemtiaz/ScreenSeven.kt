package com.meysam.divanemtiaz

import android.os.Handler
import android.os.Looper
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/** Handoff-safe interface for the configurable Haft Khabis rule engine. */
internal class SevenSetup(host:MainActivity, private val manualFirst:Boolean=false):PlayScreen(host) {
    private val book=SevenBook(host.repo.store)
    private var count=4
    private val names=MutableList(7) { "بازیکن "+kit.n(it+1) }
    private val avatars=MutableList(7) { 10001+it }
    private val bots=MutableList(7) { it!=0 }
    private var rules=host.repo.store.get("sevens_preset")?.let { raw ->
        runCatching { SevenRules.decode(org.json.JSONObject(raw)) }.getOrNull()
    }?:SevenRules()
    private var skill=Skill.NORMAL
    private var mode=if(manualFirst) "manual" else "local"
    private var settingsOpen=false

    private fun start(nextMode:String) {
        val n=names.take(count)
        if(n.any { it.isBlank() } || n.distinct().size!=count) {
            kit.toast("برای هر بازیکن نام متفاوتی وارد کنید")
            return
        }
        val controls=when(nextMode) {
            "manual" -> List(count) { false }
            "practice" -> List(count) { it!=0 }
            else -> bots.take(count)
        }
        if(nextMode=="network" && controls.count { !it }<2) {
            kit.toast("برای بازی چندگوشی حداقل دو بازیکن انسانی لازم است")
            return
        }
        val chosenSkill=if(controls.any { it }) skill else Skill.NORMAL
        val roster=runCatching { SevenRoster(n,avatars.take(count),controls,rules,nextMode,chosenSkill) }.getOrNull()
        if(roster==null) { kit.toast("ترکیب بازیکنان و قوانین را بررسی کنید"); return }
        Gate.open(this,if(nextMode=="manual") "referee.sevens" else "play.sevens") {
            fun begin() {
                val m=SevenMatch(roster)
                book.save(m)
                if(nextMode=="network") BoardNetwork.sevens(host,m) else host.push(SevenScreen(host,m))
            }
            if(controls.any { it }) Gate.open(this,chosenSkill.key) { begin() } else begin()
        }
    }

    override fun build():View=scaffold("هفت‌خبیث","ورق، شانس و تصمیم",
        bottom=kit.button(if(mode=="manual") "ثبت امتیاز" else if(mode=="network") "ساخت اتاق" else "شروع",
            icon=RoyalIcon.PLAY) { start(mode) }) {
        addView(kit.panel(PanelStyle.RAISED).apply {
            addView(kit.text("هفت‌خبیث",TextStyle.TITLE,Royal.goldLight,Gravity.CENTER))
            addView(kit.grid(4,listOf(5,19,35,51).map { CourtCardView(host,it,DeckArt.QAJAR,limit=66) }))
            addView(kit.text("اول ورق‌هایتان را تمام کنید؛ کمترین امتیاز منفی برنده است.",TextStyle.BODY,Royal.ivory,Gravity.CENTER))
        },kit.spaced())
        addView(kit.grid(2,listOf(
            "local" to "بازی نوبتی",
            "practice" to "تمرین با ربات",
            "manual" to "ثبت امتیاز"
        ).plus(if(BoardNetwork.available()) listOf("network" to "چند گوشی") else emptyList()).map { (key,title) ->
            kit.chip(title,key==mode) { mode=key; if(mode=="network" && bots.take(count).count { !it }<2) bots[1]=false; host.refresh() }
        }),kit.spaced())
        if(BoardNetwork.available()) addView(kit.button("پیوستن به اتاق",ButtonKind.SECONDARY,RoyalIcon.PLAYERS) {
            Gate.open(this@SevenSetup,"play.sevens") { BoardNetwork.sevens(host,null) }
        })
        else addView(browserConnectNotice(),kit.spaced())
        addView(kit.stepperRow("بازیکنان","با بیش از پنج نفر، دو دستهٔ ۵۲ ورقی",count,2,7,1) {
            count=it
            if(mode=="network" && bots.take(count).count { !it }<2) bots[1]=false
            host.refresh()
        })
        for(i in 0 until count) addView(kit.horizontal().apply {
            addView(kit.avatar(avatars[i],42).apply {
                contentDescription="تصویر "+names[i]
                setOnClickListener {
                    avatarPicker(avatars[i]) { avatar -> avatars[i]=avatar; host.refresh() }.show()
                }
            })
            addView(kit.weight(kit.button(names[i],ButtonKind.GHOST) {
                kit.textPrompt("نام بازیکن",names[i]) { raw ->
                    val name=raw.trim().take(32)
                    if(name.isBlank() || names.take(count).withIndex().any { it.index!=i && it.value==name })
                        kit.toast("نام بازیکن خالی یا تکراری نباشد")
                    else { names[i]=name; host.refresh() }
                }
            }))
            if(i==0 || !(mode=="practice") && !bots[i]) addView(pickSeat(i,count,names,avatars))
            if(i!=0 && mode in listOf("local","network"))
                addView(kit.chip(if(bots[i]) "ربات" else "انسان",bots[i]) { bots[i]=!bots[i];resetSeat(i,bots[i],names,avatars);host.refresh() })
            else addView(kit.text(if(i>0 && mode=="practice") "ربات" else "انسان",TextStyle.LABEL,Royal.muted))
        },kit.spaced(5))
        if(mode!="manual" && (mode=="practice" || bots.take(count).any { it })) {
            addView(skillControl(skill) { skill=it },kit.spaced())
        }
        addView(kit.button(if(settingsOpen) "بستن تنظیمات" else "قوانین بازی",ButtonKind.SECONDARY,RoyalIcon.RULES) {
            settingsOpen=!settingsOpen; host.refresh()
        },kit.spaced())
        addView(kit.text(if(rules.rounds==0) kit.n("پایان در آستانهٔ ${rules.limit} امتیاز منفی"+if(rules.eliminate) " • حذف بازیکن" else "")
            else kit.n("${rules.rounds} دور"),TextStyle.LABEL_BOLD,Royal.goldLight,Gravity.CENTER))
        if(settingsOpen) {
            addView(kit.grid(3,listOf(
                SevenRules() to "امتیازی",
                SevenRules(eliminate=true) to "حذفی",
                SevenRules(rounds=1) to "تک‌دور"
            ).map { (preset,title) -> kit.chip(title,rules==preset) { rules=preset; host.refresh() } }),kit.spaced())
            addView(kit.text("این presetها محلی و قابل تغییرند؛ قواعد قبل از مسابقه با همه بازیکنان بررسی شوند.",TextStyle.LABEL,Royal.muted))
            addView(kit.choiceRow("نوع مسابقه",null,listOf(0 to "حد امتیاز",1 to "تعداد دور"),if(rules.rounds==0) 0 else 1) {
                rules=if(it==1) rules.copy(eliminate=false,rounds=3) else rules.copy(rounds=0)
                host.refresh()
            })
            if(rules.rounds==0) {
                addView(kit.stepperRow("حد امتیاز منفی",null,rules.limit,20,2000,10) { rules=rules.copy(limit=it) })
                addView(kit.switchRow("حذف در آستانه", "ادامه تا یک بازیکن باقیمانده",rules.eliminate) { rules=rules.copy(eliminate=it) })
            } else addView(kit.stepperRow("تعداد دور",null,rules.rounds,1,30,1) { rules=rules.copy(rounds=it) })
            addView(kit.switchRow("زنجیرهٔ هفت", "هفت بعدی جریمهٔ ورق را بیشتر می‌کند.",rules.stack) { rules=rules.copy(stack=it) })
            addView(kit.switchRow("دو ویژه", "دادن یک ورق جریمه به بازیکن دلخواه.",rules.twos) { rules=rules.copy(twos=it) })
            addView(kit.switchRow("اعلام تک", "اگر یک ورق باقی ماند تک اعلام کنید.",rules.lastCall) { rules=rules.copy(lastCall=it) })
            addView(kit.switchRow("پایان با سرباز", "امتیازهای منفی دیگران دو برابر شوند.",rules.doubleJack) { rules=rules.copy(doubleJack=it) })
            addView(kit.button("بازنشانی قواعد",ButtonKind.GHOST,RoyalIcon.UNDO) { rules=SevenRules(); host.refresh() })
            addView(kit.text(sevenRulesText(rules),TextStyle.BODY))
            addView(kit.button("ذخیرهٔ پروفایل قواعد",ButtonKind.SECONDARY,RoyalIcon.SAVE) {
                host.repo.store.write(mapOf("sevens_preset" to rules.encode().toString()))
                kit.toast("قواعد انتخابی ذخیره شد")
            })
        }
        addView(kit.button("راهنمای بازی",ButtonKind.GHOST,RoyalIcon.RULES) {
            kit.dialog("قواعد انتخابی",sevenRulesText(rules),actions=listOf(DialogAction("بستن"))).show()
        })
        addView(kit.button("جام و لیگ",ButtonKind.SECONDARY,RoyalIcon.LEAGUE) {
            host.push(SevenLeagueList(host,rules))
        },kit.spaced())
        val saved=book.ids().mapNotNull { id -> runCatching { book.read(id) }.getOrNull() }
        if(saved.isNotEmpty()) {
            addView(kit.section("ادامه و تاریخچه",RoyalIcon.HISTORY))
            saved.forEach { addView(sevenRow(it),kit.spaced(6)) }
        }
    }
}

internal fun sevenRulesText(r:SevenRules):String = buildString {
    append("هر نفر ۷ ورق می‌گیرد. ورقی هم‌خال یا هم‌رتبهٔ ورق رو بازی کنید. سرباز خال جدید را انتخاب می‌کند. اگر ورق مجاز ندارید، یک ورق بکشید؛ در صورت مجاز بودن همان ورق، آن را بازی کنید یا نوبت را رد کنید.\n\n")
    append("۷: دو ورق جریمه"+if(r.stack) "؛ با هفت دیگری دو ورق دیگر اضافه می‌شود.\n" else "؛ دریافت جریمه نوبت را می‌گیرد.\n")
    append("۸: نوبت دوباره • ۱۰: تغییر جهت • آس: رد کردن نوبت بعدی.\n")
    if(r.twos) append("۲: یک ورق جریمه برای بازیکن دلخواه.\n")
    if(r.lastCall) append("پیش از بازی ورق ماقبل آخر، تک اعلام کنید؛ فراموشی جریمه دارد.\n")
    append("با خالی شدن دست، دور پایان می‌یابد. ورق‌های باقیمانده امتیاز منفی دارند؛ آس ۱۱، سرباز ۲۰، بی‌بی ۳، شاه ۴ و بقیه به ارزش عددی خود.")
    if(r.doubleJack) append(" در پایان با سرباز، جریمهٔ دیگران دوبرابر می‌شود.")
}

internal fun Screen.sevenRow(m:SevenMatch):View {
    val desc=when(m.roster.mode) {
        "manual" -> "داوری حضوری"; "practice" -> "تمرین"; "network" -> "چند گوشی"; else -> "بازی آفلاین"
    }
    return kit.listRow(kit.iconChip(if(m.complete) RoyalIcon.TROPHY else RoyalIcon.PLAY),
        "هفت‌خبیث • "+desc+if(m.complete) " • پایان" else " • ادامه",
        kit.n("دور ${m.round} • "+m.roster.names.indices.joinToString("، ") { "${m.roster.names[it]}: ${m.totals[it]}" })) {
        if(m.roster.mode=="network" && !m.complete) {
            if(BoardNetwork.available()) BoardNetwork.sevens(host,m) else kit.toast("ادامهٔ اتاق در اپ اندروید امکان‌پذیر است")
        } else host.push(SevenScreen(host,m))
    }
}

internal fun Screen.sevenResult(roster:SevenRoster,totals:List<Int>,out:List<Boolean>,last:List<Int>,winners:List<Int>):View =
    kit.panel(PanelStyle.RAISED).apply {
        if(winners.isNotEmpty()) {
            addView(kit.iconChip(RoyalIcon.TROPHY),LinearLayout.LayoutParams(kit.dp(56),kit.dp(56)).apply { gravity=Gravity.CENTER_HORIZONTAL })
            addView(kit.text(if(winners.size>1) "برندگان مشترک" else "برندهٔ مسابقه",TextStyle.TITLE,Royal.goldLight,Gravity.CENTER))
            addView(kit.text(winners.joinToString(" و ") { roster.names[it] },TextStyle.HEADING,Royal.turquoiseLight,Gravity.CENTER))
        } else addView(kit.text("پایان دور",TextStyle.TITLE,Royal.goldLight,Gravity.CENTER))
        roster.names.indices.sortedWith(compareBy<Int> { out[it] }.thenBy { totals[it] }).forEach { i ->
            addView(kit.listRow(kit.avatar(roster.avatars[i],38),roster.names[i]+if(out[i]) " • حذف‌شده" else "",
                kit.n("این دور: ${last.getOrElse(i) { 0 }}  •  مجموع: ${totals[i]} منفی"),
                titleColor=if(i in winners) Royal.goldLight else Royal.ivory))
        }
    }

/** This sees only the supplied seat's observation. Duplicate cards in a two-deck
 * game retain separate identities for commands, but share the classic 52 faces. */
private class SevenBackView(host:MainActivity,private val blue:Boolean):View(host) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onMeasure(w:Int,h:Int) { setMeasuredDimension(MeasureSpec.getSize(w),
        (MeasureSpec.getSize(w)*1.62f).toInt().coerceAtMost((resources.displayMetrics.density*130).toInt())) }
    override fun onDraw(canvas:Canvas) {
        val cardWidth=minOf(width*.84f,height*.6f)
        val cardHeight=cardWidth*1.52f
        val x=(width-cardWidth)/2; val y=(height-cardHeight)/2
        val rect=RectF(x,y,x+cardWidth,y+cardHeight)
        paint.color=Color.argb(135,0,0,0); paint.style=Paint.Style.FILL
        canvas.drawRoundRect(RectF(rect.left+3,rect.top+5,rect.right+3,rect.bottom+5),cardWidth*.09f,cardWidth*.09f,paint)
        paint.color=0xffead5a2.toInt()
        canvas.drawRoundRect(rect,cardWidth*.09f,cardWidth*.09f,paint)
        rect.inset(cardWidth*.045f,cardWidth*.045f)
        paint.color=if(blue) 0xff19335a.toInt() else 0xff743047.toInt()
        canvas.drawRoundRect(rect,cardWidth*.07f,cardWidth*.07f,paint)
        paint.style=Paint.Style.STROKE; paint.color=0xffe6c77e.toInt(); paint.strokeWidth=cardWidth*.016f
        for(i in 1..6) {
            val r=cardWidth*i*.047f
            canvas.drawCircle(rect.centerX(),rect.centerY(),r,paint)
            canvas.save()
            canvas.rotate(i*30f,rect.centerX(),rect.centerY())
            canvas.drawOval(RectF(rect.centerX()-cardWidth*.09f,rect.centerY()-cardWidth*.31f,
                rect.centerX()+cardWidth*.09f,rect.centerY()+cardWidth*.31f),paint)
            canvas.restore()
        }
        paint.style=Paint.Style.FILL
    }
}

private fun SevenMove.label(roster:SevenRoster):String = when {
    card == -1 -> "گرفتن ورق"
    card == -2 -> "رد نوبت"
    else -> buildString {
        append(TableDesign.spoken(card%52))
        if(suit in 0..3) append(" • خال "+TableDesign.suits[suit])
        if(target in roster.names.indices) append(" • جریمهٔ "+roster.names[target])
        if(call) append(" • تک")
    }
}

internal fun PlayScreen.sevenTable(v:SevenView,look:TableLook,interactive:Boolean,hint:SevenMove?=null,
    showHand:Boolean=true,onMove:(SevenMove)->Unit):View=kit.vertical().apply {
    val r=v.roster
    val enabled=interactive && !v.ended && v.turn==v.seat
    fun choose(choices:List<SevenMove>) {
        if(!enabled || choices.isEmpty()) return
        val card=choices.first().card
        if(choices.size==1) {
            val move=choices.single()
            kit.confirm("تأیید حرکت",move.label(r)+"؟") { onMove(move) }
            return
        }
        lateinit var dialog:android.app.Dialog
        val options=kit.vertical().apply {
            for(move in choices) addView(kit.button(move.label(r),
                if(move==hint) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                dialog.dismiss(); onMove(move)
            },kit.spaced(4))
        }
        dialog=kit.dialog(if(card>=0) TableDesign.spoken(card%52) else "انتخاب حرکت",
            "خال، هدف جریمه یا اعلام تک را تأیید کنید.",options,listOf(DialogAction("لغو")))
        dialog.show()
    }
    addView(kit.panel(PanelStyle.RAISED,8).apply {
        addView(kit.text("نوبت "+r.names[v.turn],TextStyle.TITLE,Royal.goldLight,Gravity.CENTER))
        addView(kit.text(kit.n("دور ${v.round} • "+if(v.direction>0) "جهت ↻" else "جهت ↺"),
            TextStyle.LABEL,Royal.muted,Gravity.CENTER))
        val seats=r.names.indices.map { i -> kit.panel(if(i==v.turn) PanelStyle.SELECTED else PanelStyle.FLAT,5).apply {
            addView(kit.avatar(r.avatars[i],37),LinearLayout.LayoutParams(kit.dp(37),kit.dp(37)).apply { gravity=Gravity.CENTER_HORIZONTAL })
            addView(kit.text(r.names[i],TextStyle.LABEL_BOLD,Royal.ivory,Gravity.CENTER,1))
            addView(kit.text(if(v.out[i]) "حذف‌شده" else kit.n("${v.counts[i]} ورق   •   ${v.totals[i]}−"),TextStyle.CAPTION,Royal.goldLight,Gravity.CENTER))
        } }
        addView(kit.grid(if(seats.size<5) 2 else 3,seats,4),kit.spaced(5))
        val suit=TableDesign.suits.getOrNull(v.suit)
        if(suit!=null) addView(kit.text("خال فعال • "+suit,TextStyle.HEADING,Royal.turquoiseLight,Gravity.CENTER))
        addView(kit.grid(2,listOf(
            kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
                if(v.top>=0) addView(CourtCardView(host,v.top%52,look.art,limit=86).apply {
                    setOnClickListener { look.zoom(v.top%52) }
                })
                addView(kit.text("ورق رویی",TextStyle.LABEL_BOLD,Royal.goldLight,Gravity.CENTER))
            },kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
                addView(SevenBackView(host,look.blue).apply {
                    contentDescription=kit.n("دستهٔ ورق • ${v.stock} برگ")
                    if(enabled && v.legal.any { it.card==-1 }) setOnClickListener { choose(v.legal.filter { it.card==-1 }) }
                })
                addView(kit.text(kit.n("دسته • ${v.stock} برگ"),TextStyle.LABEL,Royal.ivory,Gravity.CENTER))
            }
        )),kit.spaced(3))
        if(v.debt>0) addView(kit.text(kit.n("جریمهٔ در انتظار: ${v.debt} برگ"),TextStyle.BODY_BOLD,Royal.goldLight,Gravity.CENTER))
    },kit.spaced(6))
    if(showHand && v.hand.isNotEmpty()) {
        val legal=if(enabled) v.legal.filter { it.card>=0 }.groupBy { it.card } else emptyMap()
        addView(kit.text(kit.n("ورق‌های شما • ${v.hand.size} برگ"),TextStyle.HEADING))
        val sorted=if(look.byRank) v.hand.sortedWith(compareBy({ it%13 },{ it%52/13 },{ it })) else v.hand.sortedWith(compareBy({ it%52 },{ it }))
        addView(kit.grid(if(look.large) 3 else 5,sorted.map { id ->
            CourtCardView(host,id%52,look.art,chosen=id==hint?.card,legal=id in legal,limit=98).apply {
                setOnClickListener {
                    val moves=legal[id]
                    if(moves.isNullOrEmpty()) {
                        if(enabled) kit.toast("این ورق در نوبت فعلی مجاز نیست") else look.zoom(id%52)
                    } else choose(moves)
                }
                setOnLongClickListener { look.zoom(id%52); true }
            }
        },3).apply { layoutDirection=View.LAYOUT_DIRECTION_LTR },kit.spaced(5))
        if(enabled) addView(kit.text("روی ورق مجاز بزنید؛ سپس حرکت را تأیید کنید.",TextStyle.LABEL,Royal.turquoiseLight,Gravity.CENTER))
    }
    if(enabled) {
        val other=v.legal.filter { it.card<0 }.groupBy { it.card }.values.toList()
        if(other.isNotEmpty()) addView(kit.grid(other.size.coerceAtLeast(1),other.map { moves ->
            kit.button(moves.first().label(r),ButtonKind.PRIMARY) { choose(moves) }
        }),kit.spaced(5))
    }
}

internal class SevenScreen(host:MainActivity,private val m:SevenMatch):PlayScreen(host) {
    private val r=m.roster
    private val book=SevenBook(host.repo.store)
    private val look=TableLook(this)
    private val handler=Handler(Looper.getMainLooper())
    private val bot=BotTurn()
    private val shared=r.bots.count { !it }>1
    private var revealed=-1
    private var hint:SevenMove?=null
    private var hintText:String?=null
    private var manualPoints=MutableList(r.names.size) { 0 }
    private val reply=Runnable {
        if(host.current!==this || !host.adForeground || m.ended || m.complete || !m.controllers[m.turn]) return@Runnable
        val v=m.view(m.turn)
        if(v.legal.isEmpty()) return@Runnable
        bot.think(0,{ ms,stop -> v.legal.indexOf(SevenBot.choose(v,r.skill,ms,stop)).coerceAtLeast(0) }) { index ->
            if(host.current===this && host.adForeground) play(v,v.legal[index])
        }
    }

    private fun schedule() {
        handler.removeCallbacks(reply)
        if(r.mode!="manual" && !m.ended && !m.complete && m.controllers[m.turn] && host.adForeground)
            handler.postDelayed(reply,look.speed.toLong())
    }
    override fun onShow() { revealed=-1; hint=null; hintText=null; schedule() }
    override fun onForeground() {
        if(shared && revealed!=-1) { revealed=-1; hint=null; hintText=null; host.refresh() }
        schedule()
    }
    override fun onHide() {
        handler.removeCallbacks(reply); bot.cancel()
        revealed=-1; hint=null; hintText=null
        kit.dismissDialogs()
        book.save(m)
    }
    private fun changed() {
        hint=null; hintText=null
        book.save(m)
        host.refresh(); schedule()
    }
    private fun play(v:SevenView,move:SevenMove) {
        if(host.current!==this || m.rev!=v.rev || m.turn!=v.turn || v.seat!=v.turn || move !in v.legal || m.ended) return
        if(!m.controllers[v.turn] && shared && revealed!=v.turn) return
        m.move(v.seat,v.rev,move)
        if(look.sound) host.gameAudio.play("court","tick")
        if(m.turn!=v.turn || m.ended) revealed=-1
        changed()
    }
    override fun build():View=scaffold("هفت‌خبیث",kit.n("دور ${m.round} • "+
        when(r.mode) { "manual" -> "داوری"; "practice" -> "تمرین"; else -> "بازی آفلاین" })) {
        if(m.ended || m.complete) {
            addView(sevenResult(r,m.totals,m.out,m.ledger.lastOrNull()?:List(r.names.size) { 0 },m.winners),kit.spaced())
            addView(kit.button(if(m.complete) "بازگشت به فهرست" else "دور بعد") {
                if(m.complete) host.pop() else {
                    m.next(m.rev); revealed=-1
                    manualPoints=MutableList(r.names.size) { 0 }
                    changed()
                }
            })
            if(r.mode!="manual" && m.rev>0) addView(kit.button("مرور حرکت‌ها",ButtonKind.SECONDARY,RoyalIcon.HISTORY) {
                host.push(SevenReviewScreen(host,m))
            })
            addView(kit.section("مرور امتیاز دورها",RoyalIcon.HISTORY))
            m.ledger.forEachIndexed { index,row ->
                addView(kit.text(kit.n("دور ${index+1} • "+row.mapIndexed { i,p -> "${r.names[i]}: $p" }.joinToString("، "))))
            }
            return@scaffold
        }
        if(r.mode=="manual") {
            addView(kit.text("امتیاز ورق‌های باقیمانده را ثبت کنید. امتیاز بازیکن برنده صفر است.",TextStyle.BODY))
            for(i in r.names.indices) {
                if(m.out[i]) { addView(kit.text(r.names[i]+" • حذف‌شده")); continue }
                addView(kit.text(kit.n("مجموع ${r.names[i]}: ${m.totals[i]} منفی"),TextStyle.LABEL,Royal.muted))
                addView(kit.stepperRow(r.names[i],"امتیاز منفی این دور",manualPoints[i],0,4160,1) { manualPoints[i]=it })
            }
            addView(kit.button("ثبت امتیاز") {
                val scores=manualPoints.toList()
                if(scores.indices.none { !m.out[it] && scores[it]==0 }) { kit.toast("یک بازیکن برنده با امتیاز صفر لازم است"); return@button }
                if(scores.indices.none { !m.out[it] && scores[it]>0 }) { kit.toast("حداقل یک بازیکن امتیاز منفی دارد"); return@button }
                val seq=m.rev
                kit.confirm("ثبت این دور",kit.n(scores.mapIndexed { i,s -> "${r.names[i]}: $s" }.joinToString("  |  "))) {
                    if(seq==m.rev && host.current===this@SevenScreen) {
                        runCatching { m.record(seq,scores) }.onSuccess { changed() }
                            .onFailure { kit.toast("امتیازهای واردشده با قواعد این دور سازگار نیست.") }
                    }
                }
            },kit.spaced())
            return@scaffold
        }
        val playingBot=m.controllers[m.turn]
        val observer=if(playingBot && !shared) r.bots.indexOf(false) else m.turn
        val v=m.view(observer)
        val canShow=if(shared) !playingBot && revealed==m.turn else true
        val interactive=canShow && !playingBot && v.seat==m.turn
        addView(kit.grid(3,listOf(
            kit.button("ورق و میز",ButtonKind.SECONDARY,height=42) { look.options() },
            kit.button(if(look.byRank) "چینش رتبه" else "چینش خال",ButtonKind.SECONDARY,height=42) { look.sort() },
            kit.button("راهنما",ButtonKind.SECONDARY,height=42) {
                kit.dialog("قوانین بازی",sevenRulesText(r.rules),actions=listOf(DialogAction("بستن"))).show()
            }
        ),4),kit.spaced(4))
        // In practice hints are available only for the current revealed human seat.
        if(interactive && r.mode=="practice" && v.legal.isNotEmpty()) {
            addView(kit.button("پیشنهاد حرکت",ButtonKind.SECONDARY,RoyalIcon.STAR) {
                if(host.current===this@SevenScreen && m.rev==v.rev) {
                    hint=SevenBot.choose(v,r.skill)
                    hintText=SevenBot.explain(v,requireNotNull(hint))
                    host.refresh()
                }
            })
            hintText?.let { addView(kit.text(it,TextStyle.LABEL,Royal.goldLight)) }
            hint?.takeIf { it in v.legal }?.let { move ->
                addView(kit.button("اجرای پیشنهاد",ButtonKind.SUCCESS) { play(v,move) })
            }
        }
        if(playingBot) addView(kit.text(r.names[m.turn]+" در حال بازی است…",TextStyle.HEADING,Royal.muted,Gravity.CENTER))
        else if(shared && !canShow) addView(kit.panel(PanelStyle.SELECTED).apply {
            addView(kit.text("گوشی را به "+r.names[m.turn]+" بدهید",TextStyle.TITLE,Royal.goldLight,Gravity.CENTER))
            addView(kit.button("آماده‌ام • نمایش ورق‌های من") {
                if(m.rev==v.rev && m.turn==v.turn) { revealed=m.turn; host.refresh() }
            })
        },kit.spaced(4))
        addView(sevenTable(v,look,interactive,hint,canShow) { move -> play(v,move) })
    }
}
