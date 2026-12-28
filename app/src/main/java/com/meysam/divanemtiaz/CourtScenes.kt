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
/** One static row shared by the board and score entry. The player name has priority. */
internal fun Screen.dealBadge(name:String,first:String,avatar:Int,number:Int,firstAvatar:Int,
                              referee:Boolean=false, editDealer:(()->Unit)?=null, editLead:(()->Unit)?=null):View =
    (if(referee) kit.vertical() else kit.panel(PanelStyle.RAISED,8)).apply {
        if(referee) {
            tag="dealer-row"
            setPadding(0,kit.dp(6),0,kit.dp(7))
        }
        addView(kit.horizontal(Gravity.CENTER_VERTICAL).apply {
            fun part(label:String,value:String,picture:Int,dealer:Boolean)=kit.horizontal(Gravity.CENTER_VERTICAL).apply {
                addView(kit.avatar(picture,when { !referee->34;dealer->46;else->36 }).apply {
                    (if(dealer) editDealer else editLead)?.let { change ->
                        contentDescription="تغییر عکس $value"
                        setOnClickListener { change() }
                    }
                })
                addView(kit.weight(kit.vertical().apply{
                    addView(kit.text(label,if(referee)TextStyle.BODY_BOLD else TextStyle.LABEL_BOLD,
                        Royal.goldLight,Gravity.CENTER,2))
                    val style=when {
                        !referee->TextStyle.BODY_BOLD
                        !dealer->TextStyle.HEADING
                        value.length>12->TextStyle.TITLE
                        else->TextStyle.NUMBER_L
                    }
                    addView(kit.text(value,style,Royal.ivory,Gravity.CENTER,if(referee && dealer)0 else 2).apply {
                        if(referee) tag=if(dealer)"dealer-name" else "first-bid"
                    })
                }))
            }
            addView(kit.weight(part("دست‌دهنده  "+kit.n(number),name,avatar,true),if(referee)1.3f else 1f))
            if(referee) addView(View(host).apply {setBackgroundColor(Royal.alpha(Royal.metal,.4f))},kit.dp(1),kit.dp(38))
            addView(kit.weight(part("اعلام اول",first,firstAvatar,false)))
        })
    }

internal fun ease(v:Float)=v.coerceIn(0f,1f).let{it*it*(3-2*it)}

/** Characters and effects are painted in the available strip of the score sheet or the felt. */
internal class DuelArt(private val owner:View,private val ink:CourtInk){
    companion object { const val LENGTH=3460L }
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
    private val bloom=Rosette()
    private fun Canvas.saber(dir:Float,hit:Float,broken:Float,enter:Float) {
        save()
        scale(dir,1f)
        translate(74f-34f*enter+17*broken,23f-8*enter+17*broken)
        rotate(-5f+44f*hit-102f*broken)
        scale(-1f,1f)
        scale(1.17f,1f)
        if(broken<.99f){
            save()
            if(broken>0f)clipRect(-1f,-18f,21f,13f)
            drawPath(steel,paint(navy).apply{shader=blades})
            drawPath(steel,paint(0xff475978.toInt(),1f))
            drawLine(3f,-3.7f,30f,-6f,paint(Color.WHITE,1.3f));restore()
            if(broken>0f){
                save();translate(18*broken,-20*broken);rotate(124f*broken,30f,0f)
                clipRect(21f,-21f,60f,13f)
                drawPath(steel,paint(navy).apply{shader=blades;alpha=((1-broken)*255).toInt()})
                restore()
            }
        }
        drawLine(-16f,0f,-2f,0f,paint(navy,5f))
        for(i in 0..3) drawLine(-16f+i*3,-2f,-15f+i*3,2f,paint(bronze,1.2f))
        drawLine(-2f,-11f,-2f,10f,paint(bronze,5f));drawLine(-2f,-11f,-2f,10f,paint(gold,3f))
        drawCircle(-17f,0f,4f,paint(bronze));drawCircle(-17f,0f,2.4f,paint(gold))
        restore()
    }
    fun actor(c:Canvas,id:Int,x:Float,y:Float,size:Float,tint:Int,angle:Float=0f){
        c.save();c.translate(x,y);c.rotate(angle)
        bloom.draw(c,0f,0f,size*.53f,tint,.31f,angle)
        c.drawOval(-size*.34f,size*.38f,size*.34f,size*.46f,paint(0x26112644))
        ink.portrait(c,id,0f,0f,size*.90f)
        c.restore()
    }
    /** The team on the right is entry zero, just as on the referee's score sheet. */
    fun draw(c:Canvas,ms:Long,outcome:Int,names:List<String>,avatars:List<Int>,fg:Int,caption:String?=null)=with(c){
        val t=ms/1000f
        if(outcome==MenfiEngine.BOTH)return@with
        val title=caption?:when(outcome){
            MenfiEngine.NONE->"هر دو تیم منفی شدند"
            else->names[if(outcome==MenfiEngine.A_ONLY)1 else 0]+" منفی شد"
        }
        val lift=ease(t/.48f)
        val impact=ease((t-.8f)/.46f)
        val fall=ease((t-1.26f)/.65f)
        val exit=ease((t-2.87f)/.56f)
        text(c,title,160f,19f,17f,285f,fg)
        save();translate(160f,66f)
        bloom.draw(this,0f,0f,46f,bronze,.32f,t*16f)
        for(i in 0..1){
            val lost=outcome and (2-i)!=0
            val side=if(i==0)1f else -1f
            if(!lost || fall<1f) {
                save();scale(lift*(1-exit),lift*(1-exit))
                saber(side,impact,if(lost)fall else 0f,lift);restore()
            }
            if(lost && t>1.31f){
                val slash=ease((t-1.31f)/.30f)
                if(slash<1f) drawLine(side*(24+74*slash),-23f+15*slash,side*(49+77*slash),2f+23*slash,paint(gold,4f))
                sparks(side*103f,3f,(t-1.53f)/1.42f,true)
            }
        }
        sparks(0f,-6f,(t-1.16f)/.56f,false)
        for(i in 0..1) {
            val dir=if(i==0)1f else -1f
            val lost=outcome and (2-i)!=0
            val id=avatars[i]
            val actor=if(PhotoStore.isPhoto(id))10001+i else id
            val stagger=if(lost)ease((t-1.54f)/.54f)*(1-exit) else 0f
            val win=if(lost)0f else sin((t-1.26f).coerceIn(0f,1f)*PI).toFloat()
            val x=dir*(115f+5*(1-lift)-win*4)
            val color=if(lost && fall>.5f)fire else ribbons[i]
            actor(c,actor,x,-1f+7*stagger-win*4,80f-12*stagger+win*4,color,dir*(53f*stagger-win*5))
            text(c,names[i],dir*111f,57f,14.8f,92f,fg)
        }
        restore()
    }
}
/** A single unframed area in the pinned score header. All states have identical bounds. */
internal class RoundBanner(
    page:Screen,sides:List<Side>,val result:Int,
    resting:View,private val autoplay:Boolean,private val caption:String?=null
): FrameLayout(page.host) {
    private val ink=CourtInk(this,DeckArt.QAJAR)
    private val art=DuelArt(this,ink)
    private val length=DuelArt.LENGTH
    private val names=sides.map{it.name}
    private val avatars=sides.map{page.host.repo.currentAvatar(it)}
    private val enabled=page.motionAllowed()
    private val queue=page.host.writingQueue
    private var animator:android.animation.ValueAnimator?=null
    private var initial=autoplay
    private var elapsed=length
    val delay get()=if(enabled && autoplay)length else 0L
    init {
        tag="round-banner"
        minimumHeight=page.kit.dp(122)
        if(enabled){
            avatars.forEachIndexed { i,id ->
                ink.preparePortrait(if(PhotoStore.isPhoto(id))10001+i else id,80f)
            }
            contentDescription="بازپخش نتیجهٔ دست"
            setOnClickListener{play()}
        }
        addView(resting,LayoutParams(-1,-2,Gravity.CENTER))
    }
    private fun play(){
        if(!enabled || animator!=null)return
        val run=android.animation.ValueAnimator.ofFloat(0f,1f)
        animator=run
        run.duration=length
        run.interpolator=android.view.animation.LinearInterpolator()
        run.addUpdateListener { elapsed=(it.animatedFraction*length).toLong();invalidate() }
        run.addListener(object:android.animation.AnimatorListenerAdapter(){
            override fun onAnimationEnd(animation:android.animation.Animator){
                if(animator===animation){animator=null;elapsed=length;invalidate()}
            }
        })
        // A replay waits for the pen to leave the last row, and cannot change the saved result.
        queue.play(run,true)
    }
    override fun onAttachedToWindow(){
        super.onAttachedToWindow()
        if(initial){initial=false;play()}
    }
    override fun onDetachedFromWindow(){
        queue.drop(animator)
        animator=null;elapsed=length
        super.onDetachedFromWindow()
    }
    private val layer=Paint()
    override fun dispatchDraw(c:Canvas){
        val ms=elapsed
        if(ms>=length){super.dispatchDraw(c);return}
        val start=ease(ms/200f)
        val end=ease((length-ms)/215f)
        val mix=min(start,end)
        if(mix<1f){
            layer.alpha=(255*(1-mix)).toInt()
            val n=c.saveLayer(0f,0f,width.toFloat(),height.toFloat(),layer)
            super.dispatchDraw(c);c.restoreToCount(n)
        }
        layer.alpha=(255*mix).toInt()
        val n=if(layer.alpha==255)c.save() else c.saveLayer(0f,0f,width.toFloat(),height.toFloat(),layer)
        val u=min(width/322f,(height-4f)/138f)
        c.translate((width-320*u)/2,(height-134*u)/2);c.scale(u,u)
        art.draw(c,ms,result,names,avatars,Royal.ivory,caption)
        c.restoreToCount(n)
    }
}

internal fun Round.publicOutcome():Int?=outcome.takeIf{kind==RoundKind.MENFI_HAND && it in 0..3}

/** Only the signed points of this hand decide who falls. Never use totals or cover labels. */
internal fun menfiDuel(scores:List<Int>?):Int? {
    if(scores==null || scores.size!=2)return null
    return when {
        scores[0]<0 && scores[1]<0 -> MenfiEngine.NONE
        scores[0]<0 -> MenfiEngine.B_ONLY
        scores[1]<0 -> MenfiEngine.A_ONLY
        else -> null
    }
}
internal fun Round.duelOutcome():Int? =
    if(kind==RoundKind.MENFI_HAND || kind==RoundKind.FIXED) menfiDuel(scores) else null

internal fun Screen.finalMenfiBanner(session:GameSession,index:Int?,play:Boolean):RoundBanner? {
    if(session.game!=GameType.MENFI)return null
    val hand=session.rounds.getOrNull(index?:session.rounds.lastIndex)?:return null
    val outcome=hand.duelOutcome()?:return null
    val resting=kit.horizontal(Gravity.CENTER).apply{
        addView(kit.avatar(session.sides[0],39))
        addView(kit.weight(kit.text(menfiOutcomeTitle(session,outcome),TextStyle.BODY_BOLD,Royal.ivory,Gravity.CENTER,2)))
        addView(kit.avatar(session.sides[1],39))
    }
    return RoundBanner(this,session.sides,outcome,resting,play)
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
