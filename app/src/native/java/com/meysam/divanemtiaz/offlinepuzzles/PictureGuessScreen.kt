package com.meysam.divanemtiaz.offlinepuzzles

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.meysam.divanemtiaz.*
import com.meysam.divanemtiaz.memory.MemoryTheme
import com.meysam.divanemtiaz.memory.MemoryTile

internal const val PICTURE_TITLE = "حدس تصویر و ایموجی"

internal class PictureGuessSetup(host: MainActivity) : PlayScreen(host) {
    private var pack = PicturePack.SKY
    private var teams = 2
    private var seconds = 20

    override fun build(): View = scaffold(PICTURE_TITLE, "پاسخ فارسی تصویر را پیدا کنید") {
        addView(kit.section("بستهٔ معما"))
        addView(kit.grid(2, PicturePack.values().map { choice ->
            kit.button(choice.title, if (pack == choice) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                pack = choice
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.section("مهلت هر تصویر"))
        addView(kit.grid(3, listOf(15, 20, 30).map { count ->
            kit.button(kit.n("$count ثانیه"), if (seconds == count) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                seconds = count
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.text("پاسخ درست ۱۰ امتیاز دارد. اگر در نیمهٔ اول مهلت ثبت شود، ۲ امتیاز اضافه می‌گیرید."), kit.spaced())
        for (group in listOf(false, true)) {
            if (group) addView(kit.grid(3, (2..4).map { count ->
                kit.button(kit.n("$count تیم"), if (teams == count) ButtonKind.SUCCESS else ButtonKind.SECONDARY) { teams = count; host.refresh() }
            }), kit.spaced())
            val save = PictureSave(host, group)
            val saved = save.current()
            val label = if (group) "مسابقهٔ تیمی" else "تمرین تک‌نفره"
            if (saved != null && !saved.finished) addView(kit.button("ادامه • $label", ButtonKind.SUCCESS) {
                host.push(PictureGuessScreen(host, save, saved))
            }, kit.spaced())
            addView(kit.button(label) {
                val start = {
                    val run = PictureRun.new(pack, if (group) teams else 1, seconds)
                    if (runCatching { save.write(run) }.isSuccess) host.push(PictureGuessScreen(host, save, run))
                    else kit.toast("شروع بازی ذخیره نشد.")
                }
                if (save.hasSave && saved?.finished != true) kit.confirm("بازی تازه", "ذخیرهٔ بازی قبلی جایگزین شود؟", onConfirm = start)
                else start()
            }, kit.spaced())
        }
    }
}

private class PictureGuessScreen(host: MainActivity, private val save: PictureSave, private var current: PictureRun) : PlayScreen(host) {
    private val ui = Handler(Looper.getMainLooper())
    private var timer: TextView? = null
    private var saveFailed = false
    private val tick = object : Runnable {
        override fun run() {
            if (host.current !== this@PictureGuessScreen || current.finished || current.started == null || saveFailed) return
            val now = puzzleNow()
            val remaining = current.remaining(now)
            timer?.text = timeLeft(remaining)
            if (remaining == 0L) update(current.guess(null, now)) else ui.postDelayed(this, 250)
        }
    }

    override fun onShow() { startTick() }
    override fun onForeground() { startTick() }
    override fun onHide() { ui.removeCallbacks(tick) }
    override fun onActivityPause() { ui.removeCallbacks(tick) }

    private fun startTick() { ui.removeCallbacks(tick); ui.post(tick) }
    private fun timeLeft(ms: Long) = kit.n("${(ms + 999) / 1_000} ثانیه باقی‌مانده")

    private fun update(next: PictureRun) {
        if (runCatching { save.write(next) }.isFailure) {
            saveFailed = true
            kit.toast("حرکت ذخیره نشد.")
        } else current = next
        host.refresh()
        startTick()
    }

    override fun build(): View = scaffold(PICTURE_TITLE, current.pack.title) {
        val observed = current
        val score = (0 until observed.teams).joinToString("  •  ") { seat -> "تیم ${seat + 1} ${observed.score(seat)}" }
        if (observed.teams == 1) addView(kit.text(kit.n("امتیاز ${observed.score(0)}"), TextStyle.HEADING, Royal.goldLight), kit.spaced())
        else addView(kit.text(kit.n(score), TextStyle.LABEL_BOLD, Royal.goldLight), kit.spaced())
        val last = observed.last
        if (last != null && observed.started == null) {
            val mark = observed.marks.last()
            val message = when (mark) {
                PictureMark.QUICK, PictureMark.CORRECT -> kit.n("پاسخ درست • ${mark.points} امتیاز")
                PictureMark.WRONG -> "حدس نادرست"
                PictureMark.SKIP -> "این معما رد شد"
                PictureMark.TIMEOUT -> "مهلت پاسخ تمام شد"
            }
            addView(kit.text("$message • پاسخ «${last.answer}»"), kit.spaced())
        }
        if (observed.finished) {
            if (observed.teams > 1) {
                val winners = observed.winners()
                val result = if (winners.size == 1) kit.n("تیم ${winners.single() + 1} برنده شد") else "نتیجهٔ مسابقه مساوی شد"
                addView(kit.text(result, TextStyle.HEADING, Royal.goldLight), kit.spaced())
            }
            addView(kit.button("بازگشت به حدس تصویر") { host.pop() })
            return@scaffold
        }
        addView(kit.text(kit.n("معما ${observed.marks.size + 1} از ${observed.limit}")), kit.spaced())
        if (observed.started == null) {
            if (observed.teams > 1) addView(kit.text(kit.n("نوبت تیم ${observed.team + 1}"), TextStyle.HEADING, Royal.goldLight), kit.spaced())
            addView(kit.button("نمایش معما و شروع زمان") {
                if (current === observed && !saveFailed) update(observed.ready(puzzleNow()))
            }, kit.spaced())
        } else {
            val clue = checkNotNull(observed.clue)
            val time = kit.text(timeLeft(observed.remaining(puzzleNow())), TextStyle.LABEL_BOLD, Royal.turquoiseLight)
            timer = time
            addView(time, kit.spaced())
            if (clue.emoji != null) {
                addView(kit.text(clue.emoji, TextStyle.HEADING, Royal.ivory, Gravity.CENTER).apply {
                    textSize = 46f
                    minimumHeight = kit.dp(125)
                    textDirection = View.TEXT_DIRECTION_LTR
                    contentDescription = clue.caption
                }, kit.spaced())
            } else {
                val tile = MemoryTile(host, MemoryTheme.SKY, checkNotNull(observed.index), false).apply { contentDescription = clue.caption }
                val width = kit.dp(156)
                addView(tile, LinearLayout.LayoutParams(width, width).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = kit.dp(10) })
            }
            val field = kit.field("حدس فارسی شما")
            addView(field, kit.spaced())
            addView(kit.grid(2, listOf(
                kit.button("ثبت حدس") {
                    val raw = field.text.toString()
                    if (raw.isBlank() || raw.length > 64) kit.toast("یک پاسخ کوتاه بنویسید.")
                    else if (current === observed && !saveFailed) update(observed.guess(raw, puzzleNow()))
                },
                kit.button("رد کردن", ButtonKind.SECONDARY) {
                    if (current === observed && !saveFailed) update(observed.guess(null, puzzleNow()))
                }
            )), kit.spaced())
        }
        if (saveFailed) addView(kit.button("تلاش دوباره") { saveFailed = false; host.refresh(); startTick() })
    }
}

private class PictureSave(context: Context, group: Boolean) {
    private val prefs = context.getSharedPreferences("divan_picture_guess_v1", Context.MODE_PRIVATE)
    private val key = if (group) "team" else "practice"
    private var loaded = prefs.getString(key, null)
    val hasSave get() = loaded != null

    fun current(): PictureRun? = loaded?.let { runCatching { PictureRun.decode(it) }.getOrNull() }

    fun write(run: PictureRun) = synchronized(lock) {
        check(prefs.getString(key, null) == loaded)
        val raw = run.encode()
        check(prefs.edit().putString(key, raw).commit())
        loaded = raw
    }

    private companion object { val lock = Any() }
}
