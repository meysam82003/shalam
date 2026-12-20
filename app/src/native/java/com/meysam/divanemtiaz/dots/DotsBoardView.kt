package com.meysam.divanemtiaz.dots

import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import com.meysam.divanemtiaz.*

internal const val DOTS_TITLE = "نقطه‌بازی"
internal fun dotsSide(player: Int) = if (player == 1) "کهربایی" else "فیروزه‌ای"

internal fun PlayScreen.dotsBoard(match: DotsMatch, active: Boolean, play: (Int) -> Unit): View {
    val board = match.board
    val cells = board.size * 2 + 1
    val label = when (val result = match.result) {
        null -> "نوبت ${dotsSide(match.turn)}"
        0 -> "مسابقه مساوی شد"
        else -> "${dotsSide(result)} برنده شد"
    }
    return kit.panel(PanelStyle.RAISED, 5).apply {
        addView(kit.text(label, TextStyle.HEADING, Royal.goldLight, Gravity.CENTER), kit.spaced())
        addView(kit.text(kit.n("کهربایی ${match.firstScore}  •  فیروزه‌ای ${match.secondScore}"),
            TextStyle.LABEL_BOLD, Royal.ivory, Gravity.CENTER), kit.spaced())
        val tiles = List<View>(cells * cells) { index ->
            val row = index / cells
            val column = index % cells
            val dot = row % 2 == 0 && column % 2 == 0
            val box = row % 2 == 1 && column % 2 == 1
            val across = row % 2 == 0
            val edge = when {
                dot || box -> null
                across -> board.horizontal(row / 2, column / 2)
                else -> board.vertical(row / 2, column / 2)
            }
            val owner = when {
                edge != null -> match.ownerOfEdge(edge)
                box -> match.ownerOfBox((row / 2) * board.size + column / 2)
                else -> 0
            }
            val tint = when (owner) { 1 -> Royal.goldLight; 2 -> Royal.turquoiseLight; else -> Royal.muted }
            object : View(host) {
                private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint }
                override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                    val size = MeasureSpec.getSize(widthMeasureSpec)
                    setMeasuredDimension(size, size)
                }
                override fun onDraw(canvas: Canvas) {
                    val center = width * .5f
                    when {
                        dot -> {
                            paint.color = Royal.ivory
                            canvas.drawCircle(center, center, width * .11f, paint)
                        }
                        box && owner != 0 -> {
                            paint.alpha = 135
                            canvas.drawRoundRect(1f, 1f, width - 1f, height - 1f, 4f, 4f, paint)
                        }
                        edge != null -> {
                            paint.strokeWidth = if (owner == 0) width * .06f else width * .2f
                            if (across) canvas.drawLine(0f, center, width.toFloat(), center, paint)
                            else canvas.drawLine(center, 0f, center, height.toFloat(), paint)
                        }
                    }
                }
            }.apply {
                if (edge != null) {
                    val direction = if (across) "افقی" else "عمودی"
                    val status = if (owner == 0) "آزاد" else dotsSide(owner)
                    contentDescription = kit.n("خط $direction، ردیف ${row / 2 + 1}، ستون ${column / 2 + 1}، $status")
                    if (active && owner == 0) {
                        isFocusable = true
                        setOnClickListener { play(edge) }
                    }
                } else if (box && owner != 0) {
                    contentDescription = kit.n("مربع ردیف ${row / 2 + 1}، ستون ${column / 2 + 1}، ${dotsSide(owner)}")
                } else importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        }
        addView(kit.grid(cells, tiles, 0).apply { layoutDirection = View.LAYOUT_DIRECTION_LTR }, kit.spaced())
    }
}
