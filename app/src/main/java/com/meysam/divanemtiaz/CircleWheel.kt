package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.*

/** One continuous spin. The arrow remains fixed at twelve o'clock. */
internal class CircleWheel(context:Context,private val names:List<String>,private val from:Int,
    private val to:Int,private val motion:PlayMotion?):View(context) {
    private val ink=CourtInk(this,DeckArt.QAJAR)
    private val font=RoyalFonts.get(context,true)
    private val gold=0xffffd991.toInt()
    private val night=0xff0a1934.toInt()
    private val lapis=0xff18437b.toInt()
    private val colors=listOf(0xff126960.toInt(),0xff912f50.toInt(),lapis,0xff694385.toInt())
    private val bevel=LinearGradient(0f,9f,94f,225f,
        intArrayOf(gold,0xffb57d3d.toInt(),0xfffff1b6.toInt(),0xffa9692e.toInt()),null,Shader.TileMode.CLAMP)
    private val arrow=Path().apply { moveTo(121f,4f); lineTo(149f,4f); lineTo(135f,32f); close() }
    init { contentDescription=if(motion==null) names[to] else "قرعهٔ بازیکن" }
    override fun onMeasure(w:Int,h:Int) {
        val width=MeasureSpec.getSize(w)
        setMeasuredDimension(width,min(width,(resources.displayMetrics.density*244).roundToInt()))
    }
    override fun onDraw(c:Canvas) {
        val state=c.save()
        val f=motion?.fraction()?:1f
        val scale=height/270f
        c.translate((width-height)*.5f,0f)
        c.scale(scale,scale)
        val step=360f/names.size
        val angle=PlayMotion.rotation(names.size,from,to,f)
        c.drawCircle(135f,140f,127f,ink.fill(0x60000000))
        c.drawCircle(135f,135f,127f,ink.fill(gold).apply { shader=bevel })
        c.drawCircle(135f,135f,122f,ink.fill(night))
        for(i in names.indices) {
            val center=-90+angle+i*step
            val color=if(i==names.lastIndex && i%4==0) lapis else colors[i%4]
            c.drawArc(19f,19f,251f,251f,center-step/2,step,true,ink.fill(color))
            c.drawArc(19f,19f,251f,251f,center-step/2,step,true,ink.stroke(gold,1f))
            val radians=center*PI/180
            val x=135+cos(radians).toFloat()*85
            val y=135+sin(radians).toFloat()*85
            val r=min(25f,230f/names.size)
            c.drawCircle(x,y,r,ink.fill(if(i==to && f==1f) gold else night))
            ink.portrait(c,10001+i,x,y,2*r-4)
        }
        val s=c.save()
        c.rotate(angle,135f,135f)
        repeat(48) {
            c.rotate(7.5f,135f,135f)
            c.drawCircle(135f,16f,1.8f,ink.fill(gold))
        }
        c.restoreToCount(s)
        c.drawCircle(135f,135f,48f,ink.fill(night))
        c.drawCircle(135f,135f,46f,ink.stroke(gold,1.3f))
        c.drawCircle(135f,135f,42f,ink.stroke(0x6088eade,1f))
        val current=((-angle/step).roundToInt()%names.size+names.size)%names.size
        val p=ink.fill(gold)
        p.typeface=font
        p.textSize=16f
        val label=names[current].take(10)
        p.textSize=min(16f,1152f/max(1f,p.measureText(label)))
        c.drawText(label,135f,141f,p)
        c.drawPath(arrow,ink.fill(gold))
        c.drawPath(arrow,ink.stroke(night,1.6f))
        c.drawCircle(135f,12f,4f,ink.fill(0xffac2a43.toInt()))
        c.restoreToCount(state)
        if(f<1f) postInvalidateOnAnimation()
    }
}

/** Text stays in native views, so long personal cards can grow with the reader's font size. */
internal class PromptFrame(context:Context,dare:Boolean,private val arrival:PlayMotion?):
    android.widget.LinearLayout(context) {
    private val d=resources.displayMetrics.density
    private val ink=CourtInk(this,DeckArt.QAJAR)
    private val gold=0xffffd78e.toInt()
    private val bg=RadialGradient(160f,64f,235f,if(dare) 0xff9f354a.toInt() else 0xff166879.toInt(),
        if(dare) 0xff370e2d.toInt() else 0xff0a1934.toInt(),Shader.TileMode.CLAMP)
    init {
        orientation=VERTICAL
        gravity=android.view.Gravity.CENTER_HORIZONTAL
        val pad=(29*d).roundToInt()
        setPadding(pad,pad,pad,pad)
    }
    override fun dispatchDraw(c:Canvas) {
        val t=arrival?.fraction()?:1f
        val save=c.save()
        val u=PlayMotion.ease(t)
        c.scale(.72f+.28f*u,.9f+.1f*u,width*.5f,height*.5f)
        c.rotate((1-u)*7,width*.5f,height*.5f)
        val frame=c.save()
        c.scale(d,d)
        val w=width/d
        val h=height/d
        c.drawRoundRect(2f,6f,w-2,h,27f,27f,ink.fill(0x70000000))
        c.drawRoundRect(3f,1f,w-3,h-6,26f,26f,ink.fill(gold).apply { shader=bg })
        c.drawRoundRect(5f,3f,w-5,h-8,25f,25f,ink.stroke(gold,1.4f))
        c.drawRoundRect(10f,8f,w-10,h-13,21f,21f,ink.stroke(0x80ffc577.toInt(),.7f))
        for(x in listOf(27f,w-27)) for(y in listOf(25f,h-30)) {
            val a=c.save()
            repeat(8) { c.rotate(45f,x,y); c.drawOval(x-3,y-14,x+3,y,ink.stroke(gold,.85f)) }
            c.drawCircle(x,y,3f,ink.fill(gold))
            c.restoreToCount(a)
        }
        val s=c.save()
        repeat(24) {
            c.rotate(15f,w/2,112f)
            c.drawOval(w/2-24,42f,w/2+24,111f,ink.stroke(0x50ffdf99,1f))
        }
        c.restoreToCount(s)
        c.restoreToCount(frame)
        super.dispatchDraw(c)
        c.restoreToCount(save)
        if(t<1f) postInvalidateOnAnimation()
    }
}
