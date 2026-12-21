package com.meysam.divanemtiaz.bluff

import com.meysam.divanemtiaz.cardpack.*
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import com.meysam.divanemtiaz.*
import com.meysam.divanemtiaz.rummy.CardPackSeatRoom

private const val TITLE = "بلف‌گیر"
private fun player(seat: Int) = "نفر ${seat + 1}"
private val ranks = listOf("آس", "دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نه", "ده", "سرباز", "بی‌بی", "شاه")

internal class BluffSetup(host: MainActivity) : PlayScreen(host) {
    private val roster=PackRoster(this)
    private var bots = listOf(false, true, true)
    private var skill = Skill.NORMAL

    override fun build(): View = scaffold(TITLE, "از آس تا شاه") {
        addView(kit.text("یک تا چهار کارت پشت‌ورو بگذارید و رتبهٔ نوبت را اعلام کنید. رتبه از آس تا شاه دور می‌زند. دیگران شش ثانیه فرصت اعتراض دارند. با اعتراض فقط کارت‌های همان حرکت رو می‌شوند. اگر ادعا درست باشد معترض پشته را برمی‌دارد و اگر غلط باشد ادعاکننده جریمه می‌شود. برای برد با آخرین کارت، مهلت اعتراض باید بسته شود."), kit.spaced())
        addView(kit.grid(3, (2..6).map { count ->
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
        if (bots.any { it }) addView(kit.grid(3, listOf(Skill.EASY, Skill.NORMAL, Skill.STRONG).map { level ->
            kit.button(level.title, if (skill == level) ButtonKind.SUCCESS else ButtonKind.SECONDARY) { skill = level; host.refresh() }
        }), kit.spaced())
        addView(roster.picker(bots),kit.spaced())
        for ((key, label) in listOf("local" to "نوبتی روی یک گوشی", "host" to "میزبانی در وای‌فای مشترک")) {
            val book = BluffSave(host, key)
            val saved = book.read()
            fun open(match: BluffMatch) = host.push(if (key == "host") BluffRoom(host, book, match, null) else BluffLocal(host, book, match))
            if (saved != null && !saved.complete) addView(kit.button("ادامه • $label", ButtonKind.SUCCESS) { open(saved) }, kit.spaced())
            addView(kit.button(label) {
                if (key == "host" && (bots.first() || bots.drop(1).all { it })) kit.toast("نفر اول و یک صندلی دیگر باید انسان باشند.")
                else {
                    val start = {
                        val match = BluffMatch.new(bots, skill)
                        if (runCatching { book.write(match) }.isSuccess) { if(key=="local")roster.remember(match.id,bots); open(match) } else kit.toast("ذخیرهٔ میز انجام نشد.")
                    }
                    if (book.exists && saved?.complete != true) kit.confirm("میز تازه", "ذخیرهٔ قبلی جایگزین شود؟", onConfirm = start) else start()
                }
            }, kit.spaced())
        }
        addView(kit.button("پیوستن به میز بلف‌گیر", ButtonKind.SECONDARY) {
            BoardNetwork.joinRoom(host, TITLE, (1..5).map(BluffWire::topic)) { BluffRoom(host, null, null, it) }
        }, kit.spaced())
        val history = listOf("local", "host", "guest").flatMap { BluffSave(host, it).history() }.distinctBy { it.id }
        if (history.isNotEmpty()) addView(kit.button("تاریخچه", ButtonKind.SECONDARY) {
            host.push(object : PlayScreen(host) {
                override fun build(): View = scaffold("تاریخچهٔ بلف‌گیر") {
                    for(event in history)addView(PackPeople(this@BluffSetup,event.id).sheet(event.counts.size,listOf("نوبت","مانده","نتیجه")) { i->
                        listOf(event.turns.toString(),event.counts[i].toString(),if(i in event.winners)"برنده" else "—")
                    },kit.spaced())
                }
            })
        })
    }
}

private data class BluffControls(
    val visible: Boolean, val selected: Set<Int>, val objectors: List<Int>,
    val select: (Int) -> Unit, val act: (BluffAction) -> Unit
)

private fun PlayScreen.bluffBoard(area: LinearLayout, view: BluffView, remaining: Long, controls: BluffControls) = with(area) {
    val seatsById=tablePlayers()
    val table = view.table
    val current = table.turn
    val claim = table.claim
    val center = android.view.Gravity.CENTER

    val seats=seatsById.seats(table.counts.size,view.seat,current.takeIf {table.phase==BluffPhase.PLACE}) { i->
        "${table.counts[i]} ورق"
    }
    addView(kit.text(kit.n("پشته • ${table.pileSize} کارت پوشیده"),TextStyle.LABEL_BOLD,Royal.goldLight,center))
    val middle=kit.vertical().apply {
        when (table.phase) {
            BluffPhase.PLACE -> addView(kit.text(kit.n("نوبت ${seatsById.name(current)} · رتبهٔ ${ranks[table.rank]}"),
                TextStyle.HEADING, Royal.goldLight, center))
            BluffPhase.OBJECT -> {
                checkNotNull(claim)
                addView(kit.text(kit.n("${seatsById.name(claim.seat)} · ${claim.count} کارت ${ranks[claim.rank]}"),
                    TextStyle.HEADING, Royal.goldLight, center))
                addView(kit.text(kit.n("مهلت اعتراض · ${(remaining + 999) / 1000} ثانیه"), TextStyle.LABEL_BOLD, Royal.ivory, center))
            }
            BluffPhase.SHOW -> {
                val reveal = checkNotNull(table.reveal)
                addView(kit.text(if (reveal.pickup == reveal.challenger) "ادعا درست بود" else "بلف گرفته شد", TextStyle.HEADING, Royal.goldLight, center))
                addView(kit.grid(reveal.cards.size, reveal.cards.map { CourtCardView(host, it, DeckArt.QAJAR, limit = 32) }))
            }
            BluffPhase.END -> addView(kit.text(kit.n("برنده · ${table.winners.joinToString(" و ", transform = seatsById::name)}"),
                TextStyle.HEADING, Royal.goldLight, center))
        }
    }
    addView(PackCourt(host,seats,middle),kit.spaced(4))
    if(table.phase==BluffPhase.SHOW)table.reveal?.let {
        addView(kit.text(seatsById.name(it.pickup)+" پشته را برداشت",TextStyle.LABEL_BOLD,Royal.goldLight,center))
    }
    if(table.phase==BluffPhase.END)addView(seatsById.sheet(table.counts.size,listOf("مانده","نتیجه")) { i->
        listOf(table.counts[i].toString(),if(i in table.winners)"برنده" else "—")
    })
    when (table.phase) {
        BluffPhase.PLACE -> {
            if (controls.visible && view.hand.isNotEmpty()) {
                addView(kit.section("دست شما"))
                view.hand.chunked(13).forEach { cards->
                    addView(PackFan(host,cards,controls.selected.toSet(),play=controls.select.takeIf{view.seat==current}),kit.spaced(3))
                }
            }
            if (controls.visible && view.seat == current && controls.selected.isNotEmpty()) addView(kit.button(
                kit.n("اعلام ${controls.selected.size} کارت ${ranks[table.rank]}")
            ) { controls.act(BluffAction.Place(current, controls.selected.sorted())) }, kit.spaced())
        }
        BluffPhase.OBJECT -> if (remaining > 0) addView(kit.grid(2, controls.objectors.map { seat ->
            kit.button(kit.n("بلف • ${seatsById.name(seat)}"), ButtonKind.DANGER) { controls.act(BluffAction.Object(seat)) }
        }), kit.spaced())
        BluffPhase.SHOW -> Unit
        BluffPhase.END -> {
            if (table.counts.min() > 0) addView(kit.text("سقف ۱۸۰ نوبت • کمترین کارت باقی‌مانده"))
            addView(kit.button("پایان") { host.pop() })
        }
    }
}

private class BluffClock {
    private var deadline = 0L
    fun start(remaining: Long) { deadline = SystemClock.elapsedRealtime() + remaining }
    fun left() = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)
}

private fun chooseRobot(match: BluffMatch): BluffAction? {
    val public = match.game.public()
    return when (public.phase) {
        BluffPhase.PLACE -> public.turn.takeIf { match.bots[it] }?.let { bluffPlace(match.game.view(it), match.skill) }
        BluffPhase.OBJECT -> match.bots.indices.firstOrNull {
            match.bots[it] && it != public.turn && bluffObject(public, it, match.skill)
        }?.let { BluffAction.Object(it) }
        else -> null
    }
}

private class BluffLocal(host: MainActivity, private val save: BluffSave, private var match: BluffMatch) : PlayScreen(host), LocalSeats {
    override val fitCourt get() = true
    override val people=PackPeople(this,match.id)
    private val handler = Handler(Looper.getMainLooper())
    private val clock = BluffClock()
    private val selected = linkedSetOf<Int>()
    private var revealed = false
    private var secureHere = false
    private var running = false
    private var botChoice: BluffAction? = null
    private val bot = Runnable { botChoice?.let { act(match.game.revision, it) } }
    private val tick = object : Runnable {
        override fun run() {
            if (!running || host.current !== this@BluffLocal || match.game.phase.duration == 0L) return
            val left = clock.left()
            if (left == 0L) act(match.game.revision, BluffAction.Elapse)
            else { host.refresh(); handler.postDelayed(this, minOf(350, left)) }
        }
    }

    override fun onShow() {
        if (host.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0) {
            host.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            secureHere = true
        }
        onForeground()
    }
    override fun onForeground() {
        if (!running) { running = true; clock.start(match.remaining); schedule() }
        host.refresh()
    }
    override fun onActivityPause() {
        if (running) {
            running = false
            handler.removeCallbacks(bot)
            handler.removeCallbacks(tick)
            if (match.game.phase.duration > 0) {
                val paused = match.copy(remaining = clock.left())
                if (runCatching { save.write(paused) }.isSuccess) match = paused
            }
        }
        revealed = false
        selected.clear()
    }
    override fun onHide() {
        onActivityPause()
        if (secureHere) host.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        secureHere = false
    }

    private fun schedule() {
        handler.removeCallbacks(bot)
        handler.removeCallbacks(tick)
        botChoice = chooseRobot(match)
        if (botChoice != null) handler.postDelayed(bot, if (match.game.phase == BluffPhase.PLACE) packDelay() else 1600L)
        if (match.game.phase.duration > 0L) handler.postDelayed(tick, minOf(350, clock.left()))
    }

    private fun act(revision: Int, move: BluffAction) {
        if (!running || revision != match.game.revision) return
        val left = clock.left()
        val action = if (match.game.phase == BluffPhase.OBJECT && left == 0L) BluffAction.Elapse else move
        val next = runCatching { match.apply(revision, action, left) }.getOrNull() ?: return
        if (runCatching { save.write(next) }.isFailure) {
            kit.toast("حرکت ذخیره نشد.")
            onActivityPause()
            host.refresh()
            return
        }
        match = next
        selected.clear()
        revealed = false
        clock.start(next.remaining)
        host.refresh()
        schedule()
    }

    override fun build(): View = scaffold(TITLE, "نوبتی روی یک گوشی") {
        val game = match.game
        val (turn, phase) = game.turn to game.phase
        val revision = game.revision
        val objectors = match.bots.indices.filter { !match.bots[it] && it != turn }
        bluffBoard(this, game.view(turn), clock.left(), BluffControls(revealed, selected, objectors, { card ->
            if (!selected.remove(card) && selected.size < 4) selected.add(card)
            host.refresh()
        }) { if (running) act(revision, it) })
        if (phase == BluffPhase.PLACE && !revealed) {
            if (match.bots[turn]) addView(kit.text("نوبت ربات"))
            else addView(kit.button(kit.n("نمایش دست ${tablePlayers().name(turn)}")) { if (match.game.revision == revision) { revealed = true; host.refresh() } })
        }
        if (!running) addView(kit.button("ادامه") { onForeground() })
    }
}

private class BluffRoom(host: MainActivity, private val save: BluffSave?, initial: BluffMatch?, invite: Invite?) :
    CardPackSeatRoom(host, TITLE, BLUFF_RULES, BluffWire::topic, initial?.id,
        initial?.bots?.indices?.filter { it > 0 && !initial.bots[it] }.orEmpty(), invite) {
    private var match = initial
    private var guestView: BluffView? = null
    private var pending: Int? = null
    private val selected = linkedSetOf<Int>()
    private val handler = Handler(Looper.getMainLooper())
    private val clock = BluffClock()
    private val history = BluffSave(host, "guest")
    private var botChoice: BluffAction? = null
    private val bot = Runnable { botChoice?.let { item -> match?.let { act(it.game.revision, item) } } }
    private val tick = object : Runnable {
        override fun run() {
            if (!live || host.current !== this@BluffRoom) return
            val left = clock.left()
            val active = match
            val phase = active?.game?.phase ?: guestView?.table?.phase
            if (phase == null || phase.duration == 0L) return
            if (left == 0L && active != null) act(active.game.revision, BluffAction.Elapse)
            else {
                host.refresh()
                if (left > 0L) handler.postDelayed(this, minOf(350, left))
            }
        }
    }

    override fun finished() = match?.complete ?: (guestView?.table?.phase == BluffPhase.END)
    override fun stateFor(seat: Int) = BluffWire.state(checkNotNull(match).game.view(seat), clock.left())

    override fun localMessage(raw: String) {
        val frame = BluffWire.read(raw, mine)
        val next = frame.view
        require(next.revision >= (guestView?.revision ?: 0))
        pending = null
        if (next.revision != guestView?.revision) selected.clear()
        if (next.table.phase == BluffPhase.END) {
            val table = next.table
            history.record(BluffResult(checkNotNull(roomId), table.plays, table.winners, table.counts))
        }
        guestView = next
        clock.start(frame.remaining)
        schedule()
    }

    override fun guestMessage(seat: Int, raw: String) {
        val current = checkNotNull(match)
        val left = clock.left()
        if (current.game.phase.duration > 0 && left == 0L) {
            act(current.game.revision, BluffAction.Elapse)
            return
        }
        val next = runCatching { BluffWire.apply(current, seat, raw, left) }.getOrNull()
        if (next == null || next === current) sendState(seat) else commit(next)
    }

    override fun liveChanged() {
        selected.clear()
        pending = null
        if (live) {
            match?.let { clock.start(it.remaining) }
            schedule()
        } else {
            handler.removeCallbacks(bot)
            handler.removeCallbacks(tick)
            val current = match
            if (current != null && current.game.phase.duration > 0) {
                val paused = current.copy(remaining = clock.left())
                if (runCatching { checkNotNull(save).write(paused) }.isSuccess) match = paused
            }
        }
    }

    private fun schedule() {
        handler.removeCallbacks(bot)
        handler.removeCallbacks(tick)
        if (!live) return
        botChoice = match?.let(::chooseRobot)
        if (botChoice != null) handler.postDelayed(bot, if (match?.game?.phase == BluffPhase.PLACE) 400 else 1600)
        if ((match?.game?.phase ?: guestView?.table?.phase)?.duration?.let { it > 0 } == true) {
            handler.postDelayed(tick, minOf(350, clock.left()))
        }
    }

    private fun act(revision: Int, move: BluffAction) {
        if (!live || pending != null) return
        val current = match
        if (current != null) {
            if (revision != current.game.revision) return
            val left = clock.left()
            val action = if (current.game.phase == BluffPhase.OBJECT && left == 0L) BluffAction.Elapse else move
            val next = runCatching { current.apply(revision, action, left) }.getOrNull() ?: return
            commit(next)
        } else if (guestView?.revision == revision) {
            pending = revision
            moveToHost(BluffWire.command(revision, move))
            host.refresh()
        }
    }

    private fun commit(next: BluffMatch) {
        if (runCatching { checkNotNull(save).write(next) }.isFailure) {
            pause("ذخیره انجام نشد. دوباره میز را ادامه دهید.")
            return
        }
        match = next
        selected.clear()
        clock.start(next.remaining)
        publish()
        host.refresh()
        schedule()
    }

    override fun drawBoard(area: LinearLayout) = with(area) {
        val view = match?.game?.view(0) ?: checkNotNull(guestView)
        val objectors = if (pending == null && view.table.turn != mine) listOf(mine) else emptyList()
        bluffBoard(this, view, clock.left(), BluffControls(true, selected, objectors, { card ->
            if (pending == null) {
                if (!selected.remove(card) && selected.size < 4) selected.add(card)
                host.refresh()
            }
        }) { act(view.revision, it) })
        if (pending != null) addView(kit.text("در انتظار تأیید میزبان"), kit.spaced())
        Unit
    }
}
