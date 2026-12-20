package com.meysam.divanemtiaz.checkers

import android.os.Handler
import android.os.Looper
import android.view.View
import com.meysam.divanemtiaz.*
import java.util.concurrent.Executors

/** Entry point for the Android catalog. All settings and save keys are private to Dama. */
internal class CheckersSetup(host: MainActivity) : PlayScreen(host) {
    private var level = CheckersLevel.NORMAL
    private var rounds = 3

    override fun build(): View = scaffold(CHECKERS_TITLE, CHECKERS_VARIANT) {
        addView(kit.button("آموزش داما", ButtonKind.SECONDARY) { host.push(CheckersTutorial(host)) }, kit.spaced())
        addView(kit.section("بازی آفلاین"))
        addView(kit.grid(3, CheckersLevel.values().map { choice ->
            kit.button(choice.title, if (choice == level) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                level = choice
                host.refresh()
            }
        }), kit.spaced())
        for (mode in listOf(CheckersMode.SOLO, CheckersMode.SHARED_PHONE, CheckersMode.SERIES)) {
            val label = when (mode) {
                CheckersMode.SOLO -> "بازی با ربات"
                CheckersMode.SHARED_PHONE -> "دو نفر روی یک گوشی"
                else -> "مسابقهٔ دونفره روی یک گوشی"
            }
            if (mode == CheckersMode.SERIES) {
                addView(kit.grid(2, listOf(3, 5).map { count ->
                    kit.button("${kit.n(count)} دور", if (count == rounds) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                        rounds = count
                        host.refresh()
                    }
                }), kit.spaced())
            }
            val store = CheckersSave(host, mode)
            val saved = store.local()
            if (saved != null && !saved.series.done) {
                addView(kit.button("ادامه • $label", ButtonKind.SUCCESS) {
                    host.push(CheckersLocalScreen(host, mode, store, saved))
                }, kit.spaced())
            }
            addView(kit.button(label) {
                val start = {
                    val local = CheckersSave.Local(level, CheckersSeries.new(if (mode == CheckersMode.SERIES) rounds else 1))
                    if (runCatching { store.save(local) }.isSuccess) host.push(CheckersLocalScreen(host, mode, store, local))
                    else kit.toast("ذخیرهٔ بازی ممکن نشد. دوباره تلاش کنید.")
                }
                if (store.hasSave && saved?.series?.done != true) {
                    kit.confirm("بازی تازه", "ذخیرهٔ پیشین این حالت جایگزین شود؟", onConfirm = start)
                } else start()
            }, kit.spaced())
            addView(kit.text(totals(store), TextStyle.CAPTION, Royal.muted), kit.spaced())
        }
        addView(kit.section("دو گوشی در یک وای‌فای"))
        addView(kit.button("میزبانی داما") { host.push(CheckersLanScreen(host, null)) }, kit.spaced())
        addView(kit.button("پیوستن به میز داما", ButtonKind.SECONDARY) {
            BoardNetwork.joinRoom(host, CHECKERS_TITLE, listOf(CheckersLan.TOPIC)) { CheckersLanScreen(host, it) }
        }, kit.spaced())
        addView(kit.button("ثبت نتیجهٔ بازی روی صفحهٔ فیزیکی", ButtonKind.SECONDARY) {
            host.push(CheckersPhysicalScreen(host))
        })
    }

    private fun totals(save: CheckersSave): String = kit.n(
        "برد نفر اول ${save.total(1)}  •  برد نفر دوم ${save.total(2)}  •  مساوی ${save.total(0)}"
    )
}

private class CheckersLocalScreen(
    host: MainActivity,
    private val mode: CheckersMode,
    private val save: CheckersSave,
    private var local: CheckersSave.Local
) : PlayScreen(host) {
    companion object { private val worker = Executors.newSingleThreadExecutor() }
    private val selection = CheckersSelection()
    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var generation = 0
    private val series get() = local.series
    private val position get() = series.match.position
    private val waitingForBot get() = mode == CheckersMode.SOLO && position.turn == 2 && position.result == null
    private var botFailed = false

    override fun onShow() = scheduleBot()
    override fun onHide() { generation++ }
    override fun onActivityPause() { generation++ }

    private fun scheduleBot() {
        if (!waitingForBot || botFailed) return
        val ticket = ++generation
        val snapshot = series.match
        val level = local.level
        worker.execute {
            if (ticket != generation) return@execute
            val move = CheckersBot.choose(snapshot.position, level, stopped = { ticket != generation })
            ui.post {
                if (ticket == generation && host.current === this && series.match === snapshot) play(move)
            }
        }
    }

    private fun update(next: CheckersSeries, finished: Boolean = false): Boolean {
        val record = local.copy(series = next)
        if (runCatching { save.save(record, finished) }.isFailure) {
            botFailed = waitingForBot
            kit.toast("ذخیرهٔ حرکت ممکن نشد. حرکت ثبت نشد.")
            host.refresh()
            return false
        }
        local = record
        selection.reset()
        host.refresh()
        return true
    }

    private fun play(move: CheckersMove) {
        val next = series.play(move)
        if (update(next, next.match.position.result != null)) scheduleBot()
    }

    override fun build(): View = scaffold(CHECKERS_TITLE, CHECKERS_VARIANT) {
        if (mode == CheckersMode.SERIES) {
            val opening = if (position.result == null) series.firstSeat else 1 + (series.rounds.size - 1) % 2
            addView(kit.text(kit.n("قرمز: نفر $opening • سفید: نفر ${3 - opening}")))
            addView(kit.text(kit.n("برد نفر اول: ${series.wins1} • برد نفر دوم: ${series.wins2} • مساوی: ${series.draws}")), kit.spaced())
        }
        val observedSeries = series
        val observed = series.match
        addView(checkersBoard(position, selection, !waitingForBot && position.result == null) { at ->
            if (host.current === this && series.match === observed && !waitingForBot) {
                val move = selection.tap(at, position.legalMoves())
                if (move == null) host.refresh() else play(move)
            }
        }, kit.spaced())
        if (waitingForBot) addView(kit.text(if (botFailed) "ثبت حرکت ربات متوقف شد" else "ربات در حال انتخاب حرکت…"), kit.spaced())
        if (botFailed) addView(kit.button("تلاش دوباره") { botFailed = false; scheduleBot(); host.refresh() })
        if (position.result != null && !series.done) {
            addView(kit.button("دور بعد • جابه‌جایی رنگ‌ها") { if (series === observedSeries) update(series.nextRound()) })
        }
        if (series.done) {
            if (mode == CheckersMode.SERIES) {
                val result = if (series.winner == 0) "مسابقه مساوی شد" else kit.n("نفر ${series.winner} برندهٔ مسابقه شد")
                addView(kit.text(result, TextStyle.HEADING, Royal.goldLight), kit.spaced())
            }
            addView(kit.button("بازگشت به داما") { host.pop() })
        }
    }
}

private class CheckersTutorial(host: MainActivity) : PlayScreen(host) {
    private val selection = CheckersSelection()
    private var position = example()

    private fun example(): CheckersPosition = CheckersPosition.from(CheckersVariant.ENGLISH, IntArray(64).apply {
        this[17] = 1
        this[26] = -1
        this[44] = -1
    }, 1)

    override fun build(): View = scaffold("آموزش داما", CHECKERS_VARIANT) {
        addView(kit.text("تمرین • مهرهٔ قرمز را انتخاب کنید و هر دو پرش را انجام دهید.", TextStyle.BODY_BOLD), kit.spaced())
        addView(checkersBoard(position, selection, position.result == null) { square ->
            selection.tap(square, position.legalMoves())?.let { position = position.play(it) }
            host.refresh()
        }, kit.spaced())
        addView(kit.button("تکرار تمرین", ButtonKind.SECONDARY) { position = example(); selection.reset(); host.refresh() }, kit.spaced())
        for (rule in checkersGuide) addView(kit.text(rule), kit.spaced())
    }
}

internal class CheckersPhysicalScreen(host: MainActivity) : PlayScreen(host) {
    private val save = CheckersSave(host, CheckersMode.PHYSICAL)
    override fun build(): View = scaffold("ثبت نتیجهٔ داما", "بازی فیزیکی • $CHECKERS_VARIANT") {
        for ((winner, label) in listOf(1 to "برد قرمز", 2 to "برد سفید", 0 to "مساوی")) {
            addView(kit.button("$label • ${kit.n(save.total(winner))}", ButtonKind.SECONDARY) {
                kit.confirm("ثبت نتیجه", "نتیجهٔ این بازی «$label» ثبت شود؟") {
                    if (runCatching { save.recordPhysical(winner) }.isSuccess) host.refresh()
                    else kit.toast("ثبت نتیجه ممکن نشد.")
                }
            }, kit.spaced())
        }
    }
}
