package com.meysam.divanemtiaz

import android.os.Bundle
import android.view.View

/** An isolated launcher for direct inspection, compiled only in debug builds. */
class AstraPreviewActivity:MainActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        resetTo(object:PlayScreen(this) {
            override fun build():View=scaffold("دیوان • آزمون میزها","نسخهٔ آزمایشی",showBack=false) {
                addView(kit.button("داوری و ثبت امتیاز"){host.push(ScoreRoom(host))},kit.spaced())
                val games=listOf<Pair<String,()->Screen>>(
                    "شلم" to {TableSetup(host,TableGame.SHALAM)},
                    "منفی" to {TableSetup(host,TableGame.MENFI)},
                    "حکم" to {TableSetup(host,TableGame.HOKM)},
                    "دُلو" to {DoloSetup(host)},
                    "هزارتایی" to {HezarSetup(host)},
                    "هفت خبیث" to {SevenSetup(host)},
                    "جنگ ورق" to {com.meysam.divanemtiaz.cardwar.CardWarSetup(host)},
                    "بی‌دل" to {com.meysam.divanemtiaz.hearts.HeartsSetup(host)},
                    "رامی" to {com.meysam.divanemtiaz.rummy.RummySetup(host)},
                    "بیست‌ویک" to {com.meysam.divanemtiaz.blackjack.BlackjackSetup(host)},
                    "پوکر" to {com.meysam.divanemtiaz.holdem.HoldemSetup(host)},
                    "بلف‌گیر" to {com.meysam.divanemtiaz.bluff.BluffSetup(host)},
                    "سالیتر" to {com.meysam.divanemtiaz.klondike.KlondikeSetup(host)}
                )
                addView(kit.grid(2,games.map { (title,open)->
                    kit.button(title,ButtonKind.SECONDARY){host.push(open())}
                }))
                addView(kit.button("سایر بازی‌ها",ButtonKind.GHOST){host.push(GamesRoom(host))},kit.spaced())
            }
        })
    }
}
