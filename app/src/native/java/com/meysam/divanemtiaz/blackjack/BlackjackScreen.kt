package com.meysam.divanemtiaz.blackjack

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import com.meysam.divanemtiaz.*
import com.meysam.divanemtiaz.rummy.CardPackSeatRoom

private const val TITLE = "بیست‌ویک"
private fun player(seat: Int) = "نفر ${seat + 1}"
private fun summary(stats: TwentyOneStats) = "${stats.wins} برد، ${stats.losses} باخت، ${stats.pushes} مساوی"

internal class BlackjackSetup(host: MainActivity) : PlayScreen(host) {
    private var bots = listOf(false)
    private var limit = 1
    private var skill = Skill.NORMAL

    override fun build(): View = scaffold(TITLE, "بلک‌جک تفریحی") {
        addView(kit.text("هر بازیکن در برابر دیلر بازی می‌کند. آس ۱ یا ۱۱ و شاه، بی‌بی و سرباز ۱۰ هستند. کارت بگیرید یا بایستید. دیلر در ۱۷، حتی ۱۷ نرم، می‌ایستد. ۲۱ با دو کارت طبیعی است. امتیازها فقط شمار برد، باخت و مساوی‌اند و ارزش پولی ندارند."), kit.spaced())
        addView(kit.grid(4, (1..4).map { count ->
            kit.button(kit.n("$count نفر"), if (bots.size == count) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                bots = List(count) { it != 0 }
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.grid(2, bots.mapIndexed { seat, bot ->
            kit.button(kit.n("${player(seat)} • ${if (bot) "ربات" else "انسان"}"), if (bot) ButtonKind.SECONDARY else ButtonKind.SUCCESS) {
                bots = bots.mapIndexed { index, old -> if (index == seat) !old else old }
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.grid(2, listOf(1, 5).map { count ->
            kit.button(kit.n("$count دست"), if (limit == count) ButtonKind.SUCCESS else ButtonKind.SECONDARY) { limit = count; host.refresh() }
        }), kit.spaced())
        if (bots.any { it }) addView(kit.grid(3, listOf(Skill.EASY, Skill.NORMAL, Skill.STRONG).map { level ->
            kit.button(level.title, if (skill == level) ButtonKind.SUCCESS else ButtonKind.SECONDARY) { skill = level; host.refresh() }
        }), kit.spaced())
        for ((key, label) in listOf("local" to "بازی روی یک گوشی", "host" to "میزبانی در وای‌فای مشترک")) {
            val book = BlackjackSave(host, key)
            val saved = book.read()
            fun open(table: BlackjackTable) = host.push(if (key == "host") BlackjackRoom(host, book, table, null) else BlackjackLocal(host, book, table))
            if (saved != null && !saved.complete) addView(kit.button("ادامه • $label", ButtonKind.SUCCESS) { open(saved) }, kit.spaced())
            addView(kit.button(label) {
                if (key == "host" && (bots.first() || bots.drop(1).all { it })) kit.toast("نفر اول و یک صندلی دیگر باید انسان باشند.")
                else {
                    val start = {
                        val table = BlackjackTable.new(bots, skill, limit)
                        if (runCatching { book.write(table) }.isSuccess) open(table) else kit.toast("ذخیرهٔ میز انجام نشد.")
                    }
                    if (book.exists && saved?.complete != true) kit.confirm("میز تازه", "ذخیرهٔ قبلی جایگزین شود؟", onConfirm = start) else start()
                }
            }, kit.spaced())
        }
        addView(kit.button("پیوستن به میز بیست‌ویک", ButtonKind.SECONDARY) {
            BoardNetwork.joinRoom(host, TITLE, (1..3).map(BlackjackWire::topic)) { BlackjackRoom(host, null, null, it) }
        }, kit.spaced())
        val history = listOf("local", "host", "guest").flatMap { BlackjackSave(host, it).history() }.distinctBy { it.id }
        if (history.isNotEmpty()) addView(kit.button("تاریخچه", ButtonKind.SECONDARY) {
            host.push(object : PlayScreen(host) {
                override fun build(): View = scaffold("تاریخچهٔ بیست‌ویک") {
                    for (event in history) addView(kit.panel().apply {
                        event.stats.forEachIndexed { seat, stats -> addView(kit.text(kit.n("${player(seat)} • ${summary(stats)}"))) }
                    }, kit.spaced())
                }
            })
        })
    }
}

private fun PlayScreen.board(area: LinearLayout, view: TwentyOneView, visible: Boolean, action: (TwentyOneMove) -> Unit) = with(area) {
    val center = android.view.Gravity.CENTER
    val current = view.seat

    fun handLabel(cards: List<Int>): String {
        val value = TwentyOneValue.of(cards)
        return when { value.natural -> "بیست‌ویک طبیعی"; value.bust -> "سوخته"; value.soft -> "${value.total} نرم"; else -> "${value.total}" }
    }

    fun outcome(seat: Int): String = when (view.outcomes.getOrNull(seat)) {
        TwentyOneResult.WIN -> " · برد"
        TwentyOneResult.LOSS -> " · باخت"
        TwentyOneResult.PUSH -> " · مساوی"
        null -> ""
    }

    fun cardsRow(cards: List<Int>): View = kit.grid(5, cards.map { CourtCardView(host, it, DeckArt.QAJAR, limit = 73) }, gap = 3)

    fun seat(seat: Int): View = kit.panel(padding = 5, radius = 15f).apply {
        val turn = view.turn == seat
        addView(kit.text(kit.n(player(seat)), TextStyle.LABEL_BOLD, if (turn) Royal.goldLight else Royal.ivory, center))
        addView(kit.text(kit.n(summary(view.stats[seat])), TextStyle.CAPTION, Royal.muted, center))
        when {
            view.scored && seat != current -> {
                addView(kit.grid(2, view.shown[seat].map { CourtCardView(host, it, DeckArt.QAJAR, limit = 52) }, gap = 2))
                addView(kit.text(kit.n(handLabel(view.shown[seat]) + outcome(seat)), TextStyle.CAPTION, Royal.ivory, center))
            }
            seat != current || !visible && !view.scored -> addView(kit.text(kit.n("${view.counts[seat]} ورق پوشیده"), TextStyle.CAPTION, Royal.muted, center))
        }
    }

    addView(kit.panel(padding = 10, radius = 30f).apply {
        val others = view.counts.indices.filter { it != current }
        if (others.isNotEmpty()) addView(kit.grid(others.size, others.map(::seat)), kit.spaced(5))
        addView(kit.text(kit.n("دست ${view.handNumber + 1} از ${view.limit}"), TextStyle.CAPTION, Royal.muted, center))
        addView(kit.text(if (view.scored) kit.n("دیلر · ${TwentyOneValue.of(view.dealer).total}") else "دیلر · یک کارت پوشیده",
            TextStyle.HEADING, Royal.goldLight, center))
        if (view.dealer.size <= 4) addView(kit.horizontal(center).apply {
            for (id in view.dealer) addView(CourtCardView(host, id, DeckArt.QAJAR, limit = 66),
                LinearLayout.LayoutParams(kit.dp(66), LinearLayout.LayoutParams.WRAP_CONTENT))
        }, kit.spaced(5))
        else addView(cardsRow(view.dealer), kit.spaced(5))
        view.turn?.let { addView(kit.text(kit.n("نوبت ${player(it)}"), TextStyle.LABEL_BOLD, Royal.goldLight, center), kit.spaced(5)) }
        addView(seat(current))
    }, kit.spaced())
    val mine = when {
        view.scored -> view.shown[current]
        visible -> view.hand
        else -> emptyList()
    }
    if (mine.isNotEmpty()) {
        addView(kit.text(kit.n("دست شما · " + handLabel(mine) + outcome(current)), TextStyle.LABEL_BOLD, Royal.goldLight), kit.spaced(4))
        addView(cardsRow(mine), kit.spaced())
    }
    if (view.active && visible) addView(kit.grid(2, listOf(
        kit.button("کارت بگیر") { action(TwentyOneMove.HIT) },
        kit.button("بایست", ButtonKind.SECONDARY) { action(TwentyOneMove.STAND) }
    )), kit.spaced())
}

private class BlackjackLocal(host: MainActivity, private val save: BlackjackSave, private var table: BlackjackTable) : PlayScreen(host) {
    private val handler = Handler(Looper.getMainLooper())
    private var revealed = false
    private var secureHere = false
    private val bot = Runnable {
        val seat = table.hand.turn
        if (host.current === this && seat != null && table.bots[seat]) play(seat, blackjackBot(table.view(seat), table.skill))
    }

    override fun onShow() {
        if (host.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0) {
            host.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            secureHere = true
        }
        schedule()
    }
    override fun onForeground() { host.refresh(); schedule() }
    override fun onActivityPause() { revealed = false; handler.removeCallbacks(bot) }
    override fun onHide() {
        onActivityPause()
        if (secureHere) host.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        secureHere = false
    }

    private fun schedule() {
        handler.removeCallbacks(bot)
        if (table.hand.turn?.let { table.bots[it] } == true) handler.postDelayed(bot, 350)
    }

    private fun play(seat: Int, move: TwentyOneMove) = commit(table.play(table.revision, seat, move))
    private fun commit(next: BlackjackTable) {
        if (runCatching { save.write(next) }.isFailure) {
            kit.toast("حرکت ذخیره نشد.")
            return
        }
        if (table.hand.turn != next.hand.turn || table.past.size != next.past.size) revealed = false
        table = next
        host.refresh()
        schedule()
    }

    override fun build(): View = scaffold(TITLE, "بازی روی یک گوشی") {
        val current = table
        val turn = table.hand.turn
        val view = table.view(turn ?: 0)
        board(this, view, revealed) { if (table === current && turn != null && revealed) play(turn, it) }
        if (turn != null && !revealed) {
            if (table.bots[turn]) addView(kit.text("نوبت ربات"), kit.spaced())
            else addView(kit.button(kit.n("نمایش دست ${player(turn)}")) { if (table === current) { revealed = true; host.refresh() } })
        }
        if (view.scored) {
            if (view.complete) addView(kit.button("پایان") { host.pop() })
            else addView(kit.button("دست بعد") { if (table === current) commit(table.next()) })
        }
    }
}

private class BlackjackRoom(host: MainActivity, private val save: BlackjackSave?, initial: BlackjackTable?, invite: Invite?) :
    CardPackSeatRoom(host, TITLE, BLACKJACK_RULES, BlackjackWire::topic, initial?.id,
        initial?.bots?.indices?.filter { it > 0 && !initial.bots[it] }.orEmpty(), invite) {
    private var table = initial
    private var view: TwentyOneView? = null
    private var pending: Int? = null
    private val handler = Handler(Looper.getMainLooper())
    private val history = BlackjackSave(host, "guest")
    private val bot = Runnable {
        val current = table
        val seat = current?.hand?.turn
        if (live && host.current === this && current != null && seat != null && current.bots[seat]) {
            commit(current.play(current.revision, seat, blackjackBot(current.view(seat), current.skill)))
        }
    }

    override fun finished() = table?.complete ?: (view?.complete == true)
    override fun stateFor(seat: Int) = BlackjackWire.state(checkNotNull(table).view(seat))
    override fun localMessage(raw: String) {
        val next = BlackjackWire.read(raw, mine)
        require(next.revision >= (view?.revision ?: 0))
        if (next.revision > (pending ?: Int.MAX_VALUE)) pending = null
        if (next.complete) history.record(BlackjackResult(checkNotNull(roomId), next.stats))
        view = next
    }

    override fun guestMessage(seat: Int, raw: String) {
        val current = checkNotNull(table)
        val next = BlackjackWire.apply(current, seat, raw)
        if (next === current) sendState(seat) else commit(next)
    }

    override fun liveChanged() { pending = null; schedule() }
    private fun schedule() {
        handler.removeCallbacks(bot)
        val current = table ?: return
        if (live && current.hand.turn?.let { current.bots[it] } == true) handler.postDelayed(bot, 350)
    }

    private fun commit(next: BlackjackTable) {
        if (runCatching { checkNotNull(save).write(next) }.isFailure) {
            pause("ذخیره انجام نشد. دوباره میز را ادامه دهید.")
            return
        }
        table = next
        publish()
        host.refresh()
        schedule()
    }

    override fun drawBoard(area: LinearLayout) = with(area) {
        val current = table
        val snapshot = current?.view(0) ?: checkNotNull(view)
        if (pending != null) addView(kit.text("در انتظار تأیید میزبان"), kit.spaced())
        board(this, snapshot, pending == null) { move ->
            if (live && pending == null) {
                if (current != null && current === table) commit(current.play(snapshot.revision, 0, move))
                else if (snapshot === view) {
                    pending = snapshot.revision
                    moveToHost(BlackjackWire.move(snapshot.revision, move))
                    host.refresh()
                }
            }
        }
        if (snapshot.scored) {
            if (snapshot.complete) addView(kit.button("پایان") { host.pop() })
            else if (current != null) addView(kit.button("دست بعد") { if (live && current === table) commit(current.next()) })
            else addView(kit.text("در انتظار انتخاب دست بعد توسط میزبان"))
        }
        Unit
    }
}
