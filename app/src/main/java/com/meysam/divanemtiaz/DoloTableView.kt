package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.Canvas

internal class DoloTableView(context:Context,private val v:DoloView,viewer:Int,look:TableLook,
    private val flight:PlayMotion?=null):PublicCourt(context,look,viewer,v.roster.names,v.roster.avatars,
        v.controllers,v.turn,{i->
            when {
                i !in v.active -> "حذف"
                v.bids[i]>=0 -> "${v.wins[i]} از ${v.bids[i]}"
                else -> "${v.counts[i]} برگ"
            }
        }) {
    init {
        require(v.seat==-1 && v.hand.isEmpty())
        contentDescription=contentDescription.toString()+v.trick.joinToString("، ") {
            v.roster.names[it.seat]+" "+TableDesign.spoken(it.card)
        }
    }
    override fun centerCards(c:Canvas) {
        val cards=v.trick.ifEmpty { v.last?.cards.orEmpty() }
        val progress=flight?.fraction()?:1f
        val w=when { many->27f; v.active.size>4->32f; else->39f }
        cards.forEachIndexed { index,play ->
            val to=point(play.seat,if(many).565f else .52f)
            if(progress<1 && index==cards.lastIndex) {
                travel(c,play.card,point(play.seat),to,progress,w)
                postInvalidateOnAnimation()
            } else {
                ink.face(c,play.card,to.x,to.y,w,play.seat==v.last?.winner && v.trick.isEmpty())
                badge(c,(index+1).toString(),to.x+w*.38f,to.y-w*.6f,10f,9f)
            }
        }
        val winner=v.last?.winner?.takeIf{v.trick.isEmpty() && progress>=1f}
        if(v.trump in 0..3) {
            c.save()
            c.translate(0f,center.y-120f)
            drawCourtTrump(c,ink,v.trump,gold,::label)
            c.restore()
        } else badge(c,"انتخاب حکم",180f,center.y,16f,49f)
        if(winner!=null)badge(c,"برد "+v.roster.names[winner],180f,center.y-28f,11f,35f,sea)
    }
}
