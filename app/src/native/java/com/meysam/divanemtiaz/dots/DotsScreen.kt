package com.meysam.divanemtiaz.dots

import android.os.Handler
import android.os.Looper
import android.view.View
import com.meysam.divanemtiaz.*
import java.util.concurrent.Executors

internal class DotsSetup(host: MainActivity) : PlayScreen(host) {
    private var size = 3
    private var level = DotsLevel.STANDARD
    private var rounds = 3

    override fun build(): View = scaffold(DOTS_TITLE, "خط بکش و مربع کامل کن") {
        addView(kit.text("در هر نوبت یک خط آزاد را انتخاب کنید. اگر با یک خط یک یا دو مربع بسته شود، همه به شما می‌رسند و دوباره نوبت شماست. بیشترین مربع برنده است."), kit.spaced())
        addView(kit.section("اندازهٔ صفحه برحسب مربع"))
        addView(kit.grid(4, (2..5).map { count ->
            kit.button(kit.n("$count×$count"), if (count == size) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                size = count
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.section("سطح ربات"))
        addView(kit.grid(3, DotsLevel.values().map { choice ->
            kit.button(choice.title, if (choice == level) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                level = choice
                host.refresh()
            }
        }), kit.spaced())
        for (mode in listOf(DotsMode.SOLO, DotsMode.LOCAL, DotsMode.SERIES)) {
            if (mode == DotsMode.SERIES) addView(kit.grid(2, listOf(3, 5).map { limit ->
                kit.button(kit.n("$limit دور"), if (rounds == limit) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                    rounds = limit
                    host.refresh()
                }
            }), kit.spaced())
            val save = DotsSave(host, mode)
            val checkpoint = save.local()
            if (checkpoint != null && !checkpoint.series.complete) {
                addView(kit.button("ادامه • ${mode.title}", ButtonKind.SUCCESS) {
                    host.push(DotsLocalScreen(host, mode, save, checkpoint))
                }, kit.spaced())
            }
            addView(kit.button(mode.title) {
                val start = {
                    val record = DotsSave.Local(level, DotsSeries.new(size, if (mode == DotsMode.SERIES) rounds else 1))
                    if (runCatching { save.save(record) }.isSuccess) host.push(DotsLocalScreen(host, mode, save, record))
                    else kit.toast("شروع بازی ذخیره نشد.")
                }
                if (save.hasSave && checkpoint?.series?.complete != true) kit.confirm("بازی تازه", "ذخیرهٔ قبلی جایگزین شود؟", onConfirm = start)
                else start()
            }, kit.spaced())
            addView(kit.text(totals(save), TextStyle.CAPTION, Royal.muted), kit.spaced())
        }
        addView(kit.section("دو گوشی روی یک وای‌فای"))
        addView(kit.button("میزبانی نقطه‌بازی") { host.push(DotsLanScreen(host, size, null)) }, kit.spaced())
        addView(kit.button("پیوستن به میز نقطه‌بازی", ButtonKind.SECONDARY) {
            BoardNetwork.joinRoom(host, DOTS_TITLE, listOf(DotsLan.TOPIC)) { DotsLanScreen(host, size, it) }
        }, kit.spaced())
        addView(kit.button("ثبت نتیجهٔ بازی فیزیکی", ButtonKind.SECONDARY) { host.push(DotsPhysicalScreen(host)) })
    }

    private fun totals(save: DotsSave): String = kit.n("کهربایی ${save.total(1)}  •  فیروزه‌ای ${save.total(2)}  •  مساوی ${save.total(0)}")
}

private class DotsLocalScreen(host: MainActivity, private val mode: DotsMode, private val save: DotsSave,
                              private var local: DotsSave.Local) : PlayScreen(host) {
    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var generation = 0
    private var botFailed = false
    private val series get() = local.series
    private val match get() = series.match
    private val botTurn get() = mode == DotsMode.SOLO && match.turn == 2 && match.result == null

    override fun onShow() = schedule()
    override fun onHide() { generation++ }
    override fun onActivityPause() { generation++ }

    private fun schedule() {
        if (!botTurn || botFailed) return
        val token = ++generation
        val current = match
        val level = local.level
        worker.execute {
            if (token != generation) return@execute
            val edge = DotsBot.choose(current, level, stopped = { token != generation })
            ui.post { if (host.current === this && generation == token && current === match) play(edge) }
        }
    }

    private fun play(edge: Int) {
        val next = series.play(edge)
        if (save(next, !series.complete && next.complete)) schedule()
    }

    private fun save(next: DotsSeries, record: Boolean = false): Boolean {
        val update = local.copy(series = next)
        if (runCatching { save.save(update, record) }.isFailure) {
            botFailed = botTurn
            kit.toast("حرکت ثبت نشد.")
            host.refresh()
            return false
        }
        local = update
        host.refresh()
        return true
    }

    override fun build(): View = scaffold(DOTS_TITLE, mode.title) {
        val current = match
        if (mode == DotsMode.SERIES) addView(kit.text(kit.n(
            "دورهای تمام‌شده ${series.rounds.size} از ${series.limit} • کهربایی ${series.rounds.count { it == 1 }} • فیروزه‌ای ${series.rounds.count { it == 2 }}"
        )), kit.spaced())
        addView(dotsBoard(current, !botTurn && current.result == null) { edge ->
            if (host.current === this && current === match && !botTurn) play(edge)
        }, kit.spaced())
        if (botFailed) addView(kit.button("تلاش دوبارهٔ ربات") { botFailed = false; schedule(); host.refresh() }, kit.spaced())
        else if (botTurn) addView(kit.text("نوبت ربات…"))
        if (current.result != null && !series.complete) {
            addView(kit.button("دور بعد") { if (current === match) save(series.advance()) })
        } else if (series.complete) {
            if (mode == DotsMode.SERIES) addView(kit.text(series.result?.takeIf { it != 0 }?.let {
                "برندهٔ مسابقه ${dotsSide(it)}"
            } ?: "نتیجهٔ مسابقه مساوی است", TextStyle.HEADING, Royal.goldLight), kit.spaced())
            addView(kit.button("بازگشت به نقطه‌بازی") { host.pop() })
        }
    }

    private companion object { val worker = Executors.newSingleThreadExecutor() }
}

internal class DotsPhysicalScreen(host: MainActivity) : PlayScreen(host) {
    private val save = DotsSave(host, DotsMode.PHYSICAL)
    override fun build(): View = scaffold("ثبت نتیجهٔ نقطه‌بازی", "بازی فیزیکی") {
        for ((result, label) in listOf(1 to "برد کهربایی", 2 to "برد فیروزه‌ای", 0 to "مساوی")) {
            addView(kit.button(kit.n("$label • ${save.total(result)}"), ButtonKind.SECONDARY) {
                kit.confirm("ثبت نتیجه", "نتیجهٔ «$label» ثبت شود؟") {
                    if (runCatching { save.recordPhysical(result) }.isSuccess) host.refresh()
                    else kit.toast("نتیجه ذخیره نشد.")
                }
            }, kit.spaced())
        }
    }
}
