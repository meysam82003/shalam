package com.meysam.divanemtiaz.cardwar

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import com.meysam.divanemtiaz.*

internal const val CARD_WAR_TITLE = "جنگ ورق"

internal class CardWarSetup(host: MainActivity) : PlayScreen(host) {
    private var limit = 60
    private val save = WarSave(host)

    override fun build(): View = scaffold(CARD_WAR_TITLE, "مقایسهٔ کارت‌ها • دو نفر") {
        addView(kit.text("هر نفر ۲۶ کارت دارد و آس بالاترین کارت است. در تساوی، هر نفر یک کارت پوشیده و یک کارت رو می‌گذارد تا یک نفر برنده شود. اگر فقط یک نفر کارت کافی داشته باشد، همهٔ کارت‌ها به او می‌رسند. اگر هر دو کارت کافی نداشته باشند، بازی مساوی می‌شود."), kit.spaced())
        addView(kit.section("حداکثر تعداد نوبت"))
        addView(kit.grid(3, CardWar.limits.map { count ->
            kit.button(kit.n("$count نوبت"), if (count == limit) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                limit = count
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.text("با رسیدن به سقف نوبت، دارندهٔ کارت بیشتر برنده است."), kit.spaced())
        val current = save.current()
        if (current != null) addView(kit.button(if (current.event() == null) "ادامهٔ دست ذخیره‌شده" else "نمایش آخرین نتیجه", ButtonKind.SUCCESS) {
            host.push(CardWarGameScreen(host, save, current))
        }, kit.spaced())
        addView(kit.button("جنگ ورق دونفره") {
            val start = {
                val match = WarMatch.new(limit)
                if (runCatching { save.write(match) }.isSuccess) host.push(CardWarGameScreen(host, save, match))
                else kit.toast("دست تازه ذخیره نشد.")
            }
            if (save.hasSave && current?.event() == null) kit.confirm("دست تازه", "ذخیرهٔ دست قبلی جایگزین شود؟", onConfirm = start)
            else start()
        }, kit.spaced())
        val history = save.history()
        if (history.isNotEmpty()) addView(kit.button("تاریخچهٔ جنگ ورق", ButtonKind.SECONDARY) {
            host.push(WarHistoryScreen(host, history))
        })
    }
}

private class CardWarGameScreen(host: MainActivity, private val save: WarSave, private var match: WarMatch) : PlayScreen(host) {
    private val ui = Handler(Looper.getMainLooper())
    private var automatic = false
    private val advance = Runnable { if (host.current === this && automatic && match.event() == null) reveal() }

    override fun onHide() { automatic = false; ui.removeCallbacks(advance) }
    override fun onActivityPause() { onHide() }
    override fun onForeground() { if (host.current === this) host.refresh() }

    private fun schedule() {
        ui.removeCallbacks(advance)
        if (automatic && match.event() == null) ui.postDelayed(advance, 320)
    }

    private fun reveal() {
        val next = match.reveal()
        if (runCatching { save.write(next) }.isFailure) {
            automatic = false
            kit.toast("نوبت ذخیره نشد.")
        } else match = next
        host.refresh()
        schedule()
    }

    override fun build(): View = scaffold(CARD_WAR_TITLE, "بازی دونفره روی یک گوشی") {
        val current = match
        val view = current.game.view()
        addView(kit.panel(padding = 12, radius = 30f).apply {
            addView(seat(2, view.secondCount, "روبرو"))
            addView(kit.divider())
            addView(kit.text(kit.n("نوبت ${view.revision} از ${view.limit}"),
                TextStyle.LABEL_BOLD, Royal.goldLight, Gravity.CENTER))
            val round = view.last
            if (round == null) {
                addView(kit.text("دسته‌ها پوشیده‌اند", TextStyle.BODY, Royal.muted, Gravity.CENTER), kit.spaced())
            } else {
                val pair = round.revealed.last()
                addView(kit.grid(2, listOf(pair.first, pair.second).mapIndexed { index, id ->
                    kit.vertical().apply {
                        addView(kit.text(kit.n("نفر ${index + 1}"), TextStyle.CAPTION, Royal.muted, Gravity.CENTER))
                        addView(CourtCardView(host, id, DeckArt.QAJAR, limit = 82))
                    }
                }), kit.spaced(4))
                val caption = if (round.awarded == 0) "کارت‌ها در وسط ماندند"
                    else kit.n("نفر ${round.awarded}، ${round.collected} کارت گرفت")
                addView(kit.text(caption, TextStyle.LABEL, Royal.ivory, Gravity.CENTER))
            }
            addView(kit.divider())
            addView(seat(1, view.firstCount, "پایین میز"))
        }, kit.spaced())
        val result = view.result
        if (result != null) {
            addView(kit.text(outcome(result), TextStyle.HEADING, Royal.goldLight), kit.spaced())
            val reason = when (result.reason) {
                WarEnd.ALL_CARDS -> "همهٔ کارت‌ها به یک نفر رسیدند"
                WarEnd.SHORT_TIE -> kit.n("هر دو دسته برای ادامهٔ تساوی کم بودند • ${view.poolCount} کارت در وسط")
                WarEnd.LIMIT -> "سقف نوبت‌ها پایان یافت"
            }
            addView(kit.text(reason), kit.spaced())
            addView(kit.button("پایان و بازگشت") { host.pop() })
        } else {
            if (!automatic) addView(kit.button("رو کردن هر دو کارت") { if (match === current && !automatic) reveal() }, kit.spaced())
            addView(kit.button(if (automatic) "توقف پخش خودکار" else "پخش خودکار", ButtonKind.SECONDARY) {
                if (match === current) {
                    automatic = !automatic
                    host.refresh()
                    schedule()
                }
            })
        }
    }
    private fun seat(number: Int, cards: Int, position: String): View =
        kit.panel(padding = 7, radius = 15f).apply {
            addView(kit.text(kit.n("نفر $number · $position"), TextStyle.LABEL_BOLD, Royal.goldLight, Gravity.CENTER))
            addView(kit.text(kit.n("$cards کارت در دسته"), TextStyle.CAPTION, Royal.muted, Gravity.CENTER))
        }

}

private class WarHistoryScreen(host: MainActivity, private val history: List<WarResultEvent>) : PlayScreen(host) {
    override fun build(): View = scaffold("تاریخچهٔ جنگ ورق", "بازی‌های پایان‌یافته") {
        for (entry in history) {
            addView(kit.text(kit.n("${outcome(entry.result)} • ${entry.rounds} نوبت • کارت‌ها ${entry.firstCards}–${entry.secondCards}")), kit.spaced())
        }
    }
}

private fun PlayScreen.outcome(result: WarResult) = if (result.winner == 0) "بازی مساوی شد" else kit.n("نفر ${result.winner} برنده شد")

private class WarSave(context: Context) {
    private val prefs = context.getSharedPreferences("divan_card_pack_b_war_v1", Context.MODE_PRIVATE)
    private var loaded = prefs.getString("save", null)
    val hasSave get() = loaded != null

    fun current(): WarMatch? = loaded?.let { runCatching { WarMatch.decode(it) }.getOrNull() }
    fun history(): List<WarResultEvent> = prefs.getString("history", "").orEmpty().lineSequence()
        .filter(String::isNotEmpty).take(16).mapNotNull { runCatching { WarResultEvent.decode(it) }.getOrNull() }.toList()

    fun write(next: WarMatch) = synchronized(lock) {
        check(prefs.getString("save", null) == loaded)
        val raw = next.encode()
        val editor = prefs.edit().putString("save", raw)
        next.event()?.let { event -> editor.putString("history", history().recordWarOnce(event).joinToString("\n") { it.encode() }) }
        check(editor.commit())
        loaded = raw
    }

    private companion object { val lock = Any() }
}
