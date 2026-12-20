package com.meysam.divanemtiaz.offlinepuzzles

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import com.meysam.divanemtiaz.*

internal const val MAKER_TITLE = "کلمه‌سازی"
internal enum class MakerMode(val title: String) { PRACTICE("تمرین آزاد"), GROUP("رقابت محلی"), BOT("بازی با ربات") }

internal class WordMakerSetup(host: MainActivity) : PlayScreen(host) {
    private var fixed: String? = null
    private var seats = 2
    private var seconds = 60

    override fun build(): View = scaffold(MAKER_TITLE, "از حروف داده‌شده واژه بسازید") {
        addView(kit.section("مجموعهٔ حروف"))
        addView(kit.button("حروف تصادفی", if (fixed == null) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
            fixed = null
            host.refresh()
        }, kit.spaced())
        addView(kit.grid(2, MakerTiles.fixed.map { tiles ->
            kit.button(tiles.toList().joinToString(" "), if (tiles == fixed) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                fixed = tiles
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.text("هر حرف فقط به تعداد کارت‌های آن در هر واژه قابل استفاده است. هر حرف یک امتیاز دارد و حروف ث، ذ، ژ، ض، ظ و غ یک امتیاز اضافه دارند."), kit.spaced())
        addView(kit.section("زمان نوبت‌های رقابتی"))
        addView(kit.grid(3, listOf(30, 60, 90).map { count ->
            kit.button(kit.n("$count ثانیه"), if (count == seconds) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                seconds = count
                host.refresh()
            }
        }), kit.spaced())
        for (mode in MakerMode.values()) {
            if (mode == MakerMode.GROUP) addView(kit.grid(3, (2..4).map { count ->
                kit.button(kit.n("$count نفر"), if (count == seats) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                    seats = count
                    host.refresh()
                }
            }), kit.spaced())
            val save = MakerSave(host, mode)
            val saved = save.current()
            if (saved != null && !saved.finished) addView(kit.button("ادامه • ${mode.title}", ButtonKind.SUCCESS) {
                host.push(WordMakerScreen(host, mode, save, saved))
            }, kit.spaced())
            addView(kit.button(mode.title) {
                val start = {
                    val count = when (mode) { MakerMode.PRACTICE -> 1; MakerMode.BOT -> 2; MakerMode.GROUP -> seats }
                    val next = WordMaker.new(fixed ?: MakerTiles.random(), count, seconds.takeIf { mode != MakerMode.PRACTICE })
                    if (runCatching { save.write(next) }.isSuccess) host.push(WordMakerScreen(host, mode, save, next))
                    else kit.toast("شروع بازی ذخیره نشد.")
                }
                if (save.hasSave && saved?.finished != true) kit.confirm("دست تازه", "ذخیرهٔ کلمه‌سازی قبلی جایگزین شود؟", onConfirm = start)
                else start()
            }, kit.spaced())
        }
    }
}

private class WordMakerScreen(host: MainActivity, private val mode: MakerMode, private val save: MakerSave,
                              private var current: WordMaker) : PlayScreen(host) {
    private val ui = Handler(Looper.getMainLooper())
    private var pausedForSave = false
    private var timer: TextView? = null
    private val tick = object : Runnable {
        override fun run() {
            if (host.current !== this@WordMakerScreen || current.finished || !current.ready || pausedForSave) return
            val left = current.remaining(puzzleNow())
            timer?.text = timeLeft(left)
            if (left == 0L) update(current.endTurn()) else if (left != null) ui.postDelayed(this, 250)
        }
    }
    private val robot = Runnable {
        if (host.current === this && botTurn && !current.finished && !pausedForSave) {
            val now = puzzleNow()
            if (!current.ready) update(current.start(now))
            else {
                val submitted = current.words[current.turn]
                val choice = ChainWords.all().asSequence().filter { it !in submitted && MakerTiles.allows(current.tiles, it) }
                    .sortedByDescending(MakerTiles::score).firstOrNull()
                if (choice == null || submitted.size >= 5 || current.remaining(now) == 0L) update(current.endTurn())
                else update(current.submit(choice, now))
            }
        }
    }

    private val botTurn get() = mode == MakerMode.BOT && current.turn == 1
    override fun onShow() { start() }
    override fun onForeground() { start() }
    override fun onHide() { ui.removeCallbacks(tick); ui.removeCallbacks(robot) }
    override fun onActivityPause() { onHide() }

    private fun start() {
        onHide()
        ui.post(tick)
        if (botTurn && !current.finished && !pausedForSave) ui.postDelayed(robot, 450)
    }

    private fun timeLeft(left: Long?): String = if (left == null) "تمرین بدون محدودیت زمان" else kit.n("${(left + 999) / 1_000} ثانیه باقی‌مانده")

    private fun update(next: WordMaker) {
        if (runCatching { save.write(next) }.isFailure) {
            pausedForSave = true
            kit.toast("حرکت ذخیره نشد.")
        } else current = next
        host.refresh()
        start()
    }

    private fun submit(observed: WordMaker, raw: String, approved: Boolean) {
        if (host.current !== this || current !== observed || pausedForSave) return
        val now = puzzleNow()
        update(if (observed.remaining(now) == 0L) observed.endTurn() else observed.submit(raw, now, approved))
    }

    override fun build(): View = scaffold(MAKER_TITLE, mode.title) {
        val observed = current
        if (observed.finished) {
            val winners = observed.winners()
            val label = if (mode == MakerMode.PRACTICE) "تمرین پایان یافت" else if (winners.size == 1) kit.n("نفر ${winners.single() + 1} برنده شد") else "نتیجه مساوی شد"
            addView(kit.text(label, TextStyle.HEADING, Royal.goldLight), kit.spaced())
            for ((seat, words) in observed.words.withIndex()) {
                val wordLabel = words.joinToString("، ").ifEmpty { "بدون واژه" }
                addView(kit.text(kit.n("نفر ${seat + 1} • ${observed.scores()[seat]} امتیاز • $wordLabel")), kit.spaced())
            }
            addView(kit.button("بازگشت به کلمه‌سازی") { host.pop() })
            return@scaffold
        }
        if (!observed.ready) {
            if (botTurn) addView(kit.text("نوبت ربات", TextStyle.HEADING, Royal.goldLight), kit.spaced())
            else {
                addView(kit.text(kit.n("نوبت نفر ${observed.turn + 1}"), TextStyle.HEADING, Royal.goldLight), kit.spaced())
                addView(kit.button("آماده‌ام • نمایش حروف") {
                    if (current === observed && !pausedForSave) update(observed.start(puzzleNow()))
                }, kit.spaced())
            }
        } else {
            val label = kit.text(timeLeft(observed.remaining(puzzleNow())), TextStyle.LABEL_BOLD, Royal.turquoiseLight)
            timer = label
            addView(label, kit.spaced())
            addView(kit.text(kit.n("امتیاز این نوبت ${observed.scores()[observed.turn]}"), TextStyle.HEADING, Royal.goldLight), kit.spaced())
            val input = kit.field("واژهٔ فارسی")
            addView(kit.grid(observed.tiles.length.coerceAtMost(5), observed.tiles.map { tile ->
                kit.button(tile.toString(), ButtonKind.SECONDARY, height = 40) {
                    val next = PuzzleInput.word(input.text.toString()) + tile
                    if (MakerTiles.allows(observed.tiles, next)) input.setText(next).also { input.setSelection(input.length()) }
                }.apply { isEnabled = !botTurn }
            }), kit.spaced())
            if (botTurn) addView(kit.text("ربات در حال ساخت واژه است…"))
            else if (observed.words[observed.turn].size < 100) {
                addView(input, kit.spaced())
                addView(kit.button("ثبت واژه") {
                    if (current !== observed || pausedForSave) return@button
                    val raw = input.text.toString()
                    when (observed.check(raw)) {
                        MakerCheck.VALID -> submit(observed, raw, false)
                        MakerCheck.REVIEW -> kit.confirm("داوری واژه", "این واژه در بانک آفلاین نیست. آن را می‌پذیرید؟") {
                            submit(observed, raw, true)
                        }
                        MakerCheck.MISSING_LETTERS -> kit.toast("این واژه از تعداد یا نوع حروف داده‌شده استفاده نمی‌کند.")
                        MakerCheck.REPEATED -> kit.toast("این واژه قبلاً در همین نوبت ثبت شده است.")
                        MakerCheck.BAD_WORD -> kit.toast("یک واژهٔ فارسی بنویسید.")
                    }
                }, kit.spaced())
            }
            if (!botTurn) addView(kit.button("پایان نوبت", ButtonKind.SECONDARY) {
                if (current === observed && !pausedForSave) update(observed.endTurn())
            }, kit.spaced())
            val recent = observed.words[observed.turn].takeLast(6)
            if (recent.isNotEmpty()) addView(kit.text(recent.joinToString("، ")), kit.spaced())
        }
        if (pausedForSave) addView(kit.button("تلاش دوباره") { pausedForSave = false; host.refresh(); start() })
    }
}

private class MakerSave(context: Context, mode: MakerMode) {
    private val prefs = context.getSharedPreferences("divan_word_maker_v1", Context.MODE_PRIVATE)
    private val key = mode.name
    private var loaded = prefs.getString(key, null)
    val hasSave get() = loaded != null

    fun current(): WordMaker? = loaded?.let { runCatching { WordMaker.decode(it) }.getOrNull() }

    fun write(run: WordMaker) = synchronized(lock) {
        check(prefs.getString(key, null) == loaded)
        val raw = run.encode()
        check(prefs.edit().putString(key, raw).commit())
        loaded = raw
    }

    private companion object { val lock = Any() }
}
