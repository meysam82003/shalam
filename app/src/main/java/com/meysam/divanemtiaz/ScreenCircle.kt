package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View

class CircleScreen(host: MainActivity) : PlayScreen(host) {
    private val players = mutableListOf("بازیکن ۱", "بازیکن ۲")
    private var friends = false
    private var points = false
    private var game: CircleRound? = null
    private var finished = false
    override fun onBack(): Boolean {
        if (game == null || finished) return false
        kit.confirm("پایان دورهمی", "بازی بسته شود و نتیجه را ببینیم؟") { finished = true; host.refresh() }
        return true
    }
    override fun build(): View = scaffold("جرئت یا حقیقت", "رد کردن کارت همیشه آزاد است") {
        val round = game
        if (round == null) {
            addView(kit.choiceRow("بستهٔ کارت‌ها", null, listOf(0 to "خانوادگی", 1 to "دوستانه"), if (friends) 1 else 0) { friends = it == 1 })
            addView(kit.switchRow("امتیازشماری", "هر کارت انجام‌شده یک امتیاز دارد.", points) { points = it })
            addView(kit.section("برای تغییر نام، بازیکن را لمس کنید"))
            addView(kit.grid(2, players.mapIndexed { i, name ->
                kit.button(name, ButtonKind.SECONDARY) {
                    kit.textPrompt("نام بازیکن", name) { raw ->
                        val entry = raw.trim().take(32)
                        if (entry.isBlank() || entry in players) kit.toast("نام تازه و غیرتکراری وارد کنید")
                        else { players[i] = entry; host.refresh() }
                    }
                }
            }), kit.spaced())
            if (players.size < 16) addView(kit.button("افزودن بازیکن", ButtonKind.GHOST) {
                val n = (1..17).first { "بازیکن ${kit.n(it)}" !in players }
                players.add("بازیکن ${kit.n(n)}"); host.refresh()
            })
            if (players.size > 2) addView(kit.button("حذف نفر آخر", ButtonKind.GHOST) { players.removeAt(players.lastIndex); host.refresh() })
            addView(kit.button("شروع دورهمی") { Gate.open(this@CircleScreen,"party.truth") {
                    game = CircleRound(players.toList(), friends, points)
                    host.refresh()
                } })
        } else {
            if (!finished) {
                addView(kit.panel(PanelStyle.RAISED, 20).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    addView(kit.avatar(10001 + round.turn, 86))
                    addView(kit.text(round.players[round.turn], TextStyle.TITLE, Royal.goldLight, Gravity.CENTER))
                    addView(kit.text(round.card ?: "کدام را انتخاب می‌کنی؟", TextStyle.HEADING, Royal.ivory, Gravity.CENTER))
                }, kit.spaced())
                if (round.card == null) {
                    addView(kit.grid(2, listOf(true, false).map { dare ->
                        kit.button(if (dare) "جرئت" else "حقیقت", if (dare) ButtonKind.PRIMARY else ButtonKind.SUCCESS) { round.draw(dare); host.refresh() }
                    }), kit.spaced())
                    addView(kit.section("انتخاب بازیکن"))
                    addView(kit.grid(3, players.mapIndexed { i, name -> kit.chip(name, i == round.turn) { round.select(i); host.refresh() } }))
                } else {
                    addView(kit.grid(2, listOf(true, false).map { ok ->
                        kit.button(if (ok) "انجام شد" else "رد کردن", if (ok) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                            round.resolve(ok); host.refresh()
                        }
                    }))
                }
                addView(kit.button("پایان دورهمی", ButtonKind.GHOST) { onBack() })
            }
            addView(kit.section("${kit.n(round.turns)} کارت بازی شد"))
            if (points) round.ranking.forEach { (name, score) ->
                addView(kit.text("$name   •   ${kit.n(score)} امتیاز", TextStyle.BODY_BOLD, Royal.ivory), kit.spaced())
            }
            if (finished) addView(kit.button("یک دور دیگر") { game = null; finished = false; host.refresh() })
        }
    }
}
