package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.*
import android.view.View
import android.view.MotionEvent
import kotlin.math.min
import kotlin.math.roundToInt

/** Public table only. Input deliberately excludes every player's hand, estimates and pending proposals. */
internal class TrickTableView(context: Context, art: DeckArt, private val viewer: Int, private val turn: Int,
    private val names: List<String>, private val bots: List<Boolean>, private val counts: List<Int>,
    private val trick: List<Played>, private val trump: Int, private val look: TableLook,
    private val motion: CourtMotion, private val dealer: Int, private val opening: Int, private val ruler: Int,
    private val avatars: List<Int>,private val taken:List<Int>, private val phase:Phase,
    private val packet:Int=1,private val pickup:(()->Unit)?=null) : View(context) {
    var onDealFinished: (() -> Unit)? = null
    private val ink = CourtInk(this,art)
    private val font = RoyalFonts.get(context,true)
    private val gold = 0xfff6d995.toInt()
    private val sea = 0xff6fffe1.toInt()
    private val surface=CourtFelt(ink,look.felt,look.quality)
    private val labels = List(4) { seat ->
        listOfNotNull(if(seat==ruler) "حاکم" else null,if(seat==dealer) "پخش" else null,
            if(seat==opening) "آغاز" else null).joinToString(" · ")
    }
    private val seats = listOf(180f to 217f,318f to 120f,180f to 23f,42f to 120f)
    private val spots = listOf(180f to 163f,250f to 120f,180f to 77f,110f to 120f)
    private val seatLabels=names.map { it.take(10).trimEnd() }
    init {
        contentDescription = (if(pickup!=null) "برداشتن چهار برگ زمین. " else "")+"نوبت ${names[turn]}. " + (0..3).joinToString("، ") { i ->
            val seat = (viewer+i)%4
            val role = listOf("پایین","راست","یار روبه‌رو","چپ")[i]
            val play = trick.find { it.seat == seat }
            "$role ${names[seat]}، ${taken[seat]} دست " + (play?.let { TableDesign.spoken(it.card) } ?: "")
        }
    }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val dm=resources.displayMetrics
        val budget=if(dm.widthPixels>dm.heightPixels && dm.widthPixels>=560*dm.density)
            maxOf(184*dm.density,dm.heightPixels-142*dm.density) else 294*dm.density
        val h = minOf(w*2f/3f,294*dm.density,budget).roundToInt()
        setMeasuredDimension(w,h)
    }
    private fun caption(c:Canvas,text:String,x:Float,y:Float,size:Float,limit:Float,color:Int) {
        val paint = ink.fill(color)
        paint.typeface = font
        paint.textSize = size
        val measured = paint.measureText(text)
        if (measured > limit) paint.textSize = size*limit/measured
        c.drawText(text,x,y,paint)
    }
    private fun seat(c: Canvas, id: Int,acting:Int=turn,drawing:Boolean=false) {
        val pos = TableDesign.position(viewer,id)
        val (x,y) = seats[pos]
        val active = acting == id
        val side = pos == 1 || pos == 3
        val accent = if (active) sea else if (side) 0xffffb89c.toInt() else gold
        val ax = if (side) x else x+43f
        val ay = if (side) y-20f else y
        val bx = if (side) x else x-12f
        val by = if (side) y+15f else y
        val half = if(side) 39f else 48f
        c.drawRoundRect(bx-half,by-16f,bx+half,by+16f,12f,12f,ink.fill(if(active) 0xff0b5049.toInt() else 0xff09272c.toInt()))
        c.drawRoundRect(bx-half,by-16f,bx+half,by+16f,12f,12f,ink.stroke(accent,if(active) 1.6f else .7f))
        val nameX = if(side) bx else bx-5f
        caption(c,seatLabels[id],nameX,by-1f,12.5f,70f,Color.WHITE)
        val role = when(pos) { 0->"من"; 2->"یار"; else->"حریف" }
        val status = if(active) "نوبت" else role
        caption(c,if(drawing){if(active)"قرعهٔ آس" else role}else status+"  •  "+PersianText.digits(counts[id])+" برگ",nameX,by+11f,10f,68f,accent)
        c.drawCircle(ax,ay,20f,ink.fill(0xff10272b.toInt()))
        c.drawCircle(ax,ay,20f,ink.stroke(accent,if(active) 2.7f else 1.3f))
        ink.portrait(c,avatars[id],ax,ay,36f)
        c.drawCircle(ax+14f,ay+14f,6f,ink.fill(0xff14272d.toInt()))
        c.drawCircle(ax+14f,ay+14f,4f,ink.fill(if(bots[id]) gold else sea))
        if(!drawing && labels[id].isNotEmpty()) {
            val sx=if(side) bx else if(pos==0) 65f else 279f
            val sy=if(side) by+26f else if(pos==0) 194f else 42f
            c.drawRoundRect(sx-29f,sy-9f,sx+29f,sy+9f,9f,9f,ink.fill(0xff372413.toInt()))
            c.drawRoundRect(sx-29f,sy-9f,sx+29f,sy+9f,9f,9f,ink.stroke(gold,1f))
            caption(c,labels[id],sx,sy+3.7f,11f,51f,gold)
        }
    }
    private fun back(c:Canvas,x:Float,y:Float,w:Float,angle:Float) {
        val state=c.save()
        c.translate(x,y)
        c.rotate(angle)
        c.scale(w/40f,w/40f)
        c.drawRoundRect(-19f,-26f,22f,32f,5f,5f,ink.fill(0x63081520))
        c.drawRoundRect(-20f,-29f,20f,29f,4f,4f,ink.fill(0xffffebc0.toInt()))
        c.drawRoundRect(-18f,-27f,18f,27f,3f,3f,ink.fill(if (look.blue) 0xff192e55.toInt() else 0xff8c2133.toInt()))
        c.drawRoundRect(-15f,-24f,15f,24f,2f,2f,ink.stroke(gold,.85f))
        if(w>=18f) repeat(8) {
            c.rotate(45f)
            c.drawOval(-4f,-13f,4f,13f,ink.stroke(gold,.65f))
        }
        c.drawCircle(0f,0f,4f,ink.fill(gold))
        c.restoreToCount(state)
    }
    private var touching=false
    override fun onTouchEvent(event:MotionEvent):Boolean {
        if(motion.pending()>0)return true
        val action=pickup?:return false
        val scale=min(width/360f,height/240f)
        val hit=kotlin.math.abs(event.x-width*.5f)<64*scale && kotlin.math.abs(event.y-119*scale)<43*scale
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { touching=hit; return hit }
            MotionEvent.ACTION_CANCEL -> touching=false
            MotionEvent.ACTION_UP -> {
                val take=touching && hit
                touching=false
                if(take) action()
            }
        }
        return true
    }
    private fun kitty(c:Canvas,t:Float) {
        val (tx,ty)=seats[TableDesign.position(viewer,motion.pickupSeat)]
        for(i in 0..3) {
            val f=PlayMotion.ease((t*1.35f-i*.11f).coerceIn(0f,1f))
            val d=i-1.5f
            val x=180f+d*22
            val y=117f+d*d*3
            if(f<1f) back(c,x+(tx-x)*f,y+(ty-y)*f-100*f*(1-f),41f-17*f,d*9*(1-f))
        }
    }
    // A team stores its tricks by one designated seat, independent of which partner won.
    private val racks=listOf(261f to 181f,99f to 59f)
    private fun rack(c:Canvas,team:Int,n:Int) {
        val (x,y)=racks[team]
        if(n==0)return
        // One stack per partnership, at the same collecting seat for the entire hand.
        repeat(min(3,n)) { i -> back(c,x+i*2f,y-i*1.6f,19f,-12f) }
        c.drawCircle(x+13,y+6,10f,ink.fill(0xff102338.toInt()))
        c.drawCircle(x+13,y+6,10f,ink.stroke(if(team==0)sea else gold,1f))
        caption(c,PersianText.digits(n),x+13,y+10,12f,17f,Color.WHITE)
    }
    private fun deal(c:Canvas,time:Float) {
        if(time<1.6f) {
            val f=time/1.6f
            val gap=kotlin.math.sin(f*3.1415927f)*35f
            repeat(10) { i ->
                val d=if(i%2==0) -1 else 1
                back(c,180+d*gap,124f-i*1.35f+d*gap*.22f,39f,d*gap*.42f)
            }
        } else {
            val fraction=(time-1.6f)/3.2f
            val waves=if(phase==Phase.AUCTION || phase==Phase.PICKUP) 12/packet else if(phase==Phase.TRUMP) 5 else 13
            val n=waves*4
            val step=if((opening-dealer+4)%4==3) -1 else 1
            if(fraction<.88f) back(c,180f,120f,33f,0f)
            for(i in 0 until n) {
                val u=(fraction-i*.78f/n)/.22f
                if(u !in 0f..1f) continue
                val t=PlayMotion.ease(u)
                val (x,y)=seats[TableDesign.position(viewer,(dealer+(i%4+1)*step+4)%4)]
                val count=if(phase==Phase.AUCTION || phase==Phase.PICKUP) min(3,packet) else 1
                repeat(count) { b ->
                    back(c,180+(x-180)*t+b*2,120+(y-120)*t-50*t*(1-t),26-10*t,28*t+b*3)
                }
            }
        }
        postInvalidateOnAnimation()
    }
    // A fan can be in another column, below the fold or scrolled. Measure both ends in window space.
    fun flight():View? {
        val src=motion.source?:return null
        val duration=look.duration
        if(duration<=0 || motion.remaining(duration)==0L) return null
        val table=this
        return object:View(context) {
            private val origin=IntArray(2)
            private val anchor=IntArray(2)
            override fun onDraw(c:Canvas) {
                val t=((android.os.SystemClock.uptimeMillis()-motion.playAt)/duration.toFloat()).coerceIn(0f,1f)
                if(t>=1f) return
                table.getLocationOnScreen(anchor)
                getLocationOnScreen(origin)
                val k=min(table.width/360f,table.height/240f)*table.boardScale()
                val u=PlayMotion.ease(t)
                val lift=4*t*(1-t)
                val x=src.x+(anchor[0]+table.width*table.boardScale()*.5f-src.x)*u-origin[0]+12*k*lift
                val y=src.y+(anchor[1]+spots.first().second*k-src.y)*u-origin[1]-16*k*lift
                val w=src.w+(38*k-src.w)*u+7*k*lift
                val state=c.save()
                c.rotate(src.degrees*(1-u)-4*u+9*lift,x,y)
                ink.face(c,src.id,x,y,w)
                c.restoreToCount(state)
                postInvalidateOnAnimation()
            }
        }
    }
    private val crown by lazy{HokmCrown()}
    private val duel by lazy{DuelArt(this,ink)}
    internal val event get()=motion.moment
    private fun progress(f:Float)=PlayMotion.ease(f.coerceIn(0f,1f))

    private fun lottery(c:Canvas,event:TableMoment,ms:Long){
        if(ms<750L){
            deal(c,ms*1.6f/750f)
            return
        }
        val tick=ms-750L
        val index=(tick/event.interval).toInt().coerceAtMost(event.cards.lastIndex)
        val f=((tick-index*event.interval).toFloat()/event.interval).coerceIn(0f,1f)
        // Each seat retains its most recent draw until its replacement arrives.
        val collect=progress((ms-event.drawTime-140)/485f)
        val start=if(f<.84f)index-4 else index-3
        for(i in maxOf(start,0)..index){
            val pos=TableDesign.position(viewer,(i*event.step+52)%4)
            val (x,y)=spots[pos]
            val u=if(i==index)progress(f*1.27f) else 1f
            val k=u*(1-collect)
            val cx=180+(x-180)*k
            val cy=120+(y-120)*k-26*k*(1-k)
            val w=32f+9*(1-k)
            val flip=if(i==index)progress((f-.12f)/.46f)else 1f
            val scale=kotlin.math.abs(1-2*flip).coerceAtLeast(.04f)
            c.save()
            c.translate(cx,cy);c.rotate((1-k)*-13f);c.scale(scale,1f)
            if(flip<.5f || collect>.78f)back(c,0f,0f,w,0f)
            else{
                ink.face(c,event.cards[i],0f,0f,w)
                if(i==event.cards.lastIndex){
                    c.drawRoundRect(-w*.54f,-w*.76f,w*.54f,w*.76f,5f,5f,ink.stroke(gold,2.4f))
                }
            }
            c.restore()
        }
    }

    private fun coronation(c:Canvas,e:TableMoment,time:Long){
        val f=time/1000f
        val k=progress((f-.04f)/.55f)*(1-progress((f-2.27f)/.67f))
        val pos=TableDesign.position(viewer,e.seat)
        val (sx,sy)=seats[pos]
        val side=pos==1 || pos==3
        val x=180f+((if(side)sx else sx+43)-180)*(1-k)
        val y=111f+((if(side)sy-20 else sy)-111)*(1-k)
        val radius=18+15*k
        for(i in 0..15){
            val a=i*.392699f+.48f*f
            val r=radius+6+6*kotlin.math.sin(i+f*3)
            c.drawCircle(x+r*kotlin.math.cos(a),y+r*kotlin.math.sin(a),1.6f*k,ink.fill(gold))
        }
        duel.crest(c,avatars[e.seat],x,y,radius,gold)
        val lift=progress(f/.85f)
        crown.draw(c,x,y-radius-11-(1-lift)*18, (24+21*k)*lift)
        if(k>.87f){
            val line=if(e.cards.isNotEmpty())"حاکم اول" else "تعهد "+e.bid
            caption(c,names[e.seat],180f,162f,15f,163f,Color.WHITE)
            caption(c,line,180f,181f,14f,168f,gold)
            if(e.cards.isNotEmpty())ink.face(c,e.cards.last(),105f,113f,33f)
        }
    }

    private fun eventFrame(c:Canvas,e:TableMoment,now:Long){
        val ms=now-e.start
        val drawing=e.cards.isNotEmpty() && ms<e.drawTime+640L
        val active=if(e.outcome>=0)-1 else e.recipient(now)
        for(id in names.indices)seat(c,id,active,drawing)
        when {
            drawing->lottery(c,e,ms)
            e.outcome>=0->{
                c.save()
                c.translate(69.6f,74.5f)
                c.scale(.69f,.69f)
                duel.draw(c,ms,e.outcome,duelNames,avatars,Color.WHITE)
                c.restore()
            }
            else->coronation(c,e,ms-e.drawTime-if(e.cards.isEmpty())0 else 640)
        }
        postInvalidateOnAnimation()
    }
    private val duelNames by lazy{List(2){names[it]+" و "+names[it+2]}}

    override fun onDraw(canvas: Canvas) {
        val c = canvas
        val scale = min(width/360f,height/240f)
        val save = c.save()
        c.translate((width-360*scale)/2f,0f)
        c.scale(scale,scale)
        surface.draw(c)
        val now=android.os.SystemClock.uptimeMillis()
        val event=motion.moment
        if(event!=null && event.active(now)){
            eventFrame(c,event,now)
            c.restoreToCount(save)
            return
        }
        val duration=look.duration
        val elapsed=now-motion.playAt
        val gathering=trick.isEmpty() && motion.collection.isNotEmpty() && elapsed<duration*4L
        val live = if (gathering) motion.collection else trick
        for(team in 0..1) {
            val id=(viewer+team)%2
            val stillMoving=if(gathering && turn%2==id) 1 else 0
            rack(c,team,taken[id]+taken[id+2]-stillMoving)
        }
        val dealing=duration>0 && motion.dealAt!=0L && motion.playAt==0L &&
            now-motion.dealAt<4.8f*duration && phase!=Phase.PICKUP && phase!=Phase.DISCARD
        val lifting=duration>0 && motion.pickupAt!=0L && now-motion.pickupAt<duration*1.8f
        if(live.isEmpty()) when {
            dealing -> deal(c,(now-motion.dealAt)/duration.toFloat())
            lifting -> { kitty(c,(now-motion.pickupAt)/(duration*1.8f)); postInvalidateOnAnimation() }
            phase==Phase.PICKUP || phase==Phase.AUCTION -> {
                if(pickup!=null) {
                    c.drawRoundRect(119f,77f,241f,162f,19f,19f,ink.stroke(sea,1.8f))
                    caption(c,"برداشتن چهار برگ",180f,178f,12f,117f,sea)
                }
                kitty(c,0f)
            }
            trump>=0 -> {
                drawCourtTrump(c,ink,trump,gold,::caption)
            }
        }
        for ((index,play) in live.withIndex()) {
            val pos = TableDesign.position(viewer,play.seat)
            var (x,y) = spots[pos]
            var w=38f
            var angle=listOf(-4f,7f,3f,-8f)[pos]
            if(duration>0 && motion.playAt>0L && play==live.last() && elapsed<duration) {
                postInvalidateOnAnimation()
                if(motion.source?.id==play.card) continue
                val f=(elapsed/duration.toFloat()).coerceIn(0f,1f)
                val u=PlayMotion.ease(f)
                val lift=4*f*(1-f)
                val (sx,sy)=seats[pos]
                x+=(sx-x)*(1-u)
                y+=(sy-y)*(1-u)-10*lift
                angle+=(if(pos==1) 23 else -23)*(1-u)
                w+=6*lift
            }
            if(gathering) {
                postInvalidateOnAnimation()
                // Land card four, let the players read all four, pull into a pile, then award it.
                val time=elapsed/duration.toFloat()
                val stack=PlayMotion.ease(((time-2.15f)/.8f).coerceIn(0f,1f))
                val travel=((time-3f)/1f).coerceIn(0f,1f)
                val u=travel*travel
                val (tx,ty)=racks[(turn+viewer)%2]
                x+=(180-x+2*(pos-1))*stack+(tx-180)*u
                y+=(120-y)*stack+(ty-120)*u-28*travel*(1-travel)
                angle+=stack*5f
                w*=1-.62f*u
            }
            val s = c.save()
            c.rotate(angle,x,y)
            ink.face(c,play.card,x,y,w)
            c.restoreToCount(s)
            if(!gathering || elapsed<duration*2L) {
                c.drawCircle(x+15,y-21,8f,ink.fill(0xff102338.toInt()))
                caption(c,PersianText.digits(index+1),x+15,y-17,11f,14f,gold)
            }
        }
        for (id in names.indices) seat(c,id)
        c.restoreToCount(save)
        // Keep the final dealt frame on screen before replacing it with the bid controls.
        if (!dealing && motion.pending()==0L) onDealFinished?.let { finished ->
            onDealFinished = null
            postOnAnimation { if (isAttachedToWindow) finished() }
        }
    }
}

/** The original 360 × 240 table medallion. Translate the canvas for taller tables. */
internal fun drawCourtTrump(c:Canvas,ink:CourtInk,trump:Int,gold:Int,
    caption:(Canvas,String,Float,Float,Float,Float,Int)->Unit) {
    c.drawCircle(180f,120f,36f,ink.fill(0x50102828))
    c.drawCircle(180f,120f,36f,ink.stroke(0x91edcf91.toInt(),1f))
    ink.suit(c,trump,180f,113f,16f,gold)
    caption(c,"حکم",180f,143f,12f,56f,gold)
}
