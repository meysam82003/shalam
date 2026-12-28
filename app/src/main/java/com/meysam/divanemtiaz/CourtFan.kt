package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

/** Painter order and inverse hit-testing share the very same rotated rectangles. */
internal class FanLayout(val width: Float, val density: Float, val ids: List<Int>, raised: Int?, fan: Boolean, maxHeight: Float=Float.MAX_VALUE, marked:Set<Int> = emptySet()) {
    data class Pose(val id: Int, val x: Float, val y: Float, val degrees: Float, val w: Float) {
        private val a = degrees * PI / 180
        private val ca = cos(a).toFloat()
        private val sa = sin(a).toFloat()
        fun contains(px: Float, py: Float): Boolean {
            val dx = px-x
            val dy = py-y
            return abs(dx*ca+dy*sa) <= w*.5f && abs(dy*ca-dx*sa) <= w*.72f
        }
        fun corner() = (x - w*.335f*ca + w*.53f*sa) to (y - w*.335f*sa - w*.53f*ca)
    }
    private val n = ids.size
    private val spread = if (fan) min(14f,(n-1).coerceAtLeast(0)*2.6f) else 0f
    private val ratio = if(fan) 2.23f else 1.84f
    private val w = minOf(94*density,maxHeight/ratio,width/((n-1).coerceAtLeast(0)*.342f+1.45f))
    private val pitch = min(w*.85f,(width-1.44f*w)/max(1,n-1))
    val height = (w * ratio).roundToInt()
    val cards = ids.mapIndexed { i,id ->
        val lane = i-(n-1)/2f
        val f = 2f*lane/max(1,n-1)
        Pose(id,width/2f+pitch*lane,w*((if (fan) 1.07f + .255f*f*f else 1f) -
            when(id) { raised -> .235f; in marked -> .16f; else -> 0f }), f*spread,w)
    }
    fun hit(x: Float,y: Float): Int? = cards.lastOrNull { it.contains(x,y) }?.id
    fun index(x: Float) = if (n<2 || pitch<=0) 0 else
        ((x-width/2)/pitch+(n-1)/2f).roundToInt().coerceIn(0,n-1)
}

internal class CourtFan(context: Context, private val look: TableLook, private val ids: List<Int>,
    private val raised: Int?, private val legal: List<Int>?, private val dealAt: Long,
    private val trump:Int, private val pick: (Int)->Unit, private val reorder: (List<Int>)->Unit): View(context) {
    var marked:Set<Int> = emptySet()
    private val ink = CourtInk(this,look.art)
    private val scale = resources.displayMetrics.density
    private lateinit var fan: FanLayout
    private var target: Int? = null
    private var start = 0f
    private var dx = 0f
    private var startY = 0f
    private var movingIds=emptyList<Int>()
    init {
        contentDescription = ids.joinToString("، ") { TableDesign.spoken(it) }
        isHapticFeedbackEnabled = look.vibration
    }
    override fun onMeasure(widthMeasureSpec: Int,heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val dm=resources.displayMetrics
        val budget=if(MeasureSpec.getMode(heightMeasureSpec)==MeasureSpec.EXACTLY) MeasureSpec.getSize(heightMeasureSpec).toFloat() else if(dm.widthPixels>dm.heightPixels && dm.widthPixels>=560*scale)
            (dm.heightPixels-274*scale).coerceIn(84*scale,170*scale) else
            minOf(146*scale,max(106*scale,dm.heightPixels*.188f))
        fan=FanLayout(w.toFloat(),scale,ids,raised,look.fan,budget,marked)
        setMeasuredDimension(w,budget.roundToInt())
    }
    fun onScreen(id:Int):FanLayout.Pose? {
        if(!::fan.isInitialized) return null
        val card=fan.cards.find { it.id==id }?:return null
        val origin=IntArray(2)
        getLocationOnScreen(origin)
        val scale=boardScale()
        return card.copy(x=card.x*scale+origin[0],y=card.y*scale+origin[1],w=card.w*scale)
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                target=fan.hit(e.x,e.y) ?: return false
                start=e.x; startY=e.y; dx=0f; movingIds=emptyList()
            }
            MotionEvent.ACTION_MOVE -> {
                if (target==null) return false
                dx=e.x-start
                if(abs(dx)>9*scale && movingIds.isEmpty()) {
                    val id=target?:return false
                    movingIds=if(e.eventTime-downAt>=400L)
                        ids.filter { Tricks.suit(it,trump)==Tricks.suit(id,trump) } else listOf(id)
                }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { target=null; dx=0f; invalidate() }
            MotionEvent.ACTION_UP -> {
                val id = target ?: return false
                target=null; dx=0f; invalidate()
                if (abs(e.x-start)>10*scale) {
                    val group=movingIds.ifEmpty { listOf(id) }
                    val slot=fan.index(e.x)
                    val at=if(slot==ids.lastIndex) ids.size else slot-group.indexOf(id).coerceAtLeast(0)
                    reorder(TableDesign.relocate(ids,group,at,trump))
                } else if (abs(e.y-startY)<12*scale) {
                    if (e.eventTime-downAt>=450L) look.zoom(id) else pick(id)
                }
            }
        }
        if (e.actionMasked == MotionEvent.ACTION_DOWN) downAt=e.eventTime
        return true
    }
    private var downAt=0L
    override fun onDraw(c: Canvas) {
        val elapsed = SystemClock.uptimeMillis()-dealAt
        if(dealAt!=0L && elapsed<0){postInvalidateOnAnimation();return}
        val duration = look.duration*3.4f
        val dragging = if(abs(dx)>9*scale && target!=null) movingIds else emptyList()
        fun draw(card: FanLayout.Pose, index: Int) {
            val moving = card.id in dragging
            val t = if (duration<=0 || dealAt==0L) 1f else
                ((elapsed-look.duration*1.25f)/duration*1.85f - .85f*index/max(1,ids.size-1)).coerceIn(0f,1f)
            val progress=1f-(1f-t)*(1f-t)
            val x=width*.5f+(card.x-width*.5f)*progress+if(moving) dx else 0f
            val y=card.y-(if(moving) card.w*.16f else 0f)
            val valid = legal==null || card.id in legal
            val save=c.save()
            c.rotate(card.degrees*progress,x,y)
            val w=card.w*(.82f+.18f*progress)
            ink.face(c,card.id,x,y,w,card.id==raised || card.id in marked,legal!=null && valid)
            if (card.id in marked) {
                val cx=x-w*.34f
                val cy=y+w*.1f
                c.drawCircle(cx,cy,w*.125f,ink.fill(0xff075246.toInt()))
                c.drawCircle(cx,cy,w*.08f,ink.fill(0xffffd773.toInt()))
            }
            if (!valid) c.drawRoundRect(x-w*.5f,y-w*.72f,x+w*.5f,y+w*.72f,w*.10f,w*.10f,ink.fill(0x98091c25.toInt()))
            c.restoreToCount(save)
            if (t<1f) postInvalidateOnAnimation()
        }
        fan.cards.forEachIndexed { i,card -> if(card.id !in dragging) draw(card,i) }
        if(dragging.isNotEmpty()) fan.cards.forEachIndexed { i,card -> if(card.id in dragging) draw(card,i) }
    }
}

internal class CourtMotion {
    var moment:TableMoment?=null
    var dealAt=SystemClock.uptimeMillis()
    fun startLottery(cards:List<Int>,seat:Int,step:Int) {
        val draw=TableMoment(SystemClock.uptimeMillis(),seat,cards,step)
        moment=draw
        dealAt=draw.end
    }
    fun pending()=( (moment?.end?:0L)-SystemClock.uptimeMillis()).coerceAtLeast(0L)
    var pickupAt=0L
    var pickupSeat=0
    fun pickup(seat:Int) { moment=null;pickupAt=SystemClock.uptimeMillis(); pickupSeat=seat; dealAt=0L }
    var playAt=0L
    var collection: List<Played> = emptyList()
    var source:FanLayout.Pose?=null
    fun remaining(duration:Int):Long {
        if(playAt==0L || duration==0) return 0L
        return (playAt + duration*(if(collection.isEmpty()) 1L else 4L)-SystemClock.uptimeMillis()).coerceAtLeast(0)
    }
    fun next() { moment=null;pickupAt=0L; source=null; dealAt=SystemClock.uptimeMillis(); playAt=0L; collection=emptyList() }
    fun played(completed: List<Played>,start:FanLayout.Pose?=null) {
        moment=null
        source=start
        playAt=SystemClock.uptimeMillis()
        collection=completed
    }
}
