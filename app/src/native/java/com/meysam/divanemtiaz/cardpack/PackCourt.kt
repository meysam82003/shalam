package com.meysam.divanemtiaz.cardpack

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import android.view.ViewGroup
import com.meysam.divanemtiaz.CourtInk
import com.meysam.divanemtiaz.DeckArt
import com.meysam.divanemtiaz.FanLayout
import com.meysam.divanemtiaz.RoyalFonts
import com.meysam.divanemtiaz.TableDesign
import kotlin.math.min
import kotlin.math.roundToInt

internal data class PackSeat(val name: String, val detail: String, val active: Boolean, val avatar: Int)

/** The card pack's table takes public labels and public center content only. Seat order starts at the viewer. */
internal class PackCourt(context: Context, private val seats: List<PackSeat>, center: View, poker: Boolean = false) : ViewGroup(context) {
    private val density = resources.displayMetrics.density
    private val ink = CourtInk(this, DeckArt.QAJAR)
    private val font = RoyalFonts.get(context, true)
    private val felt = RadialGradient(170f, 104f, 188f,
        if (poker) 0xff224f64.toInt() else 0xff226d5a.toInt(),
        if (poker) 0xff0a2133.toInt() else 0xff07352c.toInt(), Shader.TileMode.CLAMP)
    private val rail = LinearGradient(0f, 16f, 0f, 218f,
        intArrayOf(0xffc59150.toInt(), 0xff68422a.toInt(), 0xff432719.toInt()), null, Shader.TileMode.CLAMP)
    private val gold = 0xffeed294.toInt()
    private val aqua = 0xff78f7d8.toInt()
    private val ornament = Path().apply {
        for (i in 0..15) {
            moveTo(180f, 117f)
            val t = i * Math.PI / 8
            val x = kotlin.math.cos(t).toFloat()
            val y = kotlin.math.sin(t).toFloat()
            cubicTo(180f+89f*x-22f*y,117f+66f*y+18f*x,180f+89f*x+22f*y,117f+66f*y-18f*x,180f,117f)
        }
    }

    private val positions = when (seats.size) {
        1 -> listOf(180f to 207f)
        2 -> listOf(180f to 207f, 180f to 29f)
        3 -> listOf(180f to 207f, 293f to 60f, 67f to 60f)
        4 -> listOf(180f to 207f, 303f to 117f, 180f to 29f, 57f to 117f)
        5 -> listOf(180f to 207f, 303f to 141f, 246f to 37f, 114f to 37f, 57f to 141f)
        else -> listOf(180f to 207f, 303f to 139f, 280f to 48f, 180f to 24f, 80f to 48f, 57f to 139f)
    }

    init {
        require(seats.size in 1..6)
        setWillNotDraw(false)
        addView(center)
    }

    private fun scale(w: Int) = min(w / 360f, density * 1.26f)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val scale = scale(width)
        val centerWidth = (scale * if (seats.size >= 4) 184 else 240).roundToInt()
        getChildAt(0).measure(MeasureSpec.makeMeasureSpec(centerWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec((scale * 126).roundToInt(), MeasureSpec.AT_MOST))
        setMeasuredDimension(width, (scale * 238).roundToInt())
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val child = getChildAt(0)
        val x = (width-child.measuredWidth)/2
        val y = (scale(width)*117).roundToInt()-child.measuredHeight/2
        child.layout(x,y,x+child.measuredWidth,y+child.measuredHeight)
    }

    override fun onDraw(canvas: Canvas) {
        val scale = scale(width)
        val saved = canvas.save()
        canvas.translate((width-360f*scale)/2, 0f)
        canvas.scale(scale,scale)
        ink.fill(Color.WHITE).shader = rail
        canvas.drawOval(9f,16f,351f,221f,ink.p)
        canvas.drawOval(9f,16f,351f,221f,ink.stroke(0xffd5ab73.toInt(),1.7f))
        ink.fill(Color.WHITE).shader = felt
        canvas.drawOval(18f,25f,342f,212f,ink.p)
        canvas.drawOval(18f,25f,342f,212f,ink.stroke(gold,1.3f))
        canvas.drawOval(24f,30f,336f,207f,ink.stroke(0x687bc8b1,.9f))
        canvas.drawPath(ornament,ink.stroke(0x447fceb1,.85f))
        for (p in listOf(68f to 54f,292f to 54f,68f to 181f,292f to 181f)) canvas.drawCircle(p.first,p.second,1.9f,ink.fill(gold))
        for ((i, seat) in seats.withIndex()) drawSeat(canvas, seat, positions[i], i == 0)
        canvas.restoreToCount(saved)
    }

    private fun drawSeat(canvas: Canvas, seat: PackSeat, pos: Pair<Float,Float>, mine: Boolean) {
        val (x,y) = pos
        val side = x < 97f || x > 263f
        val border = if (seat.active) aqua else gold
        val halfWidth = if (side) 43f else 49f
        val labelY = if (side) y + 16f else y
        val avatarX = if (side) x else x + 47f
        val avatarY = if (side) y - 15f else y
        canvas.drawRoundRect(x-halfWidth,labelY-14f,x+halfWidth,labelY+16f,10f,10f,
            ink.fill(if (seat.active) 0xff0f5149.toInt() else 0xff102b32.toInt()))
        canvas.drawRoundRect(x-halfWidth,labelY-14f,x+halfWidth,labelY+16f,10f,10f,ink.stroke(border,if(seat.active) 2f else .9f))
        val labelX = if (side) x else x - 5f
        label(canvas, seat.name, labelX, labelY-1f, 12.8f, 71f, Color.WHITE)
        label(canvas, seat.detail, labelX, labelY+11f, 9.5f, 73f, border)
        canvas.drawCircle(avatarX,avatarY,18f,ink.fill(0xff132b37.toInt()))
        val clip = canvas.save()
        canvas.clipPath(Path().apply { addCircle(avatarX,avatarY,17.4f,Path.Direction.CW) })
        ink.portrait(canvas,seat.avatar,avatarX,avatarY,36f)
        canvas.restoreToCount(clip)
        canvas.drawCircle(avatarX,avatarY,18f,ink.stroke(border,if(seat.active) 2.4f else 1.1f))
        if (seat.active || mine) {
            canvas.drawCircle(avatarX+13f,avatarY+13f,5.1f,ink.fill(0xff102732.toInt()))
            canvas.drawCircle(avatarX+13f,avatarY+13f,3.8f,ink.fill(border))
        }
    }

    private fun label(canvas: Canvas, text: String, x: Float, y: Float, size: Float, limit: Float, color: Int) {
        val paint=ink.fill(color)
        paint.typeface=font
        paint.textSize=size
        val measured=paint.measureText(text)
        if (measured>limit) paint.textSize*=limit/measured
        canvas.drawText(text,x,y,paint)
    }

    override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.text = seats.joinToString("، ") { seat -> "${seat.name} ${seat.detail}" }
    }
}

/** Real card children keep focus and clicks for screen readers. Use another row for unusually large hands. */
internal class PackFan(context: Context, private val cards: List<Int>, private val selected: Set<Int> = emptySet(),
    private val legal: Set<Int>? = null, private val play: ((Int) -> Unit)? = null) : ViewGroup(context) {
    private val density = resources.displayMetrics.density
    private lateinit var poses: List<FanLayout.Pose>
    private var cardSize = 0

    init {
        clipChildren = false
        for (id in cards) addView(object : View(context) {
            private val ink = CourtInk(this, DeckArt.QAJAR)
            init {
                contentDescription = TableDesign.spoken(id)
                if (play != null && (legal == null || id in legal)) {
                    isFocusable = true
                    setOnClickListener { play.invoke(id) }
                }
            }
            override fun onDraw(canvas: Canvas) {
                val w = width.toFloat()
                ink.face(canvas,id,w/2,height/2f,w,id in selected)
                if (legal != null && id !in legal)
                    canvas.drawRoundRect(0f,1f,w,height-1f,w*.1f,w*.1f,ink.fill(0x740c2129))
            }
        })
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width=MeasureSpec.getSize(widthMeasureSpec)
        val fan=FanLayout(width.toFloat(),density,cards,null,true,152f*density)
        poses=fan.cards.map { if(it.id in selected) it.copy(y=it.y-it.w*.20f) else it }
        cardSize=poses.firstOrNull()?.w?.roundToInt() ?: 0
        for(i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(cardSize,MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec((cardSize*1.44f).roundToInt(), MeasureSpec.EXACTLY))
        setMeasuredDimension(width,fan.height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        poses.forEachIndexed { index, pose ->
            val card=getChildAt(index)
            val x=(pose.x-card.measuredWidth/2f).roundToInt()
            val y=(pose.y-card.measuredHeight/2f).roundToInt()
            card.layout(x,y,x+card.measuredWidth,y+card.measuredHeight)
            card.rotation=pose.degrees
        }
    }

    /** The top-left index is still visible when the neighboring card overlaps the body. */
    internal fun exposedIndex(id: Int): Pair<Float,Float>? = poses.find { it.id==id }?.corner()
}
