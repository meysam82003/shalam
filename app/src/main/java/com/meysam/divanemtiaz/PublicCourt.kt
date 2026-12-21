package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PointF
import android.view.View
import kotlin.math.*

/** Only public labels and face-up cards belong here. The viewer is the bottom seat. */
internal open class PublicCourt(context:Context,protected val look:TableLook,private val viewer:Int,
    private val names:List<String>,private val avatars:List<Int>,private val bots:List<Boolean>,
    private val turn:Int,private val detail:(Int)->String):View(context) {
    protected val ink=CourtInk(this,look.art)
    protected val many=names.size>6
    protected val h=if(many)348f else 284f
    protected val gold=0xfff6d995.toInt()
    protected val sea=0xff6fffe1.toInt()
    protected val center=PointF(180f,h/2)
    private val surface=CourtFelt(ink,look.felt,look.quality)
    private val font=RoyalFonts.get(context,true)
    protected fun point(id:Int,radius:Float=1f):PointF {
        val angle=(id-viewer)*2*PI/names.size
        return PointF(180f+140f*sin(angle).toFloat()*radius,h/2+(h/2-28f)*cos(angle).toFloat()*radius)
    }
    init {
        contentDescription=names.indices.joinToString("، ") { i ->
            names[i]+" "+(if(bots[i])"ربات " else "")+(if(i==turn)"نوبت " else "")+detail(i)
        }
    }
    override fun onMeasure(w:Int,height:Int) {
        val width=MeasureSpec.getSize(w)
        setMeasuredDimension(width,min(width*h/360f,resources.displayMetrics.density*h).roundToInt())
    }
    protected fun label(c:Canvas,text:String,x:Float,y:Float,size:Float,max:Float,color:Int) {
        val p=ink.fill(color)
        p.typeface=font
        p.textSize=size
        val s=PersianText.digits(text)
        val width=p.measureText(s)
        if(width>max)p.textSize*=max/width
        c.drawText(s,x,y,p)
    }
    protected fun badge(c:Canvas,text:String,x:Float,y:Float,size:Float,half:Float,color:Int=gold) {
        c.drawRoundRect(x-half,y-size*.8f,x+half,y+size*.8f,9f,9f,ink.fill(0xff092433.toInt()))
        c.drawRoundRect(x-half,y-size*.8f,x+half,y+size*.8f,9f,9f,ink.stroke(color,.9f))
        label(c,text,x,y+size*.34f,size,half*2-5,color)
    }
    private fun seat(c:Canvas,i:Int) {
        val a=point(i)
        val active=i==turn
        val edge=if(active)sea else gold
        val half=if(many)30f else 39f
        val r=if(many)12f else 16f
        val y=a.y+10f
        val av=y-23f
        c.drawRoundRect(a.x-half,y-12,a.x+half,y+15,9f,9f,ink.fill(if(active)0xff095047.toInt() else 0xff0a2432.toInt()))
        c.drawRoundRect(a.x-half,y-12,a.x+half,y+15,9f,9f,ink.stroke(edge,if(active)2f else .9f))
        c.drawCircle(a.x,av,r+1,ink.fill(0xff142732.toInt()))
        ink.portrait(c,avatars[i],a.x,av,r*2)
        c.drawCircle(a.x,av,r,ink.stroke(edge,if(active)2.5f else 1.2f))
        if(bots[i])badge(c,"ربات",a.x+r+9f,av,8.5f,11f)
        if(active)badge(c,"نوبت",a.x-r-8f,av,9f,12f,sea)
        label(c,names[i].take(12),a.x,y+1,if(many)11f else 13f,half*2-4,Color.WHITE)
        label(c,detail(i),a.x,y+12,10.5f,half*2-4,edge)
    }
    protected open fun centerCards(c:Canvas) {}
    override fun onDraw(canvas:Canvas) {
        val scale=min(width/360f,height/h)
        val save=canvas.save()
        canvas.translate((width-360f*scale)/2,0f)
        canvas.scale(scale,scale)
        surface.draw(canvas,h)
        names.indices.forEach { seat(canvas,it) }
        centerCards(canvas)
        canvas.restoreToCount(save)
    }
    protected fun travel(c:Canvas,face:Int,from:PointF,to:PointF,t:Float,w:Float) {
        val u=PlayMotion.ease(t)
        val lift=4*t*(1-t)
        ink.face(c,face,from.x+(to.x-from.x)*u,from.y+(to.y-from.y)*u-12*lift,w+5*lift)
    }
}
