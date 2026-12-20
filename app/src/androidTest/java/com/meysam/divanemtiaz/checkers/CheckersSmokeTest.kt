package com.meysam.divanemtiaz.checkers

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
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
class CheckersSmokeTest {
    @Test fun turnCanBePlayedToAResultThroughThePersianBoardAndReopenedMidMatch() {
        val prior = Api.transport
        Api.transport = { _, _, _, _ -> JSONObject().put("ok", true).put("data", JSONObject()) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { host ->
                    val prefs = host.getSharedPreferences("divan_checkers_v1", Context.MODE_PRIVATE)
                    val previous = prefs.all
                    assertTrue(prefs.edit().clear().commit())
                    try {
                        Notices.markAsked(host)
                        host.updateSettings { it.copy(general = it.general.copy(animations = false)) }
                        host.resetTo(CheckersSetup(host))
                        tap(host, "دو نفر روی یک گوشی")
                        val random = Random(314)
                        var expected = CheckersMatch.new()
                        while (expected.position.result == null) {
                            val move = expected.position.legalMoves().random(random)
                            for (square in move.path) {
                                tap(host, "ردیف ${host.kit.n(square / 8 + 1)} ستون ${host.kit.n(square % 8 + 1)}،", prefix = true)
                            }
                            expected = expected.play(expected.position.turn, expected.revision, move)
                            assertEquals(expected.snapshot(), CheckersSave(host, CheckersMode.SHARED_PHONE).local()?.series?.match?.snapshot())
                            if (expected.revision == 20) {
                                host.resetTo(CheckersSetup(host))
                                tap(host, "ادامه • دو نفر روی یک گوشی")
                            }
                        }
                        val winner = checkNotNull(expected.position.result).winner
                        assertTrue(expected.revision > 20)
                        assertEquals(1L, CheckersSave(host, CheckersMode.SHARED_PHONE).total(winner))
                        tap(host, "بازگشت به داما")
                        assertTrue(host.current is CheckersSetup)
                        assertEquals(1L, CheckersSave(host, CheckersMode.SHARED_PHONE).total(winner))
                    } finally {
                        val editor = prefs.edit().clear()
                        previous.forEach { (key, value) ->
                            when (value) {
                                is Long -> editor.putLong(key, value)
                                is String -> editor.putString(key, value)
                            }
                        }
                        editor.commit()
                    }
                }
            }
        } finally {
            Api.transport = prior
        }
    }

    private fun tap(host: MainActivity, description: String, prefix: Boolean = false) {
        val view = views(host.findViewById(android.R.id.content)).firstOrNull {
            val label = it.contentDescription?.toString() ?: return@firstOrNull false
            it.isClickable && if (prefix) label.startsWith(description) else label == description
        }
        assertNotNull(description, view)
        assertTrue(description, checkNotNull(view).performClick())
    }

    private fun views(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) yieldAll(views(view.getChildAt(index)))
    }
}
