package com.meysam.divanemtiaz

import android.graphics.*
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import kotlin.math.*

/** Only public events can enter the felt renderer. Its clock survives a rebuild of the table. */
internal data class TableMoment(
    val start:Long,
    val seat:Int=-1,
    val cards:List<Int> = emptyList(),
    val step:Int=1,
    val bid:String="",
    val outcome:Int=-1
) {
    val interval=if(cards.size<=16)610L else 440L
    val drawTime=if(cards.isEmpty())0L else 750L+cards.size*interval
    val end=start+drawTime+when {outcome>=0->DuelArt.LENGTH;cards.isNotEmpty()->3610L;else->2970L}
    fun active(now:Long)=now in start until end
    fun recipient(now:Long):Int {
        if(cards.isEmpty())return seat
        if(now<start+750L)return -1
        val index=minOf(cards.lastIndex,((now-start-750L)/interval).toInt())
        return (index*step+52)%4
    }
}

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

private fun ease(v:Float)=v.coerceIn(0f,1f).let{it*it*(3-2*it)}

/** Characters and effects are painted in the available strip of the score sheet or the felt. */
internal class DuelArt(private val owner:View,private val ink:CourtInk){
    companion object { const val LENGTH=3850L }
    private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{
        strokeCap=Paint.Cap.ROUND
        typeface=RoyalFonts.get(owner.context,true)
        textAlign=Paint.Align.CENTER
    }
    private val gold=0xffffc654.toInt()
    private val fire=0xffe42137.toInt()
    private val navy=0xff102643.toInt()
    private val bronze=0xffc88028.toInt()
    private val ribbons=intArrayOf(0xff079f87.toInt(),0xff3378db.toInt())
    private val blades=LinearGradient(0f,-9f,0f,8f,intArrayOf(0xff97afc4.toInt(),Color.WHITE,0xff6791b2.toInt()),null,Shader.TileMode.CLAMP)
    private val steel=Path().apply{
        moveTo(0f,-6f);quadTo(31f,-3f,56f,-14f);quadTo(35f,8f,0f,4f);close()
    }
    private val sleeve=LinearGradient(0f,-12f,0f,12f,0x66ffffff,0x66031331,Shader.TileMode.CLAMP)
    private val ray=Path().apply {
        repeat(24){i->
            val a=i*PI/12;val r=if(i%2==0)1f else .42f
            val x=cos(a).toFloat()*r;val y=sin(a).toFloat()*r
            if(i==0)moveTo(x,y)else lineTo(x,y)
        };close()
    }
    private fun paint(color:Int,line:Float=0f)=p.apply{
        shader=null;this.color=color;style=if(line==0f) Paint.Style.FILL else Paint.Style.STROKE;strokeWidth=line
    }
    fun text(c:Canvas,label:String,x:Float,y:Float,size:Float,maxWidth:Float,tint:Int){
        paint(tint);p.textSize=size
        val w=p.measureText(label)
        if(w>maxWidth)p.textSize*=maxWidth/w
        c.drawText(label,x,y,p)
    }
    fun crest(c:Canvas,id:Int,x:Float,y:Float,r:Float,tint:Int){
        c.drawCircle(x,y+2,r+2,paint(0x33000d22))
        c.drawCircle(x,y,r,paint(navy))
        c.drawCircle(x,y,r+1,paint(tint,2.4f))
        c.drawCircle(x,y,r-2,paint(0x88ffeba4.toInt(),.8f))
        ink.portrait(c,id,x,y,r*1.76f)
    }
    private fun Canvas.sparks(x:Float,y:Float,f:Float,blood:Boolean){
        if(f<=0 || f>=1)return
        save();translate(x,y)
        if(f<.25f){
            save();val w=sin(f*PI*4).toFloat()*32
            scale(w,w);drawPath(ray,paint(gold));scale(.65f,.65f);drawPath(ray,paint(Color.WHITE));restore()
        }
        for(j in 0..31){
            val a=j*2.4f
            val r=(26+j%8*6)*sqrt(f)
            val dx=cos(a)*r;val dy=sin(a)*r*.69f+if(blood)46*f*f else 0f
            val tint=if(blood && j%5!=0)if(j%2==0)fire else 0xff921534.toInt() else gold
            val w=(1-f)*(.9f+j%4*1.2f)
            drawLine(dx,dy,dx+cos(a)*w*1.6f,dy+sin(a)*w*1.6f,paint(tint,w))
        }
        restore()
    }
    private fun Canvas.arm(side:Int,grip:Float,bob:Float){
        save();scale(if(side==0)1f else -1f,1f)
        translate(48*(1-grip),bob)
        rotate(-10*(1-grip),54f,0f)
        val skin=if(side==1)0xffc67c51.toInt() else 0xffffc397.toInt()
        drawRoundRect(19f,-12f,65f,12f,4f,4f,paint(ribbons[side]))
        drawRoundRect(19f,-12f,65f,12f,4f,4f,paint(navy).apply{shader=sleeve})
        drawRoundRect(16f,-11f,24f,11f,3f,3f,paint(0xfffff3d9.toInt()))
        drawLine(27f,-10f,27f,10f,paint(gold,2f))
        drawCircle(33f,6f,2f,paint(gold))
        drawRoundRect(-9f,-8f,19f,9f,6f,6f,paint(skin))
        for(j in 0..3)drawRoundRect(1f+j*4,2f,4.6f+j*4,11f-j,2f,2f,paint(if(side==0)0xffb8754e.toInt() else 0xffe8a675.toInt()))
        drawLine(-8f,-2f,4f,-9f,paint(skin,6f))
        restore()
    }
    private fun Canvas.blade(x:Float,y:Float,dir:Float,f:Float){
        save();translate(x,y);scale(dir,1f);rotate(-86+124*f)
        drawPath(steel,paint(navy).apply{shader=blades})
        drawLine(-16f,0f,-2f,0f,paint(navy,5f));drawLine(-2f,-10f,-2f,10f,paint(gold,4f))
        drawCircle(-17f,0f,4f,paint(bronze));restore()
    }
    /** 320 × 132 local space. The caller supplies the real team order. No numeric scores here. */
    fun draw(c:Canvas,ms:Long,outcome:Int,names:List<String>,avatars:List<Int>,fg:Int)=with(c){
        val t=ms/1000f
        val enter=ease(t/.48f)
        val retreat=ease((t-3.25f)/.58f)
        val friendly=outcome==MenfiEngine.BOTH
        val dual=outcome==MenfiEngine.NONE
        val impact=if(dual)1.62f else 1.57f
        val strike=ease((t-impact+.29f)/.32f)
        val hit=ease((t-impact)/.7f)*(1-retreat)
        val grip=ease((t-.5f)/.78f)*(1-ease((t-2.6f)/.54f))
        val shake=sin((t-1.26f)*10)*6*grip
        val title=when(outcome){
            MenfiEngine.BOTH->"هر دو تیم گرفتند"
            MenfiEngine.NONE->"هر دو تیم منفی شدند"
            else->"نبرد دو تیم"
        }
        text(c,title,160f,17f,15f,285f,fg)
        save();translate(160f,64f)
        val surge=sin(strike*PI).toFloat()
        if(friendly){
            arm(0,grip,shake);arm(1,grip,shake)
            sparks(0f,0f,(t-1.26f)/1.5f,false)
        }
        for(i in 0..1){
            val dir=if(i==0)1f else -1f
            val lost=outcome and (2-i)!=0
            val tint=if(lost && hit>.2f)fire else ribbons[i]
            val lunge=if(lost)0f else 18*surge
            val x=dir*(116-26*enter-12*grip-lunge+hit*if(lost)14 else -6)
            val y=if(lost)hit*15-15*sin(hit*PI).toFloat() else -surge*6-hit*4
            save();translate(x,y)
            if(lost){rotate(dir*hit*87);scale(1-hit*.18f,1-hit*.18f)}
            val id=avatars[i]
            val actor=if(!friendly && PhotoStore.isPhoto(id))10001+i else id
            crest(this,actor,0f,0f,32f,tint)
            if(lost && hit>.45f){
                drawLine(-12f,-12f,12f,12f,paint(navy,8f));drawLine(12f,-12f,-12f,12f,paint(navy,8f))
                drawLine(-12f,-12f,12f,12f,paint(fire,4f));drawLine(12f,-12f,-12f,12f,paint(fire,4f))
            }
            restore()
            if(!friendly && !lost && t in .5f..2.62f){
                val swing=ease((t-1.17f)/.53f)
                blade(x-dir*33,y+10,-dir,swing)
            }
            if(lost){
                if(dual && t in .7f..1.76f)blade(dir*(20+26*strike),-13+13*strike,dir,strike)
                if(!dual && t in 1.3f..1.72f){
                    val k=ease((t-1.3f)/.32f)
                    drawLine(dir*(-52+102*k),-27+37*k,dir*(-29+115*k),-20+35*k,paint(gold,4.5f))
                }
                sparks(dir*85f,0f,(t-impact)/1.52f,true)
            }
            val tx=dir*80
            val result=if(lost)"منفی" else "گرفت"
            text(this,names[i],tx,65f,13.4f,136f,fg)
            if(t>impact){
                val mx=dir*42
                drawRoundRect(mx-24,18f,mx+24,40f,11f,11f,paint(if(lost)0xffa71132.toInt() else 0xff087162.toInt()))
                text(this,result,mx,33f,12f,44f,Color.WHITE)
            }
        }
        restore()
    }
}

/** One inline header. Never attaches to the window or intercepts touches outside its bounds. */
internal class RoundBanner(
    private val page:Screen,private val sides:List<Side>,val result:Int?,
    private val dealer:Int?, private val dealerName:String,private val first:String,
    private val resting:View,private val autoplay:Boolean
): FrameLayout(page.host) {
    private val ink=CourtInk(this,DeckArt.QAJAR)
    private val art=DuelArt(this,ink)
    private val duration=(if(result!=null)DuelArt.LENGTH else 0L)+(if(dealer!=null)2200L else 0L)
    private val names=sides.map{it.name}
    private val avatars=sides.map{it.avatar}
    private val enabled=page.motionAllowed()
    private var started=if(autoplay && enabled)-1L else 0L
    init {
        tag="round-banner"
        background=PanelDrawable(page.kit.density,PanelStyle.RAISED,16f)
        if(enabled && duration>0){
            minimumHeight=page.kit.dp(115)
            setPadding(0,0,0,page.kit.dp(19))
            contentDescription=if(result!=null)"بازپخش نتیجهٔ دست" else "بازپخش پخش ورق"
            setOnClickListener{ if(started==0L){ started=-1L;invalidate() } }
        }
        addView(resting,LayoutParams(-1,-2,Gravity.CENTER))
    }
    private fun deal(c:Canvas,ms:Long){
        val t=ms/1000f
        val shade=Royal.goldLight
        art.text(c,"$dealerName دست می‌دهد",160f,17f,16f,289f,shade)
        art.crest(c,requireNotNull(dealer),160f,63f,33f,shade)
        for(i in 0..11){
            val u=(t-i*.11f)/.48f
            if(u<=0f) continue
            val f=ease(u)
            val dir=if(i%2==0)1 else -1
            val angle=dir*(i/2-2.5f)*7
            c.save()
            c.translate(160+dir*(64+9*(i/2))*f,66-21*sin(f*PI).toFloat()+abs(angle)*.34f)
            c.rotate(angle*f)
            c.drawRoundRect(-14f,-20f,14f,20f,3f,3f,ink.fill(0xffe6bd77.toInt()))
            c.drawRoundRect(-12f,-18f,12f,18f,2f,2f,ink.fill(0xff102f50.toInt()))
            c.drawRoundRect(-10f,-16f,10f,16f,2f,2f,ink.stroke(0xffffe6af.toInt(),.7f))
            ink.suit(c,i%4,0f,0f,6f,0xffffe6af.toInt()); c.restore()
        }
        art.text(c,"اعلام اول  •  $first",160f,121f,15f,292f,Royal.ivory)
    }
    override fun dispatchDraw(c:Canvas){
        val now=SystemClock.uptimeMillis()
        if(started<0)started=now
        val ms=now-started
        if(started!=0L && ms<duration){
            c.save()
            val u=min(width/322f,(height-4f)/134f)
            c.translate((width-320*u)/2,(height-132*u)/2)
            c.scale(u,u)
            if(result!=null && ms<DuelArt.LENGTH)art.draw(c,ms,result,names,avatars,Royal.ivory)
            else deal(c,ms-if(result!=null)DuelArt.LENGTH else 0L)
            c.restore()
            postInvalidateOnAnimation()
        }else{
            started=0
            super.dispatchDraw(c)
            if(enabled && duration>0)art.text(c,contentDescription.toString(),width*.5f,height-page.kit.dp(6).toFloat(),
                page.kit.dp(12).toFloat(),width*.88f,Royal.goldLight)
        }
    }
}

internal fun Round.publicOutcome():Int?=outcome.takeIf{kind==RoundKind.MENFI_HAND && it in 0..3}

internal fun Screen.finalMenfiBanner(session:GameSession,index:Int?,play:Boolean):RoundBanner? {
    if(session.game!=GameType.MENFI)return null
    val hand=session.rounds.getOrNull(index?:session.rounds.lastIndex)?:return null
    val outcome=hand.publicOutcome()?:return null
    val resting=kit.horizontal(Gravity.CENTER).apply{
        addView(kit.avatar(session.sides[0],39))
        addView(kit.weight(kit.text(menfiOutcomeTitle(session,outcome),TextStyle.BODY_BOLD,Royal.ivory,Gravity.CENTER,2)))
        addView(kit.avatar(session.sides[1],39))
    }
    return RoundBanner(this,session.sides,outcome,null,"","",resting,play)
}

/** The crown lands above the contractor in the existing contract row. */
internal class ContractPortrait(page:Screen,avatar:Int,private val move:Boolean):FrameLayout(page.host){
    private val crown=HokmCrown()
    private var start=0L
    init{
        tag="bid-portrait"
        addView(page.kit.avatar(avatar,44),LayoutParams(page.kit.dp(44),page.kit.dp(44),Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM))
    }
    override fun dispatchDraw(c:Canvas){
        super.dispatchDraw(c)
        val now=SystemClock.uptimeMillis()
        if(start==0L)start=now
        val u=if(!move)1f else ((now-start)/1480f).coerceIn(0f,1f)
        val k=ease(u)
        val bounce=sin(u*PI).toFloat()
        val x=width*.5f
        val y=height*(.135f-.1f*bounce)
        c.save();c.rotate(-24*(1-k),x,y)
        crown.draw(c,x,y,width*(.44f+.18f*bounce)*ease(u*4))
        c.restore()
        if(u<1)postInvalidateOnAnimation()
    }
}
