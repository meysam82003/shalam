package com.meysam.divanemtiaz

import android.graphics.*
import kotlin.math.*

/** Table-local dice renderer. Animation receives a committed roll, never an RNG. */
internal class NardDice(private val result:List<Int>,private val left:List<Int>,private val finish:NardFinish) {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private val path=Path()
    private val bright=0xfffff1cc.toInt()
    private val enamel=intArrayOf(0xfff5dc,0xa51b42,0x964724,0xdbdad6,0xffe6b7,0x096048,0x102966,0x178591,
        0x992d21,0xf3b348,0xc0cddb,0x5886b2,0x598294,0x914929,0xf4cbce)
    private fun color(tint:Int)=p.apply { shader=null; color=tint; style=Paint.Style.FILL }
    private fun die(c:Canvas,idx:Int,t:Float) {
        val sign=if(idx==0) -1f else 1f
        // A short throw across the playfield, with increasingly short ballistic hops.
        // At the first landing the pair meet, recoil, then settle against table friction.
        val bounce=NardThrow.height(t)
        val x=sign*NardThrow.radius(t)
        val floor=sign*3f+(if(idx==0) 10 else -12)*(1-PlayMotion.ease(t))
        val y=floor-11*bounce
        val pose=Die.Pose(result[idx],t,sign)
        val shadow=14+4*bounce
        if(finish.shadow>0) c.drawOval(x-shadow,floor+5,x+shadow,floor+17,
            color(((58-34*bounce).toInt()*finish.shadow shl 24)))
        val s=c.save()
        c.translate(x,y)
        c.rotate(sign*(11+230*(1-t)*(1-t)))
        val half=11.6f+2.2f*bounce
        c.scale(half,half)
        val style=finish.die
        val dark=if(style==0 || style==1) idx==1 else style in listOf(2,5,6,7,8,11,12,13)
        val base=when {
            style==0 && idx==1 -> 0x183151
            style==1 && idx==0 -> 0xffdb94
            else -> enamel[style]
        } or (if(style==12) 0xca000000.toInt() else 0xff000000.toInt())
        c.drawCircle(0f,0f,1.14f,color(base))
        for(i in 0..5) {
            val (normal,u,v)=pose.basis(i)
            if(normal.z<=0) continue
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
            if(finish.quality>0) {
                p.shader=LinearGradient(-.7f,-1.2f,.25f,1.2f,
                    intArrayOf(0x88ffffff.toInt(),0x20ffffff,0x08000000,0x45000000),null,Shader.TileMode.CLAMP)
                c.drawPath(path,p)
            }
            if(style==2 || style==3 || style==9 || style==10 || style==13) {
                val clip=c.save()
                c.clipPath(path)
                repeat(9) { j ->
                    val a=j*.25f-1f
                    c.drawLine(-1.6f,a,1.6f,a+if(style==3) 1.4f else .3f,
                        color(if(j%2==0) 0x21ffffff else 0x16000000).apply { strokeWidth=.054f })
                }
                c.restoreToCount(clip)
            }
            c.drawPath(path,color(((1-normal.z)*125).toInt() shl 24))
            c.drawPath(path,color(0x80fff3cd.toInt()).apply { this.style=Paint.Style.STROKE; strokeWidth=.038f })
            for((dx,dy) in Die.dots[i]) {
                path.reset()
                for(j in 0..16) {
                    val r=if(i==0) .225f else .153f
                    edge(dx+r*cos(j*PI/8).toFloat(),dy+r*sin(j*PI/8).toFloat(),j==0)
                }
                path.close()
                c.drawPath(path,color(if(dark) bright else if(i==0) 0xffba2936.toInt() else 0xff162236.toInt()))
            }
        }
        c.restoreToCount(s)
        if(t<1) return
        val slots=if(result[0]==result[1]) 2 else 1
        repeat(slots) { k ->
            val used=if(slots==2) idx*2+k>=left.size else result[idx] !in left
            c.drawCircle(x+8*(k-(slots-1)*.5f),21f,2.4f,color(if(used) 0xff53636a.toInt() else 0xff72f1cf.toInt()))
        }
    }
    fun draw(c:Canvas,center:Float,f:Float) {
        val save=c.save()
        c.translate(center,158f)
        die(c,0,f)
        die(c,1,f)
        c.restoreToCount(save)
    }
}
