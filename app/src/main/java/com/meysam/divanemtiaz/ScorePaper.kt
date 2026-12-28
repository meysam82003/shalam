package com.meysam.divanemtiaz

import android.animation.ValueAnimator
import android.graphics.*
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import kotlin.math.*

internal data class LedgerLine(val index:Int,val number:Int,val label:String)
internal fun GameSession.linesForBook():List<LedgerLine> {
    var count=0
    return rounds.mapIndexed { i,r->
        val title=when(r.kind){
            RoundKind.PENALTY->"ثبت دستی"
            RoundKind.ADJUST->"اصلاح"
            RoundKind.DOLO_ELIM->if(r.raw.any {it==1})"حذف" else "تمدید"
            RoundKind.HEZAR_ROUND->"دور ${++count}"
            else->"دست ${++count}"
        }
        LedgerLine(i,count,title)
    }.asReversed()
}
internal fun Round.recorded(i:Int):Boolean=when(kind) {
    RoundKind.DOLO_ELIM->false
    RoundKind.DOLO_HAND->numbers.getOrNull(i)?.let { it>=0 } ?: (i in raw.indices)
    RoundKind.HEZAR_ROUND->i in raw.indices
    else->i in scores.indices
}
/** One continuous ledger. Each row keeps the real session indices, including edits. */
internal class ScorePaper(
    private val page:Screen,private val look:ScoreDesign,private val session:GameSession,
    private val hidden:Boolean,private val entry:Int?=null,private val preview:Boolean=false,
    private val onRow:((Int)->Unit)?=null,private val description:((Round)->String)?=null,
    private val export:Boolean=false,private val single:Int?=null,
    private val summary:LinearLayout?=null,private val afterScene:Long=0L,
    private val reveal:Boolean=false
):LinearLayout(page.host) {
    private val kit=page.kit
    private val u=kit.density
    private val lines=session.linesForBook()
    private val masks=if((hidden || reveal) && session.game==GameType.MENFI)
        MenfiMask(session.id,session.rounds.size) else null
    private val team=session.game.isTeamGame
    private val totals=GameEngine.totals(session)
    private val winners=if(hidden)emptyList() else GameEngine.winners(session)
    private val stamps=look.delivery==Delivery.PRESS
    private val chalk=look.delivery==Delivery.DUST
    private val tool by lazy {ScoreTool(look)}
    private val writing=mutableListOf<Mark>()
    private val region=Rect()
    private var animator:ValueAnimator?=null
    private var time=1f
    private val script=kit.settings.general.persianDigits
    private val history=kit.vertical()
    private val signColor=look.red
    private val family=RoyalFonts.get(context,true)
    private val teamGap=if(preview)52 else 66
    private fun rule()=View(context).apply {
        val c=look.accent
        background=android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Royal.alpha(c,.04f),Royal.alpha(c,.35f),Royal.alpha(c,.04f)))
    }
    private fun label(text:String,style:TextStyle=TextStyle.LABEL_BOLD,color:Int=look.text,limit:Int=1)=
        kit.text(kit.n(text),style,color,Gravity.CENTER,limit)
    private fun small(text:String,click:()->Unit)=label(text,TextStyle.LABEL_BOLD,look.accent).apply {
        background=look.face(u,look.mix(look.accent,.075f),look.mix(look.accent,.4f))
        isFocusable=true
        minHeight=kit.dp(38)
        setPadding(kit.dp(9),0,kit.dp(9),0)
        setOnClickListener { click() }
    }
    init {
        orientation=VERTICAL
        layoutDirection=LAYOUT_DIRECTION_RTL
        tag="score-paper-"+look.key
        if(!preview && !export)background=LedgerStock(look,u)
        setPadding(kit.dp(10),kit.dp(9),kit.dp(10),kit.dp(12))
        if(!preview && !export) {
            addView(kit.horizontal().apply {
                addView(kit.iconChip(if(hidden) RoyalIcon.EYE_OFF else RoyalIcon.CHART,30))
                addView(kit.hgap(6))
                addView(kit.weight(kit.text(if(hidden)"امتیازها پنهان‌اند" else "دفتر امتیاز",TextStyle.LABEL_BOLD,look.accent,maxLines=2)))
                addView(small("تغییر طرح"){page.chooseDesign(session.game)}.apply { tag="score-design" })
            },kit.spaced(5))
        }
        if(single==null) {
            val heading=summary?:this
            heading.addView(rule(),-1,kit.dp(1))
            if(team) teamSummary(heading) else playerSummary()
            addView(rule(),-1,kit.dp(1))
        }
        addView(history,kit.fill())
        fill(entry)
    }
    private fun total(i:Int):View {
        val play=entry!=null && !export && !preview && !look.physical
        return MotionNumber(page,look).display(totals[i],play,afterScene+if(team)400L+i*360 else i*150L)
            .apply { if(reveal)afterWipe(afterScene+1700L) }
    }
    private fun teamSummary(heading:LinearLayout) {
        heading.addView(kit.horizontal(Gravity.CENTER).apply {
            for(i in 0..1) {
                if(i==1)addView(label(if(hidden)"پنهان" else "مجموع",TextStyle.LABEL_BOLD,look.accent),kit.dp(teamGap),-2)
                val side=session.sides[i]
                val cell=kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
                    val win=!reveal && i in winners
                    addView(kit.horizontal(Gravity.CENTER).apply {
                        if(summary==null || page is BoardScreen){
                            addView(kit.avatar(side,if(preview || summary!=null)25 else 32,true).apply {
                                if(!export && !preview && page is BoardScreen) {
                                    contentDescription="تغییر عکس "+side.name
                                    setOnClickListener { page.pickGamePicture(session,i) }
                                }
                            })
                            addView(kit.hgap(4))
                        }
                        addView(kit.weight(label(side.name,TextStyle.BODY_BOLD,if(win)look.accent else look.text,2)))
                    })
                    if(hidden)addView(label("•••",TextStyle.HEADING,look.text))
                    else addView(total(i),-1,kit.dp(if(preview)33 else 40))
                    if(page is ResultScreen && !preview)setOnClickListener { page.host.push(ProfileScreen(page.host,side.name,true)) }
                }
                addView(kit.weight(cell))
            }
        },kit.fill().apply {topMargin=kit.dp(6);bottomMargin=kit.dp(4)})
    }
    private fun playerSummary() {
        val state=if(session.game==GameType.DOLO)DoloEngine.state(session) else null
        addView(label("رتبه‌بندی  •  مجموع امتیازها",TextStyle.LABEL_BOLD,look.accent))
        for((rank,i) in GameEngine.ranking(session).withIndex()){
            if(state!=null && i !in state.active && page !is ResultScreen && !export)continue
            val side=session.sides[i]
            addView(kit.horizontal().apply {
                addView(label("${rank+1}",TextStyle.LABEL_BOLD,look.accent),kit.dp(24),-2)
                addView(kit.avatar(side,30,false).apply {
                    if(!export && !preview && page is BoardScreen) {
                        contentDescription="تغییر عکس "+side.name
                        setOnClickListener { page.pickGamePicture(session,i) }
                    }
                })
                addView(kit.hgap(4))
                val extra=if(state!=null && session.rules.dolo.resetAfterElimination && i in state.active)
                    "\nمرحله "+kit.signed(state.stageTotals[i]) else ""
                addView(kit.weight(label(side.name+extra,TextStyle.LABEL_BOLD,if(i in winners)look.accent else look.text,2)))
                addView(total(i),kit.dp(92),kit.dp(40))
                if(page is ResultScreen && !export)setOnClickListener {page.host.push(ProfileScreen(page.host,side.name,false))}
            },kit.fill())
        }
    }
    private fun fill(change:Int?) {
        page.host.writingQueue.drop(animator);animator=null
        writing.clear();history.removeAllViews()
        val visible=when {
            single!=null->lines.filter { it.index==single }
            else->lines
        }
        if(visible.isEmpty())history.addView(label("هنوز امتیازی ثبت نشده است",TextStyle.BODY,look.text).apply {minHeight=kit.dp(86)})
        for(line in visible){
            val index=line.index
            val r=session.rounds[index]
            val active=change==index && !export && !reveal && kit.settings.general.animations
            val row=kit.vertical().apply {
                if(summary==null && !preview && index==lines.firstOrNull()?.index)
                    background=look.face(u, Royal.alpha(look.accent,.055f), Royal.alpha(look.accent,.09f),13f)
                setPadding(0,kit.dp(if(preview)1 else 4),0,kit.dp(if(preview)1 else 5))
                // Show the row label straight away. Its marks wait for the verdict.
                if(active && !preview)page.slide(this,180L)
            }
            row.tag="ledger-row-$index"
            if(team){
                row.addView(kit.horizontal(Gravity.CENTER).apply {
                    for(i in 0..1) {
                        if(i==1)addView(label(line.label,TextStyle.LABEL_BOLD,look.accent).apply {
                            if(summary==null)background=look.face(u,look.mix(look.accent,.095f),look.mix(look.accent,.20f),16f)
                            minHeight=kit.dp(28)
                        },kit.dp(teamGap),-2)
                        addView(kit.weight(mark(index,r,i,active),1f,kit.dp(if(preview)40 else 44)))
                    }
                },kit.fill())
            } else {
                row.addView(label(line.label,TextStyle.LABEL_BOLD,look.accent))
                val cells=session.sides.indices.filter { r.recorded(it) }.map { i ->
                    kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
                        val declared=if(r.kind==RoundKind.DOLO_HAND)r.numbers.getOrNull(i)?.takeIf{it>=0} else null
                        addView(label(session.sides[i].name+(declared?.let {" ($it)"}?:""),TextStyle.CAPTION,look.text,2))
                        addView(mark(index,r,i,active),-1,kit.dp(38))
                    }
                }
                if(cells.isNotEmpty())row.addView(kit.grid(min(3,cells.size),cells,3),kit.fill())
            }
            if(!preview){
                val detail=when {
                    hidden -> r.dealerLabel()
                    r.kind==RoundKind.HEZAR_ROUND -> r.raw.indices.filter { r.raw[it]==0 }.mapNotNull { session.sides.getOrNull(it)?.name }
                        .joinToString("، ").let { if(it.isBlank())"" else "جریمهٔ صفر • $it" }
                    else -> listOf(r.dealerLabel(),description?.invoke(r) ?: page.describeRound(session,r))
                        .filter { it.isNotBlank() }.joinToString("  •  ")
                }
                if(detail.isNotBlank()){
                    val detailView=label(detail,TextStyle.CAPTION,look.mix(look.text,.82f),if(single!=null)0 else 3)
                    val content=page.present(detailView,afterScene+if(look.physical)1550L else 950L,active,look,1450)
                    if(reveal)content.afterWipe(afterScene+1550L)
                    row.addView(content,kit.fill().apply {topMargin=kit.dp(2);bottomMargin=kit.dp(3)})
                }
            }
            onRow?.let { action->
                row.isFocusable=true
                row.setOnClickListener {action(index)}
            }
            history.addView(row,kit.fill())
            history.addView(rule(),-1,kit.dp(1))
        }
        time=if(writing.isEmpty())1f else 0f
        if(isAttachedToWindow)start()
    }
    private fun mark(index:Int,round:Round,i:Int,active:Boolean):View {
        fun number(value:Int,masked:Boolean):View {
            if(look.physical)return Mark(value,active,masked)
            return MotionNumber(page,look,signed=!masked).display(
                value,active,afterScene+400L+i*290L)
        }
        val code=masks?.code(index,i)
        // Do not create a real mark (even an invisible accessibility node) before reveal.
        if(hidden)return if(code!=null)number(code,true) else label("•••",TextStyle.BODY)
        if(!round.recorded(i))return label("—",TextStyle.BODY)
        val actual=number(round.score(i),false)
        if(!reveal || code==null)return actual
        val order=(session.rounds.lastIndex-index).coerceIn(0,5)
        return MenfiWipe(page,number(code,true),actual,afterScene+160L+order*82L+i*90L)
    }
    private inner class Mark(val value:Int,play:Boolean,val masked:Boolean):View(context) {
        val stroke=WrittenScore(value,script,false,false,signed=!masked)
        val spot=FloatArray(2)
        val color=if(value<0)signColor else look.accent
        var fraction=if(play)0f else 1f
        val txt=if(masked)kit.n(value) else kit.signed(value)
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {typeface=family;textAlign=Paint.Align.CENTER;strokeCap=Paint.Cap.ROUND}
        init {
            if(play)writing.add(this)
            contentDescription=txt
        }
        fun scale()=min(min(height*.029f,1.30f*u),width*.71f/stroke.width)
        fun origin(a:FloatArray) {
            if(stamps){a[0]=width*.5f;a[1]=height*.5f}
            else stroke.start(width*.5f,height*.5f,scale(),a)
        }
        override fun onDraw(c:Canvas){
            val x=width*.5f;val y=height*.5f
            if(stamps){
                spot[0]=x;spot[1]=y
                if(fraction<.50f)return
                val dx=min(42*u,width*.42f);val dy=height*.38f
                c.save();c.rotate(if(color==signColor)4f else -4f,x,y)
                paint.color=color;paint.style=Paint.Style.STROKE;paint.strokeWidth=1.5f*u
                val radius=when(look){ScoreDesign.SEAL,ScoreDesign.HONEY->dy;ScoreDesign.NEWS->0f;else->u*5}
                c.drawRoundRect(x-dx,y-dy,x+dx,y+dy,radius,radius,paint)
                paint.strokeWidth=.65f*u
                c.drawRoundRect(x-dx+3*u,y-dy+3*u,x+dx-3*u,y+dy-3*u,radius,radius,paint)
                paint.style=Paint.Style.FILL;paint.textSize=height*.44f
                paint.textSize*=min(1f,(dx*2-12*u).coerceAtLeast(1f)/paint.measureText(txt).coerceAtLeast(1f))
                c.drawText(txt,x,y-(paint.ascent()+paint.descent())*.5f,paint);c.restore()
            } else stroke.draw(c,x,y,scale(),fraction,color,look.accent,chalk,spot)
        }
    }
    private fun start() {
        if(writing.isEmpty() || time>=1 || animator!=null)return
        animator=ValueAnimator.ofFloat(0f,1f).apply {
            duration=min(8800L,570L+writing.sumOf { if(stamps)940L else if(it.value<0)2100L else 1500L })
            startDelay=if(preview)180 else 470
            interpolator=LinearInterpolator()
            addUpdateListener {
                time=it.animatedFraction
                val t=((time-.07f)/.85f).coerceIn(0f,1f)*writing.size
                writing.forEachIndexed { i,mark->
                    val f=((t-i)/.79f).coerceIn(0f,1f)
                    if(f!=mark.fraction){mark.fraction=f;mark.invalidate()}
                }
                invalidate()
            }
            page.host.writingQueue.play(this,true)
        }
    }
    override fun onAttachedToWindow(){super.onAttachedToWindow();start()}
    override fun onDetachedFromWindow(){
        page.host.writingQueue.drop(animator);animator=null;time=1f
        writing.forEach{it.fraction=1f;it.invalidate()}
        super.onDetachedFromWindow()
    }
    private val end=FloatArray(2)
    override fun dispatchDraw(c:Canvas){
        super.dispatchDraw(c)
        if(writing.isEmpty() || time<=0f || time>=1f)return
        val t=((time-.07f)/.85f).coerceIn(0f,1f)*writing.size
        val i=min(writing.lastIndex,t.toInt())
        val pen=writing[i]
        region.setEmpty();offsetDescendantRectToMyCoords(pen,region)
        var x=region.left+pen.spot[0];var y=region.top+pen.spot[1]
        if(i<writing.lastIndex && t-i>.79f){
            val next=writing[i+1];region.setEmpty();offsetDescendantRectToMyCoords(next,region)
            next.origin(end)
            val a=((t-i-.79f)/.21f).coerceIn(0f,1f)
            val f=a*a*(3-2*a)
            x+=(region.left+end[0]-x)*f
            y+=(region.top+end[1]-y)*f-sin(f*PI).toFloat()*16*u
        }
        val away=1-min(time/.07f,(1-time)/.08f).coerceIn(0f,1f)
        c.save()
        val focus=writing[i]
        region.setEmpty();offsetDescendantRectToMyCoords(focus,region)
        val top=region.top.toFloat()
        if(team)c.clipRect(0f,top-24*u,width.toFloat(),top+focus.height+12*u)
        c.translate(x+away*away*width,y+away*22*u)
        val z=min(u*.64f,width/484f)
        c.scale(z,z);tool.draw(c,time,pen.fraction,pen.color==signColor);c.restore()
    }
}
