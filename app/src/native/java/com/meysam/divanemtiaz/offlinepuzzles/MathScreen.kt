package com.meysam.divanemtiaz.offlinepuzzles

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.TextView
import com.meysam.divanemtiaz.*
import kotlin.random.Random

internal class QuickMathSetup(host: MainActivity) : PlayScreen(host) {
    private var level = MathLevel.STANDARD
    override fun build(): View = scaffold("محاسبهٔ سریع", "آزمون ریاضی آفلاین") {
        addView(kit.section("سطح مسئله‌ها"))
        addView(kit.grid(3, MathLevel.values().map { choice ->
            kit.button(choice.title, if (choice == level) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                level = choice
                host.refresh()
            }
        }), kit.spaced())
        for (mode in MathMode.values()) {
            val save = MathSave(host, mode)
            val saved = save.current()
            if (saved != null && !saved.finished) addView(kit.button("ادامه • ${mode.title}", ButtonKind.SUCCESS) {
                host.push(MathScreen(host, save, saved))
            }, kit.spaced())
            addView(kit.button(mode.title) {
                val start = {
                    val run = MathRun.new(Random.nextLong(), mode, level, puzzleNow())
                    if (runCatching { save.write(run) }.isSuccess) host.push(MathScreen(host, save, run))
                    else kit.toast("شروع آزمون ذخیره نشد.")
                }
                if (save.hasSave && saved?.finished != true) kit.confirm("آزمون تازه", "ذخیرهٔ آزمون قبلی جایگزین شود؟", onConfirm = start)
                else start()
            }, kit.spaced())
            val description = if (mode == MathMode.PRACTICE) "۱۰ مسئله بدون مهلت. بعد از هر پاسخ، جواب و مرحلهٔ محاسبه را می‌بینید."
            else "۶۰ ثانیه فرصت دارید. هر جواب درست یک امتیاز دارد. پاسخ نادرست و رد کردن جریمه ندارد."
            addView(kit.text(description, TextStyle.CAPTION, Royal.muted), kit.spaced())
        }
        val ranking = MathSave(host, MathMode.RANKED).rank(level)
        addView(kit.section("رتبه‌بندی محلی • ${level.title}"))
        if (ranking.isEmpty()) addView(kit.text("هنوز آزمونی در این سطح ثبت نشده است."))
        else for ((i, score) in ranking.withIndex()) {
            addView(kit.text(kit.n("رتبهٔ ${i + 1} • ${score.correct} درست • ${score.wrong} نادرست • ${mathSeconds(score.elapsedMs)} ثانیه")), kit.spaced())
        }
    }
}

private class MathScreen(host: MainActivity, private val save: MathSave, private var run: MathRun) : PlayScreen(host) {
    private val ui = Handler(Looper.getMainLooper())
    private var timer: TextView? = null
    private var waitingForRetry = false
    private val tick = object : Runnable {
        override fun run() {
            if (host.current !== this@MathScreen || run.finished || waitingForRetry) return
            val now = puzzleNow()
            timer?.text = timeLabel(now)
            if (run.remaining(now) == 0L) update(run.expire(now))
            else ui.postDelayed(this, 250)
        }
    }

    override fun onShow() { startTick() }
    override fun onForeground() { startTick() }
    override fun onHide() { ui.removeCallbacks(tick) }
    override fun onActivityPause() { ui.removeCallbacks(tick) }

    private fun startTick() {
        ui.removeCallbacks(tick)
        ui.post(tick)
    }

    private fun timeLabel(now: PuzzleTime): String {
        val remaining = run.remaining(now)
        return kit.n(if (remaining == null) "زمان سپری‌شده ${mathSeconds(run.standings(now).elapsedMs)} ثانیه"
        else "زمان مانده ${(remaining + 999) / 1_000} ثانیه")
    }

    private fun update(next: MathRun) {
        if (runCatching { save.write(next, !run.finished && next.finished) }.isFailure) {
            waitingForRetry = true
            kit.toast("نتیجه ذخیره نشد.")
        } else run = next
        host.refresh()
        startTick()
    }

    private fun submit(current: MathRun, answer: Int?) {
        if (host.current !== this || current !== run || waitingForRetry) return
        val now = puzzleNow()
        update(if (current.remaining(now) == 0L) current.expire(now) else current.answer(answer, now))
    }

    override fun build(): View = scaffold("محاسبهٔ سریع", "${run.mode.title} • ${run.level.title}") {
        val current = run
        val now = puzzleNow()
        val results = current.standings(now)
        addView(kit.text(kit.n("درست ${results.correct}  •  نادرست ${results.wrong}  •  ردشده ${results.skipped}"),
            TextStyle.HEADING, Royal.goldLight, Gravity.CENTER), kit.spaced())
        if (current.finished) {
            addView(kit.text(kit.n("زمان ثبت‌شده ${mathSeconds(results.elapsedMs)} ثانیه")), kit.spaced())
            if (current.mode == MathMode.RANKED) addView(kit.text("نتیجه در رتبه‌بندی محلی این سطح ثبت شد."), kit.spaced())
        } else {
            addView(kit.text(kit.n("مسئلهٔ ${current.marks.size + 1} از ${current.mode.maxQuestions}")), kit.spaced())
            val time = kit.text(timeLabel(now), TextStyle.LABEL_BOLD, Royal.turquoiseLight)
            timer = time
            addView(time, kit.spaced())
            addView(kit.text(kit.n(current.current.expression), TextStyle.HEADING, Royal.ivory, Gravity.CENTER).apply {
                textDirection = View.TEXT_DIRECTION_LTR
            }, kit.spaced())
            val input = kit.field("جواب را بنویسید", numeric = true, signed = true)
            addView(input, kit.spaced())
            addView(kit.grid(2, listOf(
                kit.button("ثبت جواب") {
                    val answer = PuzzleInput.integer(input.text.toString())
                    if (answer == null) kit.toast("یک عدد صحیح وارد کنید.") else submit(current, answer)
                },
                kit.button("رد کردن", ButtonKind.SECONDARY) { submit(current, null) }
            )), kit.spaced())
        }
        val previous = current.previous
        if (previous != null && current.mode == MathMode.PRACTICE) {
            val feedback = when (current.marks.last()) { MathMark.CORRECT -> "درست"; MathMark.WRONG -> "پاسخ درست"; MathMark.SKIPPED -> "پاسخ مسئلهٔ ردشده" }
            addView(kit.text(feedback, TextStyle.BODY_BOLD), kit.spaced())
            val explanation = if (previous.expression == previous.working) "${previous.working} = ${previous.answer}"
            else "${previous.expression} = ${previous.working} = ${previous.answer}"
            addView(kit.text(kit.n(explanation), TextStyle.HEADING, Royal.goldLight, Gravity.CENTER).apply {
                textDirection = View.TEXT_DIRECTION_LTR
            }, kit.spaced())
        }
        if (waitingForRetry) addView(kit.button("تلاش دوباره") { waitingForRetry = false; host.refresh(); startTick() }, kit.spaced())
        if (current.finished) addView(kit.button("بازگشت به محاسبهٔ سریع") { host.pop() })
    }
}

private class MathSave(context: Context, private val mode: MathMode) {
    private val prefs = context.getSharedPreferences("divan_quick_math_v1", Context.MODE_PRIVATE)
    private val key = mode.name
    private var loaded = prefs.getString(key, null)
    val hasSave get() = loaded != null

    fun current(): MathRun? = loaded?.let { runCatching { MathRun.decode(it) }.getOrNull()?.takeIf { run -> run.mode == mode } }
    fun rank(level: MathLevel): List<MathStanding> = prefs.getString("ranking_${level.name}", "").orEmpty().lineSequence()
        .filter(String::isNotEmpty).take(5).mapNotNull { runCatching { MathStanding.decode(it) }.getOrNull() }.toList()

    fun write(run: MathRun, archive: Boolean = false) = synchronized(lock) {
        check(run.mode == mode && prefs.getString(key, null) == loaded)
        val raw = run.encode()
        val editor = prefs.edit().putString(key, raw)
        if (archive && mode == MathMode.RANKED) {
            require(run.finished)
            val next = (rank(run.level) + run.standings(puzzleNow())).sorted().take(5)
            editor.putString("ranking_${run.level.name}", next.joinToString("\n") { it.encode() })
        }
        check(editor.commit())
        loaded = raw
    }

    private companion object { val lock = Any() }
}

internal fun puzzleNow() = PuzzleTime(SystemClock.elapsedRealtime(), System.currentTimeMillis())
private fun mathSeconds(ms: Long): String = "${ms / 1_000}.${ms % 1_000 / 100}"
