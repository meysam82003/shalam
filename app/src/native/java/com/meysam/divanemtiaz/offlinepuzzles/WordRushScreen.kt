package com.meysam.divanemtiaz.offlinepuzzles

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import com.meysam.divanemtiaz.*
import kotlin.random.Random

internal const val RUSH_TITLE = "نوبت تند"

internal class WordRushSetup(host: MainActivity) : PlayScreen(host) {
    private var seats = 3
    private var limit = 3
    private var window = RushWindow.QUICK

    override fun build(): View = scaffold(RUSH_TITLE, "چالش گروهی واژه‌های زمان‌دار") {
        addView(kit.text("هر پاسخ درست یک امتیاز دارد و نوبت را به نفر بعد می‌دهد. زمان دقیق دور پنهان است. با پایان وقت، نفر صاحب نوبت یک امتیاز از دست می‌دهد."), kit.spaced())
        addView(kit.section("بازهٔ تصادفی هر دور"))
        addView(kit.grid(2, RushWindow.values().map { choice ->
            kit.button(kit.n("${choice.low} تا ${choice.high} ثانیه"), if (window == choice) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                window = choice
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.grid(2, listOf(3, 5).map { count ->
            kit.button(kit.n("$count دور"), if (limit == count) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                limit = count
                host.refresh()
            }
        }), kit.spaced())
        for (bot in listOf(false, true)) {
            if (!bot) addView(kit.grid(3, (2..4).map { count ->
                kit.button(kit.n("$count نفر"), if (seats == count) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                    seats = count
                    host.refresh()
                }
            }), kit.spaced())
            val save = RushSave(host, bot)
            val saved = save.current()
            val label = if (bot) "بازی با ربات" else "چندنفره روی یک گوشی"
            if (saved != null && !saved.finished) addView(kit.button("ادامه • $label", ButtonKind.SUCCESS) {
                host.push(WordRushScreen(host, save, bot, saved))
            }, kit.spaced())
            addView(kit.button(label) {
                val start = {
                    val game = RushGame.new(if (bot) 2 else seats, limit, window)
                    if (runCatching { save.write(game) }.isSuccess) host.push(WordRushScreen(host, save, bot, game))
                    else kit.toast("شروع بازی ذخیره نشد.")
                }
                if (save.hasSave && saved?.finished != true) kit.confirm("بازی تازه", "ذخیرهٔ چالش قبلی جایگزین شود؟", onConfirm = start)
                else start()
            }, kit.spaced())
        }
        val sound = RushSave(host, false)
        addView(kit.button(if (sound.audible()) "صدا فعال است" else "صدا خاموش است", ButtonKind.SECONDARY) {
            if (sound.sound(!sound.audible())) host.refresh() else kit.toast("تنظیم صدا ذخیره نشد.")
        })
    }
}

private class WordRushScreen(host: MainActivity, private val save: RushSave, private val bot: Boolean,
                             private var current: RushGame) : PlayScreen(host) {
    private val ui = Handler(Looper.getMainLooper())
    private val boot = if (Build.VERSION.SDK_INT >= 24) runCatching {
        Settings.Global.getInt(host.contentResolver, "boot_count", -1).takeIf { it >= 0 }
    }.getOrNull() else null
    private var pausedForSave = false
    private var tone: ToneGenerator? = null
    private val tick = object : Runnable {
        override fun run() {
            val round = current.current ?: return
            if (host.current !== this@WordRushScreen || round.loser != null || pausedForSave) return
            val now = moment()
            if (round.expired(now)) update(current.expire(now), true)
            else ui.postDelayed(this, 200)
        }
    }
    private val reply = Runnable {
        val round = current.current ?: return@Runnable
        if (host.current !== this || !bot || round.turn(current.seats) != 1 || round.loser != null || pausedForSave) return@Runnable
        val now = moment()
        if (round.expired(now)) update(current.expire(now), true)
        else RushWords.unused(round.topic, round.answers).randomOrNull()?.let { update(current.answer(it, now)) }
    }

    override fun onShow() { start() }
    override fun onForeground() { start() }
    override fun onActivityPause() { onHide() }
    override fun onHide() {
        removeCallbacks()
        tone?.release()
        tone = null
    }

    private fun moment() = RushMoment(puzzleNow(), boot)

    private fun removeCallbacks() { ui.removeCallbacks(tick); ui.removeCallbacks(reply) }

    private fun start() {
        removeCallbacks()
        val round = current.current
        if (round != null && round.loser == null && !pausedForSave) {
            ui.post(tick)
            if (bot && round.turn(current.seats) == 1) ui.postDelayed(reply, Random.nextLong(800, 1_800))
        }
    }

    private fun update(next: RushGame, finishedRound: Boolean = false) {
        if (runCatching { save.write(next) }.isFailure) {
            pausedForSave = true
            kit.toast("حرکت ذخیره نشد.")
        } else {
            current = next
            if (finishedRound && save.audible()) runCatching {
                val player = tone ?: ToneGenerator(AudioManager.STREAM_MUSIC, 55).also { tone = it }
                player.startTone(ToneGenerator.TONE_PROP_BEEP, 220)
            }
        }
        host.refresh()
        start()
    }

    override fun build(): View = scaffold(RUSH_TITLE, "چالش واژگانی • زمان پنهان") {
        val observed = current
        val round = observed.current
        val scores = (0 until observed.seats).joinToString("  •  ") { seat ->
            if (bot && seat == 1) "ربات ${observed.score(seat)}" else "نفر ${seat + 1} ${observed.score(seat)}"
        }
        addView(kit.text(kit.n(scores), TextStyle.LABEL_BOLD, Royal.goldLight), kit.spaced())
        addView(kit.text(kit.n("بازهٔ هر دور ${observed.window.low} تا ${observed.window.high} ثانیه")), kit.spaced())
        addView(kit.button(if (save.audible()) "قطع صدا" else "روشن‌کردن صدا", ButtonKind.SECONDARY) {
            if (save.sound(!save.audible())) host.refresh() else kit.toast("تنظیم صدا ذخیره نشد.")
        }, kit.spaced())
        if (round?.loser != null) {
            addView(kit.text(kit.n("وقت تمام شد • نفر ${round.loser + 1} یک امتیاز از دست داد"), TextStyle.HEADING, Royal.goldLight), kit.spaced())
        }
        if (observed.finished) {
            val winners = observed.winners()
            addView(kit.text(if (winners.size == 1) kit.n("نفر ${winners.single() + 1} برنده شد") else "نتیجه مساوی شد"), kit.spaced())
            addView(kit.button("بازگشت به نوبت تند") { host.pop() })
            return@scaffold
        }
        if (round == null || round.loser != null) {
            addView(kit.button(kit.n("شروع دور ${observed.rounds.size + 1} از ${observed.limit}")) {
                if (current === observed && !pausedForSave) update(observed.start(moment()))
            }, kit.spaced())
        } else {
            val seat = round.turn(observed.seats)
            addView(kit.text("موضوع • ${round.topic.title}", TextStyle.HEADING, Royal.goldLight), kit.spaced())
            if (bot && seat == 1) addView(kit.text("نوبت ربات"))
            else {
                addView(kit.text(kit.n("نوبت نفر ${seat + 1}"), TextStyle.BODY_BOLD), kit.spaced())
                val input = kit.field("پاسخ فارسی")
                addView(input, kit.spaced())
                addView(kit.button("ثبت پاسخ و انتقال نوبت") {
                    if (observed !== current || pausedForSave) return@button
                    val now = moment()
                    if (round.expired(now)) { update(observed.expire(now), true); return@button }
                    val raw = input.text.toString()
                    when (round.check(raw)) {
                        RushCheck.VALID -> update(observed.answer(raw, now))
                        RushCheck.UNKNOWN -> kit.toast("این پاسخ در بانک موضوع فعلی پیدا نشد.")
                        RushCheck.REPEATED -> kit.toast("این پاسخ در همین دور استفاده شده است.")
                        RushCheck.BAD_WORD -> kit.toast("یک واژهٔ فارسی وارد کنید.")
                    }
                }, kit.spaced())
            }
            val words = round.answers.takeLast(4)
            if (words.isNotEmpty()) addView(kit.text("پاسخ‌های ثبت‌شده • ${words.joinToString("، ")}"), kit.spaced())
        }
        if (pausedForSave) addView(kit.button("تلاش دوباره") { pausedForSave = false; host.refresh(); start() })
    }
}

private class RushSave(context: Context, bot: Boolean) {
    private val prefs = context.getSharedPreferences("divan_word_rush_v1", Context.MODE_PRIVATE)
    private val key = if (bot) "bot" else "local"
    private var loaded = prefs.getString(key, null)
    val hasSave get() = loaded != null

    fun current(): RushGame? = loaded?.let { runCatching { RushGame.decode(it) }.getOrNull() }
    fun audible() = prefs.getBoolean("audible", true)
    fun sound(enabled: Boolean) = prefs.edit().putBoolean("audible", enabled).commit()

    fun write(next: RushGame) = synchronized(lock) {
        check(prefs.getString(key, null) == loaded)
        val raw = next.encode()
        check(prefs.edit().putString(key, raw).commit())
        loaded = raw
    }

    private companion object { val lock = Any() }
}
