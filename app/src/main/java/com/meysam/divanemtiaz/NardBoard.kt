package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.roundToInt

internal class CheckerFlight(val before:NardPosition,val side:Int,val move:NardMove) {
    val hit=move.to!=0 && before.stack(move.to)== -side
}

/** Both hit coordinates and drawings use one 390 x 318 board. Point 1 is the lower right. */
internal class NardBoard(context:Context,private val g:NardGame,private val blue:Boolean,
    private val allowed:List<NardMove>,private val motion:PlayMotion?,
    private val path:CheckerFlight?,private val commit:(NardMove)->Unit):View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign=Paint.Align.CENTER
        typeface=RoyalFonts.get(context,true)
    }
    private val wood=LinearGradient(0f,0f,160f,318f,
        intArrayOf(0xffd7a460.toInt(),0xff764129.toInt(),0xff462219.toInt(),0xffa9703b.toInt()),null,Shader.TileMode.CLAMP)
    private val surface=RadialGradient(195f,159f,225f,
        if(blue) 0xff235588.toInt() else 0xff23665a.toInt(),0xff081925.toInt(),Shader.TileMode.CLAMP)
    private val gold=0xffecc37a.toInt()
    private val mint=0xff57ffe2.toInt()
    private val ink=0xff142035.toInt()
    private val cream=0xffffefd1.toInt()
    private var selected=if(allowed.firstOrNull()?.from==25) 25 else -1
    private var down= -1
    private var dragging=false
    private var px=0f
    private var py=0f
    private val b=g.board
    private fun x(p:Int):Float {
        val column=if(p>12) p-13 else 12-p
        return 23f+28*column+if(column>=6) 36 else 0
    }
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        val w=MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w,(w*318f/390f).roundToInt())
    }
    private fun point(x:Float,y:Float):Int {
        if(x in 177f..213f) return 25
        if(y in 137f..181f) return 0
        return (if(y<159f) 13..24 else 1..12).minBy { abs(this.x(it)-x) }
    }
    private fun color(c:Int):Paint=paint.apply { shader=null; color=c }
    private fun text(c:Canvas,s:String,x:Float,y:Float,size:Float,tint:Int=cream) {
        paint.textSize=size
        c.drawText(PersianText.digits(s),x,y,color(tint))
    }
    private val ivoryStone=RadialGradient(-4f,-6f,19f,0xfffffbdf.toInt(),0xffb68651.toInt(),Shader.TileMode.CLAMP)
    private val onyxStone=RadialGradient(-4f,-6f,19f,0xff556e90.toInt(),0xff060d18.toInt(),Shader.TileMode.CLAMP)
    private fun piece(c:Canvas,x:Float,y:Float,side:Int,count:Int=1) {
        c.drawCircle(x,y+2f,13f,color(0x80000000.toInt()))
        c.drawCircle(x,y,13f,color(if(side==1) gold else 0xff839dbd.toInt()))
        c.drawCircle(x,y-.7f,11.6f,color(if(side==1) cream else ink))
        val s=c.save()
        c.translate(x,y-.8f)
        paint.shader=if(side==1) ivoryStone else onyxStone
        c.drawCircle(0f,0f,10.6f,paint)
        paint.style=Paint.Style.STROKE
        paint.strokeWidth=.8f
        c.drawCircle(0f,0f,7.8f,color(if(side==1) 0x80a76b35.toInt() else 0x99091226.toInt()))
        c.drawArc(-7.3f,-7.3f,7.3f,7.3f,17f,135f,false,color(0x70ffffff))
        paint.style=Paint.Style.FILL
        c.restoreToCount(s)
        if(count>1) text(c,count.toString(),x,y+4f,14f,if(side==1) ink else cream)
    }
    private fun location(p:Int,side:Int,board:NardPosition):Pair<Float,Float> = when(p) {
        0 -> (if(side==1) 93f else 297f) to 159f
        25 -> 195f to (159f+side*51)
        else -> {
            val row=(abs(board.stack(p))-1).coerceIn(0,4)
            x(p) to if(p>12) 24f+row*23 else 294f-row*23
        }
    }
    private fun fly(c:Canvas,from:Pair<Float,Float>,to:Pair<Float,Float>,side:Int,t:Float) {
        val u=t*t*(3-2*t)
        val lift=4*t*(1-t)
        val x=from.first+(to.first-from.first)*u
        val y=from.second+(to.second-from.second)*u
        val bend=if(from.second<60 && to.second<60) 18f else -18f
        c.drawOval(x-14,y-7,x+14,y+11,color(0x60000000))
        piece(c,x,y+bend*lift,side)
    }
    override fun onDraw(c:Canvas) {
        val progress=motion?.fraction()?:1f
        val flight=path?.takeIf { progress<1f }
        val moving=if(dragging) down else flight?.move?.to
        val split=if(flight?.hit==true) .59f else 1f
        val save=c.save()
        c.scale(width/390f,height/318f)
        paint.shader=wood
        c.drawRoundRect(0f,0f,390f,318f,15f,15f,paint)
        for(start in listOf(9f,213f)) {
            paint.shader=surface
            c.drawRoundRect(start,8f,start+168,310f,6f,6f,paint)
        }
        for(i in 0..5) {
            val a=i+1f
            c.drawLine(18f,a,372f,a,color(if(i%2==0) 0x30fff2a1 else 0x40261109))
            c.drawLine(18f,318-a,372f,318-a,paint)
        }
        for(y in listOf(34f,284f)) {
            c.drawRoundRect(181f,y-10,209f,y+10,3f,3f,color(gold))
            c.drawRoundRect(192f,y-12,198f,y+12,2f,2f,color(0xffa4763d.toInt()))
            for(x in listOf(186f,204f)) for(k in listOf(-5,5)) c.drawCircle(x,y+k,1.5f,color(ink))
        }
        for(p in 1..24) {
            val top=p>=13
            val xx=x(p)
            val y=if(top) 9f else 309f
            val d=if(top) 1f else -1f
            val path=Path().apply { moveTo(xx-13f,y); lineTo(xx+13f,y); lineTo(xx,y+d*123); close() }
            val dest=allowed.any { it.from==selected && it.to==p }
            val src=allowed.any { it.from==p }
            c.drawPath(path,color(when {
                selected==p -> mint
                dest -> 0xff12d4a5.toInt()
                p%2==0 -> 0xffce9055.toInt()
                else -> 0xff954333.toInt()
            }))
            val side=if(b.stack(p)>0) 1 else -1
            val n=abs(b.stack(p))-if(moving==p) 1 else 0
            repeat(minOf(n,5)) { i ->
                piece(c,xx,y+d*(15f+i*23f),side,if(i==4 && n>5) n else 1)
            }
            val baseline=if(top) 143f else 184f
            if(dest || src) c.drawCircle(xx,baseline-4f,10f,color(if(dest || selected==p) mint else gold))
            text(c,p.toString(),xx,baseline,12f,if(src || dest) ink else cream)
        }
        for(side in listOf(-1,1)) {
            val flying=flight?.hit==true && side== -flight.side || dragging && down==25 && side==g.turn
            val n=b.bar(side)-if(flying) 1 else 0
            if(n>0) piece(c,195f,159f+side*51,side,n)
        }
        text(c,"×"+g.cube,195f,164f,14f)
        val off=allowed.any { it.from==selected && it.to==0 }
        text(c,if(off) "خروج" else "سفید  "+b.off(1),93f,164f,14f,if(off) mint else cream)
        text(c,"سیاه  "+b.off(-1),297f,164f,14f)
        if(flight!=null) {
            val s=flight.side
            val m=flight.move
            val dest=location(m.to,s,b)
            if(flight.hit) fly(c,dest,location(25,-s,b),-s,((progress-split)/(1-split)).coerceIn(0f,1f))
            fly(c,location(m.from,s,flight.before),dest,s,minOf(1f,progress/split))
            postInvalidateOnAnimation()
        }
        if(dragging) piece(c,px,py,g.turn)
        c.restoreToCount(save)
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        if(allowed.isEmpty() || motion?.running==true) return false
        px=e.x*390f/width
        py=e.y*318f/height
        val p=point(px,py)
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                down=p
                if(allowed.any { it.from==p } && allowed.none { it.from==selected && it.to==p }) selected=p
                if(down==selected) parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> dragging=down==selected
            MotionEvent.ACTION_UP -> {
                dragging=false
                parent?.requestDisallowInterceptTouchEvent(false)
                val move=allowed.filter { it.from==selected && it.to==p }.minByOrNull { it.die }
                if(move!=null) commit(move)
                else selected=if(allowed.any { it.from==p }) p else -1
            }
            MotionEvent.ACTION_CANCEL -> { dragging=false; selected= -1 }
        }
        invalidate()
        return true
    }
}
