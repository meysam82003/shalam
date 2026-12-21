package com.meysam.divanemtiaz.hearts

import com.meysam.divanemtiaz.cardpack.*
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import com.meysam.divanemtiaz.*
import com.meysam.divanemtiaz.cardpack.PackCourt
import com.meysam.divanemtiaz.cardpack.PackFan
import com.meysam.divanemtiaz.cardpack.PackSeat

internal const val HEARTS_TITLE = "بی‌دل"
internal fun heartsName(seat: Int) = "نفر ${seat + 1}"

internal class HeartsSetup(host: MainActivity) : PlayScreen(host) {
    private val roster=PackRoster(this)
    private var bots = listOf(false, true, true, true)
    private var skill = Skill.NORMAL
    private var limit = 100

    override fun build(): View = scaffold(HEARTS_TITLE, "چهار نفر • امتیاز کمتر بهتر است") {
        addView(kit.text("هر دل یک امتیاز و بی‌بی پیک ۱۳ امتیاز جریمه دارد. اگر یک نفر همهٔ جریمه‌های دست را بگیرد، به سه نفر دیگر ۲۶ امتیاز می‌رسد. کمترین امتیاز برنده است."), kit.spaced())
        addView(kit.text("تبادل سه کارت به‌ترتیب چپ، راست، روبه‌رو و بدون تبادل است. دارندهٔ دو گشنیز اولین دور را آغاز می‌کند. در صورت امکان خال آغازشده را دنبال کنید. در نخستین دور فقط وقتی کارت بدون جریمه ندارید دل یا بی‌بی پیک بگذارید. شروع با دل پس از اولین دلِ بازی‌شده مجاز است، مگر اینکه دست فقط دل داشته باشد."), kit.spaced())
        addView(kit.grid(2, HeartsMatch.limits.map { count ->
            kit.button(kit.n("پایان در $count"), if (count == limit) ButtonKind.SUCCESS else ButtonKind.SECONDARY) { limit = count; host.refresh() }
        }), kit.spaced())
        addView(kit.section("صندلی‌ها"))
        addView(kit.grid(2, bots.mapIndexed { seat, bot ->
            kit.button(kit.n("${heartsName(seat)} • ${if (bot) "ربات" else "انسان"}"), if (bot) ButtonKind.SECONDARY else ButtonKind.SUCCESS) {
                bots = bots.mapIndexed { index, old -> if (index == seat) !old else old }
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.grid(3, listOf(Skill.EASY, Skill.NORMAL, Skill.STRONG).map { level ->
            kit.button(level.title, if (level == skill) ButtonKind.SUCCESS else ButtonKind.SECONDARY) { skill = level; host.refresh() }
        }), kit.spaced())
        addView(roster.picker(bots),kit.spaced())
        for (online in listOf(false, true)) {
            val key = if (online) "host" else "local"
            val book = HeartsSave(host, key)
            val saved = book.read()
            val label = if (online) "میزبانی در وای‌فای مشترک" else "شروع روی یک گوشی"
            if (saved != null && !saved.match.complete) addView(kit.button("ادامه • $label", ButtonKind.SUCCESS) {
                openTable(book, saved, online)
            }, kit.spaced())
            addView(kit.button(label) {
                if (online && (bots[0] || bots.drop(1).all { it })) kit.toast("برای میز دوگوشی، نفر اول و دست‌کم یک صندلی دیگر انسان باشند.")
                else {
                    val start = {
                        val next = HeartsTable.new(bots.toList(), skill, limit)
                        if (runCatching { book.write(next) }.isSuccess) { if(!online)roster.remember(next.id,bots); openTable(book,next,online) }
                        else kit.toast("میز ذخیره نشد.")
                    }
                    if (book.exists && saved?.match?.complete != true) kit.confirm("میز تازه", "ذخیرهٔ میز قبلی جایگزین شود؟", onConfirm = start)
                    else start()
                }
            }, kit.spaced())
        }
        addView(kit.button("پیوستن به میز بی‌دل", ButtonKind.SECONDARY) {
            BoardNetwork.joinRoom(host, HEARTS_TITLE, (1..3).map(HeartsWire::topic)) { HeartsRoomScreen(host, null, null, it) }
        }, kit.spaced())
        val history = listOf("local", "host", "guest").flatMap { HeartsSave(host, it).results() }.distinctBy { it.matchId }
        if (history.isNotEmpty()) addView(kit.button("تاریخچهٔ بی‌دل", ButtonKind.SECONDARY) { host.push(HeartsHistoryScreen(host, history)) })
    }

    private fun openTable(book: HeartsSave, table: HeartsTable, network: Boolean) {
        if (network) host.push(HeartsRoomScreen(host, book, table, null)) else host.push(HeartsLocalScreen(host, book, table))
    }
}

internal fun PlayScreen.addHeartsBoard(container: LinearLayout, view: HeartsSeat, showHand: Boolean, selection: Set<Int> = emptySet(),
                                      onCard: (Int) -> Unit = {}, onPass: () -> Unit = {}) = with(container) {
    val seatsById=tablePlayers()
    val center = android.view.Gravity.CENTER
    val accent = 0xfff4dbab.toInt()
    val participants = List(4) { offset ->
        val seat = (view.seat + offset) % 4
        val active = view.phase == HeartsPhase.PLAY && seat == view.turn
        val detail = when {
            view.phase == HeartsPhase.SCORE -> "${view.totals[seat]} جریمه · ${view.handPoints[seat]} این دست"
            active -> "نوبت · ${view.totals[seat]} جریمه"
            else -> "${view.totals[seat]} جریمه"
        }
        PackSeat(kit.n(seatsById.name(seat)), kit.n(detail), active, seatsById.avatar(seat))
    }
    val middle = kit.vertical().apply {
        when (view.phase) {
            HeartsPhase.PASS -> {
                addView(kit.text("♥", TextStyle.DISPLAY, accent, center))
                addView(kit.text(view.direction.title, TextStyle.LABEL_BOLD, accent, center))
            }
            HeartsPhase.PLAY -> {
                val trick = view.trick.ifEmpty { view.exposed.takeLast(4) }
                if (trick.isEmpty()) addView(kit.text("آغاز دور", TextStyle.LABEL_BOLD, accent, center))
                else addView(kit.grid(trick.size, trick.map { CourtCardView(host, it.card, DeckArt.QAJAR, limit = 48) }, gap = 2))
            }
            HeartsPhase.SCORE -> addView(kit.text("پایان دست", TextStyle.HEADING, accent, center))
        }
    }
    addView(PackCourt(host, participants, middle), kit.spaced(5))
    val completed=view.exposed.dropLast(view.trick.size).takeLast(4)
    if(completed.size==4) {
        val winner=HeartsRules.trickWinner(completed).seat
        addView(kit.button("دور قبلی",ButtonKind.GHOST,height=40) {
            trickReview(completed.map { Played(it.seat,it.card) },winner,List(4,seatsById::name),DeckArt.QAJAR)
        })
        if(view.trick.isEmpty())addView(kit.text("برنده • "+seatsById.name(winner),TextStyle.LABEL_BOLD,Royal.goldLight,center))
    }
    if (view.phase == HeartsPhase.SCORE) {
        addView(seatsById.sheet(4,listOf("دست","کل جریمه")) { i->
            listOf(view.handPoints[i].toString(),view.totals[i].toString())
        })
        if (view.winners.isNotEmpty()) addView(kit.text(kit.n("برنده • ${view.winners.joinToString(" و ", transform = seatsById::name)}"), TextStyle.BODY_BOLD), kit.spaced())
    }
    if (!showHand || view.hand.isEmpty()) return@with
    addView(kit.section(kit.n("دست ${seatsById.name(view.seat)}")))
    val selecting = view.phase == HeartsPhase.PASS && view.seat !in view.passed
    addView(PackFan(host, view.hand, selection, if (selecting) null else view.legal.toSet(), onCard), kit.spaced(6))
    if (selecting) addView(kit.button(kit.n("ثبت تبادل • ${selection.size} از ۳"), ButtonKind.SECONDARY) {
        if (selection.size == 3) onPass() else kit.toast("سه کارت انتخاب کنید.")
    }, kit.spaced())
}

private class HeartsLocalScreen(host: MainActivity, private val save: HeartsSave, private var table: HeartsTable) : PlayScreen(host), LocalSeats {
    override val fitCourt get() = true
    override val people=PackPeople(this,table.id)
    private val ui = Handler(Looper.getMainLooper())
    private var shown = false
    private var secureHere = false
    private var failed = false
    private val choices = linkedSetOf<Int>()
    private fun activeSeat(): Int = when (table.match.hand.phase) {
        HeartsPhase.PASS -> (0..3).first { it !in table.match.hand.passed() }
        HeartsPhase.PLAY -> table.match.hand.turn
        HeartsPhase.SCORE -> -1
    }
    private val reply = Runnable {
        val seat = activeSeat()
        if (host.current === this && seat >= 0 && table.bots[seat] && !failed) move(HeartsBot.choose(table.match.view(seat), table.skill))
    }

    override fun onShow() {
        if (host.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0) {
            host.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            secureHere = true
        }
        schedule()
    }
    override fun onActivityPause() { shown = false; ui.removeCallbacks(reply) }
    override fun onHide() {
        onActivityPause()
        if (secureHere) host.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        secureHere = false
    }
    override fun onForeground() { if (host.current === this) { host.refresh(); schedule() } }
    private fun schedule() {
        ui.removeCallbacks(reply)
        if (!failed && activeSeat().let { it >= 0 && table.bots[it] }) ui.postDelayed(reply, packDelay())
    }
    private fun move(move: HeartMove) = update(table.match.play(table.match.revision, move))
    private fun update(next: HeartsMatch) {
        val record = table.copy(match = next)
        if (runCatching { save.write(record) }.isFailure) {
            failed = true
            kit.toast("حرکت ذخیره نشد.")
        } else table = record
        shown = false
        choices.clear()
        host.refresh()
        schedule()
    }

    override fun build(): View = scaffold(HEARTS_TITLE, "بازی نوبتی • امتیاز کمتر بهتر است") {
        val current = table.match
        val seat = activeSeat()
        val view = current.view(seat.coerceAtLeast(0))
        val openHand = shown && seat >= 0 && !table.bots[seat] && !failed
        addHeartsBoard(this, view, openHand, choices, onCard = { card ->
            if (current === table.match && openHand) {
                if (view.phase == HeartsPhase.PASS) {
                    if (!choices.remove(card) && choices.size < 3) choices.add(card)
                    host.refresh()
                } else move(HeartMove.Play(seat, card))
            }
        }, onPass = { if (current === table.match && openHand) move(HeartMove.Pass(seat, choices.toList())) })
        if (seat >= 0 && !openHand) {
            if (table.bots[seat]) addView(kit.text(kit.n("ربات ${seat + 1} در حال انتخاب است…")))
            else addView(kit.button(kit.n("نمایش دست ${tablePlayers().name(seat)}")) { if (!failed && current === table.match) { shown = true; host.refresh() } })
        }
        if (seat < 0) {
            if (current.complete) addView(kit.button("پایان و بازگشت") { host.pop() })
            else addView(kit.button("دست بعد") { if (current === table.match && !failed) update(current.advance()) })
        }
        if (failed) addView(kit.button("تلاش دوباره") { failed = false; host.refresh(); schedule() })
    }
}

private class HeartsHistoryScreen(host: MainActivity, private val history: List<HeartsResult>) : PlayScreen(host) {
    override fun build(): View = scaffold("تاریخچهٔ بی‌دل", "امتیاز کمتر بهتر است") {
        for (result in history) {
            addView(PackPeople(this@HeartsHistoryScreen,result.matchId).sheet(4,listOf("دست","جریمه","نتیجه")) { i->
                listOf(result.hands.toString(),result.points[i].toString(),if(i in result.winners)"برنده" else "—")
            },kit.spaced())
        }
    }
}
