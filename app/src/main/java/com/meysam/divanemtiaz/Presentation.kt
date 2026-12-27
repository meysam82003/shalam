package com.meysam.divanemtiaz

import android.animation.ValueAnimator
import android.graphics.*
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import kotlin.math.*

/** Effects draw the content itself. A covered word or role is never passed here. */
internal enum class Delivery(val label:String) {
    INK("دست‌خط"), DUST("گچ و غبار"), PRESS("مهر برجسته"), STILL("کلاسیک"),
    PIXELS("تابلوی پیکسلی"), TICKET("چاپ بلیت"), ORBIT("مدار ستاره‌ها"),
    TYPE("ماشین تحریر"), PETALS("باز شدن گلبرگ‌ها"), SCAN("اسکن لیزری"),
    FLAP("تابلوی ورق‌خور"), IRIS("دریچهٔ دوربین"), BRAILLE("حک نقطه‌ای"),
    WEAVE("بافت تار و پود"), WAVE("موج آب"), PULSE("نوار نبض"),
    HEX("چیدمان لانه‌زنبوری"), SCROLL("باز شدن طومار"), SWEEP("عقربهٔ زمان"),
    MAIL("پاکت نامه"), CURTAIN("پردهٔ نمایش"), SHARDS("ویترای"),
    PEAKS("ستون‌های نمودار"), REEL("غلتک شمارنده")
}

internal val ScoreDesign.delivery:Delivery get()=when(this){
    ScoreDesign.PAPER->Delivery.INK
    ScoreDesign.CHALK->Delivery.DUST
    ScoreDesign.SEAL->Delivery.PRESS
    ScoreDesign.CLASSIC->Delivery.STILL
    ScoreDesign.GRID->Delivery.PIXELS
    ScoreDesign.TICKET->Delivery.TICKET
    ScoreDesign.STARS->Delivery.ORBIT
    ScoreDesign.NEWS->Delivery.TYPE
    ScoreDesign.BLOOM->Delivery.PETALS
    ScoreDesign.PLAN->Delivery.SCAN
    ScoreDesign.WOOD->Delivery.FLAP
    ScoreDesign.PALACE->Delivery.IRIS
    ScoreDesign.DOTS->Delivery.BRAILLE
    ScoreDesign.TARTAN->Delivery.WEAVE
    ScoreDesign.OCEAN->Delivery.WAVE
    ScoreDesign.NEON->Delivery.PULSE
    ScoreDesign.HONEY->Delivery.HEX
    ScoreDesign.INK->Delivery.SCROLL
    ScoreDesign.COURT->Delivery.SWEEP
    ScoreDesign.POST->Delivery.MAIL
    ScoreDesign.LEATHER->Delivery.CURTAIN
    ScoreDesign.TILE->Delivery.SHARDS
    ScoreDesign.MOUNTAIN->Delivery.PEAKS
    ScoreDesign.TAPE->Delivery.REEL
}

internal val ScoreDesign.traces get()=delivery==Delivery.INK || delivery==Delivery.DUST
internal val ScoreDesign.physical get()=traces || delivery==Delivery.PRESS

/** A mask is local to the measured bounds of the content, including RTL shaped words. */
internal class Stage(private val style:ScoreDesign,private val u:Float){
    private val path=Path()
    private val brush=Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect=RectF()
    private val camera=Camera()
    private val transform=Matrix()
    private val tool by lazy {ScoreTool(style)}
    private val mode=style.delivery
    fun render(c:Canvas,w:Float,h:Float,f:Float,draw:()->Unit) {
        if(w<=0f || h<=0f || f<=0f)return
        if(f>=1f || mode==Delivery.STILL){draw();return}
        val t=f*f*(3-2*f)
        val x=w*(1-t);val y=h*t;val a=w/2;val b=h/2
        val z=min(min(u,h/60),w/115)
        brush.style=Paint.Style.FILL;brush.color=style.accent;brush.strokeWidth=1.5f*u
        path.rewind()
        c.save();c.clipRect(0f,0f,w,h)
        fun mask(){c.save();c.clipPath(path);draw();c.restore()}
        fun crop(l:Float,top:Float,r:Float,base:Float){
            c.save();c.clipRect(l,top,r,base);draw();c.restore()
        }
        fun line(l:Float,top:Float,r:Float,base:Float){
            c.drawLine(l,top,r,base,brush)
        }
        fun spoke(px:Float,py:Float,radius:Float,num:Int){
            repeat(num){i->
                val angle=PI*2*i/num
                val dx=px+radius*cos(angle).toFloat();val dy=py+radius*sin(angle).toFloat()
                if(i==0)path.moveTo(dx,dy) else path.lineTo(dx,dy)
            }
            path.close()
        }
        when(mode){
            Delivery.INK,Delivery.DUST->{
                val front=w*(1-(f/.87f).coerceIn(0f,1f))
                crop(front,0f,w,h)
                c.translate(front + w*((f-.87f)/.13f).coerceAtLeast(0f).pow(2),h*(.60f+.13f*sin(f*62)))
                c.scale(z,z);tool.draw(c,f,f,false)
            }
            Delivery.PRESS->{
                if(f>=.5f)draw()
                c.translate(a,b);c.scale(z,z);tool.draw(c,f,f,false)
            }
            Delivery.TYPE->{
                val k=max(3,(w/(u*13)).toInt())
                val edge=w-w*floor(t*k)/k
                crop(edge,0f,w,h)
                c.drawRect(edge-2*u,h*.16f,edge,h*.84f,brush)
            }
            Delivery.PIXELS,Delivery.BRAILLE,Delivery.HEX->{
                val pitch=max(5*u,max(w/24,h/20))
                val rows=(h/pitch).toInt()+2
                val cols=(w/pitch).toInt()+2
                repeat(rows){j->repeat(cols){i->
                    val px=i*pitch+(if(mode==Delivery.HEX && j%2==1)pitch/2 else 0f)
                    val py=j*pitch
                    val order=when(mode){
                        Delivery.PIXELS->((i*71+j*53+i*j*17)%97)/97f
                        Delivery.BRAILLE->(.68f*py/h+.32f*(1-px/w))
                        else->hypot((px-a)/w,(py-b)/h)*1.36f
                    }
                    val r=pitch*((t-.69f*order.coerceIn(0f,1f))/.28f).coerceIn(0f,1f)
                    if(r>0)when(mode){
                        Delivery.PIXELS->path.addRect(px-r*.52f,py-r*.52f,px+r*.52f,py+r*.52f,Path.Direction.CW)
                        Delivery.BRAILLE->path.addCircle(px,py,r*.73f,Path.Direction.CW)
                        else->spoke(px,py,r*.83f,6)
                    }
                }}
                mask()
            }
            Delivery.TICKET->{
                c.save();c.translate(0f,y-h);draw();c.restore()
                brush.style=Paint.Style.STROKE;brush.pathEffect=DashPathEffect(floatArrayOf(4*u,3*u),0f)
                line(0f,y,w,y);brush.pathEffect=null
                brush.style=Paint.Style.FILL;c.drawCircle(x,y,3*u,brush)
            }
            Delivery.SCAN->{
                crop(x,0f,w,h)
                repeat(7){i->brush.alpha=200-i*30;line(x+i*u,0f,x+i*u,h)}
                brush.alpha=255;c.drawCircle(x,b,3*u,brush)
            }
            Delivery.SWEEP->{
                val r=hypot(a,b)+1
                rect.set(a-r,b-r,a+r,b+r);path.moveTo(a,b);path.arcTo(rect,-90f,t*360);path.close()
                mask();line(a,b,a+r*sin(t*6.283f),b-r*cos(t*6.283f))
            }
            Delivery.PETALS->{
                for(i in 0..7){
                    val angle=i*PI/4
                    val r=(t*1.35f-.035f*i).coerceIn(0f,1f)
                    val px=a+cos(angle).toFloat()*a*r*.77f;val py=b+sin(angle).toFloat()*b*r*.77f
                    path.addOval(px-a*r*.92f,py-b*r*.92f,px+a*r*.92f,py+b*r*.92f,Path.Direction.CW)
                }
                mask()
            }
            Delivery.ORBIT->{
                c.save();c.rotate((1-t)*-32,a,b);c.scale(t,t,a,b);draw();c.restore()
                repeat(9){i->
                    val q=t*6.283f+i*.22f
                    c.drawCircle(a+cos(q)*a*t,b+sin(q)*b*t,(10-i)*.32f*u,brush)
                }
            }
            Delivery.FLAP->{
                val p=if(t<.5f)t*2 else (1-t)*2
                crop(0f,0f,w,b)
                c.save();camera.save();camera.rotateX(if(t<.5f)90*p else -90*p)
                camera.getMatrix(transform);camera.restore()
                transform.preTranslate(-a,-b);transform.postTranslate(a,b);c.concat(transform)
                if(t<.5f){brush.color=style.mix(style.accent,.35f);c.drawRect(0f,0f,w,b,brush)}
                else crop(0f,b,w,h)
                c.restore();line(0f,b,w,b)
            }
            Delivery.IRIS->{
                val r=t*hypot(a,b)*1.12f
                c.save();c.rotate(60*t,a,b);spoke(a,b,r,8);c.clipPath(path);c.rotate(-60*t,a,b);draw();c.restore()
                brush.style=Paint.Style.STROKE;c.rotate(60*t,a,b);c.drawPath(path,brush)
                repeat(8){c.rotate(45f,a,b);line(a+r,b,a+r+max(w,h),b+max(w,h)*.42f)}
            }
            Delivery.WEAVE->{
                repeat(10){i->
                    val run=if(i%2==0)t else 1-t
                    path.addRect(if(i%2==0)0f else w*run,i*h/10,if(i%2==0)w*run else w,(i+1)*h/10,Path.Direction.CW)
                    path.addRect(i*w/10,b*(1-t),(i+1)*w/10,b*(1+t),Path.Direction.CW)
                };mask()
            }
            Delivery.WAVE->{
                path.moveTo(0f,h)
                for(i in 0..60)path.lineTo(i*w/60,h-y+sin(i*.18f+f*10)*h*.14f*sin(t*PI.toFloat()))
                path.lineTo(w,h);path.close();mask()
                brush.style=Paint.Style.STROKE;c.drawPath(path,brush)
            }
            Delivery.PULSE->{
                crop(x,0f,w,h)
                brush.style=Paint.Style.STROKE
                path.moveTo(0f,b);path.lineTo(x-15*u,b);path.lineTo(x-9*u,h*.87f)
                path.lineTo(x-4*u,h*.1f);path.lineTo(x,b);c.drawPath(path,brush)
                c.drawCircle(x,b,2*u,brush)
            }
            Delivery.SCROLL->{
                crop(x/2,0f,w-x/2,h)
                for(k in listOf(x/2,w-x/2)){
                    brush.color=style.accent;c.drawRoundRect(k-3*u,0f,k+3*u,h,3*u,3*u,brush)
                    brush.color=style.ground;line(k-u,u,k-u,h-u)
                }
            }
            Delivery.MAIL->{
                val top=(1-t)*h
                c.save();c.translate(0f,top);c.rotate(8f*(1-t),a,b);draw();c.restore()
                path.moveTo(0f,y);path.lineTo(a,y+top*.5f);path.lineTo(w,y);path.lineTo(w,h);path.lineTo(0f,h);path.close()
                brush.color=style.mix(style.accent,.27f);c.drawPath(path,brush)
                brush.color=style.accent;line(0f,y,a,y+top*.5f);line(w,y,a,y+top*.5f)
            }
            Delivery.CURTAIN->{
                draw()
                repeat(2){side->c.save()
                    if(side==1)c.scale(-1f,1f,a,b)
                    repeat(10){i->
                        brush.color=style.mix(style.accent,if(i%2==0).22f else .09f)
                        c.drawRect(x*i/20,0f,x*(i+1)/20,h,brush)
                    }
                    brush.color=style.accent;line(x/2,0f,x/2,h);c.restore()
                }
            }
            Delivery.SHARDS->{
                repeat(16){i->
                    val r=hypot(a,b)*((t-(i*7%16)/24f)*3).coerceIn(0f,1f)
                    path.moveTo(a,b)
                    for(j in i..i+1)path.lineTo(a+r*cos(j*PI/8).toFloat(),b+r*sin(j*PI/8).toFloat())
                    path.close()
                };mask()
            }
            Delivery.PEAKS->{
                repeat(12){i->
                    val top=h*(1-((t-(i*5%12)*.04f)*2).coerceIn(0f,1f))
                    path.addRect(w*i/12,top,w*(i+1)/12,h,Path.Direction.CW)
                    line(w*i/12,top,w*(i+1)/12,top)
                };mask()
            }
            Delivery.REEL->{
                for(j in 0..1){
                    c.save();c.translate(0f,h*((1-t)*2.8f%1f-j));draw();c.restore()
                }
            }
            Delivery.STILL->draw()
        }
        c.restore()
    }
}

/** Rebuilding one choice must not replay all earlier answers. */
internal fun Screen.changed(slot:String,token:Any?):Boolean {
    val previous=motionKeys.put(slot,token)
    return previous!=token && settings.general.animations
}

internal fun Screen.present(child:View,delay:Long=0,play:Boolean=true,
    style:ScoreDesign=host.skin(requireNotNull(ledgerGame)),duration:Long=1180L):View {
    if(!play || !settings.general.animations || style==ScoreDesign.CLASSIC)return child
    return RevealFrame(this,child,style,delay,duration)
}

internal class RevealFrame(page:Screen,child:View,look:ScoreDesign,private val wait:Long,
    private val length:Long):FrameLayout(page.host) {
    private val queue=page.host.writingQueue
    private val physical=look.physical
    private val stage=Stage(look,page.kit.density)
    private val paper=look.takeIf { it.traces }
    private var letters:LetterTrace?=null
    private var fraction=0f
    private var run:ValueAnimator?=null
    init {
        val old=child.layoutParams
        if(old!=null)layoutParams=old
        addView(child,LayoutParams(LayoutParams.MATCH_PARENT,if(child is RoleCardView)LayoutParams.MATCH_PARENT else LayoutParams.WRAP_CONTENT,Gravity.CENTER))
    }
    override fun onAttachedToWindow(){
        super.onAttachedToWindow()
        if(fraction>=1)return
        run=ValueAnimator.ofFloat(0f,1f).apply {
            duration=length;startDelay=wait;interpolator=LinearInterpolator()
            addUpdateListener {fraction=it.animatedFraction;invalidate()}
            queue.play(this,physical)
        }
    }
    override fun onDetachedFromWindow(){queue.drop(run);run=null;fraction=1f;super.onDetachedFromWindow()}
    override fun dispatchDraw(canvas:Canvas){
        val child=getChildAt(0)
        if(fraction>0 && fraction<1 && paper!=null && child is android.widget.TextView && child.background==null){
            if(letters==null)letters=LetterTrace(child,paper,resources.displayMetrics.density)
            canvas.save();canvas.translate(child.left.toFloat(),child.top.toFloat())
            letters!!.draw(canvas,fraction){child.draw(canvas)}
            canvas.restore()
        } else stage.render(canvas,width.toFloat(),height.toFloat(),fraction){super.dispatchDraw(canvas)}
    }
}


/** Follow the shaped Persian text, including joined letters and separate lines.
 * Only the small trace map survives the first frame; the source pixels are discarded. */
private class LetterTrace(view:android.widget.TextView,val style:ScoreDesign,val u:Float){
    private val nib=ScoreTool(style)
    private data class Strip(val top:Int,val base:Int,val first:Int,val last:Int,val centers:FloatArray)
    private val strips=ArrayList<Strip>()
    private var length=0
    init {
        val w=view.width
        val h=view.height
        val layout=view.layout
        if(w>0 && h>0 && w.toLong()*h<=1800000 && layout!=null){
            val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            val paint=Canvas(bitmap)
            paint.translate(view.compoundPaddingLeft.toFloat(),view.totalPaddingTop.toFloat())
            layout.draw(paint)
            val row=IntArray(w)
            for(i in 0 until layout.lineCount){
                val top=(layout.getLineTop(i)+view.totalPaddingTop).coerceIn(0,h)
                val bottom=(layout.getLineBottom(i)+view.totalPaddingTop).coerceIn(top,h)
                val count=IntArray(w)
                val sums=FloatArray(w)
                var l=w;var r=0
                for(y in top until bottom){
                    bitmap.getPixels(row,0,w,0,y,w,1)
                    for(x in row.indices) if((row[x] ushr 24)>30){
                        l=min(l,x);r=max(r,x)
                        sums[x]+=y.toFloat();count[x]++
                    }
                }
                if(l>=r)continue
                var previous=(top+bottom)/2f
                for(x in r downTo l){
                    if(count[x]>0)previous=.35f*previous+.65f*sums[x]/count[x]
                    sums[x]=previous
                }
                strips.add(Strip(top,bottom,l,r,sums));length+=r-l
            }
            bitmap.recycle()
        }
    }
    fun draw(canvas:Canvas,progress:Float,content:()->Unit){
        if(length==0 || progress>=1){content();return}
        var left=length*(progress/.9f).coerceIn(0f,1f)
        for((i,strip) in strips.withIndex()){
            val dx=strip.last-strip.first
            if(left>dx && i<strips.lastIndex){left-=dx;continue}
            val x=(strip.last-left).coerceIn(strip.first.toFloat(),strip.last.toFloat())
            canvas.save()
            val clip=Path().apply {
                addRect(0f,0f,canvas.width.toFloat(),strip.top.toFloat(),Path.Direction.CW)
                addRect(x,strip.top.toFloat(),canvas.width.toFloat(),strip.base.toFloat(),Path.Direction.CW)
            }
            canvas.clipPath(clip);content();canvas.restore()
            val lift=((progress-.9f)/.1f).coerceAtLeast(0f)
            canvas.save()
            canvas.translate(x+lift*lift*canvas.width,strip.centers[x.toInt()]-lift*22*u)
            val scale=min(.72f*u,(strip.base-strip.top)/83f)
            canvas.scale(scale,scale);nib.draw(canvas,progress,progress,false);canvas.restore()
            break
        }
    }
}
