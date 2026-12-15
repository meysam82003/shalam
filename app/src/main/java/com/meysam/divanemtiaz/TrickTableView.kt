package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.min
import kotlin.math.roundToInt

/** Public table only. Input deliberately excludes every player's hand, estimates and pending proposals. */
internal class TrickTableView(context: Context, art: DeckArt, private val viewer: Int, private val turn: Int,
    private val names: List<String>, private val bots: List<Boolean>, private val counts: List<Int>,
    private val trick: List<Played>, private val trump: Int, private val blueBack: Boolean) : View(context) {
    private val ink = CourtInk(this,art)
    private val font = RoyalFonts.get(context,true)
    private val gold = 0xfff6d995.toInt()
    private val sea = 0xff6fffe1.toInt()
    private val felt = RadialGradient(180f,109f,188f,0xff20705c.toInt(),0xff063e39.toInt(),Shader.TileMode.CLAMP)
    private val rail = LinearGradient(0f,5f,0f,235f,
        intArrayOf(0xffb47f42.toInt(),0xff633522.toInt(),0xff371c19.toInt(),0xff84502c.toInt()),
        null, Shader.TileMode.CLAMP)
    private val seats = listOf(180f to 217f,318f to 120f,180f to 23f,42f to 120f)
    private val spots = listOf(180f to 159f,234f to 120f,180f to 81f,126f to 120f)
    private val seatLabels = names.mapIndexed { i,n ->
        val short = n.take(10).trimEnd()
        when(i) {
            viewer -> if (bots.count { !it } == 1) "شما" else short
            else -> short
        }
    }
    init {
        contentDescription = "نوبت ${names[turn]}. " + (0..3).joinToString("، ") { i ->
            val seat = (viewer+i)%4
            val role = listOf("پایین","راست","یار روبه‌رو","چپ")[i]
            val play = trick.find { it.seat == seat }
            "$role ${names[seat]} " + (play?.let { TableDesign.spoken(it.card) } ?: "")
        }
    }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = min(w*2f/3f,resources.displayMetrics.density*294).roundToInt()
        setMeasuredDimension(w,h)
    }
    private fun caption(c:Canvas,text:String,x:Float,y:Float,size:Float,limit:Float,color:Int) {
        val paint = ink.fill(color)
        paint.typeface = font
        paint.textSize = size
        val measured = paint.measureText(text)
        if (measured > limit) paint.textSize = size*limit/measured
        c.drawText(text,x,y,paint)
    }
    private fun seat(c: Canvas, id: Int) {
        val pos = TableDesign.position(viewer,id)
        val (x,y) = seats[pos]
        val active = turn == id
        val side = pos == 1 || pos == 3
        val accent = if (active) sea else if (side) 0xffffb89c.toInt() else gold
        val ax = if (side) x else x+43f
        val ay = if (side) y-20f else y
        val bx = if (side) x else x-12f
        val by = if (side) y+15f else y
        val half = if(side) 39f else 48f
        c.drawRoundRect(bx-half,by-16f,bx+half,by+16f,12f,12f,ink.fill(if(active) 0xff0b5049.toInt() else 0xff09272c.toInt()))
        c.drawRoundRect(bx-half,by-16f,bx+half,by+16f,12f,12f,ink.stroke(accent,if(active) 1.6f else .7f))
        val nameX = if(side) bx else bx-5f
        caption(c,seatLabels[id],nameX,by-1f,12.5f,70f,Color.WHITE)
        val role = when(pos) { 0->"من"; 2->"یار"; else->"حریف" }
        val status = if(active) "نوبت" else role
        caption(c,status+"  •  "+PersianText.digits(counts[id])+" برگ",nameX,by+11f,10f,68f,accent)
        c.drawCircle(ax,ay,20f,ink.fill(0xff10272b.toInt()))
        c.drawCircle(ax,ay,20f,ink.stroke(accent,if(active) 2.7f else 1.3f))
        ink.portrait(c,10001+id,ax,ay,36f)
    }
    private fun deck(c: Canvas) {
        val save = c.save()
        c.translate(180f,120f)
        for(i in -1..1) {
            val s=c.save()
            c.rotate(i*13f,0f,32f)
            c.drawRoundRect(-20f,-29f,20f,29f,4f,4f,ink.fill(0xffffebc0.toInt()))
            c.drawRoundRect(-18f,-27f,18f,27f,3f,3f,ink.fill(if (blueBack) 0xff192e55.toInt() else 0xff8c2133.toInt()))
            c.drawRoundRect(-15f,-24f,15f,24f,2f,2f,ink.stroke(gold,.85f))
            repeat(8) {
                c.rotate(45f)
                c.drawOval(-4f,-13f,4f,13f,ink.stroke(gold,.65f))
            }
            c.drawCircle(0f,0f,4f,ink.fill(gold))
            c.restoreToCount(s)
        }
        c.restoreToCount(save)
    }
    override fun onDraw(canvas: Canvas) {
        val c = canvas
        val scale = min(width/360f,height/240f)
        val save = c.save()
        c.translate((width-360*scale)/2f,0f)
        c.scale(scale,scale)
        ink.fill(Color.WHITE).shader = rail
        c.drawRoundRect(9f,15f,351f,225f,104f,104f,ink.p)
        c.drawRoundRect(10f,16f,350f,224f,103f,103f,ink.stroke(0xffd4a561.toInt(),1.5f))
        ink.fill(Color.WHITE).shader = felt
        c.drawRoundRect(19f,25f,341f,215f,95f,95f,ink.p)
        c.drawRoundRect(19f,25f,341f,215f,95f,95f,ink.stroke(0xffdfbb7a.toInt(),1.7f))
        c.drawRoundRect(26f,32f,334f,208f,88f,88f,ink.stroke(0x608ce7bc,1f))
        val mark = c.save()
        repeat(16) {
            c.rotate(22.5f,180f,120f)
            c.drawOval(156f,48f,204f,192f,ink.stroke(0x2271f4bf,.9f))
        }
        c.restoreToCount(mark)
        if (trick.isEmpty()) {
            if (trump >= 0) {
                c.drawCircle(180f,120f,36f,ink.fill(0x50102828))
                c.drawCircle(180f,120f,36f,ink.stroke(0x91edcf91.toInt(),1f))
                ink.suit(c,trump,180f,113f,16f,gold)
                caption(c,"حکم",180f,143f,12f,56f,gold)
            } else deck(c)
        }
        for (play in trick) {
            val pos = TableDesign.position(viewer,play.seat)
            val (x,y) = spots[pos]
            val s = c.save()
            c.rotate(listOf(-4f,7f,3f,-8f)[pos],x,y)
            ink.face(c,play.card,x,y,44f)
            c.restoreToCount(s)
        }
        for (id in names.indices) seat(c,id)
        c.restoreToCount(save)
    }
}
