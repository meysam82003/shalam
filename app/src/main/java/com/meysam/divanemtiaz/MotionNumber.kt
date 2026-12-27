package com.meysam.divanemtiaz

import android.animation.ValueAnimator
import android.graphics.*
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import kotlin.math.*

/** A live number is always separate from the input field. No intermediate frame updates game state. */
internal class MotionNumber(
    private val page:Screen,private val look:ScoreDesign,private val signed:Boolean=true
):View(page.host) {
    private val u=page.kit.density
    private val pen by lazy {ScoreTool(look)}
    private val stage by lazy {Stage(look,u)}
    private val nib=FloatArray(2)
    private var strokes:WrittenScore?=null
    private var progress=1f
    private var pause=0L
    private var text=""
    private var reel=""
    private var negative=false
    private var failed=false
    private var animator:ValueAnimator?=null
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface=RoyalFonts.get(context,true)
        textAlign=Paint.Align.CENTER
        strokeCap=Paint.Cap.ROUND
    }
    fun display(n:Int?,play:Boolean=true,delay:Long=0,hidden:Boolean=false,fail:Boolean=false):MotionNumber {
        page.host.writingQueue.drop(animator);animator=null
        text=when {
            hidden -> if(fail)"×" else "✓"
            n==null -> ""
            signed -> page.kit.signed(n)
            else -> page.kit.n(n)
        }
        failed=fail && !hidden
        negative=fail || (!hidden && n!=null && n<0)
        contentDescription=text
        // Direction marks belong to the accessible label, not to the moving wheels.
        if (look.delivery == Delivery.REEL) reel=text.filterNot { it == '\u200e' || it == '\u200f' }
        strokes=if(look.traces)WrittenScore(if(hidden)null else n,page.settings.general.persianDigits,hidden,fail,signed) else null
        pause=delay
        progress=if(play && text.isNotEmpty() && page.settings.general.animations && look!=ScoreDesign.CLASSIC)0f else 1f
        if(isAttachedToWindow)start()
        invalidate()
        return this
    }
    private fun start(){
        if(progress>=1 || animator!=null)return
        animator=ValueAnimator.ofFloat(0f,1f).apply {
            duration=when{look.traces && negative && signed->1540L;look.traces->1040L;else->1170L}
            startDelay=pause
            interpolator=LinearInterpolator()
            addUpdateListener {progress=it.animatedFraction;invalidate()}
            page.host.writingQueue.play(this,look.physical)
        }
    }
    override fun onAttachedToWindow(){super.onAttachedToWindow();start()}
    override fun onDetachedFromWindow(){page.host.writingQueue.drop(animator);animator=null;progress=1f;super.onDetachedFromWindow()}
    override fun onDraw(canvas:Canvas){
        if(text.isEmpty() || progress<=0)return
        val w=width.toFloat();val h=height.toFloat()
        val margin=if(failed)min(w*.17f,17*u) else 0f
        val x=(w+margin)/2;val y=h/2
        if(failed && progress>.72f){
            val r=min(h*.11f,margin*.25f)
            paint.color=look.red;paint.strokeWidth=1.8f*u
            canvas.drawLine(margin*.6f-r,y-r,margin*.6f+r,y+r,paint)
            canvas.drawLine(margin*.6f-r,y+r,margin*.6f+r,y-r,paint)
        }
        val color=if(negative)look.red else look.accent
        val trace=strokes
        if(trace!=null){
            val k=min(min(h*.031f,1.35f*u),(w-margin)*.76f/trace.width)
            val fraction=((progress-.09f)/.81f).coerceIn(0f,1f)
            trace.draw(canvas,x,y,k,fraction,color,look.accent,look.delivery==Delivery.DUST,nib)
            if(progress<1){
                canvas.save()
                val lift=max(1-progress/.09f,(progress-.90f)/.10f).coerceIn(0f,1f)
                canvas.translate(nib[0]+lift*lift*w,nib[1]-lift*h*.4f)
                val size=min(min(u*.65f,h/103f),w/155f)
                canvas.scale(size,size)
                pen.draw(canvas,progress,fraction,negative)
                canvas.restore()
            }
            return
        }
        paint.color=color;paint.style=Paint.Style.FILL
        paint.textSize=min(h*.61f,26*u)
        val usable=w-margin
        paint.textSize*=min(1f,usable*.78f/max(1f,paint.measureText(text)))
        val half=min(usable*.46f,paint.measureText(text)*.5f+8*u)
        val top=y-h*.4f
        val base=y+h*.4f
        // Preserve the instrument's face after the movement ends.
        when(look.delivery){
            Delivery.FLAP,Delivery.REEL->{
                paint.color=look.mix(color,.15f)
                canvas.drawRoundRect(x-half,top,x+half,base,4*u,4*u,paint)
                paint.color=look.mix(color,.28f)
                if(look.delivery==Delivery.FLAP){
                    canvas.drawRect(x-half,y-u/2,x+half,y+u/2,paint)
                    canvas.drawCircle(x-half+2*u,y,1.4f*u,paint)
                    canvas.drawCircle(x+half-2*u,y,1.4f*u,paint)
                } else {
                    canvas.drawRect(x-half,top,x+half,top+2*u,paint)
                    canvas.drawRect(x-half,base-2*u,x+half,base,paint)
                }
            }
            Delivery.TICKET->{
                paint.color=look.mix(color,.11f)
                canvas.drawRect(x-half,top,x+half,base,paint)
                paint.color=look.ground
                for(i in 0..4)for(edge in listOf(x-half,x+half))
                    canvas.drawCircle(edge,top+(base-top)*i/4,1.55f*u,paint)
            }
            Delivery.SCAN,Delivery.PULSE->{
                paint.strokeWidth=1.25f*u
                for(i in listOf(-1,1))for(j in listOf(-1,1)){
                    val px=x+half*i;val py=y+.4f*h*j
                    canvas.drawLine(px,py,px-i*4*u,py,paint)
                    canvas.drawLine(px,py,px,py-j*4*u,paint)
                }
            }
            Delivery.SWEEP,Delivery.ORBIT->{
                paint.style=Paint.Style.STROKE;paint.strokeWidth=1.2f*u
                paint.color=look.mix(color,.52f)
                val arc=RectF(x-half,top,x+half,base)
                if(look.delivery==Delivery.ORBIT)canvas.rotate(-9f,x,y)
                canvas.drawArc(arc,-90f,360f*progress,false,paint)
                if(look.delivery==Delivery.ORBIT)canvas.rotate(9f,x,y)
            }
            else->Unit
        }
        paint.color=color;paint.style=Paint.Style.FILL
        val baseline=y-(paint.ascent()+paint.descent())*.5f
        if(look.delivery==Delivery.REEL && progress<1){
            var left=x-paint.measureText(reel)/2f
            reel.forEachIndexed { i,ch->
                val advance=paint.measureText(reel,i,i+1)
                val px=left+advance/2f
                left+=advance
                val p=((progress-i*.28f/reel.length)/.72f).coerceIn(0f,1f)
                val offset=(1-p).pow(2)*10
                val count=floor(offset).toInt()
                val dy=(offset-count)*h
                for(j in 0..1) {
                    val n=ch.digitToIntOrNull()
                    val label=if(n==null)ch.toString() else page.kit.n((n+count+j)%10)
                    canvas.drawText(label,px,baseline+dy-j*h,paint)
                }
            }
        } else stage.render(canvas,w,h,progress){
            if(look.delivery==Delivery.PRESS){
                val dx=min(w*.47f,paint.measureText(text)/2+7*u)
                paint.style=Paint.Style.STROKE;paint.strokeWidth=1.4f*u
                canvas.drawRoundRect(x-dx,h*.10f,x+dx,h*.90f,5*u,5*u,paint)
                paint.style=Paint.Style.FILL
            }
            canvas.drawText(text,x,baseline,paint)
        }
    }
}

internal fun Screen.liveNumber(value:Int?,slot:String,signed:Boolean=true,delay:Long=0,
    style:ScoreDesign=host.skin(requireNotNull(ledgerGame)),height:Int=38):MotionNumber {
    return MotionNumber(this,style,signed).apply {
        tag="figure-$slot"
        layoutParams=LinearLayout.LayoutParams(-1,kit.dp(height))
        display(value,changed(slot,value),delay)
    }
}

internal fun Screen.scorePairs(sides:List<Side>,values:List<Int>,key:String):View =
    kit.grid(min(3,sides.size),sides.mapIndexed { i,side->
        kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
            addView(kit.text(side.name,TextStyle.LABEL_BOLD,Royal.ivory,Gravity.CENTER,2))
            addView(liveNumber(values.getOrNull(i),"$key-$i",delay=i*330L))
        }
    },5)

/** One short stagger per group, with the original layout reserved throughout. */
internal fun Screen.steps(group:View,slot:String,token:Any?,delay:Long=0L){
    if(ledgerGame==null || host.skin(ledgerGame!!)==ScoreDesign.CLASSIC || !changed(slot,token))return
    val children=if(group is android.view.ViewGroup)(0 until group.childCount).map { group.getChildAt(it) } else listOf(group)
    children.forEachIndexed { i,v -> slide(v,delay+min(i,14)*75L) }
}

internal fun Screen.slide(v:View,delay:Long){
    if(!settings.general.animations)return
    val enabled=v.isEnabled
    if(v.isClickable)v.isEnabled=false
    v.alpha=0f
    v.translationX=kit.dpf(22f)
    v.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view:View) {
            if(view.isClickable)view.postDelayed({view.isEnabled=enabled},delay+210L)
            view.animate().alpha(1f).translationX(0f).setStartDelay(delay).setDuration(440L)
                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
        override fun onViewDetachedFromWindow(view:View){
            view.animate().cancel();view.alpha=1f;view.translationX=0f;view.isEnabled=enabled
            view.removeOnAttachStateChangeListener(this)
        }
    })
}
