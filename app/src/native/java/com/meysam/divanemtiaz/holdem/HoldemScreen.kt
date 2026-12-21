package com.meysam.divanemtiaz.holdem

import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import com.meysam.divanemtiaz.*
import com.meysam.divanemtiaz.rummy.CardPackSeatRoom

private const val TITLE = "پوکر هولدم"
private fun seatName(seat: Int) = "صندلی ${seat + 1}"
private val categories = listOf("کارت بالا", "یک جفت", "دو جفت", "سه‌تایی", "ردیف", "هم‌خال", "فول‌هاوس", "چهارتایی", "ردیف هم‌خال")
private val streets = listOf("پیش از فلاپ", "فلاپ", "ترن", "ریور")

internal class HoldemSetup(host: MainActivity) : PlayScreen(host) {
    private var bots = listOf(false, true)
    private var limit = 1
    private var skill = Skill.NORMAL

    override fun build(): View = scaffold(TITLE, "تگزاس هولدم با افزایش ثابت") {
        addView(kit.text("دو کارت خصوصی و پنج کارت مشترک دارید. در هر مرحله می‌توانید کنار بکشید، چک کنید، هم‌اندازه بپردازید یا در سقف میز افزایش بدهید. بهترین پنج کارت برنده است و در تساوی پات تقسیم می‌شود. هر دست با ۱۰۰ ژتون مجازی شروع می‌شود. ژتون‌ها فقط امتیاز همین بازی‌اند و ارزش پولی ندارند."), kit.spaced())
        addView(kit.grid(3, (2..6).map { count ->
            kit.button(kit.n("$count صندلی"), if (bots.size == count) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                bots = List(count) { it != 0 }
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.grid(2, bots.mapIndexed { seat, bot ->
            kit.button(kit.n("${seatName(seat)} • ${if (bot) "ربات" else "انسان"}"), if (bot) ButtonKind.SECONDARY else ButtonKind.SUCCESS) {
                bots = bots.mapIndexed { index, old -> if (index == seat) !old else old }
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.grid(2, listOf(1, 3).map { count ->
            kit.button(kit.n("$count دست"), if (limit == count) ButtonKind.SUCCESS else ButtonKind.SECONDARY) { limit = count; host.refresh() }
        }), kit.spaced())
        if (bots.any { it }) addView(kit.grid(3, listOf(Skill.EASY, Skill.NORMAL, Skill.STRONG).map { level ->
            kit.button(level.title, if (skill == level) ButtonKind.SUCCESS else ButtonKind.SECONDARY) { skill = level; host.refresh() }
        }), kit.spaced())
        for ((key, label) in listOf("local" to "بازی روی یک گوشی", "host" to "میزبانی در وای‌فای مشترک")) {
            val book = PokerSave(host, key)
            val saved = book.read()
            fun open(table: PokerMatch) = host.push(if (key == "host") HoldemRoom(host, book, table, null) else HoldemLocal(host, book, table))
            if (saved != null && !saved.complete) addView(kit.button("ادامه • $label", ButtonKind.SUCCESS) { open(saved) }, kit.spaced())
            addView(kit.button(label) {
                if (key == "host" && (bots.first() || bots.drop(1).all { it })) kit.toast("نفر اول و یک صندلی دیگر باید انسان باشند.")
                else {
                    val start = {
                        val table = PokerMatch.new(bots, skill, limit)
                        if (runCatching { book.write(table) }.isSuccess) open(table) else kit.toast("ذخیرهٔ میز انجام نشد.")
                    }
                    if (book.exists && saved?.complete != true) kit.confirm("میز تازه", "ذخیرهٔ قبلی جایگزین شود؟", onConfirm = start) else start()
                }
            }, kit.spaced())
        }
        addView(kit.button("پیوستن به میز هولدم", ButtonKind.SECONDARY) {
            BoardNetwork.joinRoom(host, TITLE, (1..5).map(HoldemWire::topic)) { HoldemRoom(host, null, null, it) }
        }, kit.spaced())
        val history = listOf("local", "host", "guest").flatMap { PokerSave(host, it).history() }.distinctBy { it.id }
        if (history.isNotEmpty()) addView(kit.button("تاریخچه", ButtonKind.SECONDARY) {
            host.push(object : PlayScreen(host) {
                override fun build(): View = scaffold("تاریخچهٔ هولدم") {
                    for (event in history) addView(kit.panel().apply {
                        addView(kit.text(kit.n("${event.hands} دست • ${event.winners.joinToString(" و ", transform = ::seatName)}")))
                        addView(kit.text(kit.n(event.points.joinToString("، "))))
                    }, kit.spaced())
                }
            })
        })
    }
}

private fun PlayScreen.pokerBoard(area: LinearLayout, view: PokerView, visible: Boolean, action: (PokerAction) -> Unit) = with(area) {
    val center = Gravity.CENTER
    val current = view.seat

    fun seat(seat: Int): View = kit.panel(style = if (seat == view.actor) PanelStyle.SELECTED else PanelStyle.NORMAL,
        padding = 5, radius = 14f).apply {
        addView(kit.text(kit.n(seatName(seat)), TextStyle.CAPTION, Royal.ivory, center))
        addView(kit.text(kit.n("${view.points(seat)} ژتون"), TextStyle.LABEL_BOLD, Royal.goldLight, center))
        if (seat == view.dealer) addView(kit.text("دیلر", TextStyle.CAPTION, Royal.muted, center))
        if (view.stakes[seat] > 0) addView(kit.text(kit.n("${view.stakes[seat]} در مرحله"), TextStyle.CAPTION, Royal.muted, center))
        if (seat in view.folds) addView(kit.text("فولد", TextStyle.CAPTION, Royal.muted, center))
        if (view.limit > 1) addView(kit.text(kit.n("خالص ${view.totals[seat]}"), TextStyle.CAPTION, Royal.muted, center))
    }

    val others = (1 until view.contributions.size).map { (current + it) % view.contributions.size }
    val sideSeats = others.takeIf { it.size >= 3 }?.let { listOf(it.last(), it.first()) }.orEmpty()
    val facing = others.filterNot { it in sideSeats }
    val spec = ThemeEngine.spec
    addView(kit.vertical().apply {
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            if (spec.light) intArrayOf(0xffe6f3eb.toInt(), 0xffc7e4d3.toInt())
            else intArrayOf(0xff204b3a.toInt(), 0xff09271d.toInt())).apply {
            cornerRadius = kit.dp(54).toFloat()
            setStroke(kit.dp(2), spec.metal)
        }
        setPadding(kit.dp(14), kit.dp(12), kit.dp(14), kit.dp(12))
        if (facing.size == 1) addView(kit.horizontal(center).apply {
            addView(seat(facing.single()), LinearLayout.LayoutParams(kit.dp(110), LinearLayout.LayoutParams.WRAP_CONTENT))
        }, kit.spaced(5)) else addView(kit.grid(facing.size, facing.map(::seat)), kit.spaced(5))

        addView(kit.horizontal(center).apply {
            sideSeats.firstOrNull()?.let { addView(kit.weight(seat(it))) }
            addView(kit.weight(kit.vertical().apply {
                addView(kit.text(kit.n("دست ${view.handNumber + 1} از ${view.limit} · ${streets[view.street.ordinal]}"),
                    TextStyle.CAPTION, if (spec.light) 0xff21382c.toInt() else 0xffe9f8ee.toInt(), center))
                addView(kit.text(kit.n("پات · ${view.pot} ژتون"), TextStyle.HEADING,
                    if (spec.light) 0xff263c30.toInt() else 0xffffe3a8.toInt(), center), kit.spaced(4))
                if (view.community.isNotEmpty()) addView(kit.grid(view.community.size, view.community.map { CourtCardView(host, it, DeckArt.QAJAR, limit = 68) }, gap = 2))
                view.actor?.let { addView(kit.text(kit.n("نوبت ${seatName(it)}"), TextStyle.LABEL_BOLD,
                    if (spec.light) 0xff263c30.toInt() else 0xffffe3a8.toInt(), center)) }
            }, 3.2f))
            sideSeats.lastOrNull()?.let { addView(kit.weight(seat(it))) }
        }, kit.spaced(6))

        addView(kit.horizontal(center).apply {
            addView(seat(current), LinearLayout.LayoutParams(kit.dp(118), LinearLayout.LayoutParams.WRAP_CONTENT))
        })
    }, kit.spaced())
    val mine = view.reveals[current] ?: if (visible) view.own else emptyList()
    if (mine.isNotEmpty()) {
        addView(kit.text("دست شما", TextStyle.LABEL_BOLD, Royal.ivory, center))
        addView(kit.horizontal(center).apply {
            for (id in mine) addView(CourtCardView(host, id, DeckArt.QAJAR, limit = 70),
                LinearLayout.LayoutParams(kit.dp(76), LinearLayout.LayoutParams.WRAP_CONTENT))
        }, kit.spaced(4))
    }
    view.payout?.let { payout ->
        if (view.reveals.isNotEmpty()) addView(kit.grid(2, view.reveals.entries.map { (seat, cards) ->
            kit.panel(padding = 5).apply {
                addView(kit.text(kit.n(seatName(seat)), TextStyle.LABEL_BOLD))
                if (seat != current) addView(kit.grid(2, cards.map { CourtCardView(host, it, DeckArt.QAJAR, limit = 57) }))
                payout.ranks[seat]?.let { addView(kit.text(categories[it.category.ordinal])) }
                if (payout.paid[seat] > 0) addView(kit.text(kit.n("سهم پات · ${payout.paid[seat]}"), TextStyle.CAPTION))
            }
        }), kit.spaced())
    }
    if (view.payout != null) addView(kit.text(kit.n("برندهٔ دست • ${view.payout.winners.joinToString(" و ", transform = ::seatName)}"),
        TextStyle.HEADING, Royal.goldLight), kit.spaced())
    if (visible && view.active) {
        addView(kit.grid(2, view.legal().map { move ->
            val label = when (move) {
                PokerAction.FOLD -> "فولد"
                PokerAction.CHECK -> "چک"
                PokerAction.CALL -> "کال • ${view.due}"
                PokerAction.RAISE -> if (view.stakes.max() == 0) "شروع با ${view.street.raise}" else "افزایش • ${view.due + view.street.raise}"
            }
            kit.button(kit.n(label), if (move == PokerAction.FOLD) ButtonKind.SECONDARY else ButtonKind.PRIMARY) { action(move) }
        }), kit.spaced())
    }
}

private class HoldemLocal(host: MainActivity, private val save: PokerSave, private var match: PokerMatch) : PlayScreen(host) {
    private val handler = Handler(Looper.getMainLooper())
    private var revealed = false
    private var secureHere = false
    private val bot = Runnable {
        val seat = match.hand.actor
        if (host.current === this && seat != null && match.bots[seat]) play(seat, pokerBot(match.view(seat), match.skill))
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
        if (match.hand.actor?.let { match.bots[it] } == true) handler.postDelayed(bot, 360)
    }

    private fun play(seat: Int, move: PokerAction) = commit(match.play(match.revision, seat, move))
    private fun commit(next: PokerMatch) {
        if (runCatching { save.write(next) }.isFailure) {
            kit.toast("حرکت ذخیره نشد.")
            return
        }
        if (match.hand.actor != next.hand.actor || match.past.size != next.past.size) revealed = false
        match = next
        host.refresh()
        schedule()
    }

    override fun build(): View = scaffold(TITLE, "بازی روی یک گوشی") {
        val current = match
        val actor = current.hand.actor
        val view = current.view(actor ?: 0)
        pokerBoard(this, view, revealed) { if (match === current && actor != null && revealed) play(actor, it) }
        if (actor != null && !revealed) {
            if (match.bots[actor]) addView(kit.text("نوبت ربات"), kit.spaced())
            else addView(kit.button(kit.n("نمایش دست ${seatName(actor)}")) {
                if (match === current) { revealed = true; host.refresh() }
            })
        }
        if (view.payout != null) {
            if (view.complete) addView(kit.button("پایان") { host.pop() })
            else addView(kit.button("دست بعد") { if (match === current) commit(match.next()) })
        }
    }
}

private class HoldemRoom(host: MainActivity, private val save: PokerSave?, initial: PokerMatch?, invite: Invite?) :
    CardPackSeatRoom(host, TITLE, HOLDEM_RULES, HoldemWire::topic, initial?.id,
        initial?.bots?.indices?.filter { it > 0 && !initial.bots[it] }.orEmpty(), invite) {
    private var table = initial
    private var view: PokerView? = null
    private var pending: Int? = null
    private val handler = Handler(Looper.getMainLooper())
    private val history = PokerSave(host, "guest")
    private val bot = Runnable {
        val current = table
        val seat = current?.hand?.actor
        if (live && host.current === this && current != null && seat != null && current.bots[seat]) {
            commit(current.play(current.revision, seat, pokerBot(current.view(seat), current.skill)))
        }
    }

    override fun finished() = table?.complete ?: (view?.complete == true)
    override fun stateFor(seat: Int) = HoldemWire.state(checkNotNull(table).view(seat))
    override fun localMessage(raw: String) {
        val next = HoldemWire.read(raw, mine)
        require(next.revision >= (view?.revision ?: 0))
        if (next.revision > (pending ?: Int.MAX_VALUE)) pending = null
        if (next.complete) history.record(PokerResult(checkNotNull(roomId), next.limit, next.totals))
        view = next
    }

    override fun guestMessage(seat: Int, raw: String) {
        val match = checkNotNull(table)
        val next = HoldemWire.apply(match, seat, raw)
        if (next === match) sendState(seat) else commit(next)
    }

    override fun liveChanged() { pending = null; schedule() }
    private fun schedule() {
        handler.removeCallbacks(bot)
        val match = table ?: return
        if (live && match.hand.actor?.let { match.bots[it] } == true) handler.postDelayed(bot, 360)
    }
    private fun commit(next: PokerMatch) {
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
        pokerBoard(this, snapshot, pending == null) { move ->
            if (live && pending == null) {
                if (current != null && current === table) commit(current.play(snapshot.revision, 0, move))
                else if (snapshot === view) {
                    pending = snapshot.revision
                    moveToHost(HoldemWire.command(snapshot.revision, move))
                    host.refresh()
                }
            }
        }
        if (snapshot.payout != null) {
            if (snapshot.complete) addView(kit.button("پایان") { host.pop() })
            else if (current != null) addView(kit.button("دست بعد") { if (live && current === table) commit(current.next()) })
            else addView(kit.text("در انتظار انتخاب دست بعد توسط میزبان"))
        }
        Unit
    }
}
