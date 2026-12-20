package com.meysam.divanemtiaz.seabattle

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import com.meysam.divanemtiaz.*

internal class SeaSetup(host: MainActivity) : PlayScreen(host) {
    private var level = SeaLevel.STANDARD
    override fun build(): View = scaffold(SEA_TITLE, "میدان ۸×۸ • ۴ ناو برای هر نفر") {
        addView(kit.text("ناوها افقی یا عمودی‌اند و روی هم قرار نمی‌گیرند. تماس ناوها مجاز است. در هر نوبت یک خانه را هدف بگیرید. نخستین بازیکنی که هر چهار ناو حریف را غرق کند برنده است."), kit.spaced())
        addView(kit.section("سطح ربات"))
        addView(kit.grid(3, SeaLevel.values().map { choice ->
            kit.button(choice.title, if (choice == level) ButtonKind.SUCCESS else ButtonKind.SECONDARY) { level = choice; host.refresh() }
        }), kit.spaced())
        for (mode in listOf(SeaMode.SOLO, SeaMode.LOCAL, SeaMode.SERIES)) {
            val save = SeaSave(host, mode)
            val record = save.local()
            val finished = if (mode == SeaMode.SERIES) record?.series?.winner else record?.series?.battle?.history?.winner
            if (record != null && finished == null) addView(kit.button("ادامه • ${mode.title}", ButtonKind.SUCCESS) {
                host.push(SeaLocalScreen(host, mode, save, record))
            }, kit.spaced())
            addView(kit.button(mode.title) {
                val start = {
                    var match = SeaLocal.new()
                    if (mode == SeaMode.SOLO) match = match.withFleet(2, SeaFleet.random())
                    val next = SeaSave.Local(level, SeaSeries(emptyList(), match))
                    if (runCatching { save.save(next) }.isSuccess) host.push(SeaLocalScreen(host, mode, save, next))
                    else kit.toast("شروع بازی ذخیره نشد.")
                }
                if (save.hasSave && finished == null) kit.confirm("بازی تازه", "ذخیرهٔ قبلی جایگزین شود؟", onConfirm = start)
                else start()
            }, kit.spaced())
            addView(kit.text(kit.n("کهربایی ${save.total(1)}  •  فیروزه‌ای ${save.total(2)}"), TextStyle.CAPTION, Royal.muted), kit.spaced())
        }
        addView(kit.section("دو گوشی در یک وای‌فای"))
        addView(kit.button("میزبانی نبرد دریایی") { host.push(SeaLanScreen(host, null)) }, kit.spaced())
        addView(kit.button("پیوستن به میز نبرد دریایی", ButtonKind.SECONDARY) {
            BoardNetwork.joinRoom(host, SEA_TITLE, listOf(SeaWire.TOPIC)) { hostInvite -> SeaLanScreen(host, hostInvite) }
        }, kit.spaced())
        addView(kit.button("ثبت نتیجهٔ بازی فیزیکی", ButtonKind.SECONDARY) { host.push(SeaPhysicalScreen(host)) })
    }
}

private class SeaLocalScreen(host: MainActivity, private val mode: SeaMode, private val store: SeaSave,
                             private var record: SeaSave.Local) : PlayScreen(host) {
    private val ui = Handler(Looper.getMainLooper())
    private var shownSeat = 0
    private var vertical = false
    private var botFailed = false
    private var securedHere = false
    private val series get() = record.series
    private val match get() = series.battle
    private val solo get() = mode == SeaMode.SOLO
    private val botTurn get() = solo && match.ready && match.history.turn == 2 && match.history.winner == null
    private val deploySeat get() = when { !match.red.ready -> 1; !match.blue.ready -> 2; else -> null }
    private val reply = Runnable {
        if (host.current === this && botTurn && !botFailed) fire(SeaBot.choose(match.history.shots(2), record.level))
    }

    override fun onShow() {
        if (!solo && host.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0) {
            host.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            securedHere = true
        }
        schedule()
    }

    override fun onHide() {
        onActivityPause()
        if (securedHere) {
            host.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            securedHere = false
        }
    }

    override fun onActivityPause() {
        ui.removeCallbacks(reply)
        shownSeat = 0
    }

    override fun onForeground() {
        if (host.current === this) {
            if (!solo) host.refresh()
            schedule()
        }
    }

    private fun schedule() {
        ui.removeCallbacks(reply)
        if (botTurn && !botFailed) ui.postDelayed(reply, 240)
    }

    private fun update(next: SeaSeries, winner: Int? = null): Boolean {
        val new = record.copy(series = next)
        if (runCatching { store.save(new, winner) }.isFailure) {
            botFailed = botTurn
            kit.toast("پیشرفت ذخیره نشد.")
            host.refresh()
            return false
        }
        record = new
        host.refresh()
        return true
    }

    private fun fire(at: Int) {
        val next = match.fire(at)
        val winner = next.history.winner
        val nextSeries = SeaSeries(if (winner == null) series.results else series.results + winner, next)
        shownSeat = 0
        val recorded = if (mode == SeaMode.SERIES) nextSeries.winner else winner
        if (update(nextSeries, recorded)) schedule()
    }

    override fun build(): View = scaffold(SEA_TITLE, mode.title) {
        val current = match
        val placement = deploySeat
        val turn = current.history.turn
        val winner = current.history.winner
        if (mode == SeaMode.SERIES) addView(kit.text(kit.n("برد کهربایی ${series.results.count { it == 1 }} • برد فیروزه‌ای ${series.results.count { it == 2 }}")), kit.spaced())
        if (winner != null) {
            addView(kit.text("${seaSide(winner)} دست را برد", TextStyle.HEADING, Royal.goldLight), kit.spaced())
            if (mode == SeaMode.SERIES && series.winner == null) addView(kit.button("دور بعد • چینش تازه") {
                if (current === match) { shownSeat = 0; update(SeaSeries(series.results, SeaLocal.new())) }
            }) else addView(kit.button("بازگشت به نبرد دریایی") { host.pop() })
            return@scaffold
        }
        val activeSeat = placement ?: turn
        if (!solo && shownSeat != activeSeat) {
            val action = if (placement == null) "شلیک" else "چینش ناوها"
            current.history.entries.lastOrNull()?.let { shot ->
                val result = when { shot.sunk.isNotEmpty() -> "غرق‌شدن ناو"; shot.hit -> "برخورد"; else -> "خطا" }
                addView(kit.text("نتیجهٔ شلیک قبلی • $result"), kit.spaced())
            }
            addView(kit.text("گوشی را به بازیکن ${seaSide(activeSeat)} بدهید.", TextStyle.HEADING, Royal.goldLight), kit.spaced())
            addView(kit.button("آماده‌ام • $action") {
                if (current === match) { shownSeat = activeSeat; host.refresh() }
            })
            return@scaffold
        }
        if (placement != null) {
            addDeployment(this, current.fleet(placement), vertical, { vertical = !vertical; host.refresh() }) { next ->
                if (current === match) {
                    if (next.ready) shownSeat = 0
                    if (update(SeaSeries(series.results, current.withFleet(placement, next)))) schedule()
                }
            }
            return@scaffold
        }
        val own = if (solo) 1 else turn
        addView(kit.text(kit.n("ناوهای غرق‌شدهٔ حریف ${current.history.sunk(own)} از ${SeaRules.ships.size}")), kit.spaced())
        if (botTurn) {
            if (botFailed) addView(kit.button("تلاش دوبارهٔ ربات") { botFailed = false; schedule(); host.refresh() })
            else addView(kit.text("ربات در حال انتخاب هدف است…"), kit.spaced())
        }
        addView(kit.section("صفحهٔ هدف"))
        addView(seaGrid(null, current.history.shots(own), turn == own, tap = { cell ->
            if (current === match && host.current === this && turn == own) fire(cell)
        }), kit.spaced())
        addView(kit.section("ناوهای خودتان"))
        addView(seaGrid(current.fleet(own), current.history.shots(3 - own), false), kit.spaced())
    }
}

internal class SeaPhysicalScreen(host: MainActivity) : PlayScreen(host) {
    private val store = SeaSave(host, SeaMode.PHYSICAL)
    override fun build(): View = scaffold("ثبت نتیجهٔ نبرد دریایی", "بازی فیزیکی") {
        for (side in 1..2) addView(kit.button(kit.n("برد ${seaSide(side)} • ${store.total(side)}"), ButtonKind.SECONDARY) {
            kit.confirm("ثبت نتیجه", "برد ${seaSide(side)} ثبت شود؟") {
                if (runCatching { store.recordPhysical(side) }.isSuccess) host.refresh()
                else kit.toast("نتیجه ذخیره نشد.")
            }
        }, kit.spaced())
    }
}
