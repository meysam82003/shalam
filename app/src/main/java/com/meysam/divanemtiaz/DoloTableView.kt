package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import kotlin.math.min
import kotlin.math.roundToInt

/** Provisional shared-court renderer, intentionally not a final visual acceptance claim.
 * It receives only a public table projection, never a private hand. */
internal class DoloTableView(context:Context,private val v:DoloView,private val viewer:Int,private val look:TableLook):View(context){
    init{require(v.seat==-1&&v.hand.isEmpty());contentDescription="میز دو لو گشنیز. "+(if(v.turn>=0)"نوبت ${v.roster.names[v.turn]}. " else "")+v.roster.names.indices.joinToString("، "){i->"${v.roster.names[i]}، ${v.counts[i]} ورق، ${v.wins[i]} دست"}}
    private val ink=CourtInk(this,look.art)
    private val font=RoyalFonts.get(context,true)
    private val gold=0xffefcf89.toInt();private val sea=0xff6fffe1.toInt()
    private val seats=DoloTableLayout.around(viewer,v.roster.names.size,v.active)
    private val logicalHeight=DoloTableLayout.height(seats.size)
    override fun onMeasure(w:Int,h:Int){val width=MeasureSpec.getSize(w);val height=min(width/360f*logicalHeight,resources.displayMetrics.density*335).roundToInt();setMeasuredDimension(width,height)}
    private fun label(c:Canvas,s:String,x:Float,y:Float,size:Float,max:Float,color:Int){val p=ink.fill(color);p.typeface=font;p.textSize=size;val width=p.measureText(s);if(width>max)p.textSize=size*max/width;c.drawText(s,x,y,p)}
    override fun onDraw(canvas:Canvas){
        val scale=min(width/360f,height/logicalHeight);val saved=canvas.save();canvas.translate((width-360*scale)/2,(height-logicalHeight*scale)/2);canvas.scale(scale,scale)
        val fabric=when(look.felt){1->0xff1a3568.toInt();2->0xff662c43.toInt();else->0xff145647.toInt()}
        canvas.drawRoundRect(19f,18f,341f,logicalHeight-18f,98f,98f,ink.fill(0xff6b492b.toInt()))
        canvas.drawRoundRect(21f,20f,339f,logicalHeight-20f,96f,96f,ink.stroke(gold,2f))
        canvas.drawRoundRect(29f,28f,331f,logicalHeight-28f,90f,90f,ink.fill(fabric))
        val many=seats.size>6;val avatar=if(many)24f else 33f
        for(s in seats){val id=s.id;val x=(s.seat.x*360).toFloat();val y=(s.seat.y*logicalHeight).toFloat();val active=id==v.turn
            val accent=if(active)sea else if(s.active)gold else 0xff77878a.toInt()
            canvas.drawCircle(x,y,avatar*.61f,ink.fill(0xff10292e.toInt()));canvas.drawCircle(x,y,avatar*.61f,ink.stroke(accent,if(active)3f else 1.1f))
            ink.portrait(canvas,v.roster.avatars[id],x,y,avatar)
            val info=if(!s.active)"حذف" else if(active)"نوبت" else if(v.holder==id)"حاکم" else if(v.dealer==id)"پخش" else ""
            val line=PersianText.digits("${v.counts[id]} | ${v.wins[id]}")+if(v.bids[id]>=0)" / "+PersianText.digits(v.bids[id])else ""
            val labelY=if(s.seat.y>.76)y-avatar*.7f else y+avatar*.85f
            label(canvas,v.roster.names[id].take(12),x,labelY,if(many)10f else 12f,if(many)49f else 67f,Color.WHITE)
            label(canvas,line+if(info.isNotEmpty())" • $info" else "",x,labelY+if(s.seat.y>.76)-11f else 11f,if(many)8.5f else 10f,if(many)64f else 84f,accent)
        }
        val cards=if(v.trick.isEmpty())v.last?.cards.orEmpty() else v.trick
        for(p in cards){val spot=seats.first{it.id==p.seat}.tableCard;val x=(spot.x*360).toFloat();val y=(spot.y*logicalHeight).toFloat();ink.face(canvas,p.card,x,y,DoloTableLayout.faceWidth(seats.size))}
        if(cards.isEmpty())label(canvas,if(v.trump>=0)"حکم: "+Suit.title(v.trump+1)else "انتخاب حکم",180f,logicalHeight*.51f,17f,130f,gold)
        else if(v.trick.isEmpty()&&v.last!=null)label(canvas,"برنده: "+v.roster.names[v.last.winner],180f,logicalHeight*.51f,12f,115f,gold)
        canvas.restoreToCount(saved)
    }
}
