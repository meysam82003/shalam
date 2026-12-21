package com.meysam.divanemtiaz.cardwar

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.meysam.divanemtiaz.Api
import com.meysam.divanemtiaz.MainActivity
import com.meysam.divanemtiaz.Notices
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CardWarSmokeTest {
    @Test fun physicalButtonsReachAResultAfterReopeningTheSameHand() {
        val prior = Api.transport
        Api.transport = { _, _, _, _ -> JSONObject().put("ok", true).put("data", JSONObject()) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { host ->
                    val prefs = host.getSharedPreferences("divan_card_pack_b_war_v1", Context.MODE_PRIVATE)
                    val previousMatch = prefs.getString("save", null)
                    val previousHistory = prefs.getString("history", null)
                    assertTrue(prefs.edit().clear().commit())
                    try {
                        Notices.markAsked(host)
                        host.updateSettings { it.copy(general = it.general.copy(animations = false)) }
                        host.resetTo(CardWarSetup(host))
                        tap(host, "جنگ ورق دونفره")
                        val initial = load(prefs.getString("save", null))
                        var expected = initial
                        while (expected.event() == null) {
                            tap(host, "رو کردن هر دو کارت")
                            expected = expected.reveal()
                            assertEquals(expected.game.view(), load(prefs.getString("save", null)).game.view())
                            if (expected.game.view().revision == 1 && expected.event() == null) {
                                host.resetTo(CardWarSetup(host))
                                tap(host, "ادامهٔ دست ذخیره‌شده")
                            }
                        }
                        val result = checkNotNull(expected.event())
                        val history = prefs.getString("history", "").orEmpty().lineSequence()
                            .filter(String::isNotEmpty).map(WarResultEvent::decode).toList()
                        assertEquals(listOf(result), history)
                    } finally {
                        val restore = prefs.edit().remove("save").remove("history")
                        previousMatch?.let { restore.putString("save", it) }
                        previousHistory?.let { restore.putString("history", it) }
                        assertTrue(restore.commit())
                    }
                }
            }
        } finally {
            Api.transport = prior
        }
    }

    private fun load(raw: String?): WarMatch = WarMatch.decode(checkNotNull(raw))
    private fun tap(host: MainActivity, description: String) {
        val view = views(host.findViewById(android.R.id.content)).firstOrNull { it.isClickable && it.contentDescription == description }
        assertNotNull(description, view)
        assertTrue(description, checkNotNull(view).performClick())
    }

    private fun views(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) yieldAll(views(view.getChildAt(index)))
    }
}
