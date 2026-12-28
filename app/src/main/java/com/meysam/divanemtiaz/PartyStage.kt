package com.meysam.divanemtiaz

import android.animation.ValueAnimator
import android.graphics.*
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import kotlin.math.*

// The pointer is fixed at twelve o'clock. Rotation ends at the centre of the stored sector.
internal class PartyWheel(private val page:Screen,private val labels:List<String>,private val chosen:Int,
    private val spin:Boolean):View(page.host){
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{textAlign=Paint.Align.CENTER;isFakeBoldText=true}
    private val arc=RectF()
    private val pointer=Path()
    private val angle=360f/labels.size.coerceAtLeast(1)
    private val stop=1080f-(chosen.coerceAtLeast(0)+.5f)*angle
    private var rotationNow=if(spin)0f else stop
    private var animator:ValueAnimator?=null
    private val colors=intArrayOf(0xff103669.toInt(),0xff167f81.toInt(),0xff275795.toInt(),0xff74335c.toInt(),0xff14585b.toInt())
    init{
        contentDescription=if(chosen>=0)"نتیجهٔ قرعه • "+labels[chosen] else "گردونه • "+labels.joinToString("، ")
        importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_YES
    }
    override fun onAttachedToWindow(){
        super.onAttachedToWindow()
        if(!spin || rotationNow==stop)return
        animator=ValueAnimator.ofFloat(0f,stop).apply{
            duration=1950;interpolator=DecelerateInterpolator(2f)
            addUpdateListener{rotationNow=it.animatedValue as Float;invalidate()}
            start()
        }
    }
    override fun onDetachedFromWindow(){animator?.cancel();rotationNow=stop;super.onDetachedFromWindow()}
    override fun onDraw(c:Canvas){
        val x=width/2f;val y=height*.525f
        val r=min(width*.46f,height*.434f)
        if(r<=0 || labels.isEmpty())return
        c.save();c.translate(x,y)
        paint.color=0x2912294a;c.drawCircle(0f,r*.047f,r*1.04f,paint)
        paint.color=0xff183961.toInt();c.drawCircle(0f,0f,r*1.045f,paint)
        paint.color=0xfff3cf86.toInt();c.drawCircle(0f,0f,r*1.014f,paint)
        c.save();c.rotate(rotationNow-90f)
        arc.set(-r,-r,r,r)
        labels.forEachIndexed{i,name->
            paint.color=if(i==chosen && rotationNow==stop)0xff138865.toInt() else colors[i%colors.size]
            c.drawArc(arc,0f,angle+.2f,true,paint)
            paint.color=0xffe6c997.toInt();paint.strokeWidth=r*.009f
            c.drawLine(0f,0f,r,0f,paint);c.drawCircle(r*.973f,0f,r*.022f,paint)
            if(labels.size<=24){
                c.save();c.rotate(angle*.5f)
                paint.color=Color.WHITE;paint.textSize=r*min(.145f,2.4f/labels.size)
                val label=if(labels.size<=12 && paint.measureText(name)<r*.7f)name else page.kit.n(i+1)
                c.drawText(label,r*.598f,paint.textSize*.31f,paint);c.restore()
            }
            c.rotate(angle)
        }
        c.restore()
        paint.color=0xffffd990.toInt();c.drawCircle(0f,0f,r*.195f,paint)
        paint.color=0xff133358.toInt();c.drawCircle(0f,0f,r*.152f,paint)
        paint.color=Color.WHITE;paint.textSize=r*.19f;c.drawText("✦",0f,r*.062f,paint)
        pointer.reset();pointer.moveTo(-r*.105f,-r*1.16f);pointer.lineTo(r*.105f,-r*1.16f);pointer.lineTo(0f,-r*.87f);pointer.close()
        paint.color=0xffd06c1a.toInt();c.drawPath(pointer,paint)
        paint.color=0xffffedb5.toInt();c.drawCircle(0f,-r*1.09f,r*.044f,paint)
        c.restore()
    }
}
internal fun StudioRoom.showParty(m:MatchSession,animate:Boolean,send:(GameEvent)->Unit):View=kit.panel(PanelStyle.RAISED,12).apply{
    val s=m.state;val p=requireNotNull(m.rule.party);val t=requireNotNull(s.party)
    val version=m.revision
    fun deliver(build:(Long)->GameEvent){
        if(m.revision==version && host.current===this@showParty && !s.finished)send(build(maxOf(m.time,System.currentTimeMillis())))
    }
    val last=s.log.lastOrNull()?.event
    val direct=last?.kind==Move.DRAW && s.finished
    val actor=t.actor?:last?.player?.takeIf{direct}
    val atStart=actor==null && !s.finished
    val spinning=actor!=null && last?.kind==Move.DRAW && animate && p.wheel && p.order!=DrawOrder.NEXT
    val pool=if(atStart)t.pool(s) else t.lastPool
    if(p.wheel && p.order!=DrawOrder.NEXT && (atStart || (last?.kind==Move.DRAW && actor!=null && actor in pool))){
        val labels=pool.map{s.people[it].name}
        addView(PartyWheel(this@showParty,labels,pool.indexOf(actor),spinning),LinearLayout.LayoutParams(-1,kit.dp(188)))
    }
    if(atStart){
        addView(hint(p.order.fa+" • "+pool.size+" گزینه"))
        val label=when{
            p.order==DrawOrder.NEXT->"نوبت "+s.people[pool.first()].name
            p.purpose==DrawPurpose.WIN->"قرعهٔ برنده"
            p.purpose==DrawPurpose.LOSE->"قرعهٔ بازنده"
            p.wheel->"چرخاندن گردونه"
            else->"انتخاب تصادفی"
        }
        addView(kit.button(label,icon=RoyalIcon.STAR){
            deliver{t.draw(s,it)}
        })
        if(pool.size>1)addView(kit.button("افراد حاضر در قرعه",ButtonKind.GHOST,height=40){
            kit.dialog("گزینه‌های این نوبت",kit.n(pool.mapIndexed{n,i->"${n+1} • "+s.people[i].name}.joinToString("\n")),actions=listOf(DialogAction("بستن"))).show()
        })
    }else if(actor!=null){
        val person=s.people[actor]
        val panel=kit.vertical()
        addView(panel)
        with(panel){
            addView(kit.horizontal(Gravity.CENTER).apply{
                addView(kit.avatar(person.avatar,44));addView(kit.hgap(9))
                addView(kit.text(person.name,TextStyle.HEADING,Royal.goldLight))
            })
            if(person.group)addView(hint(s.people.filter{it.team==actor}.joinToString(" و "){it.name}))
            if(s.finished)addView(hint(s.verdict(),Royal.ivory))
            if(!s.finished){
                val b=t.current
                when{
                    p.purpose==DrawPurpose.PICK->addView(kit.button("ثبت انتخاب",icon=RoyalIcon.CHECK){deliver{t.response(0,it)}})
                    b==null->{
                        val decks=p.active(s.stage)
                        if(p.autoDeck)addView(kit.button("قرعهٔ کارت",icon=RoyalIcon.CARDS){deliver{t.draw(s,it)}})
                        else{
                            addView(hint(if(decks.size>1)"کدام دسته را انتخاب می‌کنی؟" else "برای دیدن کارت بزن"))
                            addView(kit.grid(min(2,decks.size),decks.map{j->kit.button(p.decks[j].name){deliver{t.draw(s,it,j)}}}))
                        }
                    }
                    else->{
                        val text=t.prompt.orEmpty()
                        val front=kit.panel(PanelStyle.SELECTED,14).apply{
                            addView(hint(b.name,Royal.turquoiseLight))
                            addView(present(kit.text(text.substringBefore('|'),TextStyle.HEADING,Royal.title,Gravity.CENTER),
                                470L,animate && last?.kind==Move.CARD,host.skin("builder"),1260L))
                            if('|' in text)addView(kit.button("نمایش پاسخ",ButtonKind.GHOST){
                                kit.dialog("پاسخ کارت",text.substringAfter('|'),actions=listOf(DialogAction("بستن"))).show()
                            })
                        }
                        addView(front,kit.spaced())
                        if(animate && last?.kind==Move.CARD){front.rotationY=80f;front.animate().rotationY(0f).setDuration(580).setInterpolator(Motion.EASE_OUT).start()}
                        addView(kit.grid(min(2,b.replies.size),b.replies.mapIndexed{i,r->
                            val label=r.name+if(r.kind==ResultKind.SCORE)" • "+kit.n(r.amount.printed()) else ""
                            kit.button(label,if(i==0)ButtonKind.SUCCESS else ButtonKind.SECONDARY){
                                fun applyReply()=deliver{t.response(i,it)}
                                if(r.kind in listOf(ResultKind.OUT,ResultKind.STOP,ResultKind.LOSE,ResultKind.WIN))kit.confirm(r.kind.fa,person.name+" • "+r.name,"تأیید"){applyReply()} else applyReply()
                            }
                        }),kit.spaced())
                    }
                }
            }
        }
        if(spinning){
            panel.visibility=View.INVISIBLE
            panel.alpha=0f
            panel.animate().alpha(1f).setStartDelay(1730).setDuration(420)
                .withStartAction{panel.visibility=View.VISIBLE}.start()
        }else if(animate)revealStudio(panel,40,true)
    }
}
