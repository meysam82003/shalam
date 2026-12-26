package com.meysam.divanemtiaz

import android.graphics.*
import kotlin.math.*

/** A single crown, split into two independently rotated halves along a zigzag seam. */
internal class HokmCrown {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val metal=LinearGradient(0f,-34f,0f,33f,intArrayOf(0xfff0a432.toInt(),0xffffeb8f.toInt(),
        0xffc9781a.toInt(),0xffffd96c.toInt()),null,Shader.TileMode.CLAMP)
    private val outline=Path().apply {
        moveTo(-38f,22f);lineTo(-47f,-23f);quadTo(-17f,9f,0f,-35f)
        quadTo(17f,9f,47f,-23f);lineTo(38f,22f);close()
        addRoundRect(-38f,24f,38f,33f,4f,4f,Path.Direction.CW)
    }
    private val slices=List(2) { side->
        val x=if(side==0)-60f else 60f
        Path().apply {
            moveTo(0f,-52f);lineTo(2f,-20f);lineTo(-6f,-6f);lineTo(6f,2f)
            lineTo(-3f,14f);lineTo(4f,25f);lineTo(0f,45f);lineTo(x,45f);lineTo(x,-52f);close()
        }
    }
    private fun face(c:Canvas) {
        paint.style=Paint.Style.STROKE
        paint.strokeWidth=3f
        paint.color=0xff7c4213.toInt()
        c.drawPath(outline,paint)
        paint.style=Paint.Style.FILL
        paint.shader=metal
        c.drawPath(outline,paint)
        for(i in -1..1)c.drawCircle(47f*i,if(i==0)-35f else -23f,5.2f,paint)
        paint.shader=null
        paint.color=0xfffff4bc.toInt()
        c.drawCircle(0f,4f,8.5f,paint)
        paint.color=0xffb02536.toInt()
        c.drawCircle(0f,4f,6f,paint)
    }
    fun draw(c:Canvas,x:Float,y:Float,width:Float,crack:Float=0f) {
        c.save()
        c.translate(x,y)
        c.scale(width/104f,width/104f)
        if(crack<=0f) face(c) else {
            for(side in 0..1) {
                val dir=side*2-1
                c.save()
                c.translate(dir*crack*36f,crack*crack*51f)
                c.rotate(dir*crack*38f)
                c.clipPath(slices[side])
                face(c)
                c.restore()
            }
            paint.color=0xffffc755.toInt()
            for(i in 0..13) {
                val a=i*2.4f
                val r=crack*(55f+i%4*10)
                c.drawCircle(cos(a)*r,sin(a)*r+crack*crack*25f,2.4f*(1-crack),paint)
            }
        }
        c.restore()
    }
}
