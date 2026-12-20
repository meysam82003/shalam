package com.meysam.divanemtiaz.fieldgames

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import com.meysam.divanemtiaz.*

internal class SevenStonesSetup(host: MainActivity) : FieldSetup(host, sevenStonesPreset)

internal open class FieldSetup(host: MainActivity, private val preset: FieldPreset) : PlayScreen(host) {
    private var seconds = 120
    private var limit = 4
    private var teamOne = ""
    private var teamTwo = ""
    private val saved = FieldSave(host, preset)

    override fun build(): View = scaffold(preset.title, "داوری مسابقهٔ حضوری") {
        addView(kit.text(preset.description), kit.spaced())
        val current = saved.current()
        if (current != null) addView(kit.button(if (current.complete) "گزارش آخرین مسابقه" else "ادامهٔ داوری", ButtonKind.SUCCESS) {
            if (current.complete) host.push(FieldReportScreen(host, current))
            else host.push(FieldMatchScreen(host, saved, current))
        }, kit.spaced())
        val fieldOne = kit.field("نام تیم اول", teamOne)
        val fieldTwo = kit.field("نام تیم دوم", teamTwo)
        addView(fieldOne, kit.spaced())
        addView(fieldTwo, kit.spaced())
        fun readNames() {
            teamOne = fieldOne.text.toString().trim()
            teamTwo = fieldTwo.text.toString().trim()
        }
        addView(kit.section("زمان هر دور"))
        addView(kit.grid(4, listOf(30, 60, 120, 180).map { count ->
            kit.button(kit.n("$count ثانیه"), if (count == seconds) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                readNames()
                seconds = count
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.section("تعداد دورها"))
        addView(kit.grid(4, listOf(1, 2, 4, 6).map { count ->
            kit.button(kit.n("$count دور"), if (count == limit) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                readNames()
                limit = count
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.button("مسابقهٔ تازه") {
            readNames()
            val next = runCatching { FieldMatch.new(preset, teamOne, teamTwo, seconds * 1_000L, limit) }.getOrNull()
            if (next == null) kit.toast("برای دو تیم نام متمایز و حداکثر ۳۲ نویسه وارد کنید.")
            else {
                val start = {
                    if (runCatching { saved.write(next) }.isSuccess) host.push(FieldMatchScreen(host, saved, next))
                    else kit.toast("مسابقه ذخیره نشد.")
                }
                if (saved.hasSave && current?.complete != true) kit.confirm("مسابقهٔ تازه", "ذخیرهٔ مسابقهٔ قبلی جایگزین شود؟", onConfirm = start)
                else start()
            }
        }, kit.spaced())
        val archive = saved.archive().drop(if (current?.complete == true) 1 else 0)
        if (archive.isNotEmpty()) addView(kit.section("گزارش مسابقات قبلی"))
        for (match in archive) addView(kit.button(kit.n("${match.first} ${match.score(1)} • ${match.second} ${match.score(2)}"), ButtonKind.SECONDARY) {
            host.push(FieldReportScreen(host, match))
        }, kit.spaced())
    }
}

private class FieldMatchScreen(host: MainActivity, private val save: FieldSave, private var match: FieldMatch) : PlayScreen(host) {
    private val handler = Handler(Looper.getMainLooper())
    private var timer: TextView? = null
    private val tick = object : Runnable {
        override fun run() {
            if (host.current !== this@FieldMatchScreen) return
            val left = match.current.clock.remaining(fieldTime())
            timer?.text = timeLeft(left)
            if (!match.current.ended && match.current.clock.started != null && left > 0) handler.postDelayed(this, 250)
        }
    }

    override fun onShow() { startTick() }
    override fun onHide() { handler.removeCallbacks(tick) }
    override fun onActivityPause() { handler.removeCallbacks(tick) }
    override fun onForeground() { startTick() }

    private fun startTick() {
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun timeLeft(ms: Long): String {
        if (ms == 0L) return "زمان دور پایان یافت"
        val seconds = (ms + 999) / 1_000
        return kit.n("زمان مانده ${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}")
    }

    private fun update(next: FieldMatch) {
        if (runCatching { save.write(next, !match.complete && next.complete) }.isFailure) {
            kit.toast("تغییر ثبت نشد.")
            return
        }
        match = next
        host.refresh()
        startTick()
    }

    override fun build(): View = scaffold(match.preset.title, "داوری مسابقهٔ حضوری") {
        val current = match
        val round = current.current
        val moving = round.clock.started != null
        addView(kit.text(kit.n("${current.first} ${current.score(1)}  •  ${current.second} ${current.score(2)}"), TextStyle.HEADING, Royal.goldLight), kit.spaced())
        addView(kit.text(kit.n("دور ${current.rounds.size} از ${current.limit}"), TextStyle.BODY_BOLD), kit.spaced())
        val leading = current.firstRole()
        addView(kit.text("${current.preset.firstRole} • ${current.team(leading)}\n${current.preset.secondRole} • ${current.team(3 - leading)}"), kit.spaced())
        timer = kit.text(timeLeft(round.clock.remaining(fieldTime())), TextStyle.HEADING, Royal.turquoiseLight)
        addView(timer, kit.spaced())
        if (current.complete) {
            addView(kit.button("نمایش گزارش نهایی") { host.push(FieldReportScreen(host, current)) }, kit.spaced())
            addView(kit.button("بازگشت به داوری", ButtonKind.SECONDARY) { host.pop() })
            return@scaffold
        }
        if (!round.ended) {
            if (moving || round.clock.storedMs > 0) addView(kit.button(if (moving) "توقف زمان" else "شروع یا ادامهٔ زمان", ButtonKind.SECONDARY) {
                if (current === match) update(current.clock(!moving, fieldTime()))
            }, kit.spaced())
            if (round.marks.size >= 99) addView(kit.text("سقف ثبت رویداد این دور پر شده است. می‌توانید آخرین ثبت را اصلاح یا دور را تمام کنید."), kit.spaced())
            for (decision in current.preset.decisions.filter(current::canRecord)) addView(kit.button(decision.label) {
                if (current === match) update(current.record(decision.id, fieldTime()))
            }, kit.spaced())
        } else addView(kit.button("دور بعد • جابه‌جایی نقش‌ها") { if (current === match) update(current.advance()) }, kit.spaced())
        if (round.marks.isNotEmpty()) addView(kit.button("لغو آخرین ثبت دور", ButtonKind.SECONDARY) {
            if (current === match) update(current.undo())
        }, kit.spaced())
        addView(kit.button("گزارش تا اینجا", ButtonKind.SECONDARY) { host.push(FieldReportScreen(host, current)) })
    }
}

private class FieldReportScreen(host: MainActivity, private val match: FieldMatch) : PlayScreen(host) {
    override fun build(): View = scaffold("گزارش ${match.preset.title}", if (match.complete) "مسابقهٔ پایان‌یافته" else "گزارش موقت") {
        addView(kit.text(kit.n("${match.first} ${match.score(1)}  •  ${match.second} ${match.score(2)}"), TextStyle.HEADING, Royal.goldLight), kit.spaced())
        match.result?.let { result ->
            addView(kit.text(if (result == 0) "مسابقه مساوی شد" else "برنده ${match.team(result)}", TextStyle.BODY_BOLD), kit.spaced())
        }
        for ((index, round) in match.rounds.withIndex()) {
            val elapsed = match.durationMs - round.clock.remaining(fieldTime())
            addView(kit.section(kit.n("دور ${index + 1} • ${elapsed / 1_000} ثانیه")))
            addView(kit.text(kit.n("${match.first} ${match.roundScore(index, 1)} • ${match.second} ${match.roundScore(index, 2)}")), kit.spaced())
            for (mark in round.marks) {
                val decision = match.decision(mark.id)
                val side = match.side(decision, index)
                val owner = if (side == 0) "" else " • ${match.team(side)}"
                addView(kit.text(kit.n("ثانیهٔ ${mark.elapsedMs / 1_000} • ${decision.label}$owner")), kit.spaced())
            }
        }
    }
}

private class FieldSave(context: Context, private val preset: FieldPreset) {
    private val prefs = context.getSharedPreferences("divan_field_ref_v1", Context.MODE_PRIVATE)
    private val key = preset.id
    private var loaded = prefs.getString(key, null)
    val hasSave get() = loaded != null

    fun current(): FieldMatch? = loaded?.let { runCatching { FieldMatch.decode(preset, it) }.getOrNull() }
    fun archive(): List<FieldMatch> = prefs.getString("${key}_history", "").orEmpty().lineSequence().filter(String::isNotEmpty)
        .take(8).mapNotNull { runCatching { FieldMatch.decode(preset, it) }.getOrNull() }.toList()

    fun write(match: FieldMatch, archive: Boolean = false) = synchronized(lock) {
        check(prefs.getString(key, null) == loaded)
        val raw = match.encode()
        val editor = prefs.edit().putString(key, raw)
        if (archive) {
            require(match.complete)
            editor.putString("${key}_history", (listOf(raw) + archive().map(FieldMatch::encode)).take(8).joinToString("\n"))
        }
        check(editor.commit())
        loaded = raw
    }

    private companion object { val lock = Any() }
}

private fun fieldTime() = FieldTime(SystemClock.elapsedRealtime(), System.currentTimeMillis())
