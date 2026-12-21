package com.meysam.divanemtiaz

import android.graphics.*

internal class CourtFelt(private val ink:CourtInk, feltIndex:Int, private val quality:Int) {
    private val cloth = when(feltIndex) {
        1 -> 0xff354e94.toInt() to 0xff0c1739.toInt()
        2 -> 0xff95394a.toInt() to 0xff360f24.toInt()
        else -> 0xff26836a.toInt() to 0xff04352e.toInt()
    }
    private val felt = RadialGradient(174f,102f,176f,cloth.first,cloth.second,Shader.TileMode.CLAMP)
    private val weave = Path().apply {
        for (i in 0..36) {
            val x = 180f + (i-18)*8.5f
            val span = kotlin.math.sqrt(1f-(i-18)*(i-18)/340f)*81f
            moveTo(x-10f,120f-span); lineTo(x+10f,120f+span)
            moveTo(x+10f,120f-span); lineTo(x-10f,120f+span)
        }
    }
    private val rail = LinearGradient(0f,5f,0f,235f,
        intArrayOf(0xffb47f42.toInt(),0xff633522.toInt(),0xff371c19.toInt(),0xff84502c.toInt()),
        null, Shader.TileMode.CLAMP)

    fun draw(c:Canvas,height:Float=240f) {
        val transform=c.save()
        c.scale(1f,height/240f)
        ink.fill(Color.WHITE).shader = rail
        c.drawRoundRect(9f,15f,351f,225f,104f,104f,ink.p)
        c.drawRoundRect(10f,16f,350f,224f,103f,103f,ink.stroke(0xffd4a561.toInt(),1.5f))
        ink.fill(Color.WHITE).shader = felt
        c.drawRoundRect(19f,25f,341f,215f,95f,95f,ink.p)
        c.drawRoundRect(19f,25f,341f,215f,95f,95f,ink.stroke(0xffdfbb7a.toInt(),1.7f))
        c.drawRoundRect(26f,32f,334f,208f,88f,88f,ink.stroke(0x608ce7bc,1f))
        if(quality>0) {
            c.drawPath(weave,ink.stroke(0x15ecdac6,.42f))
            val railSave=c.save()
            repeat(40) { i ->
                val angle=i*Math.PI/20
                val x=180f+155f*kotlin.math.cos(angle).toFloat()
                val y=120f+100f*kotlin.math.sin(angle).toFloat()
                if(kotlin.math.abs(x-180)>64f && kotlin.math.abs(x-180)<104f)
                    c.drawCircle(x,y,1.65f,ink.fill(0xddecbe79.toInt()))
            }
            c.restoreToCount(railSave)
        }
        if (quality==2) {
            repeat(4) { i ->
                val h=i*1.7f
                c.drawRoundRect(22f+h,28f+h,338f-h,212f-h,92f,92f,ink.stroke(0x18030616,2f))
            }
        }
        val mark = c.save()
        repeat(16) {
            c.rotate(22.5f,180f,120f)
            c.drawOval(156f,48f,204f,192f,ink.stroke(0x2271f4bf,.9f))
        }
        c.restoreToCount(mark)
        c.restoreToCount(transform)
    }
}
