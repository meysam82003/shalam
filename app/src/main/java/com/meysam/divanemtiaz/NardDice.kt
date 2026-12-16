package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.*

internal class NardDice(context:Context,private val result:List<Int>,private val left:List<Int>,
    private val flight:PlayMotion?,private val ruby:Boolean):View(context) {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private val path=Path()
    private val bright=0xffffedae.toInt()
    private val tray=RadialGradient(170f,46f,160f,0xff235653.toInt(),0xff091d2c.toInt(),Shader.TileMode.CLAMP)
    init { contentDescription="تاس سفید و سیاه "+result.joinToString(" و ")+"، باقی‌مانده "+left.size }
    override fun onMeasure(w:Int,h:Int) {
        val width=MeasureSpec.getSize(w)
        setMeasuredDimension(width,(min(width/340f,resources.displayMetrics.density*1.25f)*98).roundToInt())
    }
    private fun color(tint:Int)=p.apply { shader=null; color=tint; style=Paint.Style.FILL }
    private fun die(c:Canvas,idx:Int,t:Float) {
        val sign=if(idx==0) -1f else 1f
        val x=170+sign*(38+80*(1-PlayMotion.ease(t)))
        val bounce=abs(sin(t*PI*3)).toFloat()*(1-t)
        val y=47f-17*bounce
        val white=idx==0
        val pose=Die.Pose(result[idx],t,sign)
        val shadow=25+6*bounce
        c.drawOval(x-shadow,59f,x+shadow,74f,color(((99-50*bounce).toInt() shl 24)))
        val s=c.save()
        c.translate(x,y)
        c.rotate(sign*(8+180*(1-t)*(1-t)))
        val half=20f+3*bounce
        c.scale(half,half)
        for(i in 0..5) {
            val (normal,u,v)=pose.basis(i)
            if(normal.z<=0) continue
            val base=when {
                ruby && white -> 0xffffd288.toInt()
                ruby -> 0xffa51b42.toInt()
                white -> 0xfffff2d8.toInt()
                else -> 0xff314c6d.toInt()
            }
            fun point(a:Float,b:Float)=normal+u*a+v*b
            fun edge(a:Float,b:Float,first:Boolean=false) {
                val pt=point(a,b)
                if(first) path.moveTo(pt.x,pt.y) else path.lineTo(pt.x,pt.y)
            }
            fun corner(a:Float,b:Float,x:Float,y:Float) {
                val ctrl=point(a,b)
                val pt=point(x,y)
                path.quadTo(ctrl.x,ctrl.y,pt.x,pt.y)
            }
            path.reset()
            edge(-.75f,-1f,true); edge(.75f,-1f); corner(1f,-1f,1f,-.75f)
            edge(1f,.75f); corner(1f,1f,.75f,1f)
            edge(-.75f,1f); corner(-1f,1f,-1f,.75f)
            edge(-1f,-.75f); corner(-1f,-1f,-.75f,-1f); path.close()
            c.drawPath(path,color(base))
            c.drawPath(path,color(((1-normal.z)*125).toInt() shl 24))
            c.drawPath(path,color(0x80fff3cd.toInt()).apply { style=Paint.Style.STROKE; strokeWidth=.038f })
            for((dx,dy) in Die.dots[i]) {
                path.reset()
                for(j in 0..16) {
                    val r=if(i==0) .225f else .153f
                    edge(dx+r*cos(j*PI/8).toFloat(),dy+r*sin(j*PI/8).toFloat(),j==0)
                }
                path.close()
                c.drawPath(path,color(if(!white) bright else if(i==0) 0xffba2936.toInt() else 0xff162236.toInt()))
            }
        }
        c.restoreToCount(s)
        val slots=if(result[0]==result[1]) 2 else 1
        repeat(slots) { k ->
            val used=if(slots==2) idx*2+k>=left.size else result[idx] !in left
            c.drawCircle(x+12*(k-(slots-1)*.5f),84f,3.8f,color(if(used) 0xff53636a.toInt() else 0xff72f1cf.toInt()))
        }
    }
    override fun onDraw(c:Canvas) {
        val save=c.save()
        val scale=height/98f
        c.translate((width-340*scale)/2,0f)
        c.scale(scale,scale)
        c.drawRoundRect(1f,1f,339f,97f,25f,25f,color(0xff9f8050.toInt()))
        c.drawRoundRect(2f,2f,338f,96f,24f,24f,p.apply { shader=tray })
        val f=flight?.fraction()?:1f
        die(c,0,min(1f,f*1.12f))
        die(c,1,max(0f,(f-.06f)/.94f))
        c.restoreToCount(save)
        if(f<1f) postInvalidateOnAnimation()
    }
}
