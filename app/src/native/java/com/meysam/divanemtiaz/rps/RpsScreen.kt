package com.meysam.divanemtiaz.rps

import android.view.View
import android.view.WindowManager
import com.meysam.divanemtiaz.*

internal const val RPS_TITLE = "سنگ‌کاغذقیچی"
internal const val RPS_TOPIC = "RPS.STANDARD.1"

internal fun PlayScreen.rpsChoices(pick: (RpsGesture) -> Unit): View = kit.grid(3, RpsGesture.values().map { gesture ->
    kit.button(gesture.title, ButtonKind.PRIMARY) { pick(gesture) }
})

internal fun PlayScreen.rpsScore(match: RpsMatch): View = kit.panel(PanelStyle.RAISED, 12).apply {
    addView(kit.text(kit.n("نفر اول ${match.firstScore}  •  نفر دوم ${match.secondScore}  •  مساوی ${match.ties}"), TextStyle.BODY_BOLD), kit.spaced())
    match.rounds.lastOrNull()?.let { round ->
        addView(kit.text("آخرین دور • نفر اول ${round.first.title}، نفر دوم ${round.second.title}"))
        val message = if (round.winner == 0) "این دور مساوی شد" else kit.n("نفر ${round.winner} این دور را برد")
        addView(kit.text(message, TextStyle.LABEL_BOLD, Royal.goldLight), kit.spaced())
    }
    match.result?.let { winner ->
        val message = if (winner == 0) "مسابقه مساوی شد" else kit.n("نفر $winner برنده شد")
        addView(kit.text(message, TextStyle.HEADING, Royal.goldLight))
    }
}

internal class RpsSetup(host: MainActivity) : PlayScreen(host) {
    private var limit = 1
    override fun build(): View = scaffold(RPS_TITLE, "انتخاب هم‌زمان • نتیجه پس از انتخاب هر دو نفر") {
        addView(kit.text("سنگ قیچی را می‌برد، قیچی کاغذ را می‌برد و کاغذ سنگ را می‌برد. انتخاب یکسان مساوی است و یک دور حساب می‌شود."), kit.spaced())
        addView(kit.section("تعداد دورها"))
        addView(kit.grid(4, listOf(1, 3, 5, 7).map { count ->
            val label = if (count == 1) "سریع" else kit.n("$count دور")
            kit.button(label, if (limit == count) ButtonKind.SUCCESS else ButtonKind.SECONDARY) { limit = count; host.refresh() }
        }), kit.spaced())
        for (mode in listOf(RpsMode.SOLO, RpsMode.PHONE)) {
            val store = RpsSave(host, mode)
            val saved = store.local()
            if (saved != null && saved.match.result == null) addView(kit.button("ادامه • ${mode.title}", ButtonKind.SUCCESS) {
                host.push(RpsLocalScreen(host, mode, store, saved))
            }, kit.spaced())
            addView(kit.button(mode.title) {
                val start = {
                    val local = RpsSave.Local(RpsMatch.new(limit), if (mode == RpsMode.SOLO) rpsBot() else null)
                    if (runCatching { store.save(local) }.isSuccess) host.push(RpsLocalScreen(host, mode, store, local))
                    else kit.toast("شروع بازی ذخیره نشد.")
                }
                if (store.hasSave && (saved == null || saved.match.result == null)) kit.confirm("بازی تازه", "ذخیرهٔ قبلی جایگزین شود؟", onConfirm = start)
                else start()
            }, kit.spaced())
            addView(kit.text(kit.n("برد نفر اول ${store.total(1)}  •  برد نفر دوم ${store.total(2)}  •  مساوی ${store.total(0)}"), TextStyle.CAPTION, Royal.muted), kit.spaced())
        }
        addView(kit.section("دو گوشی در یک وای‌فای"))
        addView(kit.button("میزبانی سنگ‌کاغذقیچی") { host.push(RpsLanScreen(host, limit, null)) }, kit.spaced())
        addView(kit.button("پیوستن به میز", ButtonKind.SECONDARY) {
            BoardNetwork.joinRoom(host, RPS_TITLE, listOf(RPS_TOPIC)) { RpsLanScreen(host, limit, it) }
        })
    }
}

private class RpsLocalScreen(host: MainActivity, private val mode: RpsMode, private val store: RpsSave,
                             private var local: RpsSave.Local) : PlayScreen(host) {
    private var handed = false
    private var securedHere = false

    override fun onShow() {
        if (mode == RpsMode.PHONE && host.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0) {
            host.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            securedHere = true
        }
    }

    override fun onHide() {
        handed = false
        if (securedHere) {
            host.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            securedHere = false
        }
    }

    override fun onActivityPause() { handed = false }
    override fun onForeground() { if (host.current === this && mode == RpsMode.PHONE) host.refresh() }

    private fun pick(gesture: RpsGesture) {
        val prepared = local.prepared
        val next = when {
            mode == RpsMode.SOLO -> {
                val match = local.match.play(RpsRound(gesture, checkNotNull(prepared)))
                RpsSave.Local(match, if (match.result == null) rpsBot() else null)
            }
            prepared == null -> local.copy(prepared = gesture)
            else -> RpsSave.Local(local.match.play(RpsRound(prepared, gesture)), null)
        }
        if (runCatching { store.save(next, next.match.result) }.isFailure) {
            kit.toast("انتخاب ذخیره نشد.")
            return
        }
        local = next
        handed = false
        host.refresh()
    }

    override fun build(): View = scaffold(RPS_TITLE, mode.title) {
        val current = local
        addView(rpsScore(current.match), kit.spaced())
        if (current.match.result != null) {
            addView(kit.button("بازگشت به سنگ‌کاغذقیچی") { host.pop() })
            return@scaffold
        }
        val secondSeat = mode == RpsMode.PHONE && current.prepared != null
        if (secondSeat && !handed) {
            addView(kit.text("انتخاب نفر اول ثبت شد. گوشی را به نفر دوم بدهید."), kit.spaced())
            addView(kit.button("آماده‌ام • نفر دوم") { if (current === local) { handed = true; host.refresh() } })
        } else {
            val seat = if (secondSeat) "نفر دوم" else if (mode == RpsMode.SOLO) "شما" else "نفر اول"
            addView(kit.text("نوبت انتخاب $seat"), kit.spaced())
            addView(rpsChoices { choice -> if (host.current === this && current === local) pick(choice) })
        }
    }
}
