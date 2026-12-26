package com.meysam.divanemtiaz

import android.animation.ValueAnimator
import android.graphics.*
import android.view.Gravity
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import kotlin.math.*

/** A live score surface. Scores stay in the engine, animation owns only a fractional clock. */
internal class ScorePaper(private val activity:MainActivity,private val design:ScoreDesign,
    private val sheet:ScoreSheet,play:Boolean,private val preview:Boolean=false):FrameLayout(activity) {
    companion object {
        private fun line(rows:Int)=if(rows<=2)68 else 53
        fun height(kit:RoyalKit,sheet:ScoreSheet)=kit.dp(56+sheet.rows.size*line(sheet.rows.size))
    }
    private val kit=activity.kit
    private val paper=design==ScoreDesign.PAPER
    private val chalk=design==ScoreDesign.CHALK
    private val font=RoyalFonts.get(context,true)
    private val rowH=line(sheet.rows.size).toFloat()
    private val header=46f
    private val u=kit.density
    private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface=font;textAlign=Paint.Align.CENTER }
    private val base=if(paper)0xff273b59.toInt() else if(chalk)0xfff0f7e9.toInt() else 0xfff8eaca.toInt()
    private val sub=if(paper)0xff5d6871.toInt() else if(chalk)0xffbde6d4.toInt() else 0xffe6c286.toInt()
    private val ink=if(paper)0xff154d9e.toInt() else if(chalk)0xff9bf6d9.toInt() else 0xff99efcf.toInt()
    private val red=if(paper)0xffb03436.toInt() else 0xffffaaa1.toInt()
    private val rule=if(paper)0x442d69ad else 0x38efd6a9
    private val tool=ScoreTool(design)
    private val size=if(sheet.rows.size>2)30 else 38
    private val rows=sheet.rows
    private val strokes=rows.map {
        WrittenScore(it.points,kit.settings.general.persianDigits,sheet.hidden && sheet.hasEntry)
    }
    private val count=min(6,rows.size)
    private val animate=play && kit.settings.general.animations && count>0
    private var time=if(animate)0f else 1f
    private var clock:ValueAnimator?=null
    private var backgroundInk:Shader?=null
    private val points=FloatArray(2)
    private var w=0f
    private val h=56f+rowH*rows.size
    private val roller=RectF()
    private val texture=FloatArray(860).also { a->
        val rand=java.util.Random(37)
        for(i in a.indices)a[i]=rand.nextFloat()
    }
    init {
        tag="score-paper-"+design.key
        setWillNotDraw(false)
        layoutParams=android.widget.LinearLayout.LayoutParams(-1,height(kit,sheet))
        contentDescription=buildString {
            append(design.title+"، "+kit.n(sheet.caption))
            if(sheet.hidden)append("، امتیازها پنهان است")
            for(row in rows) {
                append("، "+row.side.name)
                row.points?.let { append("، "+kit.signed(it)) }
                row.total?.let { append("، جمع "+kit.signed(it)) }
                row.stage?.let { append("، مرحله "+kit.signed(it)) }
            }
        }
        rows.forEachIndexed { index,row->
            addView(kit.avatar(row.side,size).apply { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO },
                LayoutParams(kit.dp(size),kit.dp(size),Gravity.RIGHT or Gravity.TOP).apply {
                    rightMargin=kit.dp(if(row.rank==null)15 else 29)
                    topMargin=((header+rowH*(index+.5f)-size*.5f)*u).roundToInt()
                })
        }
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if(!animate || time==1f || clock!=null)return
        clock=ValueAnimator.ofFloat(0f,1f).apply {
            duration=when {
                design==ScoreDesign.SEAL -> 600L+count*475L
                count<=2 -> if(sheet.hidden)1550L else 2760L
                else -> 780L+count*810L
            }
            startDelay=if(preview)120L else 350L
            interpolator=LinearInterpolator()
            addUpdateListener { time=it.animatedFraction;invalidate() }
            start()
        }
    }
    override fun onDetachedFromWindow() {
        clock?.cancel()
        clock=null
        time=1f
        super.onDetachedFromWindow()
    }
    override fun onSizeChanged(width:Int,height:Int,oldw:Int,oldh:Int) {
        w=width/u
        val shades=when {
            paper->intArrayOf(0xfff0dfbe.toInt(),0xfffffcf2.toInt(),0xfffaf1dd.toInt())
            chalk->intArrayOf(0xff143d3b.toInt(),0xff225950.toInt(),0xff103431.toInt())
            else->intArrayOf(0xff101f36.toInt(),0xff263d5a.toInt(),0xff101c32.toInt())
        }
        backgroundInk=LinearGradient(0f,0f,w,h,shades,null,Shader.TileMode.CLAMP)
    }
    private fun box(c:Canvas,x:Float,y:Float,r:Float,b:Float,radius:Float,color:Int,stroke:Float=0f) {
        p.color=color
        p.style=if(stroke>0)Paint.Style.STROKE else Paint.Style.FILL
        p.strokeWidth=stroke
        c.drawRoundRect(x,y,r,b,radius,radius,p)
        p.style=Paint.Style.FILL
    }
    private fun label(c:Canvas,text:String,x:Float,y:Float,size:Float,maxW:Float,color:Int) {
        if(maxW<=1)return
        p.color=color;p.textSize=size
        val measured=p.measureText(text)
        var s=text
        if(measured>maxW) {
            p.textSize=max(size*.74f,size*maxW/measured)
            if(p.measureText(text)>maxW) {
                val n=p.breakText(text,true,max(0f,maxW-p.measureText("…")),null)
                s=text.take(n)+"…"
            }
        }
        c.drawText(s,x,y-(p.descent()+p.ascent())*.5f,p)
    }
    private fun surface(c:Canvas) {
        box(c,1f,5f,w-1,h-1,15f,if(paper)0xffbf9d6c.toInt() else if(chalk)0xff7c4c2b.toInt() else 0xff9c753d.toInt())
        p.shader=backgroundInk
        box(c,1f,1f,w-1,h-5,14f,Color.WHITE)
        p.shader=null
        box(c,1.5f,1.5f,w-1.5f,h-5.5f,14f,if(paper)0xffc7ab7b.toInt() else 0xffd0a569.toInt(),if(chalk)3.5f else 1.2f)
        if(!paper)box(c,6f,6f,w-6,h-10,10f,if(chalk)0x506fa89a else 0x80e8bf81.toInt(),.8f)
        if(paper || chalk) {
            p.color=if(chalk)0x30ddffed else 0x20936037
            p.strokeWidth=if(chalk)1f else .65f
            for(i in texture.indices step 2)c.drawPoint(9+texture[i]*(w-18),9+texture[i+1]*(h-23),p)
        }
        if(paper) {
            p.color=0x65ce5063;p.strokeWidth=.8f
            c.drawLine(w-12,3f,w-12,h-8,p)
            for(i in 0..8) {
                val x=22+(w-44)*i/8
                p.color=0xff836a51.toInt();c.drawCircle(x,8f,2.4f,p)
                box(c,x-1.45f,0f,x+1.45f,9f,1.45f,0xff5e6771.toInt())
                box(c,x-.9f,.3f,x-.1f,8f,.3f,0xffdee4e3.toInt())
            }
        }
    }
    override fun dispatchDraw(canvas:Canvas) {
        val c=canvas
        c.save();c.scale(u,u)
        surface(c)
        val tx=w*.164f
        val sx=w*.446f
        val nameX=w*.58f
        val cy=27f
        label(c,if(sheet.hidden)"پنهان" else "مجموع",tx,cy,13f,w*.24f,sub)
        label(c,kit.n(sheet.caption),sx,cy,13f,w*.246f,base)
        val center=(nameX+w-11)*.5f
        if(isClickable) {
            box(c,nameX+4,cy-14,w-17,cy+14,12f,if(paper)0x17155389 else 0x1af8e2ad)
            label(c,"تغییر طرح",center+6,cy,12.5f,w*.30f,base)
            RoyalIcons.draw(c,RoyalIcon.EDIT,RectF(nameX+10,cy-7,nameX+24,cy+7),base,p,1.5f)
            p.style=Paint.Style.FILL;p.textAlign=Paint.Align.CENTER
        } else label(c,design.title,center,cy,13f,w*.34f,base)
        p.strokeWidth=1f;p.color=rule
        c.drawLine(10f,header,w-10,header,p)
        if(paper) {
            c.drawLine(w*.302f,header,w*.302f,h-6,p)
            c.drawLine(nameX,header,nameX,h-6,p)
        }
        var active=-1
        val phase=((time-.11f)/.77f).coerceIn(0f,1f)*count
        val negative=rows.getOrNull((phase.toInt()).coerceAtMost(count-1))?.points?.let {it<0}==true
        val first=max(0,((scrollY/u-header)/rowH).toInt())
        c.getClipBounds(clip)
        val visibleFirst=max(first,((clip.top-header)/rowH).toInt())
        val visibleEnd=min(rows.size,((clip.bottom-header)/rowH).toInt()+1)
        for(i in visibleFirst until visibleEnd) {
            val row=rows[i]
            val y=header+rowH*(i+.5f)
            if(i>0) {
                p.color=rule;p.strokeWidth=1f
                c.drawLine(11f,y-rowH/2,w-11,y-rowH/2,p)
            }
            if(!paper && !chalk)box(c,11f,y-rowH/2+3,w-11,y+rowH/2-3,8f,0x0cfaf3ce)
            val end=w-(if(row.rank==null)20 else 34)-size
            val nx=(nameX+end)*.5f
            label(c,row.side.name,nx,if(row.stage==null)y else y-9,15f,end-nameX-5,base)
            row.stage?.let { label(c,"مرحله "+kit.signed(it),nx,y+10,11f,end-nameX-4,sub) }
            row.rank?.let{label(c,kit.n(it),w-20,y,12f,17f,if(row.leading)ink else sub)}
            if(row.leading)box(c,9f,y-13,12f,y+13,1.5f,if(paper)0xffb77a2d.toInt() else 0xffffcb6a.toInt())
            label(c,row.total?.let { kit.n(it.toString().replace('-','−')).let { s->"\u200e"+s+"\u200e" } }?:"•••",
                tx,y,if(rowH>60)26f else 22f,w*.24f,if((row.total?:0)<0)red else base)
            val step=if(i>=count)1f else (phase-i).coerceIn(0f,1f)
            val color=if((row.points?:0)<0)red else ink
            val stroke=strokes[i]
            if(stroke.empty) { label(c,"—",sx,y,16f,w*.23f,sub);continue }
            if(design==ScoreDesign.SEAL) {
                if(step>=.5f) {
                    c.save();c.rotate(if(i%2==0)-5f else 4f,sx,y)
                    val half=min(39f,w*.118f)
                    box(c,sx-half,y-16,sx+half,y+16,6f,color,1.5f)
                    box(c,sx-half+3,y-13,sx+half-3,y+13,4f,color,.55f)
                    label(c,row.points?.let {kit.signed(it)}?:"✓",sx,y,19f,half*2-10,color)
                    c.restore()
                }
                points[0]=sx;points[1]=y
            } else {
                val scale=min(if(rowH>60)1.18f else .95f,w*.246f/stroke.width)
                stroke.draw(c,sx,y,scale,step,color,ink,chalk,points)
            }
            if(time<1f && i==min(phase.toInt(),count-1)){
                active=i;roller.left=points[0];roller.top=points[1]
            }
        }
        c.restore()
        super.dispatchDraw(canvas)
        if(active>=0) {
            c.save();c.scale(u,u)
            val inOut=min(time/.11f,(1f-time)/.12f).coerceIn(0f,1f)
            val travel=(1-inOut)*(1-inOut)
            val part=(phase-active).coerceIn(0f,1f)
            // Lift the stamp and travel continuously between impressions.
            val offset=if(design==ScoreDesign.SEAL)when {
                part<.24f && active>0 -> -rowH*.5f*(1-part/.24f).pow(2)
                part>.76f && active<count-1 -> rowH*.5f*((part-.76f)/.24f).pow(2)
                else -> 0f
            } else 0f
            val y=roller.top+offset
            val endOfLine=if(active<count-1 && part>.88f) (part-.88f)/.12f else 0f
            val hop=if(design!=ScoreDesign.SEAL)endOfLine*endOfLine*(3-2*endOfLine) else 0f
            val x=roller.left
            val target=strokes.getOrNull(active+1)
            if(hop>0 && target!=null) {
                val k=min(if(rowH>60)1.18f else .95f,w*.246f/target.width)
                target.start(sx,header+rowH*(active+1.5f),k,points)
            }
            val lift=sin(hop*PI).toFloat()
            c.translate(x+(points[0]-x)*hop+travel*w*.72f+lift*9,y+(points[1]-y)*hop-lift*16+travel*22)
            val z=min(1f,w/315f)
            c.scale(z,z)
            tool.draw(c,time,part,negative)
            c.restore()
        }
    }
    private val clip=Rect()
}
