package com.meysam.divanemtiaz

import android.graphics.*
import kotlin.math.*

/** Side view of a right-handed grip. The fingers curl only when the two palms meet. */
internal class RoyalHandshake {
    private val brush=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeJoin=Paint.Join.ROUND
        strokeCap=Paint.Cap.ROUND
    }
    private val path=Path()
    private fun silk(vararg colors:Int)=LinearGradient(0f,-16f,0f,17f,colors,null,Shader.TileMode.CLAMP)
    private val coats=arrayOf(
        silk(0xff568cdc.toInt(),0xff2456aa.toInt(),0xff0f3678.toInt(),0xff081d44.toInt()),
        silk(0xff43cfc0.toInt(),0xff148e88.toInt(),0xff075a56.toInt(),0xff033334.toInt()))
    private val metal=silk(0xfff8b13a.toInt(),0xfffff5ac.toInt(),0xffb96514.toInt(),0xffffd964.toInt())
    private val linen=silk(Color.WHITE,0xfffcf8eb.toInt(),0xffacbace.toInt())
    private val face=silk(0xffffedc4.toInt(),0xffffcb91.toInt(),0xffe69160.toInt(),0xffba6142.toInt())
    private val far=silk(0xfff6bd84.toInt(),0xffdc8757.toInt(),0xffaf5534.toInt(),0xff823a2b.toInt())
    private val glint=0x9ffff6cb.toInt()
    private val crease=0x855b291e.toInt()
    private val rim=0xff783b28.toInt()
    private fun pen(color:Int,w:Float=0f,ink:Shader?=null)=brush.apply{
        shader=ink;this.color=color;style=if(w>0)Paint.Style.STROKE else Paint.Style.FILL;strokeWidth=w
    }
    private fun Canvas.fill(ink:Shader,edge:Int=rim){
        path.close();drawPath(path,pen(Color.WHITE,ink=ink));drawPath(path,pen(edge,.82f))
    }
    private fun Canvas.sleeve(id:Int,x:Float,y:Float){
        // Pivot each sleeve at the wrist, letting the elbows stay at the team seats.
        save();translate(x,y)
        if(id==1)scale(-1f,1f)
        rotate(-13f-y*.65f)
        path.rewind();path.moveTo(-44f,-18f);path.lineTo(-1f,-10f);path.lineTo(-1f,11f)
        path.lineTo(-43f,17f);path.quadTo(-49f,0f,-44f,-18f);fill(linen,0xffb0b6bd.toInt())
        path.rewind();path.moveTo(-55f,-21f);path.lineTo(-9f,-14f)
        path.cubicTo(-6f,-13f,-6f,11f,-10f,14f);path.lineTo(-55f,20f)
        path.quadTo(-62f,0f,-55f,-21f);fill(coats[id],0xff16365a.toInt())
        drawLine(-13f,-13f,-13f,13f,pen(Color.WHITE,2.1f,metal))
        drawLine(-16f,-14f,-16f,14f,pen(Color.WHITE,.8f,metal))
        drawLine(-47f,-18f,-17f,-13f,pen(0x66ffffff,.8f))
        for(i in 0..1){
            val a=-22f-i*7
            drawCircle(a,8f,2.6f,pen(0x88081b34.toInt()))
            drawCircle(a,7.3f,2.2f,pen(0xffffbe49.toInt()))
            drawCircle(a-.45f,6.65f,1f,pen(glint))
        }
        restore()
    }
    private fun Canvas.palm(d:Float,g:Float){
        save();translate(d,0f)
        path.rewind();path.moveTo(40f,-8f);path.lineTo(27f,-10f)
        path.cubicTo(16f,-17f,10f,-18f,0f,-14f)
        path.lineTo(-22f,1f);path.quadTo(-30f,6f,-22f,13f)
        path.lineTo(3f,23f);path.quadTo(18f,21f,31f,11f)
        path.lineTo(40f,11f);fill(far)
        restore()
        save();translate(-d,0f)
        // The near thumb rises behind the far thumb.
        path.rewind();path.moveTo(-26f,-7f);path.lineTo(-10f,-15f)
        path.cubicTo(-5f,-18f,5f,-23f,8f,-19f)
        path.quadTo(12f,-12f,-13f,-3f);fill(face)
        path.rewind();path.moveTo(-40f,-9f);path.lineTo(-30f,-10f)
        path.cubicTo(-21f,-13f,-13f,-19f,-4f,-14f)
        path.lineTo(14f,-4f);path.lineTo(3f,18f)
        path.quadTo(-2f,24f,-28f,11f);path.lineTo(-40f,11f);fill(face)
        for(i in 3 downTo 0){
            save();translate(5f-i*4,-5.7f+i*6)
            rotate(9f+g*(27f-i*2))
            val len=23f-i*1.5f-(if(i==3)4f else 0f)-g*2.7f
            path.rewind();path.moveTo(-4f,-4.5f);path.lineTo(len-3,-4.2f)
            path.cubicTo(len+3,-4f,len+3,4f,len-2,4.4f)
            path.lineTo(-1f,4.4f)
            drawPath(path,pen(0xffffc08b.toInt()))
            drawPath(path,pen(0x9d8a4228.toInt(),1f))
            drawLine(0f,-2.8f,len-3,-2.8f,pen(glint,1.05f))
            drawLine(len-5,1.3f,len-4.4f,3.8f,pen(crease,.65f))
            restore()
        }
        path.rewind();path.moveTo(-31f,-8.5f);path.quadTo(-15f,-15f,-10f,-13.6f)
        drawPath(path,pen(glint,1.6f))
        restore()
    }
    private fun Canvas.clasp(d:Float,g:Float){
        save();translate(d,0f)
        for(i in 0..3){
            save();translate(-23f+i*6.4f,9f+i*3.35f)
            rotate(14f+g*35f)
            val h=12f-5f*g
            path.rewind();path.moveTo(-4.3f,2f);path.lineTo(-4f,-h+3)
            path.cubicTo(-3f,-h-3,4f,-h-2,4f,2f-h)
            path.lineTo(4f,2f);path.cubicTo(3f,8f,-4f,8f,-4.3f,2f);fill(far)
            drawRoundRect(-2.2f,-h+1,2.3f,-h+5,1.5f,1.5f,pen(0xfff1aa7d.toInt()))
            restore()
        }
        rotate(-23f*(1-g),16f,-12f)
        path.rewind();path.moveTo(23f,-11f)
        path.cubicTo(17f,-16f,8f,-19f,3f,-16f)
        path.lineTo(-11f,-8f);path.cubicTo(-16f,-4f,-10f,2f,-4f,0f)
        path.lineTo(7f,-5f);path.quadTo(11f,-3f,15f,-4f)
        drawPath(path,pen(Color.WHITE,ink=far));drawPath(path,pen(rim,.85f))
        drawLine(3f,-14.5f,11f,-15f,pen(glint,1.2f))
        rotate(-30f,-8f,-5f)
        drawRoundRect(-11.5f,-8.5f,-5f,-4f,1.8f,1.8f,pen(0xfff7bc91.toInt()))
        restore()
    }
    fun draw(c:Canvas,seconds:Float,spread:Float){
        val approach=ease((seconds-.18f)/.72f)*(1-ease((seconds-2.67f)/.64f))
        val grip=ease((seconds-.8f)/.32f)*(1-ease((seconds-2.46f)/.34f))
        val bounce=sin((seconds-1.08f)*9f)*8.8f*grip*(1-ease((seconds-1.52f)/.94f))
        val d=(1-approach)*38f
        c.save()
        c.scale(spread,spread)
        c.translate(0f,bounce)
        c.rotate(bounce*.38f)
        c.palm(d,grip)
        c.clasp(d,grip)
        c.sleeve(0,-37f-d,bounce)
        c.sleeve(1,37f+d,bounce)
        c.restore()
    }
}
