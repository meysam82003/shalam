package com.meysam.divanemtiaz.rummy

import com.meysam.divanemtiaz.cardpack.*
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import com.meysam.divanemtiaz.*
import com.meysam.divanemtiaz.cardpack.PackCourt
import com.meysam.divanemtiaz.cardpack.PackSeat
import com.meysam.divanemtiaz.cardpack.PackFan

internal const val RUMMY_TITLE = "رامی"
internal fun rummyName(seat: Int) = "نفر ${seat + 1}"

internal class RummySetup(host: MainActivity) : PlayScreen(host) {
    private val roster=PackRoster(this)
    private var bots = listOf(false, true)
    private var deals = 1
    private var skill = Skill.NORMAL

    override fun build(): View = scaffold(RUMMY_TITLE, "رامی پایه • آس پایین") {
        addView(kit.text("یک کارت از دسته یا روی دورریز بردارید. یک گروه سه یا چهارتایی از رتبهٔ یکسان یا یک دنبالهٔ هم‌خال بسازید. می‌توانید به گروه‌های روی میز کارت اضافه کنید. آخر نوبت یک کارت دور بیندازید. آس پایین است و برنده امتیاز ورق‌های باقیماندهٔ حریفان را می‌گیرد."), kit.spaced())
        addView(kit.grid(3, (2..4).map { players ->
            kit.button(kit.n("$players نفر"), if (bots.size == players) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                bots = List(players) { it != 0 }; host.refresh()
            }
        }), kit.spaced())
        addView(kit.grid(2, bots.mapIndexed { seat, bot ->
            kit.button(kit.n("${rummyName(seat)} • ${if (bot) "ربات" else "انسان"}"), if (bot) ButtonKind.SECONDARY else ButtonKind.SUCCESS) {
                bots = bots.mapIndexed { index, old -> if (index == seat) !old else old }; host.refresh()
            }
        }), kit.spaced())
        addView(kit.grid(2, listOf(1, 3).map { count ->
            kit.button(kit.n("$count دست"), if (deals == count) ButtonKind.SUCCESS else ButtonKind.SECONDARY) { deals = count; host.refresh() }
        }), kit.spaced())
        addView(kit.grid(3, listOf(Skill.EASY, Skill.NORMAL, Skill.STRONG).map { level ->
            kit.button(level.title, if (skill == level) ButtonKind.SUCCESS else ButtonKind.SECONDARY) { skill = level; host.refresh() }
        }), kit.spaced())
        addView(roster.picker(bots),kit.spaced())
        for (network in listOf(false, true)) {
            val key = if (network) "host" else "local"
            val book = RummySave(host, key)
            val saved = book.read()
            val label = if (network) "میزبانی در وای‌فای مشترک" else "بازی روی یک گوشی"
            if (saved != null && !saved.match.complete) addView(kit.button("ادامه • $label", ButtonKind.SUCCESS) {
                openTable(book, saved, network)
            }, kit.spaced())
            addView(kit.button(label) {
                if (network && (bots.first() || bots.drop(1).all { it })) kit.toast("برای میز محلی، نفر اول و دست‌کم یک صندلی دیگر انسان باشند.")
                else {
                    val start = {
                        val next = RummyTable.new(bots.toList(), skill, deals)
                        if (runCatching { book.write(next) }.isSuccess) { if(!network)roster.remember(next.id,bots); openTable(book,next,network) }
                        else kit.toast("شروع رامی ذخیره نشد.")
                    }
                    if (book.exists && saved?.match?.complete != true) kit.confirm("میز تازه", "ذخیرهٔ قبلی جایگزین شود؟", onConfirm = start)
                    else start()
                }
            }, kit.spaced())
        }
        addView(kit.button("پیوستن به میز رامی", ButtonKind.SECONDARY) {
            BoardNetwork.joinRoom(host, RUMMY_TITLE, (1..3).map(RummyWire::topic)) { RummyRoomScreen(host, null, null, it) }
        }, kit.spaced())
        val history = listOf("local", "host", "guest").flatMap { RummySave(host, it).results() }.distinctBy { it.matchId }
        if (history.isNotEmpty()) addView(kit.button("تاریخچهٔ رامی", ButtonKind.SECONDARY) { host.push(RummyHistoryScreen(host, history)) })
    }

    private fun openTable(book: RummySave, table: RummyTable, network: Boolean) {
        if (network) host.push(RummyRoomScreen(host, book, table, null)) else host.push(RummyLocalScreen(host, book, table))
    }
}

internal fun PlayScreen.addRummyBoard(container: LinearLayout, view: RummySeat, visible: Boolean, selection: Set<Int> = emptySet(),
                                     onCard: (Int) -> Unit = {}, action: (RummyMove) -> Unit = {}) = with(container) {
    val seatsById=tablePlayers()
    val center = android.view.Gravity.CENTER
    val top = view.top
    val playable = visible && view.active
    val chosen = selection.singleOrNull()

    val accent = 0xfff4dbab.toInt()
    val seats = List(view.players) { offset ->
        val seat = (view.seat + offset) % view.players
        val active = view.result == null && seat == view.turn
        PackSeat(kit.n(seatsById.name(seat)), kit.n("${view.counts[seat]} ورق · ${view.totals[seat]} امتیاز"), active, seatsById.avatar(seat))
    }
    val middle = kit.vertical().apply {
        addView(kit.text(kit.n("دست ${view.handNumber + 1} از ${view.dealLimit} · ${seatsById.name(view.turn)}"),
            TextStyle.LABEL_BOLD, accent, center))
        addView(kit.grid(2, listOf(
            kit.vertical().apply {
                addView(kit.text("▣", TextStyle.DISPLAY, accent, center))
                addView(kit.text(kit.n("دسته · ${view.stockCount}"), TextStyle.CAPTION, accent, center))
            },
            kit.vertical().apply {
                if (top != null) addView(CourtCardView(host, top, DeckArt.QAJAR, limit = 46))
                addView(kit.text("دورریز", TextStyle.CAPTION, accent, center))
            }
        ), gap = 2))
    }
    addView(PackCourt(host, seats, middle), kit.spaced(5))
    if (view.melds.isNotEmpty()) addView(kit.text("گروه‌های روی میز", TextStyle.LABEL_BOLD, Royal.goldLight, center))
    for ((index, group) in view.melds.withIndex()) {
        addView(kit.grid(6, group.cards.map { card -> CourtCardView(host, card, DeckArt.QAJAR, limit = 54) }), kit.spaced(4))
        if (playable && view.phase == RummyPhase.BUILD && chosen != null && RummyRules.valid(group.cards + chosen)) {
            val updated = view.melds.mapIndexed { i, row -> if (index == i) row.copy(cards = row.cards + chosen) else row }
            if (RummyRules.canLeave(view.hand - chosen, view.barred, updated)) {
                addView(kit.button(kit.n("افزودن به گروه ${index + 1}"), ButtonKind.SECONDARY) { action(RummyMove.Add(view.seat, index, chosen)) }, kit.spaced())
            }
        }
    }
    if (visible && view.hand.isNotEmpty()) {
        addView(PackFan(host, view.hand, selection, play = onCard.takeIf { playable && view.phase == RummyPhase.BUILD }), kit.spaced(5))
    }
    if (playable && view.phase == RummyPhase.DRAW) {
        if (view.canStock) addView(kit.button("برداشتن از دسته") { action(RummyMove.Draw(view.seat, false)) }, kit.spaced())
        if (top != null) addView(kit.button("برداشتن از روی دورریز", ButtonKind.SECONDARY) { action(RummyMove.Draw(view.seat, true)) }, kit.spaced())
    }
    if (playable && view.phase == RummyPhase.BUILD) {
        val group = selection.sorted()
        if (view.canMeld && RummyRules.valid(group) && RummyRules.canLeave(view.hand - selection, view.barred, view.melds + RummyMeld(view.seat, group))) {
            addView(kit.button("ثبت گروه انتخاب‌شده") { action(RummyMove.Meld(view.seat, group)) }, kit.spaced())
        }
        if (chosen != null && chosen != view.barred) addView(kit.button("دور انداختن کارت انتخاب‌شده", ButtonKind.SECONDARY) {
            action(RummyMove.Discard(view.seat, chosen))
        }, kit.spaced())
    }
    view.result?.let { result ->
        val reason = if (result.reason == RummyEnd.OUT) "یک نفر همهٔ کارت‌هایش را بازی کرد" else "سقف ۱۲۰ نوبت پایان یافت"
        addView(kit.text(reason), kit.spaced())
        addView(seatsById.sheet(view.players,listOf("دست","مجموع")) { i->
            listOf(result.scores[i].toString(),view.totals[i].toString())
        })
        if (view.complete) addView(kit.text(kit.n("برنده • ${view.winners().joinToString(" و ", transform = seatsById::name)}"), TextStyle.HEADING, Royal.goldLight), kit.spaced())
    }
}

private class RummyLocalScreen(host: MainActivity, private val save: RummySave, private var table: RummyTable) : PlayScreen(host), LocalSeats {
    override val fitCourt get() = true
    override val people=PackPeople(this,table.id)
    private val ui = Handler(Looper.getMainLooper())
    private val choices = linkedSetOf<Int>()
    private var visible = false
    private var secureHere = false
    private var failed = false
    private val bot = Runnable {
        val m = table.match
        val seat = m.hand.turn
        if (host.current === this && m.hand.result == null && table.bots[seat] && !failed) move(RummyBot.choose(m.view(seat), table.skill))
    }

    override fun onShow() {
        if (host.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0) {
            host.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            secureHere = true
        }
        schedule()
    }
    override fun onForeground() { if (host.current === this) { host.refresh(); schedule() } }
    override fun onActivityPause() { visible = false; choices.clear(); ui.removeCallbacks(bot) }
    override fun onHide() {
        onActivityPause()
        if (secureHere) host.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        secureHere = false
    }
    private fun schedule() {
        ui.removeCallbacks(bot)
        val m = table.match
        if (!failed && m.hand.result == null && table.bots[m.hand.turn]) ui.postDelayed(bot, packDelay())
    }
    private fun move(move: RummyMove) {
        val next = runCatching { table.match.play(table.match.revision, move) }.getOrNull()
        if (next == null) kit.toast("حرکت مجاز نیست.") else update(next)
    }
    private fun update(next: RummyMatch) {
        val now = table.copy(match = next)
        if (runCatching { save.write(now) }.isFailure) { failed = true; kit.toast("حرکت ذخیره نشد.") }
        else {
            if (next.hand.turn != table.match.hand.turn || next.hand.result != null || next.hand.number != table.match.hand.number) visible = false
            table = now
        }
        choices.clear()
        host.refresh()
        schedule()
    }

    override fun build(): View = scaffold(RUMMY_TITLE, "بازی روی یک گوشی") {
        val current = table.match
        val view = current.view(current.hand.turn)
        addRummyBoard(this, view, visible && !failed, choices, onCard = { card ->
            if (table.match === current && visible) { if (!choices.remove(card)) choices.add(card); host.refresh() }
        }) { if (table.match === current && visible && !failed) move(it) }
        if (view.result == null && !visible) {
            if (table.bots[view.turn]) addView(kit.text("ربات در حال انتخاب است…"))
            else addView(kit.button(kit.n("نمایش دست ${tablePlayers().name(view.turn)}")) { if (!failed && table.match === current) { visible = true; host.refresh() } })
        }
        if (view.result != null) {
            if (view.complete) addView(kit.button("پایان و بازگشت") { host.pop() })
            else addView(kit.button("دست بعد") { if (table.match === current && !failed) update(current.advance()) })
        }
        if (failed) addView(kit.button("تلاش دوباره") { failed = false; host.refresh(); schedule() })
    }
}

private class RummyHistoryScreen(host: MainActivity, private val results: List<RummyResult>) : PlayScreen(host) {
    override fun build(): View = scaffold("تاریخچهٔ رامی", "امتیاز دست‌ها") {
        for(result in results)addView(PackPeople(this@RummyHistoryScreen,result.matchId).sheet(result.scores.size,listOf("دست","امتیاز","نتیجه")) { i->
            listOf(result.deals.toString(),result.scores[i].toString(),if(i in result.winners)"برنده" else "—")
        },kit.spaced())
    }
}
