package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.Canvas
import android.graphics.PointF

/** Diff public IDs only. A newly uncovered row never joins the same capture. */
internal class CaptureFlight(val before:HezarView,val move:HezarMove,val clock:PlayMotion) {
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
    private fun pile(c:Canvas,ids:List<Int>,p:PointF,w:Float) {
        val step=minOf(w*.45f,(if(many)28f else 46f)/maxOf(ids.size-1,1))
        ids.forEachIndexed { i,id->ink.face(c,r.face(id),p.x+step*(i-(ids.size-1)/2f),p.y,w) }
        if(ids.size>3)badge(c,ids.size.toString(),p.x,p.y+w*.6f,10f,12f)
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
        if(t>=1 || t<.5f || taking)pile(c,shown.middleRun.asReversed(),center,38f)
        if(f==null || old==null || t>=1f)return
        val stop=PointF(center.x+31f,center.y)
        val played=r.face(f.move.card)
        if(t<.5f)travel(c,played,point(old.turn),if(taking)stop else center,(t/.42f).coerceAtMost(1f),38f)
        else if(taking) {
            val u=(t-.5f)*2f
            val moved=v.exposed[old.turn].toSet()
            val dest=point(old.turn,.56f)
            fun gather(cards:List<Int>,origin:PointF) {
                val group=cards.filter{it in moved}
                group.forEachIndexed { i,id->
                    val offset=(i-(group.size-1)/2f)*minOf(12f,42f/maxOf(1,group.size-1))
                    travel(c,r.face(id),PointF(origin.x+offset,origin.y),PointF(dest.x+offset,dest.y),u,w)
                }
            }
            gather(old.middleRun,center)
            f.sources(v).forEach { gather(old.exposed[it],point(it,.56f)) }
            travel(c,played,stop,dest,u,38f)
        } else ink.face(c,played,center.x,center.y,38f)
        postInvalidateOnAnimation()
    }
}
