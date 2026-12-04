package com.meysam.divanemtiaz

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class HomeCampaignSmokeTest {
    @Test fun closingCampaignReturnsToStatsAndLatestGameIncludesCompletedPantomime() {
        val image = Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888)
        image.eraseColor(0xFF25496A.toInt())
        val png = ByteArrayOutputStream()
        check(image.compress(Bitmap.CompressFormat.PNG, 100, png))
        image.recycle()
        val bytes = png.toByteArray()
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cached = File(File(context.cacheDir, "ads").apply { mkdirs() }, digest).apply { writeBytes(bytes) }
        val slots = listOf("home_carousel", "home_inline", "home_corner", "home_bottom", "sticky_top", "sticky_bottom")
        val places = JSONArray()
        val definitions = JSONArray()
        slots.forEach { key ->
            places.put(key)
            definitions.put(JSONObject().put("key", key).put("active", true)
                .put("screens", JSONArray().put("home")).put("formats", JSONArray().put("image")))
        }
        val ad = JSONObject().put("id", 567321).put("format", "image").put("title", "حامی آزمایشی")
            .put("media", JSONObject().put("kind", "image").put("url", "https://example.test/fixture.png").put("sha256", digest))
            .put("placements", places).put("daily_cap", JSONObject.NULL)
        val config = JSONObject().put("ads", JSONObject().put("enabled", true)
            .put("placements", definitions).put("ads", JSONArray().put(ad)))
        Api.transport = { _, path, _, _ -> JSONObject().put("ok", true).put("data", if (path == "v1/config") config else JSONObject()) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                var gameId = 0L
                scenario.onActivity { host ->
                    Notices.markAsked(host)
                    host.updateSettings { it.copy(general = it.general.copy(animations = false)) }
                    ProState.configJson = config.toString()
                    val id = host.repo.newSessionId()
                    gameId = id
                    host.repo.save(GameSession(id, GameType.MENFI, listOf(Side("الف", 0), Side("ب", 1)), rules = GameRules(), updatedAt = id - 500))
                    val match = PantoMatch(id + 1).apply {
                        teams += PantoTeam("زرد", points = 12)
                        teams += PantoTeam("آبی", points = 10)
                        finished = true
                    }
                    host.panto.save(match)
                    host.resetTo(HomeScreen(host))

                    fun views() = descendants(host.findViewById(android.R.id.content))
                    fun hasText(text: String) = views().filterIsInstance<TextView>().any { it.text.toString() == text }
                    assertEquals(1, views().filterIsInstance<HomeAdCarousel>().count())
                    assertTrue(hasText("آخرین بازی · پانتومیم"))
                    assertFalse("the carousel close action starts hidden", views().any { it.contentDescription == "بستن تبلیغ" && it.visibility == View.VISIBLE })
                    assertFalse(views().first { it.contentDescription == "آمار دیوان، باز کردن تاریخچه" }.isShown)
                }
                SystemClock.sleep(8300)
                scenario.onActivity { host ->
                    val root = host.findViewById<View>(android.R.id.content)
                    val scorebook = descendants(root).first { it.contentDescription == "آمار دیوان، باز کردن تاریخچه" }
                    val previousSize = scorebook.width to scorebook.height
                    val close = descendants(root).first { it.contentDescription == "بستن تبلیغ" && it.isShown }
                    assertTrue(close.performClick())
                    assertTrue(scorebook.isShown)
                    assertEquals(previousSize, scorebook.width to scorebook.height)
                    assertFalse(descendants(root).any { it.contentDescription == "تبلیغ اسلایدی" })
                    scorebook.performClick()
                    assertTrue(host.current is HistoryScreen)
                    host.panto.delete(gameId + 1)
                    host.repo.delete(gameId)
                }
            }
        } finally {
            ProState.configJson = null
            Api.transport = null
            cached.delete()
        }
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) yieldAll(descendants(view.getChildAt(index)))
    }
}
