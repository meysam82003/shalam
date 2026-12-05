package com.meysam.divanemtiaz

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import kotlin.math.pow

internal object ReadableColors {
    fun luminance(color: Int): Double {
        fun channel(value: Int): Double {
            val s = value / 255.0
            return if (s <= .04045) s / 12.92 else ((s + .055) / 1.055).pow(2.4)
        }
        return .2126 * channel(Color.red(color)) + .7152 * channel(Color.green(color)) + .0722 * channel(Color.blue(color))
    }

    fun contrast(a: Int, b: Int): Double {
        val x = luminance(a)
        val y = luminance(b)
        return (maxOf(x, y) + .05) / (minOf(x, y) + .05)
    }

    fun onGradient(preferred: Int, top: Int, bottom: Int = top, minimum: Double = 4.5): Int {
        fun worst(foreground: Int) = (0..20).minOf { contrast(foreground, Royal.mix(top, bottom, it / 20f)) }
        val opaque = preferred or 0xFF000000.toInt()
        if (worst(opaque) >= minimum) return opaque
        return if (worst(Color.BLACK) >= worst(Color.WHITE)) Color.BLACK else Color.WHITE
    }
}

internal class PantoCardColors(golden: Boolean) {
    private val light = ThemeEngine.spec.light
    val start = if (golden) (if (light) 0xFFFFF4D8 else 0xFF36270F).toInt() else Royal.panelTop or 0xFF000000.toInt()
    val end = if (golden) (if (light) 0xFFF3DB9B else 0xFF271C0C).toInt() else Royal.mix(start, Royal.panelBottom, .35f) or 0xFF000000.toInt()
    val frame = if (golden) 0xFFC39A43.toInt() else Royal.metal
    val title = ReadableColors.onGradient(if (golden) (if (light) 0xFF291C0B else 0xFFFFF8E6).toInt() else Royal.title, start, end, 7.0)
    val detail = ReadableColors.onGradient(if (golden && light) 0xFF513A19.toInt() else Royal.muted, start, end)
    val icon = ReadableColors.onGradient(if (golden && light) 0xFF755014.toInt() else Royal.goldLight, start, end, 3.0)

    fun background(kit: RoyalKit, radius: Float): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(start, end)
    ).apply {
        cornerRadius = kit.dpf(radius)
        setStroke(kit.dp(2), frame)
    }
}
