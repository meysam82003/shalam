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

internal class HezarCourt(context:Context,private val v:HezarView,private val bottomSeat:Int,look:TableLook,
    private val flight:CaptureFlight?):PublicCourt(context,look,bottomSeat,v.roster.names,v.roster.avatars,
    v.roster.bots,v.turn,{ i->"${v.counts[i]} برگ • ${v.totals[i]}"+if(v.roster.rules.team)" • ت${v.roster.teams[i]+1}" else "" }) {
    init { require(v.seat==-1 && v.hand.isEmpty()) }
    private val r=v.roster
    private var allowed:List<HezarMove> = emptyList()
    private var hover:HezarMove?=null
    // The slot and the exposed card use the same coordinates and CourtInk's 100 × 144 face.
    private val w=when { many->25f; r.names.size>4->33f; else->36f }
    private val radiusFraction=if(r.names.size<=4).50f else .56f
    private fun region(front:Boolean):android.graphics.RectF {
        val p=if(front)point(bottomSeat,radiusFraction) else center
        return android.graphics.RectF(p.x-w*.5f,p.y-w*.72f,p.x+w*.5f,p.y+w*.72f)
    }
    fun cardWidthOnScreen()=w*minOf(width/360f,height/h)*boardScale()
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
        for(front in listOf(false,true)) {
            val move=allowed.firstOrNull { (it.action!=HezarAction.DROP)==front }
            val empty=if(front)v.exposed[bottomSeat].isEmpty() else v.middleRun.isEmpty()
            if(move==null && (!front || !empty))continue
            val rect=region(front)
            val color=if(front)sea else gold
            val selected=move!=null && hover==move
            val line=if(selected)2f else 1f
            val radius=w*.11f
            c.drawRoundRect(rect,radius,radius,ink.fill(Royal.alpha(color,if(selected).30f else .08f)))
            rect.inset(line/2,line/2)
            c.drawRoundRect(rect,radius,radius,ink.stroke(if(move==null)Royal.alpha(color,.88f) else color,line))
            if(empty)label(c,if(front)"جلوی من" else "وسط",rect.centerX(),rect.centerY()+3f,10f,w-3,color)
        }
    }
    private fun pile(c:Canvas,ids:List<Int>,p:PointF,w:Float) {
        ids.firstOrNull()?.let { ink.face(c,r.face(it),p.x,p.y,w) }
    }
    override fun centerCards(c:Canvas) {
        val f=flight
        val t=f?.clock?.fraction()?:1f
        val old=f?.before
        val shown=if(old!=null && t<.5f)old else v
        val taking=f!=null && f.move.action!=HezarAction.DROP
        shown.exposed.forEachIndexed { i,ids->
            if(i!=old?.turn || t>=1 || t<.5f || !taking)pile(c,ids,point(i,radiusFraction),w)
        }
        if(t>=1 || t<.5f || taking)pile(c,shown.middleRun,center,w)
        if(f==null || old==null || t>=1f) { targets(c); return }
        if(shown.exposed[bottomSeat].isEmpty() && !(taking && old.turn==bottomSeat))targets(c)
        val stop=PointF(center.x+31f,center.y)
        val played=r.face(f.move.card)
        val landing=if(!taking)center else if(f.released)point(old.turn,radiusFraction) else stop
        if(t<.5f) {
            if(f.released)ink.face(c,played,landing.x,landing.y,w)
            else travel(c,played,point(old.turn),landing,(t/.42f).coerceAtMost(1f),w)
        }
        else if(taking) {
            val u=(t-.5f)*2f
            val moved=v.exposed[old.turn].toSet()
            val dest=point(old.turn,radiusFraction)
            fun gather(cards:List<Int>,origin:PointF) {
                cards.firstOrNull()?.takeIf { it in moved }?.let { travel(c,r.face(it),origin,dest,u,w) }
            }
            gather(old.middleRun,center)
            f.sources(v).forEach { gather(old.exposed[it],point(it,radiusFraction)) }
            if(f.released) ink.face(c,played,dest.x,dest.y,w) else travel(c,played,stop,dest,u,w)
        } else ink.face(c,played,center.x,center.y,w)
        postInvalidateOnAnimation()
    }
}
