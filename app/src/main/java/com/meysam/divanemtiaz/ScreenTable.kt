package com.meysam.divanemtiaz

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/** Metadata contains no cards, private estimates or future shuffle. Save and index update atomically. */
internal class LocalTables(private val host: MainActivity) {
    private val prefs = host.getSharedPreferences("divan_tables_v1", Context.MODE_PRIVATE)
    fun save(m: TableMatch) {
        val edit = prefs.edit()
        if (m.complete) edit.remove("play_" + m.id) else edit.putString("play_" + m.id, m.encode())
        if (!m.practice || !m.complete) {
            val label = when {
                m.practice -> "تمرین"
                m.manual -> "داوری"
                m.bots.any { it } -> "با ربات"
                else -> "نوبتی"
            }
            val item = JSONObject().put("time", System.currentTimeMillis()).put("end", m.complete)
                .put("title", m.rules.game.title + " • " + label).put("type", m.rules.game.name.lowercase())
                .put("score", (0..1).joinToString("\n") { "${m.team(it)}   ${m.totals[it]}" })
            edit.putString("info_" + m.id, item.toString())
        } else edit.remove("info_" + m.id)
        edit.apply()
    }

    class Item(val id: String, val data: JSONObject) {
        val end = data.getBoolean("end")
        val time = data.getLong("time")
        val type = data.getString("type")
        val title = data.getString("title")
        val score = data.getString("score")
    }
    fun entries() = prefs.all.mapNotNull { (key, value) ->
        if (!key.startsWith("info_")) null else runCatching { Item(key.drop(5), JSONObject(value as String)) }.getOrNull()
    }.sortedByDescending { it.time }

    fun row(screen: Screen, item: Item): View = screen.kit.listRow(
        screen.kit.iconChip(if (item.end) RoyalIcon.TROPHY else RoyalIcon.PLAY),
        item.title + if (item.end) " • پایان" else " • ادامه", screen.kit.n(item.score)
    ) {
        if (item.end) screen.kit.dialog(item.title, screen.kit.n(item.score), null, listOf(DialogAction("بستن"))).show()
        else {
            val m = runCatching { TableMatch.decode(prefs.getString("play_" + item.id, null).orEmpty()) }.getOrNull()
            if (m == null) screen.kit.toast("ذخیره خوانده نشد. نسخهٔ قبلی محفوظ است.")
            else host.push(TableScreen(host, m))
        }
    }
}

abstract class PlayScreen(host: MainActivity) : Screen(host) {
    final override val idleAdEligible get() = false
    override val compactHeader get() = true
}

class GamesRoom(host: MainActivity) : PlayScreen(host) {
    override fun build(): View = scaffold("بازی آفلاین", "بازی با ربات یا نوبتی روی یک گوشی") {
        val saves = LocalTables(host)
        val active = saves.entries().filterNot { it.end }
        if (active.isNotEmpty()) {
            addView(kit.section("ادامهٔ بازی", RoyalIcon.HISTORY))
            addView(kit.listGroup(active.map { saves.row(this@GamesRoom, it) }))
        }
        addView(kit.button("جرئت یا حقیقت", ButtonKind.SECONDARY, RoyalIcon.PLAYERS) { host.push(CircleScreen(host)) }, kit.spaced())
        addView(kit.section("بازی‌های فکری"))
        addView(kit.grid(3, BoardKind.values().map { kind ->
            kit.button(kind.title, ButtonKind.SECONDARY) { host.push(BoardSetup(host, kind)) }
        }))
        addView(kit.section("میز ورق", RoyalIcon.PLAY))
        for (game in TableGame.values()) {
            addView(kit.panel().apply {
                addView(kit.text(game.title, TextStyle.HEADING, Royal.goldLight), kit.spaced(8))
                addView(kit.grid(2, listOf(
                    kit.button("شروع بازی") { host.push(TableSetup(host, game)) },
                    kit.button("ثبت امتیاز", ButtonKind.SECONDARY) {
                        if (game == TableGame.HOKM) host.push(TableSetup(host, game, true))
                        else {
                            val type = if (game == TableGame.MENFI) GameType.MENFI else GameType.SHALAM
                            Gate.open(this@GamesRoom, type.key) { host.push(SetupScreen(host, type)) }
                        }
                    }
                )))
            }, kit.spaced())
        }
    }
}

class TableSetup(host: MainActivity, private val game: TableGame, private val manual: Boolean = false) : PlayScreen(host) {
    private val names = MutableList(4) { "بازیکن ${kit.n(it + 1)}" }
    private val bots = MutableList(4) { !manual && it != 0 }
    private var rules = TableRules(game)
    private var leader = 0
    private var practice = false

    override fun build(): View = scaffold(game.title, if (manual) "ثبت امتیاز" else "جایگاه‌های روبه‌رو با هم یارند") {
        for (i in 0..3) {
            addView(kit.horizontal().apply {
                addView(kit.avatar(10001 + i, 42))
                addView(kit.weight(kit.button("${names[i]} • تیم ${kit.n(i % 2 + 1)}", ButtonKind.GHOST) {
                    kit.textPrompt("نام بازیکن", names[i]) { names[i] = it.take(40); host.refresh() }
                }))
                if (!manual) addView(kit.chip(if (bots[i]) "ربات" else "انسان", bots[i]) {
                    if (!bots[i] && bots.count { !it } == 1) kit.toast("حداقل یک نفر باید بازی کند")
                    else { bots[i] = !bots[i]; host.refresh() }
                })
            }, kit.spaced(5))
        }
        addView(kit.choiceRow(if (game == TableGame.HOKM) "حاکم اول" else "آغازگر", null,
            names.mapIndexed { i, _ -> i to kit.n(i + 1) }, leader) { leader = it })
        addView(kit.switchRow("پادساعتگرد", null, rules.step == 1) { rules = rules.copy(step = if (it) 1 else -1) })
        when (game) {
            TableGame.HOKM -> {
                if (!manual) addView(kit.switchRow("حکم ثابت اسپیک", "در حالت عادی حاکم با پنج ورق اول حکم را تعیین می‌کند.", rules.fixedSpades) { rules = rules.copy(fixedSpades = it) })
                addView(kit.stepperRow("امتیاز پایان", null, rules.hokmTarget, 1, 21, 1) { rules = rules.copy(hokmTarget = it) })
                addView(kit.stepperRow("کوت", "برد هفت بر صفر حاکم", rules.sweep, 1, 7, 1) { rules = rules.copy(sweep = it) })
                addView(kit.stepperRow("پرکوت", "شکست هفت بر صفر حاکم", rules.reverseSweep, 1, 7, 1) { rules = rules.copy(reverseSweep = it) })
            }
            TableGame.MENFI -> {
                addView(kit.section("هماهنگی خصوصی • حکم اسپیک"))
                addView(kit.grid(2, BidMode.values().map { mode ->
                    kit.chip(mode.title, rules.mode == mode) { rules = rules.copy(mode = mode); host.refresh() }
                }))
                addView(kit.choiceRow("ارزش «شاید ۱»", null, listOf(0 to "۰", 1 to "۰٫۵", 2 to "۱"), rules.maybeHalf) {
                    rules = rules.copy(maybeHalf = it)
                })
                addView(kit.stepperRow("مهلت توافق به ثانیه", null, rules.timeout, 5, 120, 5) { rules = rules.copy(timeout = it) })
                addView(kit.text("مجموع را رو به پایین گرد می‌کنیم. حداقل تعهد ۳ است. پس از چهار پیشنهاد یا پایان مهلت، پیشنهاد خودکار ثبت می‌شود. بازی ۸ دور است و تساوی دور اضافه دارد.", TextStyle.LABEL, Royal.muted))
            }
            TableGame.SHALAM -> addView(kit.text("بدون جوکر • ۱۲ ورق برای هر نفر و ۴ ورق زمین. برندهٔ مزایده چهار ورق کنار می‌گذارد و حکم می‌خواند. هر بستهٔ چهارورقی ۵، پنج‌ها ۵، ده و آس ۱۰ امتیاز دارند. هدف ۱۱۶۵ است.", TextStyle.BODY, Royal.muted))
        }
        addView(kit.switchRow("تمرین", "نتیجه در تاریخچه نمی‌ماند", practice) { practice = it })
        addView(kit.button("شروع", ButtonKind.PRIMARY, RoyalIcon.PLAY) {
            val match = TableMatch(rules, names.toList(), bots.toList(), practice, manual, first = leader)
            LocalTables(host).save(match)
            host.replace(TableScreen(host, match))
        })
    }
}

class TableScreen(host: MainActivity, private val match: TableMatch) : PlayScreen(host) {
    private val store = LocalTables(host)
    private val handler = Handler(Looper.getMainLooper())
    private var revealed = -1
    private var selected: Int? = null
    private var countdown: TextView? = null
    private val shared = match.bots.count { !it } > 1
    private val beat = object : Runnable {
        override fun run() {
            if (host.current !== this@TableScreen || !host.adForeground) return
            val table = match.table
            val v = table.view(table.turn)
            if (match.manual || v.phase == Phase.END) return
            if (match.bots[v.turn]) {
                play(v, TableBot.choose(v))
                return
            }
            if (v.phase == Phase.AGREE && (!shared || revealed == v.turn)) {
                match.second()
                if (table.revision != v.revision) { changed(); return }
                countdown?.text = timeLeft()
                handler.postDelayed(this, 1000)
            }
        }
    }

    private fun timeLeft() = "مهلت توافق   ${kit.n(match.remaining)} ثانیه"
    private fun schedule() {
        handler.removeCallbacks(beat)
        handler.postDelayed(beat, if (match.bots[match.table.turn]) 480 else 1000)
    }
    override fun onShow() {
        if (shared && !match.manual) { revealed = -1; selected = null; host.refresh() }
        schedule()
    }
    override fun onHide() {
        handler.removeCallbacks(beat)
        if (!match.complete) store.save(match)
        revealed = -1
        selected = null
    }

    private fun play(v: SeatView, n: Int) {
        if (host.current !== this || match.table.revision != v.revision || n !in v.legal) return
        match.move(v.turn, v.revision, n)
        if (match.table.turn != v.turn) revealed = -1
        changed()
    }
    private fun changed() {
        selected = null
        store.save(match)
        host.refresh()
        schedule()
    }

    override fun build(): View {
        countdown = null
        val t = match.table
        val v = t.view(t.turn)
        val r = match.rules
        val totals = match.totals
        return scaffold(r.game.title, "دور ${kit.n(match.round)}  •  ${if (match.manual) "داوری" else if (match.practice) "تمرین" else "بازی آفلاین"}") {
            addView(kit.grid(2, (0..1).map { team ->
                kit.panel(if (v.turn % 2 == team) PanelStyle.SELECTED else PanelStyle.FLAT, 7).apply {
                    addView(kit.text(match.team(team), TextStyle.LABEL_BOLD, Royal.ivory, Gravity.CENTER))
                    addView(kit.text(kit.signed(totals[team]), TextStyle.NUMBER_L, Royal.goldLight, Gravity.CENTER))
                    if (!match.manual) addView(kit.text("دست ${kit.n(v.wins[team])}" +
                        (v.commitments[team]?.let { " از ${kit.n(it)}" } ?: ""), TextStyle.LABEL, Royal.muted, Gravity.CENTER))
                }
            }), kit.spaced())
            if (v.phase == Phase.END) {
                val winner = totals[0].compareTo(totals[1])
                addView(kit.text(if (!match.complete) "پایان دور" else if (winner == 0) "مساوی"
                    else "برنده • " + match.team(if (winner > 0) 0 else 1), TextStyle.TITLE, Royal.goldLight, Gravity.CENTER), kit.spaced())
                if (v.points.sum() > 0) addView(kit.text("امتیاز ورق‌ها  ${kit.n(v.points.joinToString("  |  "))}"))
                addView(kit.button(if (match.complete) "بازگشت به فهرست" else "دور بعد") {
                    if (match.complete) host.pop() else { match.nextDeal(); revealed = -1; changed() }
                })
                match.ledger().forEachIndexed { i, scores ->
                    addView(kit.text("دور ${kit.n(i + 1)}     ${scores.joinToString("     ") { kit.signed(it) }}", TextStyle.BODY_BOLD, Royal.ivory, Gravity.CENTER))
                }
                return@scaffold
            }
            if (match.manual) {
                addView(kit.text("حاکم • ${match.names[t.leader]}   |   هدف ${kit.n(r.hokmTarget)}", TextStyle.HEADING))
                for (i in 0..1) {
                    addView(kit.section("برد " + match.team(i)))
                    addView(kit.grid(2, listOf(false, true).map { sweep ->
                        val pts = Tricks.hokmScore(t.leader % 2, i, sweep, r)[i]
                        kit.button((if (sweep) "۷ بر صفر" else "عادی") + " • ${kit.n(pts)}") {
                            kit.confirm("ثبت نتیجه", "برای ${match.team(i)} تعداد ${kit.n(pts)} امتیاز ثبت شود؟") {
                                match.referee(i, sweep); changed()
                            }
                        }
                    }))
                }
                return@scaffold
            }

            val suit = Tricks.suits.getOrNull(v.trump)
            val summary = listOfNotNull(suit?.let { "حکم $it" },
                if (v.contract > 0) "${match.names[v.caller]} • ${bidLabel(v.contract)}" else null,
                "نوبت ${match.names[v.turn]}").joinToString("    ")
            addView(kit.text(summary, TextStyle.BODY_BOLD, Royal.goldLight, Gravity.CENTER), kit.spaced(6))
            if (v.phase == Phase.PLAY) {
                val recent = v.trick.ifEmpty { v.last }
                if (recent.isNotEmpty()) {
                    addView(kit.text(if (v.trick.isEmpty()) "دست قبل" else "روی میز", TextStyle.CAPTION, Royal.muted))
                    addView(kit.grid(4, recent.map { p ->
                        kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
                            addView(kit.text(match.names[p.seat], TextStyle.CAPTION, Royal.muted, Gravity.CENTER, 1))
                            addView(kit.text(kit.n(Tricks.face(p.card)), TextStyle.TITLE, Royal.ivory, Gravity.CENTER))
                        }
                    }), kit.spaced())
                }
            }
            if (match.bots[v.turn]) {
                addView(kit.text("ربات در حال بازی است…", TextStyle.BODY, Royal.muted, Gravity.CENTER))
                return@scaffold
            }
            if (shared && revealed != v.turn) {
                addView(kit.panel(PanelStyle.RAISED).apply {
                    addView(kit.text("گوشی را به ${match.names[v.turn]} بدهید", TextStyle.TITLE, Royal.goldLight, Gravity.CENTER), kit.spaced())
                    addView(kit.button("آماده‌ام • نمایش ورق‌های من") { revealed = v.turn; host.refresh(); schedule() })
                })
                return@scaffold
            }
            val cardAction = v.phase == Phase.PLAY || v.phase == Phase.DISCARD
            val caption = when (v.phase) {
                Phase.PLAY -> "یک ورق را انتخاب و تأیید کنید"
                Phase.DISCARD -> "برای کنار گذاشتن ${kit.n(v.hand.size - 12)} ورق انتخاب کنید"
                Phase.TRUMP -> "خال حکم را انتخاب کنید"
                Phase.AUCTION -> "مزایده • عدد بالاتر یا پاس"
                Phase.ESTIMATE -> v.bid?.let { "یارت گفته ${kit.n(it.first.label())} دست. تو چند دست می‌گیری؟" } ?: "چند دست می‌گیری؟"
                Phase.AGREE -> "تعهد نهایی تیم"
                Phase.END -> ""
            }
            addView(kit.text(caption, TextStyle.BODY_BOLD, Royal.turquoiseLight, Gravity.CENTER), kit.spaced())
            if (cardAction) {
                val card = selected
                addView(kit.button(if (card == null) "انتخاب ورق" else "تأیید  ${kit.n(Tricks.face(card))}", ButtonKind.SUCCESS) {
                    if (card != null) play(v, card)
                }.apply { isEnabled = card != null }, kit.spaced(6))
            }
            addView(kit.grid(5, v.hand.map { card ->
                val valid = card in v.legal && cardAction
                kit.panel(if (card == selected) PanelStyle.SELECTED else PanelStyle.RAISED, 3, 10f).apply {
                    gravity = Gravity.CENTER
                    minimumHeight = kit.dp(62)
                    val face = kit.n(Tricks.face(card))
                    contentDescription = face
                    addView(kit.text(face, TextStyle.HEADING, if (card / 13 in 1..2) Royal.crimsonLight else Royal.ivory, Gravity.CENTER))
                    if (card % 13 >= 9 && card % 13 <= 11) {
                        val portrait = when (card % 13) { 9 -> 4; 10 -> 1; else -> 2 }
                        addView(kit.avatar(10000 + portrait, 30))
                    }
                    if (valid) setOnClickListener {
                        selected = card.takeUnless { card == selected }
                        host.refresh()
                    } else if (cardAction) alpha = 0.42f
                }
            }, 4), kit.spaced())
            if (cardAction) return@scaffold
            if (v.phase == Phase.AGREE) {
                val a = requireNotNull(v.bid)
                val note = if (a.total < 6) " • حداقل قانونی ۳ است" else ""
                addView(kit.text(kit.n("مجموع ${Estimate(a.total).label()} • پیشنهاد خودکار ${a.fallback}$note"), TextStyle.BODY))
                countdown = kit.text(timeLeft(), TextStyle.LABEL, Royal.goldLight)
                addView(countdown, kit.spaced())
                a.proposal?.let { n -> addView(kit.button("تأیید پیشنهاد یار • ${kit.n(n)}", ButtonKind.SUCCESS) { play(v, n) }, kit.spaced()) }
                if (a.proposal != null) addView(kit.section("پیشنهاد جایگزین"))
            }
            val options = v.legal.filterNot { it == v.bid?.proposal }
            addView(kit.grid(if (v.phase == Phase.AUCTION) 3 else 4, options.map { n ->
                val label = when (v.phase) {
                    Phase.TRUMP -> Tricks.suits[n]
                    Phase.AUCTION -> bidLabel(n)
                    Phase.ESTIMATE -> if (n == -1) "شاید ۱" else kit.n(Estimate(n).label())
                    else -> kit.n(n)
                }
                kit.button(label, ButtonKind.SECONDARY, height = 46) { play(v, n) }
            }))
        }
    }
    private fun bidLabel(n: Int) = when (n) { 0 -> "پاس"; 170 -> "شلم"; 175 -> "شلم دوبل"; else -> kit.n(n) }
}
