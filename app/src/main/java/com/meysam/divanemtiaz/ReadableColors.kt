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
