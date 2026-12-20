package com.meysam.divanemtiaz.courtroles

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import com.meysam.divanemtiaz.*

internal const val COURT_TITLE = "شاه، دزد و وزیر"

internal class CourtRolesSetup(host: MainActivity) : PlayScreen(host) {
    private var limit = 3

    override fun build(): View = scaffold(COURT_TITLE, "گونهٔ خانوادگی • چهار نقش") {
        addView(kit.text("هر نفر فقط نقش خودش را می‌بیند. شاه و وزیر سپس معرفی می‌شوند و وزیر باید دزد را از میان دو نفر پیدا کند. شاه همیشه یک امتیاز می‌گیرد. در حدس درست، وزیر دو و نگهبان یک امتیاز می‌گیرند. در حدس نادرست، دو امتیاز به دزد می‌رسد."), kit.spaced())
        addView(kit.grid(3, listOf(1, 3, 5).map { count ->
            kit.button(kit.n("$count دور"), if (count == limit) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                limit = count
                host.refresh()
            }
        }), kit.spaced())
        for (bot in listOf(false, true)) {
            val store = CourtRoleSave(host, bot)
            val saved = store.current()
            val label = if (bot) "یک نفر و سه ربات" else "چهار نفر روی یک گوشی"
            if (saved != null && !saved.done) addView(kit.button("ادامه • $label", ButtonKind.SUCCESS) {
                host.push(CourtRoleScreen(host, bot, store, saved))
            }, kit.spaced())
            addView(kit.button(label) {
                val start = {
                    val match = CourtMatch.new(limit)
                    if (runCatching { store.write(match) }.isSuccess) host.push(CourtRoleScreen(host, bot, store, match))
                    else kit.toast("شروع بازی ذخیره نشد.")
                }
                if (store.hasSave && saved?.done != true) kit.confirm("مسابقهٔ تازه", "ذخیرهٔ قبلی جایگزین شود؟", onConfirm = start)
                else start()
            }, kit.spaced())
        }
    }
}

private class CourtRoleScreen(host: MainActivity, private val bot: Boolean, private val save: CourtRoleSave,
                              private var current: CourtMatch) : PlayScreen(host) {
    private val ui = Handler(Looper.getMainLooper())
    private var visible = false
    private var securedHere = false
    private var saveFailed = false
    private val botStep = Runnable {
        val round = current.current
        if (host.current === this && bot && !saveFailed && !current.done) {
            if (!round.ready && round.delivered > 0) {
                var next = current
                while (!next.current.ready) next = next.seal(next.current.delivered)
                update(next)
            } else if (round.ready && round.picked == null && round.minister > 0) {
                update(current.accuse(round.minister, round.candidates.random()))
            }
        }
    }

    override fun onShow() {
        if (host.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0) {
            host.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            securedHere = true
        }
        schedule()
    }

    override fun onHide() {
        onActivityPause()
        if (securedHere) host.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        securedHere = false
    }

    override fun onActivityPause() { visible = false; ui.removeCallbacks(botStep) }
    override fun onForeground() { if (host.current === this) { host.refresh(); schedule() } }

    private fun schedule() {
        ui.removeCallbacks(botStep)
        if (bot && !current.done && !saveFailed) ui.postDelayed(botStep, 500)
    }

    private fun update(next: CourtMatch) {
        if (runCatching { save.write(next) }.isFailure) {
            saveFailed = true
            kit.toast("حرکت ذخیره نشد.")
        } else current = next
        visible = false
        host.refresh()
        schedule()
    }

    private fun name(seat: Int): String = kit.n(if (bot) {
        if (seat == 0) "شما" else "ربات $seat"
    } else "نفر ${seat + 1}")

    override fun build(): View = scaffold(COURT_TITLE, "گونهٔ خانوادگی") {
        val observed = current
        val round = observed.current
        addView(kit.text(kit.n("دور ${observed.rounds.size} از ${observed.limit}"), TextStyle.LABEL_BOLD), kit.spaced())
        if (saveFailed) addView(kit.button("تلاش دوباره") { saveFailed = false; host.refresh(); schedule() }, kit.spaced())
        if (!round.ready) {
            val seat = round.delivered
            when {
                bot && seat != 0 -> addView(kit.text("ربات‌ها کارت خود را می‌بینند…"))
                visible -> {
                    addView(kit.text("نقش محرمانهٔ ${name(seat)} • ${round.peek(seat).title}", TextStyle.HEADING, Royal.goldLight), kit.spaced())
                    addView(kit.button("پنهان‌کردن کارت و تأیید") { if (observed === current && !saveFailed) update(observed.seal(seat)) })
                }
                else -> {
                    addView(kit.text("گوشی در اختیار ${name(seat)} باشد."), kit.spaced())
                    addView(kit.button("نمایش کارت محرمانه") { if (observed === current) { visible = true; host.refresh() } })
                }
            }
            return@scaffold
        }
        if (round.picked == null) {
            addView(kit.text("شاه • ${name(round.king)}     وزیر • ${name(round.minister)}", TextStyle.HEADING, Royal.goldLight), kit.spaced())
            if (bot && round.minister > 0) addView(kit.text("وزیر در حال انتخاب است…"))
            else {
                addView(kit.text("گوشی در اختیار وزیر باشد. دزد را حدس بزنید."), kit.spaced())
                for (candidate in round.candidates) addView(kit.button(name(candidate)) {
                    if (observed === current && !saveFailed) update(observed.accuse(round.minister, candidate))
                }, kit.spaced())
            }
            return@scaffold
        }
        addView(kit.text(if (round.found) "وزیر دزد را پیدا کرد" else "حدس وزیر درست نبود", TextStyle.HEADING, Royal.goldLight), kit.spaced())
        for ((seat, role) in round.revealed().withIndex()) {
            addView(kit.text(kit.n("${name(seat)} • ${role.title} • ${round.points(seat)} امتیاز این دور • جمع ${observed.points(seat)}")), kit.spaced())
        }
        if (observed.done) {
            val winners = observed.winners()
            addView(kit.text(if (winners.size == 1) "برنده ${name(winners.single())}" else "چند نفر در امتیاز اول برابرند", TextStyle.BODY_BOLD), kit.spaced())
            addView(kit.button("پایان و بازگشت") { host.pop() })
        } else addView(kit.button("دور بعد • توزیع تازه") { if (observed === current && !saveFailed) update(observed.next()) })
    }
}

private class CourtRoleSave(context: Context, bot: Boolean) {
    private val prefs = context.getSharedPreferences("divan_court_roles_v1", Context.MODE_PRIVATE)
    private val key = if (bot) "bot" else "local"
    private var loaded = prefs.getString(key, null)
    val hasSave get() = loaded != null

    fun current(): CourtMatch? = loaded?.let { runCatching { CourtMatch.decode(it) }.getOrNull() }

    fun write(next: CourtMatch) = synchronized(lock) {
        check(prefs.getString(key, null) == loaded)
        val raw = next.encode()
        check(prefs.edit().putString(key, raw).commit())
        loaded = raw
    }

    private companion object { val lock = Any() }
}
