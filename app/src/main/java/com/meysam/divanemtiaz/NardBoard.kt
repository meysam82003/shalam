package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

internal class CheckerFlight(val before:NardPosition,val side:Int,val move:NardMove,
    val release:Pair<Float,Float>?=null) {
    val hit=move.to!=0 && before.stack(move.to)== -side
}

/** One cached surface. A theme change drops the previous full-size board. */
private object NardArt {
    private var code=""
    private var bitmap:Bitmap?=null
    private var pieces:Bitmap?=null
    private var seal:Bitmap?=null
    private fun read(c:Context,file:String,sample:Int=1)=c.assets.open("nard/$file").use {
        BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize=sample })
    }
    fun surface(c:Context,f:NardFinish,width:Int):Bitmap? {
        val sample=if(f.quality==0 || f.quality==1 && width<=650) 2 else 1
        val id="board"+f.board+".webp"
        if(code!=id+sample) { bitmap=null; code=id+sample }
        return bitmap?:read(c,id,sample)?.also { bitmap=it }
    }
    fun counters(c:Context)=pieces?:read(c,"pieces.webp")?.also { pieces=it }
    fun logo(c:Context)=seal?:read(c,"divan.png")?.also { seal=it }
}

internal class NardBoard(context:Context,private val g:NardGame,private val f:NardFinish,
    private val allowed:List<NardMove>,private val motion:PlayMotion?,private val path:CheckerFlight?,
    private val preview:Boolean=false,private val commit:(NardMove,Pair<Float,Float>?)->Unit):View(context) {
    private val layout=NardLayout(f.mirror)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        textAlign=Paint.Align.CENTER
        typeface=RoyalFonts.get(context,true)
    }
    private var selected=if(allowed.firstOrNull()?.from==25) 25 else -1
    private var down= -1
    private var dragging=false
    private var px=0f
    private var py=0f
    private var startX=0f
    private var startY=0f
    private var rebound:PlayMotion?=null
    private var sheet:Bitmap?=null
    private val b=g.board
    private val src=Rect()
    private val dst=RectF()
    private val dice=when {
        g.lastRoll.size==2 -> NardDice(g.lastRoll,g.dice,f)
        preview -> NardDice(listOf(5,3),listOf(5,3),f)
        else -> null
    }
    override fun onMeasure(w:Int,h:Int) {
        val width=MeasureSpec.getSize(w)
        setMeasuredDimension(width,(width*(if(f.depth) 304 else 320)/448f).roundToInt())
    }
    private fun color(c:Int)=paint.apply { shader=null; color=c; style=Paint.Style.FILL }
    private fun halo(c:Canvas,x:Float,y:Float,r:Float,tint:Int) {
        if(f.quality>0) {
            paint.shader=RadialGradient(x,y,r+5,tint,tint and 0xffffff,Shader.TileMode.CLAMP)
            c.drawCircle(x,y,r+5,paint)
        }
        c.drawCircle(x,y,r,color(tint).apply { style=Paint.Style.STROKE; strokeWidth=1.6f })
        paint.style=Paint.Style.FILL
    }
    private fun piece(c:Canvas,x:Float,y:Float,s:Int,count:Int=1,lift:Float=0f,flat:Float=1f) {
        val art=sheet?:return
        val key=f.piece(s)
        val r=13.1f+lift
        val h=r*flat
        val z=(if(f.depth) 2.4f else 1.25f)*flat
        if(f.shadow>0) {
            val n=if(f.quality>0) 3 else 1
            for(i in 1..n) {
                val d=i*.85f
                c.drawOval(x-r-d+1,y-h-d+z+lift*3,x+r+d+1,y+h+d+z+lift*3,
                    color((f.shadow*55/n) shl 24))
            }
        }
        src.set(128*(key%5),128*(key/5),128*(key%5+1),128*(key/5+1))
        fun face(at:Float) {
            dst.set(x-r*1.12f,at-h*1.12f,x+r*1.12f,at+h*1.12f)
            c.drawBitmap(art,src,dst,color(-1))
        }
        face(y+z)
        c.drawOval(x-r,y-h+z,x+r,y+h+z,color(0x950d0710.toInt()))
        face(y)
        if(f.quality==2 && flat==1f) {
            c.drawArc(x-11,y-11,x+11,y+11,205f,69f,false,color(0x94ffffff.toInt()).apply {
                style=Paint.Style.STROKE; strokeWidth=.68f
            })
            paint.style=Paint.Style.FILL
        }
        if(count>1) {
            c.drawCircle(x,y,9.3f,color(0xed111c28.toInt()))
            paint.textSize=13f
            c.drawText(PersianText.digits(count.toString()),x,y+4.4f,color(-1))
        }
    }
    private fun place(p:Int,s:Int,n:Int):Pair<Float,Float> {
        val i=(n-1).coerceIn(0,4)
        return when(p) {
            0 -> layout.tray(s) to (158f+s*(135-(n-1).coerceAtLeast(0)*17.5f))
            25 -> 224f to (158f+s*(90-24*i.coerceAtMost(3)))
            else -> layout.x(p) to if(p>12) 28f+i*22 else 288f-i*22
        }
    }
    private fun count(p:Int,s:Int,state:NardPosition)=when(p) {
        0 -> state.off(s)
        25 -> state.bar(s)
        else -> maxOf(0,state.stack(p)*s)
    }
    private fun location(p:Int,s:Int,state:NardPosition)=place(p,s,count(p,s,state))
    private fun fly(c:Canvas,from:Pair<Float,Float>,to:Pair<Float,Float>,s:Int,t:Float,off:Boolean=false) {
        val u=t*t*(3-2*t)
        val lift=4*t*(1-t)
        val x=from.first+(to.first-from.first)*u
        val y=from.second+(to.second-from.second)*u
        val bend=if(from.second<65 && to.second<65) 16f else -16f
        piece(c,x,y+bend*lift,s,lift=lift*1.9f,flat=if(off) 1-.56f*u else 1f)
    }
    override fun onDraw(c:Canvas) {
        val save=c.save()
        c.scale(width/448f,height/320f)
        val art=NardArt.surface(context,f,width)
        sheet=NardArt.counters(context)
        val logo=NardArt.logo(context)
        if(art==null || sheet==null) { c.restoreToCount(save); return }
        c.drawBitmap(art,null,RectF(0f,0f,448f,320f),color(-1))
        val roller=if(g.dice.isEmpty() && g.winner==0 && !g.openingDecided && g.lastRoll.isNotEmpty()) -g.turn else g.turn
        val center=if((roller!=-1)!=f.mirror) 324f else 124f
        if(logo!=null) {
            for(x in listOf(124f,324f)) if(dice==null || x!=center) {
                c.drawBitmap(logo,null,RectF(x-13,145f,x+13,171f),color(-1).apply { alpha=120 })
            }
        }
        color(-1)
        val t=motion?.fraction()?:1f
        val flight=path?.takeIf { t<1 }
        val back=rebound?.fraction()?:1f
        val held=dragging || back<1
        for(s in listOf(1,-1)) for(p in 0..25) {
            val n=count(p,s,b)
            val limit=when(p) { 0->15; 25->4; else->5 }
            val moving=held && down==p && s==g.turn ||
                flight!=null && (flight.move.to==p && flight.side==s || flight.hit && s!=flight.side && p==25)
            val source=allowed.any { it.from==p } && s==g.turn && t>=1
            val dest=s==g.turn && allowed.any { it.to==p && it.from==selected } && t>=1
            if(dest) {
                val (x,y)=place(p,s,n+1)
                halo(c,x,y,12f,f.highlight)
                if(f.guides) {
                    val a=location(selected,s,b)
                    c.drawLine(a.first,a.second,x,y,color(f.highlight).apply { alpha=140; strokeWidth=1.4f })
                    c.drawCircle(x,y,4f,color(f.highlight))
                }
            }
            if(n<1) continue
            val show=n-if(moving) 1 else 0
            for(i in 1..minOf(limit,show)) {
                val (x,y)=place(p,s,i)
                val top=i==minOf(limit,show)
                val active=source && top && !held
                val raised=active && p==selected
                if(active) halo(c,x,y,14f,if(raised) f.highlight else 0xffffe788.toInt())
                piece(c,x,if(raised) y-2 else y,s,if(top && show>limit) show else 1,
                    if(raised) 1.15f else 0f,if(p==0) .44f else 1f)
            }
        }
        // The target rim must remain visible over an opposing blot or a compressed stack.
        if(t>=1 && selected>0) for(move in allowed) {
            if(move.from!=selected || move.to==0) continue
            val (x,y)=place(move.to,g.turn,count(move.to,g.turn,b)+1)
            c.drawCircle(x,y,13.4f,color(f.highlight).apply { style=Paint.Style.STROKE; strokeWidth=1.9f })
            paint.style=Paint.Style.FILL
        }
        dice?.draw(c,center,if(path==null) t else 1f)
        if(flight!=null) {
            val s=flight.side
            val m=flight.move
            val dest=location(m.to,s,b)
            if(flight.hit) fly(c,dest,location(25,-s,b),-s,((t-.43f)/.57f).coerceIn(0f,1f))
            fly(c,flight.release?:location(m.from,s,flight.before),dest,s,minOf(1f,t/(if(flight.hit) .55f else 1f)),m.to==0)
        }
        if(dragging) piece(c,px,py,g.turn,lift=1.6f)
        else if(back<1) fly(c,px to py,location(down,g.turn,b),g.turn,back)
        if(t<1 || back<1) postInvalidateOnAnimation()
        c.restoreToCount(save)
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        if(allowed.isEmpty() || motion?.running==true || rebound?.running==true) return false
        px=e.x*448f/width
        py=e.y*320f/height
        val p=layout.point(px,py,g.turn)
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX=px; startY=py; down=p
                if(allowed.any { it.from==p } && allowed.none { it.from==selected && it.to==p }) selected=p
                if(down==selected && down>0) parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> if(down==selected && down>0 &&
                abs(px-startX)+abs(py-startY)>4f) dragging=true
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                val drop=dragging
                dragging=false
                val move=allowed.filter { it.from==selected && it.to==p }.minByOrNull { it.die }
                if(move!=null && e.actionMasked==MotionEvent.ACTION_UP) commit(move,if(drop) px to py else null)
                else if(drop) rebound=PlayMotion(f.speed)
                else selected=if(allowed.any { it.from==p }) p else -1
            }
        }
        invalidate()
        return true
    }
}
