package com.meysam.divanemtiaz

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.widget.FrameLayout
import kotlin.math.min
import kotlin.math.sin

/** Display-only shuffled labels. A slot never depends on the score, sign or winner.
 * Regenerating a prefix after reopening or adding hands preserves every preceding label. */
internal class MenfiMask(sessionId:Long, rows:Int) {
    private val codes=IntArray(min(rows,4500)*2)
    init {
        // Sparse Fisher-Yates: materialize only the swaps actually needed by this ledger.
        val random=java.util.Random(sessionId xor 0x5F4D454E46494CL)
        val swaps=HashMap<Int,Int>()
        for(i in codes.indices) {
            val j=i+random.nextInt(9000-i)
            val chosen=swaps[j]?:j
            if(j!=i)swaps[j]=swaps[i]?:i
            swaps.remove(i)
            codes[i]=1000+chosen
        }
    }
    fun code(row:Int,side:Int):Int? =
        if(row in 0 until codes.size/2 && side in 0..1) codes[2*row+side] else null
}

/** Erase the unsigned cover, then reveal the existing score renderer in the same bounds. */
internal class MenfiWipe(page:Screen,cover:View,private val actual:View,private val delay:Long):
    FrameLayout(page.host) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val density=page.kit.density
    private var fraction=0f
    private var animator:ValueAnimator?=null
    init {
        addView(actual,LayoutParams(-1,-1))
        addView(cover,LayoutParams(-1,-1))
        actual.importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    override fun onAttachedToWindow(){
        super.onAttachedToWindow()
        if(childCount==1)return
        animator=ValueAnimator.ofFloat(0f,1f).apply {
            duration=1140L
            startDelay=delay
            interpolator=android.view.animation.LinearInterpolator()
            addUpdateListener{
                fraction=it.animatedFraction
                if(fraction>=1f)finishWipe()
                invalidate()
            }
            start()
        }
    }
    private fun finishWipe(){
        if(childCount>1)removeViewAt(1)
        actual.importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_AUTO
    }
    override fun onDetachedFromWindow(){
        animator?.cancel();animator=null
        finishWipe()
        super.onDetachedFromWindow()
    }
    override fun dispatchDraw(canvas:Canvas){
        if(childCount==1){super.dispatchDraw(canvas);return}
        val w=width.toFloat()
        val h=height.toFloat()
        if(fraction<.58f){
            val x=w*(1f-ease(fraction/.58f))
            val n=canvas.save()
            canvas.clipRect(0f,0f,x,h)
            drawChild(canvas,getChildAt(1),drawingTime)
            canvas.restoreToCount(n)
            if(x>0f && x<w){
                canvas.save()
                canvas.translate(x,h*.5f+sin(fraction*36f)*h*.14f)
                canvas.rotate(-16f)
                val u=min(density,h/42f)
                canvas.scale(u,u)
                paint.color=0x29122338
                canvas.drawRoundRect(-6f,-11f,10f,16f,3f,3f,paint)
                paint.color=0xffef927d.toInt()
                canvas.drawRoundRect(-8f,-14f,8f,14f,3f,3f,paint)
                paint.color=0xff215793.toInt()
                canvas.drawRect(-8f,-7f,8f,6f,paint)
                paint.color=0xfffce4b5.toInt()
                canvas.drawRect(-8f,3f,8f,5f,paint)
                canvas.restore()
            }
        }else{
            val n=canvas.save()
            canvas.clipRect(0f,0f,w*ease((fraction-.58f)/.42f),h)
            drawChild(canvas,actual,drawingTime)
            canvas.restoreToCount(n)
        }
    }
}

internal fun View.afterWipe(delay:Long):View = apply {
    alpha=0f
    animate().alpha(1f).setStartDelay(delay).setDuration(320L).start()
}

internal val GameSession.usesMasks:Boolean get()=game==GameType.MENFI && rules.menfi.hidden
