package com.meysam.divanemtiaz

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import kotlin.math.abs

/** Keeps the real scorebook in the layout so showing or closing an ad cannot change its bounds. */
internal class HomeAdCarousel(
    private val screen: Screen,
    private val scorebook: View,
    private val ads: List<DirectAd>,
    private val openedAt: Long,
    selectedSlide: Pair<Int, String?>?,
    private val onSlide: (DirectAd) -> Unit,
    private val onClose: () -> Unit
) : FrameLayout(screen.host) {
    private val kit = screen.kit
    private val preview = screen.host.adPreview != null
    private val panel = PanelDrawable(kit.density, PanelStyle.RAISED, 26f)
    private val clip = Path()
    private val bounds = RectF()
    private var selected = ads.indexOfFirst { it.slideKey == selectedSlide }.coerceAtLeast(0)
    private var previous = selected
    private var changeTime = SystemClock.uptimeMillis() - 300L
    private var nextAt = SystemClock.uptimeMillis() + interval()
    private val unavailable = mutableSetOf<Int>()
    private var x0 = 0f
    private var y0 = 0f
    private val media = FrameLayout(context)
    private val dots = object : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()

        override fun onDraw(canvas: Canvas) {
            val t = if (screen.settings.general.animations) ((SystemClock.uptimeMillis() - changeTime) / 250f).coerceIn(0f, 1f) else 1f
            val eased = t * t * (3 - 2 * t)
            val d = kit.density
            val count = minOf(ads.size, 20)
            val first = (selected - count / 2).coerceIn(0, ads.size - count)
            val spacing = minOf(5f * d, width / (count * 3f))
            val diameter = minOf(5f * d, ((width - 30 * d) / count - spacing).coerceAtLeast(2f))
            var left = (width - count * (diameter + spacing) - 13 * d + spacing) / 2f
            for (i in (first until first + count).reversed()) {
                val weight = (if (i == selected) eased else 0f) + (if (i == previous) 1f - eased else 0f)
                val dotWidth = diameter + 13 * weight * d
                val top = (height - 5 * d) / 2f
                rect.set(left, top, left + dotWidth, top + 5 * d)
                paint.color = 0xD0000000.toInt(); paint.style = Paint.Style.STROKE; paint.strokeWidth = d
                canvas.drawRoundRect(rect, 4 * d, 4 * d, paint)
                paint.style = Paint.Style.FILL
                paint.color = Royal.mix(0xE6FFFFFF.toInt(), Royal.goldLight, weight)
                canvas.drawRoundRect(rect, 4 * d, 4 * d, paint)
                left += dotWidth + spacing
            }
            if (t < 1f) postInvalidateDelayed(16)
        }
    }
    private val face = object : FrameLayout(context) {
        override fun dispatchDraw(canvas: Canvas) {
            panel.cardFace(bounds)
            clip.reset()
            val radius = ads[selected].cornerRadius?.let { kit.dpf(it.toFloat()) } ?: panel.cardRadius()
            clip.addRoundRect(bounds, radius, radius, Path.Direction.CW)
            val save = canvas.save()
            canvas.clipPath(clip)
            super.dispatchDraw(canvas)
            canvas.restoreToCount(save)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x0 = event.x; y0 = event.y; nextAt = Long.MAX_VALUE }
                MotionEvent.ACTION_MOVE -> if (abs(event.x - x0) > abs(event.y - y0) + kit.dp(12)) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - x0
                    val dy = event.y - y0
                    if (ads.size > 1 && abs(dx) >= kit.dp(24) && abs(dx) > abs(dy)) change(if (dx > 0) 1 else -1)
                    else if (abs(dx) < kit.dp(12) && abs(dy) < kit.dp(12)) performClick()
                    nextAt = SystemClock.uptimeMillis() + interval()
                }
                MotionEvent.ACTION_CANCEL -> nextAt = SystemClock.uptimeMillis() + interval()
            }
            return true
        }
    }
    private val close = kit.iconButton(RoyalIcon.CLOSE, "بستن تبلیغ", ButtonKind.SECONDARY, 36) {
        if (!preview) AdEngine.event("close", "home_carousel", ads[selected].id)
        revealScorebook()
        onClose()
    }
    private val tick = object : Runnable {
        override fun run() {
            if (!face.isAttachedToWindow || screen.host.current !== screen) return
            if (screen.host.adForeground || preview) {
                if (!preview && !ads[selected].insideHours(ProState.now())) { revealScorebook(); return }
                if (!preview && !AdEngine.online(screen.host)) { revealScorebook(); return }
                val now = SystemClock.uptimeMillis()
                close.visibility = if (now - openedAt >= AdEngine.carouselCloseMs()) VISIBLE else INVISIBLE
                if (ads.size > 1 && now >= nextAt) change(1)
            }
            postDelayed(this, 100)
        }
    }

    init {
        layoutParams = kit.spaced(12)
        background = panel
        setPadding(0, 0, 0, 0)
        val originalPadding = intArrayOf(scorebook.paddingLeft, scorebook.paddingTop, scorebook.paddingRight, scorebook.paddingBottom)
        scorebook.background = null
        scorebook.setPadding(originalPadding[0], originalPadding[1], originalPadding[2], originalPadding[3])
        scorebook.visibility = INVISIBLE
        addView(scorebook, LayoutParams(-1, -2))
        face.tag = AdEngine.AD_VIEW_TAG
        screen.host.adPreview?.trackMediaBounds(face)
        face.contentDescription = "تبلیغ اسلایدی"
        face.setOnClickListener { AdEngine.openCarousel(screen, ads[selected]) }
        addView(face, LayoutParams(-1, -1))
        face.addView(media, LayoutParams(-1, -1))
        face.addView(kit.badge("تبلیغ", Royal.goldLight, true), LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
            topMargin = kit.dp(9); marginStart = kit.dp(10)
        })
        close.visibility = INVISIBLE
        face.addView(close, LayoutParams(kit.dp(36), kit.dp(36), Gravity.TOP or Gravity.END).apply {
            topMargin = kit.dp(6); marginEnd = kit.dp(8)
        })
        if (ads.size > 1) face.addView(dots, LayoutParams(-1, kit.dp(13), Gravity.BOTTOM).apply { bottomMargin = kit.dp(8) })
        if (showSlide(selected)) post(tick) else revealScorebook()
    }

    fun stopForExit() {
        removeCallbacks(tick)
        media.removeAllViews()
        face.visibility = INVISIBLE
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    private fun revealScorebook() {
        scorebook.visibility = VISIBLE
        removeView(face)
        removeCallbacks(tick)
    }

    private fun interval() = AdEngine.slideDelayMs(ads[selected])

    private fun change(step: Int) {
        val next = (1..ads.size).asSequence().map { distance ->
            (selected + step * distance + ads.size) % ads.size
        }.firstOrNull { it !in unavailable && it != selected }
        if (next == null) {
            if (selected in unavailable) revealScorebook()
            return
        }
        nextAt = SystemClock.uptimeMillis() + interval()
        if (!showSlide(next)) return
        previous = selected
        selected = next
        changeTime = SystemClock.uptimeMillis()
        nextAt = changeTime + interval()
        face.invalidate()
        dots.invalidate()
    }

    private fun showSlide(index: Int): Boolean {
        val ad = ads[index]
        val visual = AdEngine.slideMedia(screen, "home_carousel", ad, cover = true) {
            if (face.isAttachedToWindow && selected == index) {
                unavailable += index
                change(1)
            }
        } ?: return false
        media.removeAllViews()
        media.addView(visual, LayoutParams(-1, -1))
        onSlide(ad)
        if (!preview && ads.size > 1) AdEngine.preloadSlide(ads[(index + 1) % ads.size])
        return true
    }
}
