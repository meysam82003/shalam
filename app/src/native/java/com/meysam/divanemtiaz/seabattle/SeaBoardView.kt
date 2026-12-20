package com.meysam.divanemtiaz.seabattle

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.meysam.divanemtiaz.*

internal const val SEA_TITLE = "نبرد دریایی"
internal fun seaSide(side: Int) = if (side == 1) "کهربایی" else "فیروزه‌ای"

internal fun PlayScreen.seaGrid(fleet: SeaFleet?, shots: List<SeaShot>, active: Boolean,
                                legal: (Int) -> Boolean = { true }, tap: (Int) -> Unit = {}): View {
    val byCell = shots.associateBy { it.cell }
    val sunk = shots.flatMap { it.sunk }.toSet()
    val occupied = fleet?.occupied.orEmpty()
    val cells = List<View>(SeaRules.AREA) { cell ->
        val shot = byCell[cell]
        val playable = active && shot == null && legal(cell)
        val color = when {
            cell in sunk -> 0xFF8A303D.toInt()
            shot?.hit == true -> 0xFFB04637.toInt()
            shot != null -> 0xFF4F6877.toInt()
            cell in occupied -> 0xFF1C7077.toInt()
            else -> 0xFF213F59.toInt()
        }
        val state = when {
            cell in sunk -> "غرق‌شده"
            shot?.hit == true -> "برخورد"
            shot != null -> "خطا"
            cell in occupied -> "ناو"
            else -> "آب"
        }
        object : TextView(host) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val side = MeasureSpec.getSize(widthMeasureSpec)
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY))
            }
        }.apply {
            background = GradientDrawable().apply { setColor(color); cornerRadius = kit.dp(4).toFloat() }
            gravity = Gravity.CENTER
            includeFontPadding = false
            textSize = 20f
            setTextColor(Color.WHITE)
            text = when {
                cell in sunk -> "×"
                shot?.hit == true -> "✦"
                shot != null -> "·"
                cell in occupied -> "▰"
                else -> ""
            }
            contentDescription = kit.n("ردیف ${cell / SeaRules.SIZE + 1}، ستون ${cell % SeaRules.SIZE + 1}، $state")
            if (playable) {
                isFocusable = true
                setOnClickListener { tap(cell) }
            }
        }
    }
    return kit.grid(SeaRules.SIZE, cells, 2).apply { layoutDirection = View.LAYOUT_DIRECTION_LTR }
}

internal fun PlayScreen.addDeployment(container: LinearLayout, fleet: SeaFleet, vertical: Boolean, changeDirection: () -> Unit,
                                      changeFleet: (SeaFleet) -> Unit) = with(container) {
    val length = fleet.nextLength
    if (length != null) {
        val direction = if (vertical) "عمودی" else "افقی"
        addView(kit.text(kit.n("مبدأ ناو $length خانه‌ای را انتخاب کنید. چینش $direction است.")), kit.spaced())
        addView(kit.button("تغییر جهت • $direction", ButtonKind.SECONDARY, onClick = changeDirection), kit.spaced())
    }
    addView(seaGrid(fleet, emptyList(), length != null, { at ->
        length != null && SeaRules.line(at, length, vertical)?.none { it in fleet.occupied } == true
    }) { at -> changeFleet(fleet.place(at, vertical)) }, kit.spaced())
    if (fleet.ships.isNotEmpty()) addView(kit.button("برداشتن آخرین ناو", ButtonKind.SECONDARY) {
        changeFleet(fleet.removeLast())
    }, kit.spaced())
    addView(kit.button("چینش تصادفی", ButtonKind.SECONDARY) { changeFleet(SeaFleet.random()) }, kit.spaced())
}
