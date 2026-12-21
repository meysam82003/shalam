package com.meysam.divanemtiaz.hearts

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import com.meysam.divanemtiaz.*

internal const val HEARTS_TITLE = "بی‌دل"
internal fun heartsName(seat: Int) = "نفر ${seat + 1}"

internal class HeartsSetup(host: MainActivity) : PlayScreen(host) {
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
                        if (runCatching { book.write(next) }.isSuccess) openTable(book, next, online)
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
    fun relative(offset: Int) = (view.seat + offset) % 4
    fun seat(seat: Int): View {
        val active = view.phase == HeartsPhase.PLAY && seat == view.turn
        return kit.panel(padding = 4, radius = 13f).apply {
            addView(kit.text(kit.n(heartsName(seat)), TextStyle.CAPTION,
                if (active) Royal.goldLight else Royal.ivory, android.view.Gravity.CENTER))
            addView(kit.text(kit.n("${view.totals[seat]} جریمه"), TextStyle.CAPTION, Royal.muted, android.view.Gravity.CENTER))
            if (active) addView(kit.text("نوبت", TextStyle.CAPTION, Royal.goldLight, android.view.Gravity.CENTER))
        }
    }

    addView(kit.panel(padding = 9, radius = 30f).apply {
        val center = android.view.Gravity.CENTER
        addView(kit.text(kit.n("دست ${view.round + 1} · پایان در ${view.limit}"), TextStyle.LABEL_BOLD, Royal.goldLight, center))
        addView(kit.horizontal(center).apply {
            addView(seat(relative(2)), LinearLayout.LayoutParams(kit.dp(108), LinearLayout.LayoutParams.WRAP_CONTENT))
        }, kit.spaced(5))
        addView(kit.horizontal(center).apply {
            addView(kit.weight(seat(relative(3))))
            addView(kit.hgap(4))
            addView(kit.weight(kit.vertical().apply {
                when (view.phase) {
                    HeartsPhase.PASS -> addView(kit.text(view.direction.title, TextStyle.LABEL_BOLD, Royal.ivory, center))
                    HeartsPhase.PLAY -> {
                        addView(kit.text(kit.n("نوبت ${heartsName(view.turn)}"), TextStyle.LABEL_BOLD, Royal.goldLight, center))
                        val trick = view.trick.ifEmpty { view.exposed.takeLast(4) }
                        if (trick.isEmpty()) addView(kit.text("آغاز دور", TextStyle.CAPTION, Royal.muted, center))
                        else addView(kit.grid(2, trick.map { play ->
                            kit.vertical().apply {
                                addView(kit.text(kit.n(heartsName(play.seat)), TextStyle.CAPTION, Royal.muted, center))
                                addView(CourtCardView(host, play.card, DeckArt.QAJAR, limit = 45))
                            }
                        }, gap = 2))
                    }
                    HeartsPhase.SCORE -> addView(kit.text("پایان دست", TextStyle.LABEL_BOLD, Royal.ivory, center))
                }
            }, 2.4f))
            addView(kit.hgap(4))
            addView(kit.weight(seat(relative(1))))
        }, kit.spaced(5))
        addView(kit.horizontal(center).apply {
            addView(seat(view.seat), LinearLayout.LayoutParams(kit.dp(108), LinearLayout.LayoutParams.WRAP_CONTENT))
        })
    }, kit.spaced())
    if (view.phase == HeartsPhase.SCORE) {
        val penaltyText = view.handPoints.withIndex().joinToString("  •  ") { (seat, points) -> "${heartsName(seat)} $points" }
        addView(kit.text(kit.n("جریمهٔ این دست • $penaltyText")), kit.spaced())
        if (view.winners.isNotEmpty()) addView(kit.text(kit.n("برنده • ${view.winners.joinToString(" و ", transform = ::heartsName)}"), TextStyle.BODY_BOLD), kit.spaced())
    }
    if (!showHand || view.hand.isEmpty()) return@with
    addView(kit.section(kit.n("دست ${heartsName(view.seat)}")))
    val selecting = view.phase == HeartsPhase.PASS && view.seat !in view.passed
    addView(kit.grid(7, view.hand.map { card ->
        val enabled = selecting || card in view.legal
        CourtCardView(host, card, DeckArt.QAJAR, chosen = card in selection, legal = enabled, limit = 80).apply {
            if (enabled) {
                isFocusable = true
                setOnClickListener { onCard(card) }
            }
        }
    }, gap = 3), kit.spaced())
    if (selecting) addView(kit.button(kit.n("ثبت تبادل • ${selection.size} از ۳"), ButtonKind.SECONDARY) {
        if (selection.size == 3) onPass() else kit.toast("سه کارت انتخاب کنید.")
    }, kit.spaced())
}

private class HeartsLocalScreen(host: MainActivity, private val save: HeartsSave, private var table: HeartsTable) : PlayScreen(host) {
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
        if (!failed && activeSeat().let { it >= 0 && table.bots[it] }) ui.postDelayed(reply, 360)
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
            else addView(kit.button(kit.n("نمایش دست ${heartsName(seat)}")) { if (!failed && current === table.match) { shown = true; host.refresh() } })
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
            val winners = result.winners.joinToString(" و ", transform = ::heartsName)
            addView(kit.text(kit.n("$winners • ${result.hands} دست • ${result.points.joinToString("، ")}")), kit.spaced())
        }
    }
}
