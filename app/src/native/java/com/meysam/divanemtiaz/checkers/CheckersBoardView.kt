package com.meysam.divanemtiaz.checkers

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.TextView
import com.meysam.divanemtiaz.*
import kotlin.math.abs

internal const val CHECKERS_TITLE = "داما"
internal const val CHECKERS_VARIANT = "دامای انگلیسی • ۸×۸"

internal val checkersGuide = listOf(
    "هر بازیکن ۱۲ مهره دارد. قرمز شروع می‌کند. مهرهٔ ساده یک خانه روی قطر به جلو می‌رود. بازیکن سفید به سمت بالای صفحه حرکت می‌کند.",
    "اگر می‌توانید مهره‌ای بگیرید، گرفتن اجباری است. به خانهٔ خالی پشت مهرهٔ حریف بپرید. اگر همان مهره دوباره می‌تواند بگیرد، مسیر را کامل کنید. از میان مسیرهای مجاز می‌توانید هر کدام را انتخاب کنید.",
    "مهرهٔ ساده در آخرین ردیف شاه می‌شود و نوبت همان‌جا تمام می‌شود. شاه یک خانه روی قطر به جلو یا عقب می‌رود و می‌تواند در هر دو جهت بگیرد.",
    "اگر بازیکنِ صاحب نوبت حرکتی نداشته باشد، حریف برنده است. تکرار سه‌بارهٔ وضعیت با نوبت یکسان یا ۴۰ نوبت برای هر نفر بدون گرفتن یا پیشروی مهرهٔ ساده، مساوی است."
)

internal fun checkersSide(side: Int): String = if (side == 1) "قرمز" else "سفید"

internal fun PlayScreen.checkersBoard(
    position: CheckersPosition,
    selection: CheckersSelection,
    enabled: Boolean,
    tap: (Int) -> Unit
): View {
    val moves = if (enabled) position.legalMoves() else emptyList()
    val destinations = selection.next(moves)
    val starts = moves.mapTo(mutableSetOf()) { it.from }
    val columns = position.size
    return kit.panel(PanelStyle.RAISED, 5).apply {
        val result = position.result
        val message = when {
            result == null -> "نوبت ${checkersSide(position.turn)}" + if (position.mustCapture()) " • گرفتن اجباری" else ""
            result.winner != 0 -> "${checkersSide(result.winner)} برنده شد"
            result.reason == CheckersEnd.REPETITION -> "مساوی • تکرار سه‌بارهٔ وضعیت"
            else -> "مساوی • پایان مهلت پیشروی یا گرفتن"
        }
        addView(kit.text(message, TextStyle.HEADING, Royal.goldLight, Gravity.CENTER), kit.spaced())
        val grid = kit.grid(columns, List(columns * columns) { square ->
            val row = square / columns
            val col = square % columns
            val dark = (row + col) % 2 == 1
            val piece = selection.display(position, square)
            val selected = selection.selected(square)
            val possible = square in destinations
            val tokenColor = if (piece > 0) 0xFFFF777F.toInt() else 0xFFFFF1D2.toInt()
            val tile = object : TextView(host) {
                override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                    val side = MeasureSpec.getSize(widthMeasureSpec)
                    super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY))
                }
            }.apply {
                gravity = Gravity.CENTER
                includeFontPadding = false
                typeface = Typeface.DEFAULT_BOLD
                textSize = 23f
                text = when {
                    abs(piece) == 2 -> "♛"
                    piece != 0 -> "●"
                    possible -> "·"
                    else -> ""
                }
                setTextColor(if (piece != 0) tokenColor else Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(when {
                        selected -> 0xFF126C68.toInt()
                        dark -> 0xFF233850.toInt()
                        else -> 0xFF9C7D55.toInt()
                    })
                    if (possible || selected) setStroke(kit.dp(2), if (selected) Royal.goldLight else Royal.turquoiseLight)
                }
                contentDescription = "ردیف ${kit.n(row + 1)} ستون ${kit.n(col + 1)}، " + when {
                    piece == 0 -> if (possible) "خانهٔ مجاز" else "خالی"
                    else -> (if (abs(piece) == 2) "شاه " else "مهرهٔ ") + checkersSide(if (piece > 0) 1 else 2)
                }
                if (!dark) importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                if (enabled && selection.clickable(square, destinations, starts)) {
                    isFocusable = true
                    setOnClickListener { tap(square) }
                }
            }
            tile
        }, 0).apply { layoutDirection = View.LAYOUT_DIRECTION_LTR }
        addView(grid, kit.spaced())
        addView(kit.text("قرمز ${kit.n(position.count(1))}    •    سفید ${kit.n(position.count(2))}",
            TextStyle.LABEL_BOLD, Royal.ivory, Gravity.CENTER))
    }
}
