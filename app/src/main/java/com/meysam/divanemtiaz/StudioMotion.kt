package com.meysam.divanemtiaz

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import kotlin.math.*

/** Evaluate the committed event against the field *before* any eliminations.
 * Never infer a winner from a penalty or manufacture an opponent in a group game. */
internal data class StudioSetback(val affected:Set<Int>,val duel:Int?,val label:String)
internal fun StudioState.setback(fieldBefore:List<Int>):StudioSetback? {
    val r=log.lastOrNull() ?: return null
    if (judge.isNotEmpty() || overtime.isNotEmpty()) return null
    val defeated=r.hits.filter { losses[it.player]==it }
        .map { it.player }.toSet()
    val affected=if(defeated.isNotEmpty()) defeated else {
        if(r.event.kind !in listOf(Move.SCORE,Move.REPLY) || !d.scored || !d.high ||
            d.metrics.first().let { it.hidden || it.role!=RoleStat.SCORE || it.aggregate!=Aggregate.SUM } ||
            d.metrics.getOrNull(r.event.metric)?.hidden!=false || winner!=null) return null
        r.changes.filter { it.player in fieldBefore && it.metric==0 && it.new<it.old }.map { it.player }.toSet()
    }
    if(affected.isEmpty())return null
    val duel=if(fieldBefore.size==2 && fieldBefore.containsAll(affected))
        menfiDuel(fieldBefore.map{if(it in affected)-1 else 0}) else null
    val label=when{
        defeated.isEmpty()->"کسر امتیاز"
        r.hits.any{it.action==Effect.OUT}->"حذف از بازی"
        else->"شکست"
    }
    return StudioSetback(affected,duel,label+" • "+affected.joinToString(" و "){people[it].name})
}

/** Gold flecks radiate around the existing trophy, seal or a standalone crown. */
internal class AwardView(page:Screen,play:Boolean,child:View?=null,delay:Long=0L):FrameLayout(page.host) {
    private val crown=if(child==null) HokmCrown() else null
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply{strokeCap=Paint.Cap.ROUND}
    private var t=if(play && page.motionAllowed())0f else 1f
    private var motion:ValueAnimator?=null
    private val waitMs=delay
    init {
        tag="victory-art"
        if(child!=null)addView(child,LayoutParams(-1,-1,Gravity.CENTER))
    }
    override fun onAttachedToWindow(){
        super.onAttachedToWindow()
        if(t==1f)return
        motion=ValueAnimator.ofFloat(0f,1f).apply {
            duration=1460L;startDelay=waitMs
            interpolator=android.view.animation.LinearInterpolator()
            addUpdateListener{t=it.animatedFraction;invalidate()}
            start()
        }
    }
    override fun onDetachedFromWindow(){
        motion?.cancel();motion=null;t=1f
        super.onDetachedFromWindow()
    }
    override fun dispatchDraw(c:Canvas){
        // Never paint the initial (clipped) keyframe during the duel and reveal.
        if (t <= 0f) return
        val x=width*.5f;val y=height*.5f
        val w=min(x,y)*2
        val k=(t/.53f).coerceIn(0f,1f)
        val rest=1-k
        val scale=1f-rest*rest*cos(k*8f)*.65f
        c.save()
        c.translate(0f,-y*.22f*rest*rest)
        c.scale(scale,scale,x,y)
        c.rotate(-14f*rest*rest,x,y)
        if(crown!=null)crown.draw(c,x,y,w*.76f) else super.dispatchDraw(c)
        c.restore()
        if(t<=.17f || t>=1f)return
        ink.strokeWidth=max(1f,w*.024f)
        repeat(14){i->
            val phase=((t-.17f-(i%3)*.06f)/.71f).coerceIn(0f,1f)
            val a=i*PI/7+phase*.28
            val radius=w*(.28f+.21f*(1-(1-phase).pow(3)))
            val dx=cos(a).toFloat();val dy=sin(a).toFloat()
            val length=sin(phase*PI).toFloat()*w*.095f
            ink.color=if(i%3==0)0xffffb22b.toInt() else 0xffffdf7e.toInt()
            ink.alpha=(255*sin(phase*PI)).toInt()
            c.drawLine(x+dx*(radius-length),y+dy*(radius-length),x+dx*radius,y+dy*radius,ink)
        }
    }
}

internal fun Screen.studioNumber(value:Int,style:ScoreDesign,play:Boolean,delay:Long=0L):View =
    MotionNumber(this,style).apply {
        tag="studio-score"
        background=style.face(kit.density,style.ground,style.mix(style.accent,.20f))
        display(value,play,delay)
    }
