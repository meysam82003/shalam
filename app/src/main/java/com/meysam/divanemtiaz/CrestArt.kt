package com.meysam.divanemtiaz

import android.animation.ValueAnimator
import android.graphics.*
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import kotlin.math.min

/** The same twelve-petal rosette on the game selector, scorebook and role cards. */
internal class Rosette {
    private val petal = Path().apply {
        moveTo(0f,-100f)
        cubicTo(23f,-81f,30f,-54f,0f,-27f)
        cubicTo(-30f,-54f,-23f,-81f,0f,-100f)
    }
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG)
    fun draw(c:Canvas,x:Float,y:Float,r:Float,color:Int,opacity:Float,angle:Float=0f) {
        if(r<=0f)return
        c.save()
        c.translate(x,y)
        c.scale(r/100f,r/100f)
        c.rotate(angle)
        ink.style=Paint.Style.STROKE
        ink.strokeWidth=1.05f
        ink.color=Royal.alpha(color,opacity)
        repeat(12) {
            c.drawPath(petal,ink)
            c.rotate(30f)
        }
        c.drawCircle(0f,0f,87f,ink)
        c.drawCircle(0f,0f,92f,ink)
        ink.style=Paint.Style.FILL
        ink.color=Royal.alpha(color,min(1f,opacity*3))
        repeat(12) {
            c.drawCircle(0f,-92f,1.9f,ink)
            c.rotate(30f)
        }
        c.restore()
    }
}

/** Ornament stays above the caption area. Keep the shared surface, border and depth. */
internal class GameTileArt(private val u:Float,private val tint:Int):SimpleDrawable() {
    private val panel=PanelDrawable(u,PanelStyle.RAISED,22f)
    private val petals=Rosette()
    private val light=Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onBoundsChange(b:Rect) {
        panel.bounds=b
        val x=b.right-33*u
        val y=b.top+39*u
        light.shader=RadialGradient(x,y,59*u,Royal.alpha(tint,.17f),Royal.alpha(tint,0f),Shader.TileMode.CLAMP)
    }
    override fun draw(c:Canvas) {
        panel.draw(c)
        val x=bounds.right-33*u
        val y=bounds.top+39*u
        c.save()
        c.clipRect(bounds.left+5*u,bounds.top+5*u,bounds.right-5*u,bounds.bottom-7*u)
        c.drawCircle(x,y,56*u,light)
        petals.draw(c,x,y,34*u,tint,.18f)
        c.restore()
    }
}

/** Ornamental frame for score history. The surrounding page uses the app's own backdrop. */
internal class LedgerStock(private val s:ScoreDesign,private val u:Float):SimpleDrawable() {
    private val panel=PanelDrawable(u,PanelStyle.RAISED,21f)
    private val petals=Rosette()
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private val cut=Path()
    override fun onBoundsChange(b:Rect){
        panel.bounds=b
        cut.rewind()
        val r=18f*u
        cut.addRoundRect(b.left+4*u,b.top+4*u,b.right-4*u,b.bottom-7*u,r,r,Path.Direction.CW)
        p.shader=LinearGradient(0f,0f,0f,131*u,Royal.alpha(s.accent,.094f),Royal.alpha(s.accent,0f),Shader.TileMode.CLAMP)
    }
    override fun draw(c:Canvas){
        panel.draw(c)
        c.save()
        c.clipPath(cut)
        c.drawRect(bounds,p)
        petals.draw(c,bounds.right-10*u,bounds.top+12*u,75*u,s.accent,.092f)
        petals.draw(c,bounds.left+8*u,bounds.bottom-9*u,52*u,s.accent,.065f,15f)
        c.restore()
    }
}

internal fun Screen.crest(key:String,size:Int):View {
    val ink = gameTint(key)
    val medallion=object:View(host) {
        private val ornament=Rosette()
        private val field=Paint(Paint.ANTI_ALIAS_FLAG)
        private var motion:ValueAnimator?=null
        private var angle=0f
        override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
            if(w>0 && h>0) field.shader=RadialGradient(w*.5f,h*.5f,min(w,h)*.5f,
                Royal.alpha(ink,.3f), Royal.alpha(ink,0f),Shader.TileMode.CLAMP)
        }
        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if(!settings.general.animations)return
            motion=ValueAnimator.ofFloat(-24f,0f).apply {
                duration=1750
                interpolator=android.view.animation.DecelerateInterpolator()
                addUpdateListener { angle=it.animatedValue as Float;invalidate() }
                start()
            }
        }
        override fun onDetachedFromWindow(){motion?.cancel();motion=null;super.onDetachedFromWindow()}
        override fun onDraw(canvas:Canvas) {
            val x=width*.5f;val y=height*.5f;val r=min(x,y)
            canvas.drawCircle(x,y,r,field)
            ornament.draw(canvas,x,y,r*.97f,ink,.42f,angle)
            ornament.draw(canvas,x,y,r*.83f,Royal.goldLight,.28f,15f-angle)
        }
    }
    return FrameLayout(host).apply {
        layoutParams=android.widget.LinearLayout.LayoutParams(kit.dp(size),kit.dp(size))
        addView(medallion, FrameLayout.LayoutParams(-1,-1))
        addView(GameLogoView(host,key).apply {tag="crest-$key"},
            FrameLayout.LayoutParams(kit.dp(size/2),kit.dp(size*2/3),Gravity.CENTER))
    }
}

internal fun gameTint(key:String):Int = when(key){
    "spy" -> if(ThemeEngine.spec.light) 0xff812389.toInt() else 0xffed96fb.toInt()
    "panto" -> if(ThemeEngine.spec.light) 0xff414bb1.toInt() else 0xff9caaff.toInt()
    "shalam","mafia" -> Royal.crimsonLight
    "dolo" -> Royal.turquoiseLight
    "hezartaii" -> if(ThemeEngine.spec.light) 0xffaf640f.toInt() else 0xffffc45f.toInt()
    else -> Royal.goldLight
}
