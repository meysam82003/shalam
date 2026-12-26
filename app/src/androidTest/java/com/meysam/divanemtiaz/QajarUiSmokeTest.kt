package com.meysam.divanemtiaz

import android.app.Dialog
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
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

    @Test fun portraitsRenderAfterScrollingAndChangingFilters() {
        Api.transport = { _, _, _, _ -> JSONObject().put("ok", true).put("data", JSONObject()) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var chooser: Dialog
                lateinit var root: View
                scenario.onActivity { host ->
                    Notices.markAsked(host)
                    host.updateSettings { it.copy(general = it.general.copy(theme = "ivory", animations = false)) }
                    host.resetTo(SetupScreen(host, GameType.MENFI))
                    chooser = host.current!!.avatarPicker(0) {}
                    root = chooser.findViewById(android.R.id.content)
                }
                for ((filter, gender) in listOf("همه" to "", "مردان" to "male", "زنان" to "female", "همه" to "")) {
                    scenario.onActivity { host ->
                        val chip = descendants(root).filterIsInstance<TextView>().first { it.text.toString() == filter }
                        assertTrue(chip.performClick())
                        val count = AvatarRegistry.all(host).count { gender.isEmpty() || it.gender == gender }
                        assertEquals(count, descendants(root).filterIsInstance<EmblemAvatarView>().count())
                    }
                    lateinit var last: EmblemAvatarView
                    scenario.onActivity {
                        val scroll = descendants(root).filterIsInstance<ScrollView>().first()
                        scroll.scrollTo(0, scroll.getChildAt(0).height)
                        last = descendants(scroll).filterIsInstance<EmblemAvatarView>().last()
                    }
                    assertPortrait(last)
                }
                capture("qajar-picker-after-scroll")
                val boards = mutableListOf<EmblemAvatarView>()
                scenario.onActivity { host ->
                    chooser.dismiss()
                    host.resetTo(SetupScreen(host,GameType.MENFI))
                    boards += descendants(host.findViewById(android.R.id.content)).filterIsInstance<EmblemAvatarView>().take(2)
                    assertEquals(2, boards.size)
                }
                boards.forEach(::assertPortrait)
                capture("qajar-both-teams")
            }
        } finally {
            Api.transport = null
        }
    }

    @Test fun portraitsRenderOnNativeViews() {
        Api.transport = { _, _, _, _ -> JSONObject().put("ok", true).put("data", JSONObject()) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { host ->
                    Notices.markAsked(host)
                    host.updateSettings { it.copy(general = it.general.copy(theme = "ivory", animations = false)) }
                    assertEquals(74, AvatarRegistry.all(host).map { it.number }.distinct().size)
                    assertEquals(74, host.assets.list("avatars")!!.count { it.endsWith(".webp") })
                    ThemeEngine.apply(Themes.IVORY)
                    host.resetTo(SetupScreen(host, GameType.MENFI))
                    assertTrue(labels(host).contains("در\u00a0برابر"))
                    host.current!!.avatarPicker(0) {}
                }
                capture("qajar-picker-crystal")
                scenario.onActivity { host ->
                    host.kit.dismissDialogs()
                    ThemeEngine.apply(Themes.IRANIC)
                }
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

    private fun assertPortrait(view: EmblemAvatarView) {
        val deadline = SystemClock.uptimeMillis() + 6_000
        do {
            val bounds = Rect()
            instrumentation.runOnMainSync {
                if (view.isShown && view.getLocalVisibleRect(bounds)) {
                    val point = IntArray(2)
                    view.getLocationOnScreen(point)
                    bounds.offset(point[0], point[1])
                    bounds.inset(bounds.width() / 6, bounds.height() / 6)
                }
            }
            val shot = instrumentation.uiAutomation.takeScreenshot()
            if (shot != null) {
                try {
                    val colors = mutableSetOf<Int>()
                    for (y in bounds.top.coerceAtLeast(0) until bounds.bottom.coerceAtMost(shot.height) step 2) {
                        for (x in bounds.left.coerceAtLeast(0) until bounds.right.coerceAtMost(shot.width) step 2) {
                            colors.add(shot.getPixel(x, y))
                        }
                    }
                    // The plain gradient has far fewer colors than an actual Qajar portrait.
                    if (colors.size >= 180) return
                } finally { shot.recycle() }
            }
            SystemClock.sleep(120)
        } while (SystemClock.uptimeMillis() < deadline)
        throw AssertionError("Avatar ${view.avatar} never rendered after entering the viewport")
    }

    private fun capture(name: String) {
        instrumentation.waitForIdleSync()
        for (command in listOf("mkdir -p /sdcard/Download/divan-ui-smoke", "screencap -p /sdcard/Download/divan-ui-smoke/$name.png")) {
            ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        }
    }
}
