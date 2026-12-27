package com.meysam.divanemtiaz

import android.graphics.*
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import kotlin.math.*

/** A read-only presentation of an already accepted event. Never deals or changes a score. */
internal data class CourtCue(val title:String,val detail:String,val avatar:Int,
    val cards:List<Int> = emptyList(),val names:List<String> = emptyList(),val step:Int=1,
    val outcome:Int=-1,val dealer:Boolean=false) {
    val interval=if(cards.size<=16) 420L else 310L
    val duration=when { cards.isNotEmpty()->cards.size*interval+2050;dealer->2160L;else->2460L }
}

internal fun aceCue(cards:List<Int>,names:List<String>,avatars:List<Int>,step:Int):CourtCue {
    val winner=FirstAce.owner(cards,step)
    return CourtCue("حاکم اول",names[winner],avatars[winner],cards,names,step)
}

internal fun resultCue(outcome:Int,teams:List<String>)=CourtCue(
    when(outcome){0->"هر دو تیم گرفتند";3->"هر دو تیم منفی شدند";else->"یک تیم منفی شد"},
    when(outcome){1->teams[1]+" نگرفت";2->teams[0]+" نگرفت";0->"دست رفاقت";else->"هیچ تیمی به تعهدش نرسید"},
    -1,names=teams,outcome=outcome)

internal fun SeatView.menfiOutcome():Int {
    require(phase==Phase.END && commitments.none{it==null})
    return (if(wins[0]<commitments[0]!!)2 else 0)+(if(wins[1]<commitments[1]!!)1 else 0)
}

internal fun Screen.dealBadge(name:String,first:String,avatar:Int,number:Int,firstAvatar:Int):View=
    kit.panel(PanelStyle.RAISED,8).apply {
        addView(kit.horizontal(Gravity.CENTER_VERTICAL).apply {
            fun part(label:String,value:String,picture:Int)=kit.horizontal(Gravity.CENTER_VERTICAL).apply {
                addView(kit.avatar(picture,34))
                addView(kit.weight(kit.vertical().apply{
                    addView(kit.text(label,TextStyle.LABEL_BOLD,Royal.goldLight,Gravity.CENTER,2))
                    addView(kit.text(value,TextStyle.BODY_BOLD,Royal.ivory,Gravity.CENTER,2))
                }))
            }
            addView(kit.weight(part("دست‌دهنده  "+kit.n(number),name,avatar)))
            addView(kit.weight(part("اعلام اول",first,firstAvatar)))
        })
    }

internal fun Screen.announceCue(cue:CourtCue,delay:Long=0):Long {
    if(!motionAllowed())return 0
    val root=host.findViewById<ViewGroup>(android.R.id.content)
    cue.preload(host)
    root.postDelayed({
        if(host.current===this && host.adForeground && motionAllowed()){
            val view=CourtScene(this,cue,SystemClock.elapsedRealtime())
            root.addView(view, ViewGroup.LayoutParams(-1,-1))
        }
    },delay)
    return delay+cue.duration
}

private fun CourtCue.preload(host:MainActivity){
    if(avatar>=0){
        val size=if(dealer)68 else 93
        AvatarImages.get(host,avatar,AvatarImages.sample((size*host.resources.displayMetrics.density).toInt())){}
    }
}

internal class CourtScene(private val screen:Screen,private val cue:CourtCue,
                        private val start:Long,private val done:(()->Unit)?=null):View(screen.host) {
    private val ink=CourtInk(this,DeckArt.QAJAR)
    private val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply{
        typeface=RoyalFonts.get(context,true);textAlign=Paint.Align.CENTER;strokeCap=Paint.Cap.ROUND
    }
    private val gold=0xffffd681.toInt()
    private val paper=0xfffff6dc.toInt()
    private val mint=0xff67e7ce.toInt()
    private val blue=0xff428ce7.toInt()
    private val red=0xffe92949.toInt()
    private val halo=RadialGradient(0f,0f,216f,0xff235874.toInt(),0xff091d35.toInt(),Shader.TileMode.CLAMP)
    private val crown=HokmCrown()
    private var finished=false
    private val shortened=mutableMapOf<Pair<String,Float>,String>()
    private val sleeves=LinearGradient(0f,-24f,0f,24f,0x88ffffff.toInt(),0x55001b32,Shader.TileMode.CLAMP)
    private val dealers=listOf(0f to 74f,126f to 0f,0f to -74f,-126f to 0f)
    init {
        cue.preload(screen.host)
        isClickable=true
        contentDescription=cue.title+"، "+cue.detail
        importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_YES
    }
    private fun color(v:Int,line:Float=0f)=pen.apply{
        shader=null;color=v;style=if(line>0) Paint.Style.STROKE else Paint.Style.FILL;strokeWidth=line
    }
    private fun Canvas.label(value:String,y:Float,size:Float,tint:Int,x:Float=0f,limit:Float=320f){
        color(tint);pen.textSize=size
        val label=shortened.getOrPut(value to limit){
            var n=value.length
            while(n>1 && pen.measureText(value.substring(0,n))>limit*size/14)n--
            if(n<value.length)value.take(n)+"…" else value
        }
        val w=pen.measureText(label)
        if(w>limit)pen.textSize*=limit/w
        drawText(label,x,y,pen)
    }
    private fun ramp(v:Float)=v.coerceIn(0f,1f).let{it*it*(3-2*it)}
    private fun Canvas.crowning(t:Float,ace:Boolean){
        val k=ramp(t/.6f)
        save();translate(if(ace)44f else 0f,6f)
        drawCircle(0f,0f,57f,color(gold,2f))
        drawCircle(0f,0f,52f,color(0xff10263d.toInt()))
        ink.portrait(this,cue.avatar,0f,0f,93f)
        crown.draw(this,0f,-83f-(1-k)*16f,79f*k)
        restore()
    }
    private fun Canvas.drawLottery(elapsed:Long){
        val n=cue.cards.size
        val i=minOf(n-1,(elapsed/cue.interval).toInt())
        val f=((elapsed-i*cue.interval).toFloat()/cue.interval).coerceAtMost(1f)
        val end=(elapsed-n*cue.interval)/1000f
        val seat=(i*cue.step+52)%4
        val k=ramp(end/.52f)
        label(if(end<0)"قرعهٔ اولین آس" else cue.title, -131f,21f,gold)
        label(cue.names[seat],115f,26f,paper)
        for(j in 0..3){
            val (px,py)=dealers[j]
            val previous=(i-1 downTo maxOf(0,i-4)).firstOrNull{(it*cue.step+52)%4==j}
            if(previous!=null && k<1){
                ink.face(this,cue.cards[previous],px*(1-k),py*(1-k),29f*(1-k))
            }
            if(j==seat && end<0)drawCircle(px,py,27f,color(gold,1.8f))
        }
        if(end>=0)crowning(end,true)
        save()
        val (px,py)=dealers[seat]
        val travel=ramp((f-.62f)/.38f)*(1-k)
        translate(-65*k+px*travel,py*travel+110*ramp((end-1.6f)/.38f))
        val z=(1-.26f*k-.57f*travel)*(1-ramp((end-1.6f)/.38f))
        scale(z*abs(cos(PI*ramp(f*1.6f))).toFloat(),z)
        if(f<.31f)drawRoundRect(-43f,-62f,43f,62f,6f,6f,color(blue))
        else ink.face(this,cue.cards[i],0f,0f,86f)
        restore()
    }
    private fun Canvas.deal(t:Float){
        drawCircle(0f,0f,39f,color(gold,1.4f))
        ink.portrait(this,cue.avatar,0f,0f,68f)
        for(i in 0..15){
            val k=ramp((t-.085f*i)/.42f)
            if(k==0f)continue
            val a=i*PI/2
            save();translate(sin(a).toFloat()*(112+i/2)*k,cos(a).toFloat()*74*k)
            rotate(k*180+i*2f)
            drawRoundRect(-14f,-20f,14f,20f,3f,3f,color(gold))
            drawRoundRect(-12f,-18f,12f,18f,2f,2f,color(0xff164782.toInt()))
            ink.suit(this,i%4,0f,0f,7f,paper);restore()
        }
    }
    private fun Canvas.outcome(t:Float){
        val both=cue.outcome==0
        val impact=if(cue.outcome==3).95f else .78f
        val hit=ramp((t-impact)/.6f)
        if(both){
            val burst=ramp((t-.6f)/.86f)
            if(burst>0)for(i in 0..17){
                val a=i*.349066f
                val r=32+burst*45
                drawLine(cos(a)*r,sin(a)*r,cos(a)*(r+14*(1-burst)),sin(a)*(r+14*(1-burst)),color(gold,2f))
            }
        }
        for(i in 0..1){
            val dir=if(i==0)1f else -1f
            val lost=cue.outcome and (2-i)!=0
            val tint=if(i==0)mint else blue
            save();scale(dir,1f)
            if(both){
                translate(78f*(1-ramp(t/.72f)),sin(t*12)*7*ramp((t-.6f)/.3f))
                drawRoundRect(40f,-22f,147f,22f,9f,9f,color(tint))
                drawRoundRect(40f,-22f,147f,22f,9f,9f,color(tint).apply{shader=sleeves})
                drawCircle(63f,10f,3.8f,color(gold))
                drawLine(57f,-19f,57f,19f,color(gold,2f))
                drawRoundRect(39f,-20f,53f,20f,4f,4f,color(paper))
                drawRoundRect(-17f,-16f,44f,16f,10f,10f,color(if(i==0)0xffad603c.toInt() else 0xfff0b179.toInt()))
                for(j in 0..3)drawRoundRect(2f+8*j,-2f,9f+8*j,20f,4f,4f,color(0xffd18c5a.toInt()))
                drawLine(0f,-17f,17f,-5f,color(0xffffd3a2.toInt(),11f))
            }else{
                if(lost){
                    val k=ramp((t-impact+.28f)/.28f)
                    if(k>0 && hit==0f)drawLine(-65+118*k,-40+38*k,-36+118*k,-31+38*k,color(gold,5f))
                    for(j in 0..24){
                        val a=j*2.4f
                        val r=hit*(52+j%6*10)
                        drawCircle(80+cos(a)*r,sin(a)*r+hit*hit*36,(1+j%4)*(1-hit*.35f),color(if(j%3==0)0xff961631.toInt() else red))
                    }
                }
                translate(77f,if(lost)hit*40 else -hit*9)
                rotate(if(lost)hit*87 else 0f)
                drawRoundRect(-30f,-34f,30f,37f,15f,15f,color(if(lost && hit>0)0xff792640.toInt() else tint))
                drawRoundRect(-26f,-30f,26f,32f,13f,13f,color(0xff142842.toInt()))
                ink.suit(this,i,0f,-2f,18f,if(lost && hit>0)red else paper)
                if(lost && hit>0) {
                    drawLine(-8f,-32f,6f,-6f,color(red,3f));drawLine(6f,-6f,-5f,32f,color(red,3f))
                }
            }
            restore()
            label(cue.names[i],96f,17f,if(lost && hit>0)0xffff95a3.toInt() else tint,dir*80,144f)
        }
    }
    override fun onDraw(canvas:Canvas)=with(canvas){
        val ms=SystemClock.elapsedRealtime()-start
        if(ms>=cue.duration || screen.host.current!==screen || !screen.motionAllowed()){
            if(!finished){
                finished=true
                post { if(done!=null) done.invoke() else (parent as? ViewGroup)?.removeView(this@CourtScene) }
            }
            return@with
        }
        val t=ms/1000f
        val fade=min(ramp(t/.16f),ramp((cue.duration-ms)/240f))
        this@CourtScene.alpha=fade
        drawColor(0xb8071529.toInt())
        save();translate(this@CourtScene.width/2f,this@CourtScene.height/2f)
        val z=minOf(this@CourtScene.width/372f,this@CourtScene.height/356f)*(.95f+.05f*fade)
        scale(z,z)
        drawRoundRect(-174f,-166f,174f,166f,28f,28f,color(gold).apply{shader=halo})
        drawRoundRect(-171f,-163f,171f,163f,26f,26f,color(0x99ffd681.toInt(),1.3f))
        for(i in 0..39){
            val a=i*2.4f+.17f*t
            val r=98+i%7*9f
            drawCircle(cos(a)*r,sin(a)*r,1.1f+.8f*sin(t*4+i),color(0x88ffe9a7.toInt()))
        }
        if(cue.cards.isNotEmpty())drawLottery(ms)
        else {
            label(cue.title,-130f,21f,gold)
            when {cue.dealer->deal(t);cue.outcome>=0->outcome(t);else->crowning(t,false)}
            label(cue.detail,131f,22f,paper)
        }
        restore()
        postInvalidateOnAnimation()
    }
}
