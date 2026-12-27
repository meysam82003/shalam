package com.meysam.divanemtiaz

import android.graphics.*
import kotlin.math.*

/** Local origin is the nib / chalk tip / stamp impression. Artwork is cached per sheet. */
internal class ScoreTool(private val style:ScoreDesign) {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply {strokeJoin=Paint.Join.ROUND}
    private fun shade(x:Float,y:Float,r:Float,b:Float,vararg colors:Long)=
        LinearGradient(x,y,r,b,colors.map { it.toInt() }.toIntArray(),null,Shader.TileMode.CLAMP)
    private val skin=shade(55f,-45f,65f,10f,0xffffdda8,0xffeda574,0xffc07354)
    private val light=shade(36f,-32f,53f,-14f,0xffffe7b9,0xfffab37e,0xffdc875d)
    private val cuff=shade(90f,-20f,87f,23f,0xff5682a6,0xff20416d,0xff0f274b)
    private val pen=shade(-4f,0f,4f,0f,0xff102950,0xff3f86d3,0xff143974,0xff081e46)
    private val gold=shade(-7f,0f,7f,0f,0xffa45b20,0xffffde89,0xfffff1ae,0xffba7428)
    private val wood=shade(-18f,0f,18f,0f,0xff592421,0xffbc5437,0xff89392c,0xff461d1a)
    private val palm=Path().apply {
        moveTo(103f,-15f);lineTo(83f,-21f)
        cubicTo(69f,-31f,58f,-50f,40f,-47f)
        cubicTo(27f,-47f,15f,-41f,13f,-32f)
        cubicTo(10f,-24f,8f,-13f,16f,-12f)
        quadTo(11f,-6f,19f,-3f);quadTo(19f,3f,27f,3f)
        cubicTo(34f,14f,51f,9f,62f,10f)
        quadTo(74f,10f,92f,19f);close()
    }
    private val folds=Path().apply {
        moveTo(17f,-12f);quadTo(19f,-20f,35f,-19f)
        moveTo(19f,-3f);quadTo(21f,-10f,36f,-11f)
        moveTo(27f,3f);quadTo(28f,-2f,43f,-3f)
        moveTo(56f,-5f);quadTo(57f,0f,65f,3f)
    }
    private val index=Path().apply {
        moveTo(53f,-30f);quadTo(37f,-49f,21f,-36f)
        cubicTo(10f,-29f,13f,-17f,19f,-17f)
        quadTo(23f,-16f,26f,-23f)
        quadTo(31f,-30f,42f,-23f)
    }
    private val thumb=Path().apply {
        moveTo(68f,-13f);cubicTo(58f,-22f,52f,-21f,43f,-20f)
        cubicTo(34f,-18f,27f,-25f,22f,-20f)
        cubicTo(16f,-12f,27f,-8f,39f,-6f)
        quadTo(53f,-1f,60f,-5f)
    }
    private val sleeve=Path().apply {
        moveTo(94f,-23f)
        cubicTo(119f,-21f,146f,-13f,154f,-3f)
        quadTo(158f,11f,139f,33f)
        lineTo(80f,20f);quadTo(81f,-4f,94f,-23f);close()
    }
    private val tip=Path().apply { moveTo(0f,0f);lineTo(-4f,-13f);lineTo(4f,-13f);close() }
    private val shadow=RadialGradient(57f,0f,55f,0x650a1625,0,Shader.TileMode.CLAMP)
    private fun shape(c:Canvas,path:Path,s:Shader,outline:Int=0xff894837.toInt()) {
        p.shader=s;c.drawPath(path,p);p.shader=null
        p.style=Paint.Style.STROKE;p.strokeWidth=1f;p.color=outline;c.drawPath(path,p);p.style=Paint.Style.FILL
    }
    private fun bar(c:Canvas,x:Float,y:Float,r:Float,b:Float,d:Float,shader:Shader) {
        p.shader=shader;c.drawRoundRect(x,y,r,b,d,d,p);p.shader=null
    }
    private fun hand(c:Canvas,t:Float,part:Float) {
        c.save()
        val chalk=style.tool==Implement.CHALK
        c.rotate(3f*sin(23*t)+2f*sin(part*12))
        c.save();c.scale(1.3f,.62f);p.shader=shadow;c.drawCircle(57f,0f,55f,p);p.shader=null;c.restore()
        shape(c,palm,skin)
        p.style=Paint.Style.STROKE;p.color=0xb08e4634.toInt();p.strokeWidth=1.1f
        c.drawPath(folds,p);p.style=Paint.Style.FILL
        c.save();c.rotate(39f+sin(t*22)*3)
        if(chalk) {
            p.color=0xffb8d5d4.toInt();c.drawRoundRect(-5f,-52f,5f,0f,2f,2f,p)
            p.color=0xfff6fffa.toInt();c.drawRoundRect(-4f,-53f,2f,-1f,2f,2f,p)
            for(i in 0..5){
                p.color=0xaac6f3eb.toInt()
                c.drawCircle(sin(53*t+i)*8,cos(45*t+i)*4,.65f,p)
            }
        } else {
            shape(c,tip,gold,0xff61442e.toInt())
            bar(c,-4.3f,-77f,4.3f,-11f,3f,pen)
            bar(c,-4.6f,-15f,4.6f,-12f,1f,gold)
            bar(c,-4.7f,-58f,4.7f,-55f,1f,gold)
            bar(c,-4f,-79f,4f,-74f,2f,gold)
            bar(c,-2.6f,-76f,-.5f,-60f,1f,gold)
            p.color=0xff132240.toInt();c.drawCircle(0f,-1f,1.3f,p)
        }
        c.restore()
        shape(c,index,light);shape(c,thumb,skin)
        p.color=0xffffd6b3.toInt();c.drawRoundRect(23f,-19f,33f,-12f,3f,3f,p)
        p.color=0xffefe8d7.toInt();c.save();c.rotate(17f,87f,0f)
        c.drawRoundRect(78f,-22f,99f,22f,4f,4f,p);c.restore()
        shape(c,sleeve,cuff,0xff0e2d4d.toInt())
        p.color=0x65b3defc
        c.drawLine(102f,-18f,143f,-8f,p)
        p.color=0xffd0a455.toInt();p.strokeWidth=1.6f
        c.drawLine(99f,-21f,86f,21f,p)
        c.drawCircle(98f,13f,3f,p);p.color=0xffffdf8d.toInt();c.drawCircle(97f,12f,1.5f,p)
        c.restore()
    }
    fun draw(c:Canvas,t:Float,part:Float,negative:Boolean) {
        if(style.tool!=Implement.STAMP) { hand(c,t,part);return }
        val lift=abs(2*part-1).coerceIn(0f,1f)
        val f=1-lift
        if(part>.5f) {
            p.color=if(negative)0xffffb29f.toInt() else 0xfffcd282.toInt()
            p.alpha=(f*230).toInt();p.strokeWidth=1.6f
            repeat(12){c.rotate(30f);c.drawLine(32+lift*17,0f,32+lift*17+9*f,0f,p)}
            p.alpha=255
        }
        c.translate(0f,-43f*lift)
        c.scale(1+.15f*lift,1+.15f*lift)
        c.rotate(-6f+lift*14)
        bar(c,-13f,-45f,13f,-11f,9f,wood)
        bar(c,-21f,-63f,21f,-36f,14f,wood)
        bar(c,-13f,-26f,13f,-21f,2f,gold)
        bar(c,-34f,-18f,34f,-3f,6f,wood)
        bar(c,-35f,-9f,35f,-4f,2f,gold)
        p.color=0xff371d20.toInt();c.drawRoundRect(-34f,-4f,34f,1f,2f,2f,p)
    }
}
