package com.meysam.divanemtiaz.memory

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.TextView
import com.meysam.divanemtiaz.*

internal const val MEMORY_TITLE = "بازی حافظه"

internal class MemorySetup(host: MainActivity) : PlayScreen(host) {
    private var size = 16
    private var theme = MemoryTheme.SHAPES
    private var people = 2
    private var level = MemoryLevel.STANDARD

    override fun build(): View = scaffold(MEMORY_TITLE, "جفت تصویرهای یکسان را پیدا کنید") {
        addView(kit.section("تعداد کارت‌ها"))
        addView(kit.grid(3, MemoryMatch.sizes.map { count ->
            kit.button(kit.n("$count کارت"), if (count == size) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                size = count
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.section("بستهٔ تصویر"))
        addView(kit.grid(2, MemoryTheme.values().map { choice ->
            kit.button(choice.title, if (choice == theme) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                theme = choice
                host.refresh()
            }
        }), kit.spaced())
        for (mode in MemoryMode.values()) {
            when (mode) {
                MemoryMode.BOT -> {
                    addView(kit.section("سطح حافظهٔ ربات"))
                    addView(kit.grid(3, MemoryLevel.values().map { choice ->
                        kit.button(choice.title, if (choice == level) ButtonKind.SUCCESS else ButtonKind.SECONDARY) { level = choice; host.refresh() }
                    }), kit.spaced())
                }
                MemoryMode.GROUP -> {
                    addView(kit.section("تعداد بازیکنان روی یک گوشی"))
                    addView(kit.grid(3, (2..4).map { count ->
                        kit.button(kit.n("$count نفر"), if (count == people) ButtonKind.SUCCESS else ButtonKind.SECONDARY) { people = count; host.refresh() }
                    }), kit.spaced())
                }
                else -> Unit
            }
            val save = MemorySave(host, mode)
            val saved = save.current()
            if (saved != null && !saved.match.finished) addView(kit.button("ادامه • ${mode.title}", ButtonKind.SUCCESS) {
                host.push(MemoryScreen(host, mode, save, saved))
            }, kit.spaced())
            addView(kit.button(mode.title) {
                val start = {
                    val count = when (mode) { MemoryMode.BOT -> 2; MemoryMode.GROUP -> people; else -> 1 }
                    val next = MemorySession.new(MemoryMatch.new(size, count), theme, level)
                    if (runCatching { save.write(next) }.isSuccess) host.push(MemoryScreen(host, mode, save, next))
                    else kit.toast("شروع بازی ذخیره نشد.")
                }
                if (save.hasSave && saved?.match?.finished != true) kit.confirm("بازی تازه", "ذخیرهٔ قبلی جایگزین شود؟", onConfirm = start)
                else start()
            }, kit.spaced())
            if (mode == MemoryMode.PRACTICE || mode == MemoryMode.COMPETITIVE) {
                val best = save.best(theme, size)
                val label = if (best == null) "برای این اندازه و بسته رکوردی ثبت نشده است."
                else kit.n("رکورد این حالت • ${memoryTime(best.elapsedMs)} • ${best.moves} حرکت")
                addView(kit.text(label, TextStyle.CAPTION, Royal.muted), kit.spaced())
            }
        }
    }
}

private class MemoryScreen(host: MainActivity, private val mode: MemoryMode, private val save: MemorySave,
                           private var session: MemorySession) : PlayScreen(host) {
    private val ui = Handler(Looper.getMainLooper())
    private val match get() = session.match
    private val isBot get() = mode == MemoryMode.BOT && match.turn == 1
    private var timer: TextView? = null
    private var saveFailed = false
    private val tick = object : Runnable {
        override fun run() {
            if (host.current !== this@MemoryScreen) return
            timer?.text = timeSummary()
            if (!match.finished) ui.postDelayed(this, 500)
        }
    }
    private val automatedMove = Runnable {
        if (host.current === this && !match.finished && !saveFailed) {
            if (match.showingPair) update(match.resolve())
            else if (isBot) update(match.flip(MemoryBot.choose(match.observe(session.level.capacity))))
        }
    }

    override fun onShow() { start() }
    override fun onForeground() { start() }
    override fun onHide() { ui.removeCallbacks(tick); ui.removeCallbacks(automatedMove) }
    override fun onActivityPause() { onHide() }

    private fun start() {
        ui.removeCallbacks(tick)
        ui.post(tick)
        scheduleMove()
    }

    private fun scheduleMove() {
        ui.removeCallbacks(automatedMove)
        if (!saveFailed && !match.finished && (match.showingPair || isBot)) {
            ui.postDelayed(automatedMove, if (match.showingPair) 800 else 360)
        }
    }

    private fun update(next: MemoryMatch) {
        val record = session.update(next)
        if (runCatching { save.write(record, next.finished) }.isFailure) {
            saveFailed = true
            kit.toast("حرکت ذخیره نشد.")
        } else session = record
        host.refresh()
        scheduleMove()
    }

    private fun timeSummary() = kit.n("${memoryTime(session.elapsed())} • ${match.moves} حرکت")

    override fun build(): View = scaffold(MEMORY_TITLE, "${mode.title} • ${session.theme.title}") {
        val current = match
        val message = when {
            current.finished && current.scores.size == 1 -> "همهٔ جفت‌ها پیدا شد"
            current.finished && current.winners.size > 1 -> "چند نفر در امتیاز اول برابرند"
            current.finished -> kit.n("نفر ${current.winners.single() + 1} برنده شد")
            current.showingPair -> "هر دو تصویر رو شده‌اند"
            isBot -> "نوبت ربات"
            current.scores.size == 1 -> "دو کارت را انتخاب کنید"
            else -> kit.n("نوبت نفر ${current.turn + 1}")
        }
        addView(kit.text(message, TextStyle.HEADING, Royal.goldLight, Gravity.CENTER), kit.spaced())
        val timeLabel = kit.text(timeSummary(), TextStyle.LABEL_BOLD, Royal.ivory, Gravity.CENTER)
        timer = timeLabel
        addView(timeLabel, kit.spaced())
        val scores = current.scores.mapIndexed { seat, score ->
            val player = if (current.scores.size == 1) "جفت‌ها" else if (mode == MemoryMode.BOT && seat == 1) "ربات" else "نفر ${seat + 1}"
            "$player $score"
        }
        addView(kit.text(kit.n(scores.joinToString("  •  ")), TextStyle.LABEL, Royal.muted, Gravity.CENTER), kit.spaced())
        addView(kit.grid(4, List(current.size) { card ->
            val face = current.visible(card)
            MemoryTile(host, session.theme, face, card in current.matched).apply {
                val detail = when { card in current.matched -> "جفت‌شده، ${session.theme.names[checkNotNull(face)]}"
                    face != null -> session.theme.names[face]
                    else -> "پشت کارت"
                }
                contentDescription = kit.n("کارت ${card + 1}، $detail")
                if (!saveFailed && !isBot && current.canFlip(card)) {
                    isFocusable = true
                    setOnClickListener { if (host.current === this@MemoryScreen && current === match) update(current.flip(card)) }
                }
            }
        }, 4), kit.spaced())
        if (saveFailed) addView(kit.button("تلاش دوباره") { saveFailed = false; host.refresh(); scheduleMove() })
        if (current.finished) {
            addView(kit.button("بازگشت به بازی حافظه", ButtonKind.SECONDARY) { host.pop() })
        }
    }
}

private fun memoryTime(milliseconds: Long): String {
    val seconds = milliseconds / 1_000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
