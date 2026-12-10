package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import org.json.JSONObject
import kotlin.math.roundToInt

/** Reference dimensions in dp, fitted inside each surface without changing their ratio. */
data class AdSize(val width: Int, val height: Int) {
    fun fit(maxWidth: Int, maxHeight: Int): AdSize {
        val scale = minOf(1f, maxWidth.coerceAtLeast(0).toFloat() / width, maxHeight.coerceAtLeast(0).toFloat() / height)
        return AdSize((width * scale).roundToInt(), (height * scale).roundToInt())
    }

    companion object {
        fun from(json: JSONObject?): AdSize? {
            val width = json?.optInt("width") ?: return null
            val height = json.optInt("height")
            return if (width in 32..1000 && height in 32..700) AdSize(width, height) else null
        }
    }
}

/** Measuring against the parent also accounts for its padding and narrow/short windows. */
internal class AdMediaFrame(
    context: Context, private val requested: AdSize, content: View, private val media: Boolean = true,
    private val fullWidth: Boolean = false, private val radius: Float = 0f
) : FrameLayout(context) {
    private var heightLimit = Int.MAX_VALUE
    private val clip = Path()
    private val bounds = RectF()

    init { addView(content, LayoutParams(-1, if (media) -1 else -2, Gravity.CENTER)) }

    fun limitHeight(pixels: Int) {
        if (heightLimit == pixels) return
        heightLimit = pixels
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        fun limit(spec: Int, fallback: Int): Int =
            if (MeasureSpec.getMode(spec) == MeasureSpec.UNSPECIFIED) fallback else MeasureSpec.getSize(spec)
        val availableWidth = limit(widthMeasureSpec, requested.width)
        val availableHeight = minOf(heightLimit, limit(heightMeasureSpec, if (fullWidth) Int.MAX_VALUE else requested.height))
        val size = if (fullWidth) {
            AdSize(availableWidth, (availableWidth.toFloat() * requested.height / requested.width).roundToInt().coerceIn(0, availableHeight))
        } else requested.fit(availableWidth, availableHeight)
        val width = MeasureSpec.makeMeasureSpec(size.width, MeasureSpec.EXACTLY)
        if (media) {
            super.onMeasure(width, MeasureSpec.makeMeasureSpec(size.height, MeasureSpec.EXACTLY))
        } else {
            super.onMeasure(width, heightMeasureSpec)
            if (measuredHeight < size.height) setMeasuredDimension(size.width, size.height)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (radius <= 0f) {
            super.dispatchDraw(canvas)
            return
        }
        bounds.set(0f, 0f, width.toFloat(), height.toFloat())
        clip.reset()
        val corner = minOf(radius, width / 2f, height / 2f)
        clip.addRoundRect(bounds, corner, corner, Path.Direction.CW)
        val save = canvas.save()
        canvas.clipPath(clip)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(save)
    }
}
