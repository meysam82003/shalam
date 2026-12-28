package com.meysam.divanemtiaz

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EntranceAndTrackSmokeTest {
    @Test fun launcherShortcutResolvesDirectlyToTheSingleMainTask() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        val info = context.packageManager.getActivityInfo(requireNotNull(intent.component),0)
        assertEquals("com.meysam.divanemtiaz.LaunchActivity", info.name)
        assertEquals(MainActivity::class.java.name, info.targetActivity)
        assertEquals(android.content.pm.ActivityInfo.LAUNCH_SINGLE_TASK, info.launchMode)
        assertEquals(context.applicationInfo.theme,info.themeResource)
    }

    @Test fun scoreTrackFillsFromLeftInEveryPalette() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        instrument.runOnMainSync {
            val original = ThemeEngine.spec
            try {
                for (theme in Themes.all) {
                    ThemeEngine.apply(theme)
                    for (fill in listOf(Royal.turquoise, Royal.gold)) {
                        val bitmap = Bitmap.createBitmap(220, 22, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bitmap)
                        fun draw(ratio: Float) {
                            bitmap.eraseColor(0)
                            ScoreTrackDrawable(1f, ratio, fill).apply { setBounds(0, 0, 220, 22); draw(canvas) }
                        }
                        draw(0f)
                        val empty = bitmap.getPixel(190, 11)
                        assertEquals(Royal.metal, bitmap.getPixel(5, 11))
                        draw(25f / 1165)
                        assertEquals(fill, bitmap.getPixel(16, 11))
                        draw(800f / 1165)
                        assertEquals(fill, bitmap.getPixel(100, 11))
                        assertNotEquals(empty, fill)
                        assertEquals(empty, bitmap.getPixel(190, 11))
                        draw(1f)
                        assertEquals(fill, bitmap.getPixel(190, 11))
                        bitmap.recycle()
                    }
                }
            } finally { ThemeEngine.apply(original) }
        }
    }
}
