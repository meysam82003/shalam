package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View

class CircleScreen(host: MainActivity) : PlayScreen(host) {
    private val players = mutableListOf("بازیکن ۱", "بازیکن ۲")
    private var friends = false
    private var points = false
    private var game: CircleRound? = null
    private var finished = false
    private val data=host.repo.store
    private val handler=android.os.Handler(android.os.Looper.getMainLooper())
    private var theme=CircleTheme.ORIGINAL
    private var seconds=0
    private var timer:Countdown?=null
    private var banks=false
    private var rolling=false
    private var arrival:PlayMotion?=null
    private var spinClock:PlayMotion?=null
    private var destination=0
    private val spin=object:Runnable {
        override fun run() {
            val g=game?:return
            if(!rolling || host.current!==this@CircleScreen) return
            rolling=false
            spinClock=null
            g.select(destination)
            save()
            host.refresh()
        }
    }
    private fun stopTimer() {
        timer?.let { it.pause(); game?.keepTime(it.remaining) }
        timer=null
    }
    private fun save() {
        if(game!=null && !finished) data.write(mapOf("circle_ongoing" to game!!.encode()))
    }
    private fun stopSpin() {
        rolling=false
        spinClock=null
        handler.removeCallbacks(spin)
    }
    override fun onHide() { stopTimer(); stopSpin(); save() }
    override fun onShow() { if(game!=null && !finished) host.refresh() }
    private fun key(dare:Boolean)="circle_bank_${friends}_$dare"
    private fun bank(dare:Boolean):List<String> {
        val a=org.json.JSONArray(data.get(key(dare))?:"[]")
        return List(a.length()) { a.getString(it) }
    }
    private fun change(dare:Boolean,items:List<String>) {
        data.write(mapOf(key(dare) to org.json.JSONArray(items).toString()))
        host.refresh()
    }
    private fun begin() {
        fun launch() {
            fun start() {
                game=CircleRound(players.toList(),friends,points,theme=theme,seconds=seconds,
                    questions=bank(false),challenges=bank(true))
                save()
                host.refresh()
            }
            if(data.get("circle_ongoing")==null) start()
            else kit.confirm("دورهمی تازه","دورهمی ذخیره‌شده جایگزین شود؟","شروع تازه") { start() }
        }
        Gate.open(this,"party.truth") {
            val policy=theme.policy
            if(policy==null) launch() else Gate.open(this,policy) { launch() }
        }
    }
    private fun resume() {
        val round=runCatching { CircleRound.decode(requireNotNull(data.get("circle_ongoing"))) }.getOrNull()
        if(round==null) { kit.toast("ذخیره خوانده نشد. نسخهٔ قبلی باقی ماند."); return }
        players.clear()
        players.addAll(round.players)
        friends=round.friends
        points=round.scoring
        seconds=round.seconds
        theme=round.theme
        game=round
        host.refresh()
    }
    override fun onBack(): Boolean {
        stopSpin()
        if (game == null || finished) return false
        stopTimer()
        save()
        kit.dialog("خروج از دورهمی","دورهمی را برای بعد نگه می‌دارید؟",null,listOf(
            DialogAction("ذخیره و خروج",ButtonKind.PRIMARY) { host.pop() },
            DialogAction("پایان و نتیجه") {
                finished=true
                data.write(mapOf("circle_ongoing" to null))
                host.refresh()
            },
            DialogAction("ادامه") { host.refresh() }
        )).show()
        return true
    }
    override fun build(): View = scaffold("جرئت یا حقیقت", "رد کردن کارت همیشه آزاد است") {
        val round = game
        if (round == null) {
            if(data.get("circle_ongoing")!=null) addView(kit.button("ادامهٔ دورهمی",ButtonKind.SUCCESS,RoyalIcon.HISTORY) { resume() },kit.spaced())
            addView(kit.choiceRow("گروه", null, listOf(0 to "خانوادگی", 1 to "دوستانه"), if (friends) 1 else 0) {
                friends = it == 1; host.refresh()
            })
            addView(kit.chipRail(CircleTheme.values().map { pack ->
                val policy=pack.policy
                val label=pack.title+if(policy!=null && !ProState.access(policy).allowed) " • Pro" else ""
                kit.chip(label,theme==pack,ButtonKind.CHIP_GOLD) {
                    fun choose() { theme=pack; host.refresh() }
                    if(policy==null) choose() else Gate.open(this@CircleScreen,policy) { choose() }
                }
            },theme.ordinal),kit.spaced(6))
            addView(kit.stepperRow("ثانیه برای هر کارت","صفر برای بازی بدون زمان",seconds,0,180,15) { seconds=it })
            addView(kit.switchRow("امتیازشماری", "هر کارت انجام‌شده یک امتیاز دارد.", points) { points = it })
            addView(kit.section("برای تغییر نام، بازیکن را لمس کنید"))
            addView(kit.grid(2, players.mapIndexed { i, name ->
                kit.button(name, ButtonKind.SECONDARY) {
                    kit.textPrompt("نام بازیکن", name) { raw ->
                        val entry = raw.trim().take(32)
                        if (entry.isBlank() || entry in players) kit.toast("نام تازه و غیرتکراری وارد کنید")
                        else { players[i] = entry; host.refresh() }
                    }
                }
            }), kit.spaced())
            if (players.size < 16) addView(kit.button("افزودن بازیکن", ButtonKind.GHOST) {
                val n = (1..17).first { "بازیکن ${kit.n(it)}" !in players }
                players.add("بازیکن ${kit.n(n)}"); host.refresh()
            })
            if (players.size > 2) addView(kit.button("حذف نفر آخر", ButtonKind.GHOST) { players.removeAt(players.lastIndex); host.refresh() })
            addView(kit.button("شروع دورهمی") { begin() })
            addView(kit.button("کارت‌های من",ButtonKind.GHOST,RoyalIcon.EDIT) { banks=!banks; host.refresh() })
            if(banks) {
                addView(kit.text("کارت شخصی فقط برای گروه انتخابی روی همین دستگاه است. سؤال یا چالش امن و محترمانه بنویسید.",TextStyle.LABEL,Royal.muted))
                for(dare in listOf(false,true)) {
                    val items=bank(dare)
                    val title=if(dare) "جرئت" else "حقیقت"
                    addView(kit.button("افزودن "+title,ButtonKind.SECONDARY,RoyalIcon.PLUS) {
                        kit.textPrompt("تا ۱۸۰ نویسه","") { line ->
                            if(items.size>=100 || line.length>180 || line in items || line.isBlank()) kit.toast("متن تکراری یا بیش از ظرفیت است")
                            else change(dare,items+line)
                        }
                    },kit.spaced())
                    items.forEach { item ->
                        addView(kit.listRow(kit.iconChip(RoyalIcon.TRASH),item,title) {
                            kit.confirm("حذف کارت",item,"حذف",true) { change(dare,items-item) }
                        })
                    }
                }
            }
        } else {
            if (!finished) {
                if(round.card!=null) addView(PromptFrame(host,round.isDare,arrival).apply {
                    val accent=0xffffd78e.toInt()
                    val title=if(round.isDare) "جرئت" else "حقیقت"
                    addView(kit.text(title+"   •   "+theme.title,TextStyle.BODY_BOLD,accent,Gravity.CENTER))
                    addView(kit.gap(12))
                    addView(kit.avatar(10001+round.turn,104))
                    addView(kit.text(players[round.turn],TextStyle.TITLE,accent,Gravity.CENTER))
                    addView(kit.gap(16))
                    addView(kit.text(round.card.orEmpty(),TextStyle.HEADING,android.graphics.Color.WHITE,Gravity.CENTER))
                    addView(kit.gap(14))
                    addView(kit.text(kit.n("کارت ${round.turns+1}"),TextStyle.LABEL,accent,Gravity.CENTER))
                },kit.spaced(14))
                else addView(kit.panel(PanelStyle.RAISED, 14).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    val shown=round.turn
                    addView(kit.text(theme.title,TextStyle.LABEL,Royal.turquoiseLight))
                    addView(CircleWheel(host,players,shown,if(rolling) destination else shown,spinClock))
                    if(rolling) return@apply
                    addView(kit.text(round.players[shown], TextStyle.TITLE, Royal.goldLight, Gravity.CENTER))
                    addView(kit.text(round.card ?: "کدام را انتخاب می‌کنی؟", TextStyle.HEADING, Royal.ivory, Gravity.CENTER))
                }, kit.spaced())
                if(rolling) {
                    addView(kit.text("قرعهٔ بازیکن…",TextStyle.TITLE,Royal.goldLight,Gravity.CENTER))
                    return@scaffold
                }
                if (round.card == null) {
                    addView(kit.grid(2, listOf(true, false).map { dare ->
                        kit.button(if (dare) "جرئت" else "حقیقت", if (dare) ButtonKind.PRIMARY else ButtonKind.SUCCESS) { if(round.card==null && !rolling) { round.draw(dare)
                            arrival=PlayMotion(TableLook(this@CircleScreen).duration*2)
                            save()
                            host.refresh() } }
                    }), kit.spaced())
                    addView(kit.button("قرعهٔ بازیکن",ButtonKind.SECONDARY,RoyalIcon.STAR) {
                        if(!rolling) {
                            destination=round.another()
                            val ms=if(settings.general.animations) TableLook(this@CircleScreen).duration*7 else 0
                            spinClock=PlayMotion(ms)
                            rolling=true
                            if(ms==0) spin.run() else {
                                host.refresh()
                                handler.postDelayed(spin,ms+60L)
                            }
                        }
                    })
                    addView(kit.section("انتخاب بازیکن"))
                    addView(kit.grid(3, players.mapIndexed { i, name -> kit.chip(name, i == round.turn) { round.select(i); save(); host.refresh() } }))
                } else {
                    if(seconds>0) {
                        stopTimer()
                        val text=kit.text(clockText(round.remaining),TextStyle.NUMBER_L,Royal.turquoiseLight,Gravity.CENTER)
                        addView(text)
                        val counter=Countdown(round.remaining,{ ms -> round.keepTime(ms); text.text=clockText(ms) },{
                            save()
                            kit.toast("زمان تمام شد. انجام یا رد با خودت است")
                        })
                        timer=counter
                        addView(kit.button("شروع یا مکث زمان",ButtonKind.SECONDARY,RoyalIcon.TIMER) {
                            if(counter.running) { counter.pause(); round.keepTime(counter.remaining); save() }
                            else counter.start()
                        },kit.spaced())
                    }
                    addView(kit.grid(2, listOf(true, false).map { ok ->
                        kit.button(if (ok) "انجام شد" else "رد کردن", if (ok) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                            if(round.card!=null) { stopTimer(); round.resolve(ok); save(); host.refresh() }
                        }
                    }))
                }
                addView(kit.button("پایان دورهمی", ButtonKind.GHOST) { onBack() })
            }
            addView(kit.section("${kit.n(round.turns)} کارت بازی شد"))
            if (points) round.ranking.forEach { (name, score) ->
                addView(kit.text("$name   •   ${kit.n(score)} امتیاز", TextStyle.BODY_BOLD, Royal.ivory), kit.spaced())
            }
            if (finished) addView(kit.button("یک دور دیگر") { game = null; finished = false; host.refresh() })
        }
    }
}
