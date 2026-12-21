package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.Canvas
import android.graphics.PointF

/** Diff public IDs only. A newly uncovered row never joins the same capture. */
internal class CaptureFlight(val before:HezarView,val move:HezarMove,val clock:PlayMotion,val released:Boolean=false) {
    init { require(before.seat==-1 && before.hand.isEmpty()) }
    fun sources(after:HezarView):List<Int> {
        if(move.action==HezarAction.DROP)return emptyList()
        val moved=after.exposed[before.turn].toSet()
        return before.exposed.indices.filter { seat->before.exposed[seat].any { it in moved } }
    }
}

internal class HezarCourt(context:Context,private val v:HezarView,viewer:Int,look:TableLook,
    private val flight:CaptureFlight?):PublicCourt(context,look,viewer,v.roster.names,v.roster.avatars,
    v.roster.bots,v.turn,{ i->"${v.counts[i]} برگ • ${v.totals[i]}"+if(v.roster.rules.team)" • ت${v.roster.teams[i]+1}" else "" }) {
    init { require(v.seat==-1 && v.hand.isEmpty()) }
    private val r=v.roster
    private var allowed:List<HezarMove> = emptyList()
    private var hover:HezarMove?=null
    private fun region(front:Boolean):android.graphics.RectF {
        val x=center.x
        return if(front) android.graphics.RectF(x-72,center.y+33,x+72,h-2)
            else android.graphics.RectF(x-53,center.y-32,x+53,center.y+31)
    }
    fun showTargets(choices:List<HezarMove>,active:HezarMove?=null) {
        allowed=choices
        hover=active
        invalidate()
    }
    fun target(x:Float,y:Float,choices:List<HezarMove>):HezarMove? {
        val pos=IntArray(2)
        getLocationOnScreen(pos)
        val fit=boardScale()
        val scale=minOf(width/360f,height/h)
        if(scale<=0 || fit<=0)return null
        val localX=((x-pos[0])/fit-width/2)/scale+180f
        val localY=(y-pos[1])/fit/scale
        return choices.firstOrNull { region(it.action!=HezarAction.DROP).contains(localX,localY) }
    }
    private fun targets(c:Canvas) {
        allowed.forEach { move ->
            val front=move.action!=HezarAction.DROP
            val rect=region(front)
            val color=if(front)sea else gold
            val selected=hover==move
            c.drawRoundRect(rect,11f,11f,ink.fill(Royal.alpha(color,if(selected).34f else .10f)))
            c.drawRoundRect(rect,11f,11f,ink.stroke(color,if(selected)3f else 1.4f))
            badge(c,if(front)"جلوی من" else "وسط",rect.centerX(),rect.top+2f,11f,26f,color)
        }
    }
    private fun pile(c:Canvas,ids:List<Int>,p:PointF,w:Float) {
        ids.firstOrNull()?.let { ink.face(c,r.face(it),p.x,p.y,w) }
    }
    override fun centerCards(c:Canvas) {
        val f=flight
        val t=f?.clock?.fraction()?:1f
        val w=if(many)25f else 33f
        val old=f?.before
        val shown=if(old!=null && t<.5f)old else v
        val taking=f!=null && f.move.action!=HezarAction.DROP
        shown.exposed.forEachIndexed { i,ids->
            if(i!=old?.turn || t>=1 || t<.5f || !taking)pile(c,ids,point(i,.56f),w)
        }
        if(t>=1 || t<.5f || taking)pile(c,shown.middleRun,center,38f)
        if(f==null || old==null || t>=1f) { targets(c); return }
        val stop=PointF(center.x+31f,center.y)
        val played=r.face(f.move.card)
        val landing=if(!taking)center else if(f.released)point(old.turn,.56f) else stop
        if(t<.5f) {
            if(f.released)ink.face(c,played,landing.x,landing.y,38f)
            else travel(c,played,point(old.turn),landing,(t/.42f).coerceAtMost(1f),38f)
        }
        else if(taking) {
            val u=(t-.5f)*2f
            val moved=v.exposed[old.turn].toSet()
            val dest=point(old.turn,.56f)
            fun gather(cards:List<Int>,origin:PointF) {
                cards.firstOrNull()?.takeIf { it in moved }?.let { travel(c,r.face(it),origin,dest,u,w) }
            }
            gather(old.middleRun,center)
            f.sources(v).forEach { gather(old.exposed[it],point(it,.56f)) }
            if(f.released) ink.face(c,played,dest.x,dest.y,w) else travel(c,played,stop,dest,u,38f)
        } else ink.face(c,played,center.x,center.y,38f)
        postInvalidateOnAnimation()
    }
}
