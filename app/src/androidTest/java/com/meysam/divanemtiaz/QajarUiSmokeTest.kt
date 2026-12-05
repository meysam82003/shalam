package com.meysam.divanemtiaz

import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QajarUiSmokeTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun portraitsAndPantomimeRenderOnNativeViews() {
        Api.transport = { _, _, _, _ -> JSONObject().put("ok", true).put("data", JSONObject()) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val matchId = 1792000000123L
                scenario.onActivity { host ->
                    Notices.markAsked(host)
                    host.updateSettings { it.copy(general = it.general.copy(theme = "ivory", animations = false)) }
                    assertEquals(74, AvatarRegistry.all(host).map { it.number }.distinct().size)
                    assertEquals(74, host.assets.list("avatars")!!.count { it.endsWith(".webp") })
                    for (theme in Themes.all) {
                        ThemeEngine.apply(theme)
                        for (gold in listOf(false, true)) {
                            val palette = PantoCardColors(gold)
                            for (i in 0..20) {
                                val surface = Royal.mix(palette.start, palette.end, i / 20f)
                                assertTrue(ReadableColors.contrast(palette.title, surface) >= 7.0)
                                assertTrue(ReadableColors.contrast(palette.detail, surface) >= 4.5)
                            }
                        }
                    }
                    ThemeEngine.apply(Themes.IVORY)
                    host.resetTo(SetupScreen(host, GameType.MENFI))
                    assertTrue(labels(host).contains("در\u00a0برابر"))
                    host.current!!.avatarPicker(0) {}
                }
                capture("qajar-picker-crystal")
                scenario.onActivity { host ->
                    host.kit.dismissDialogs()
                    ThemeEngine.apply(Themes.IRANIC)
                    val match = PantoEngine.create(matchId, PantoMode.NORMAL,
                        listOf(PantoTeam("تیم یک", 10001), PantoTeam("تیم دو", 10009)), 3, null)
                    host.panto.save(match)
                    val categories = PantoCategoryScreen(host, matchId)
                    host.resetTo(categories)
                    categories.previewPoints()
                }
                capture("qajar-panto-points")
                scenario.onActivity { host ->
                    host.kit.dismissDialogs()
                    val match = host.panto.match(matchId)!!
                    match.turn = PantoTurn(0, PantoChoice(PantoCategories.GOLDEN, PantoCategories.GOLDEN), seconds = 180, remainingMs = 180000).apply {
                        words += PantoWord(-1, PantoCategories.GOLDEN, PantoCategories.GOLDEN, "کش پول رتیل")
                        previousWord = PantoWord(-2, PantoCategories.GOLDEN, PantoCategories.GOLDEN, "بشنو از نی چون حکایت می‌کند")
                    }
                    host.panto.save(match)
                    host.resetTo(PantoPlayScreen(host, matchId))
                    val root = host.findViewById<View>(android.R.id.content)
                    val reveal = descendants(root).filterIsInstance<TextView>().first { it.text.toString() == "نمایش کلمه به اجراکننده" }
                    assertTrue(reveal.performClick())
                    assertTrue(labels(host).contains("کش پول رتیل"))
                    assertFalse(labels(host).contains("۸ امتیاز"))
                }
                capture("qajar-golden-word")
                scenario.onActivity { it.panto.delete(matchId) }
            }
        } finally {
            Api.transport = null
        }
    }

    private fun labels(host: MainActivity) = descendants(host.findViewById(android.R.id.content))
        .filterIsInstance<TextView>().map { it.text.toString() }.toList()

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) yieldAll(descendants(view.getChildAt(index)))
    }

    private fun capture(name: String) {
        instrumentation.waitForIdleSync()
        for (command in listOf("mkdir -p /sdcard/Download/divan-ui-smoke", "screencap -p /sdcard/Download/divan-ui-smoke/$name.png")) {
            ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        }
    }
}
