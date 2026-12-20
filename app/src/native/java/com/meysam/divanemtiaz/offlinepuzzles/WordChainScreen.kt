package com.meysam.divanemtiaz.offlinepuzzles

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import com.meysam.divanemtiaz.*

internal const val CHAIN_TITLE = "زنجیرهٔ کلمات"

internal class WordChainSetup(host: MainActivity) : PlayScreen(host) {
    private var seats = 2
    private var matching = 1
    private var penalty = ChainPenalty.POINT
    private var seconds = 30

    override fun build(): View = scaffold(CHAIN_TITLE, "هر واژه را با پایان واژهٔ قبلی شروع کنید") {
        addView(kit.section("قاعدهٔ زنجیره"))
        addView(kit.grid(2, listOf(1, 2).map { count ->
            kit.button(if (count == 1) "حرف پایانی" else "دو حرف پایانی", if (count == matching) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                matching = count
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.section("مهلت هر نوبت"))
        addView(kit.grid(3, listOf(20, 30, 45).map { count ->
            kit.button(kit.n("$count ثانیه"), if (count == seconds) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                seconds = count
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.section("پاس یا پایان مهلت"))
        addView(kit.grid(2, ChainPenalty.values().map { choice ->
            kit.button(choice.title, if (penalty == choice) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                penalty = choice
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.text("واژهٔ تکراری پذیرفته نمی‌شود. پس از پاس یا پایان مهلت، نفر بعد می‌تواند با هر حرفی شروع کند. سقف بازی ۲۴ نوبت است."), kit.spaced())
        for (bot in listOf(false, true)) {
            val label = if (bot) "بازی با ربات" else "چندنفره روی یک گوشی"
            if (!bot) addView(kit.grid(3, (2..4).map { count ->
                kit.button(kit.n("$count نفر"), if (count == seats) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                    seats = count
                    host.refresh()
                }
            }), kit.spaced())
            val save = ChainSave(host, bot)
            val saved = save.current()
            if (saved != null && !saved.finished) addView(kit.button("ادامه • $label", ButtonKind.SUCCESS) {
                host.push(WordChainScreen(host, save, bot, saved))
            }, kit.spaced())
            addView(kit.button(label) {
                val start = {
                    val rules = ChainRules(if (bot) 2 else seats, matching, penalty, seconds, 24)
                    val chain = WordChain.new(rules, puzzleNow())
                    if (runCatching { save.write(chain) }.isSuccess) host.push(WordChainScreen(host, save, bot, chain))
                    else kit.toast("شروع زنجیره ذخیره نشد.")
                }
                if (save.hasSave && saved?.finished != true) kit.confirm("بازی تازه", "ذخیرهٔ زنجیرهٔ قبلی جایگزین شود؟", onConfirm = start)
                else start()
            }, kit.spaced())
        }
    }
}

private class WordChainScreen(host: MainActivity, private val save: ChainSave, private val bot: Boolean,
                              private var current: WordChain) : PlayScreen(host) {
    private val ui = Handler(Looper.getMainLooper())
    private var timer: TextView? = null
    private var pausedForSave = false
    private val tick = object : Runnable {
        override fun run() {
            if (host.current !== this@WordChainScreen || current.finished || pausedForSave) return
            val now = puzzleNow()
            timer?.text = timeLeft(now)
            if (current.remaining(now) == 0L) update(current.pass(now)) else ui.postDelayed(this, 250)
        }
    }
    private val botReply = Runnable {
        if (host.current === this && bot && current.turn == 1 && !current.finished && !pausedForSave) {
            val now = puzzleNow()
            val word = ChainWords.bot(current)
            update(if (word == null || current.remaining(now) == 0L) current.pass(now) else current.submit(word, now))
        }
    }

    override fun onShow() { start() }
    override fun onForeground() { start() }
    override fun onHide() { ui.removeCallbacks(tick); ui.removeCallbacks(botReply) }
    override fun onActivityPause() { onHide() }

    private fun start() {
        onHide()
        ui.post(tick)
        if (!pausedForSave && !current.finished && bot && current.turn == 1) ui.postDelayed(botReply, 550)
    }

    private fun timeLeft(now: PuzzleTime) = kit.n("مهلت باقی‌مانده ${(current.remaining(now) + 999) / 1_000} ثانیه")

    private fun update(next: WordChain) {
        if (runCatching { save.write(next) }.isFailure) {
            pausedForSave = true
            kit.toast("حرکت ذخیره نشد.")
        } else current = next
        host.refresh()
        start()
    }

    private fun submit(observed: WordChain, raw: String, approved: Boolean) {
        if (host.current !== this || current !== observed || pausedForSave) return
        val now = puzzleNow()
        update(if (observed.remaining(now) == 0L) observed.pass(now) else observed.submit(raw, now, approved))
    }

    override fun build(): View = scaffold(CHAIN_TITLE, if (bot) "بازی با ربات" else "بازی چندنفره") {
        val observed = current
        val score = observed.scores.mapIndexed { seat, points ->
            val title = if (bot && seat == 1) "ربات" else "نفر ${seat + 1}"
            if (seat in observed.active) "$title $points" else "$title حذف شد"
        }
        addView(kit.text(kit.n(score.joinToString("  •  ")), TextStyle.LABEL_BOLD, Royal.goldLight), kit.spaced())
        if (observed.finished) {
            val message = if (observed.winners.size == 1) kit.n("نفر ${observed.winners.single() + 1} برنده شد") else "نتیجه مساوی شد"
            addView(kit.text(message, TextStyle.HEADING, Royal.goldLight), kit.spaced())
            addView(kit.button("بازگشت به زنجیرهٔ کلمات") { host.pop() })
        } else {
            val title = if (bot && observed.turn == 1) "نوبت ربات" else kit.n("نوبت نفر ${observed.turn + 1}")
            addView(kit.text(title, TextStyle.HEADING, Royal.goldLight), kit.spaced())
            val time = kit.text(timeLeft(puzzleNow()), TextStyle.BODY_BOLD, Royal.turquoiseLight)
            timer = time
            addView(time, kit.spaced())
            val requirement = if (observed.required.isEmpty()) "حرف شروع آزاد است" else "با «${observed.required}» شروع کنید"
            addView(kit.text(requirement, TextStyle.HEADING, Royal.ivory), kit.spaced())
            if (!(bot && observed.turn == 1)) {
                val input = kit.field("واژهٔ فارسی")
                addView(input, kit.spaced())
                addView(kit.button("ثبت واژه") {
                    if (current !== observed || pausedForSave) return@button
                    val raw = input.text.toString()
                    when (observed.check(raw)) {
                        ChainChoice.VALID -> submit(observed, raw, false)
                        ChainChoice.REVIEW -> kit.confirm("داوری واژه", "این واژه در بانک آفلاین نیست. بازیکنان آن را می‌پذیرند؟") {
                            submit(observed, raw, true)
                        }
                        ChainChoice.WRONG_LETTERS -> kit.toast("واژه با حروف خواسته‌شده شروع نمی‌شود.")
                        ChainChoice.DUPLICATE -> kit.toast("این واژه قبلاً استفاده شده است.")
                        ChainChoice.BAD_WORD -> kit.toast("واژه باید بین ۲ تا ۲۴ حرف فارسی داشته باشد.")
                    }
                }, kit.spaced())
                addView(kit.button("پاس • ${observed.rules.penalty.title}", ButtonKind.SECONDARY) {
                    if (current === observed && !pausedForSave) update(observed.pass(puzzleNow()))
                }, kit.spaced())
            }
        }
        if (pausedForSave) addView(kit.button("تلاش دوباره") { pausedForSave = false; host.refresh(); start() }, kit.spaced())
        val recent = observed.words.filterNotNull().takeLast(6)
        if (recent.isNotEmpty()) {
            addView(kit.section("واژه‌های ثبت‌شده"))
            addView(kit.text(recent.joinToString("  ←  ")))
        }
    }
}

private class ChainSave(context: Context, bot: Boolean) {
    private val prefs = context.getSharedPreferences("divan_word_chain_v1", Context.MODE_PRIVATE)
    private val key = if (bot) "bot" else "local"
    private var loaded = prefs.getString(key, null)
    val hasSave get() = loaded != null

    fun current(): WordChain? = loaded?.let { runCatching { WordChain.decode(it) }.getOrNull() }

    fun write(chain: WordChain) = synchronized(lock) {
        check(prefs.getString(key, null) == loaded)
        val encoded = chain.encode()
        check(prefs.edit().putString(key, encoded).commit())
        loaded = encoded
    }

    private companion object { val lock = Any() }
}
