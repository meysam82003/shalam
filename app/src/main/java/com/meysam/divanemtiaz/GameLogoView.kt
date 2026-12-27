package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import android.view.View
import android.widget.LinearLayout

/** Shared offline game logos and their display bounds in Android and the web app. */
internal class GameLogoView(context: Context, private val key: String) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bounds = RectF()

    override fun onDraw(canvas: Canvas) {
        val w = minOf(width.toFloat(), height * .75f)
        if (w <= 0f) return
        val h = w * 4f / 3f
        val image = images.get(key) ?: runCatching {
            context.assets.open("game-logos/$key.webp").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()?.also { images.put(key, it) } ?: return
        val x = (width - w) / 2f
        val y = (height - h) / 2f
        bounds.set(x, y, x + w, y + h)
        canvas.drawBitmap(image, null, bounds, paint)
    }

    companion object {
        private val keys = setOf("shalam", "menfi", "hezartaii", "dolo", "hokm", "mafia", "panto", "spy", "builder")
        private val images = LruCache<String, Bitmap>(9)
        fun supports(key: String) = key in keys
    }
}

internal enum class GameLogoSize(val width: Int, val height: Int) {
    TILE(42, 56), CONTINUE(30, 40), HEADER(27, 36), HISTORY(24, 32), SECONDARY(18, 24);

    fun bounds(kit: RoyalKit): LinearLayout.LayoutParams {
        val density = minOf(kit.density, kit.context.resources.displayMetrics.density)
        return LinearLayout.LayoutParams((width * density).toInt(), (height * density).toInt())
    }
}
