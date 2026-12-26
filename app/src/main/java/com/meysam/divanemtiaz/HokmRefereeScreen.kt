package com.meysam.divanemtiaz

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.*
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.TextView
import kotlin.math.*

/** Manual Hokm is a normal TableMatch. A point changes the state of this board
 * in place. No activity refresh or view replacement runs during a flight. */
internal class HokmRefereeScreen(host:MainActivity,private val match:TableMatch):PlayScreen(host) {
    override val fitCourt get()=true
    override val rotateTable get()=true
    private val store=LocalTables(host)
    private var board:Board?=null
    init { require(match.manual) }

    override fun build():View {
        board?.finishFlight()
        return Board().also { board=it }
    }
    override fun onHide() { board?.finishFlight() }
    override fun onBack():Boolean {
        if(!match.complete)return false
        confirmFinal()
        return true
    }
    private fun confirmFinal() {
        kit.confirm("پایان بازی","با ثبت نهایی، نتیجه ذخیره می‌شود و دیگر نمی‌توان نتیجهٔ آخر را برگرداند.","ثبت نهایی") {
            if(host.current===this && match.complete) {
                store.save(match)
                if(match.practice)host.pop() else host.replace(CourtReviewScreen(host,match.review()))
            }
        }
    }

    private inner class Board:ViewGroup(host) {
        private val ink=CourtInk(this,DeckArt.QAJAR)
        private val box=HokmBoxArt(this,ink)
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign=Paint.Align.CENTER }
        private val bold=RoyalFonts.get(context,true)
        private val regular=RoyalFonts.get(context,false)
        private val theme=ThemeEngine.spec
        private val crown=HokmCrown()
        private val back=kit.iconButton(RoyalIcon.BACK,"بازگشت",ButtonKind.SECONDARY,42) { host.onBackPressedCompat() }
        private val logo=GameLogoView(host,"hokm")
        private val rules=match.rules
        private val help=kit.iconButton(RoyalIcon.CROWN,"گردش حاکم",ButtonKind.SECONDARY,42) {
            val seat=match.table.leader
            kit.dialog("گردش حاکم",kit.n(hokmDirection(match.names,seat,rules)+
                "\nبرد عادی ۱ امتیاز، کوت ${rules.sweep} و پرکوت ${rules.reverseSweep} امتیاز دارد.\n"+
                hokmLimit(rules)),null,listOf(DialogAction("بستن"))).show()
        }
        private fun scoreButton(team:Int,sweep:Boolean)=
            kit.button("برد عادی",if(sweep)ButtonKind.SECONDARY else ButtonKind.PRIMARY,height=44) {
                if(match.complete || ended)return@button
                change {
                    if(partial) {
                        // Only an unfinished deal from the older referee can enter here.
                        match.recordTrick(team)
                        if(ended && !match.complete) match.nextDeal()
                    } else match.awardHokm(team,sweep)
                }
            }.apply {
                tag=(if(sweep)"sweep-" else "win-")+team
                setPadding(0,0,0,0)
                (getChildAt(0) as TextView).apply {
                    maxLines=1
                    textSize=kit.textSize(13.5f)
                    includeFontPadding=false
                }
            }
        private val action=List(2) { scoreButton(it,false) }
        private val bonus=List(2) { scoreButton(it,true) }
        private val undo=kit.button("بازگردانی",ButtonKind.SECONDARY,RoyalIcon.UNDO,44) {
            if(match.canUndoResult) change(undoing=true){ match.undoResult() }
        }.apply { tag="undo-result" }
        private val next=kit.button("مرور دورها",ButtonKind.SECONDARY,RoyalIcon.HISTORY,44) {
            if(flight==null)when {
                match.complete -> confirmFinal()
                ended -> change { match.nextDeal() }
                match.ledger().isNotEmpty() -> host.push(CourtReviewScreen(host,match.review()))
            }
        }.apply { tag="results" }
        private val ended get()=match.manualSweep!=null
        private val partial get()=match.tally.order.isNotEmpty() && match.tally.winner==null
        private var flight:ValueAnimator?=null
        private var progress=1f
        private var fromRuler=match.table.leader
        private var before=match.totals
        private var totals=before
        private var ruler=fromRuler
        private var round=match.round
        private var finished=match.complete
        private var transferring=false
        private var last=""
        private var result=""
        private var reason=""
        private var unit=1f
        private var half=0f
        private var mid=0f
        private var band=0f
        private var offset=0f
        private var trayW=0f
        private var trayH=0f
        private var buttonY=0f
        private var compact=false
        private var entrance=0f

        init {
            setWillNotDraw(false)
            layoutDirection=LAYOUT_DIRECTION_LTR
            (listOf(back,help,logo,undo,next)+action+bonus).forEach {
                it.layoutDirection=LAYOUT_DIRECTION_RTL
                addView(it)
            }
            update()
        }
        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if(!settings.general.animations){entrance=1f;return}
            postOnAnimation {
                if(isAttachedToWindow) ValueAnimator.ofFloat(0f,1f).apply {
                    duration=570L
                    interpolator=Motion.EASE_OUT
                    addUpdateListener { entrance=it.animatedValue as Float; invalidate() }
                    start()
                }
            }
        }
        private fun update() {
            ruler=match.table.leader
            round=match.round
            finished=match.complete
            val row=match.ledger().lastOrNull()
            val winner=row?.indexOfFirst { it>0 } ?: -1
            last=if(winner<0) "" else {
                val kind=hokmWinName(match.lastRuler?:ruler,winner,match.lastManualSweep==true)
                "تیم ${winner+1}  •  $kind  •  ${row!![winner]} امتیاز"
            }
            if(finished) {
                val won=if(match.overshot)1-winner else winner
                result="تیم ${won+1} برنده شد  •  ${totals[won]} بر ${totals[1-won]}"
                reason=if(match.overshot)"تیم ${winner+1} با ${totals[winner]} امتیاز از هدف ${rules.hokmTarget} گذشت و باخت"
                    else last
            }
            fun enable(v:View,enabled:Boolean) {
                v.isEnabled=enabled
                v.alpha=if(enabled)1f else .42f
            }
            for(team in 0..1) {
                val special=hokmWinName(ruler,team,true)
                val value=if(team==ruler%2)rules.sweep else rules.reverseSweep
                fun label(v:android.widget.LinearLayout,title:String) {
                    (v.getChildAt(0) as TextView).text=kit.n(title)
                    v.contentDescription=kit.n("تیم ${team+1} • $title")
                    v.visibility=if(ended)INVISIBLE else VISIBLE
                }
                label(action[team],if(partial)"یک دست" else "برد عادی  +۱")
                label(bonus[team],"$special  +$value")
                if(partial)bonus[team].visibility=INVISIBLE
            }
            enable(undo,match.canUndoResult)
            enable(next,row!=null)
            val label=when { finished->"ثبت نهایی"; ended->"دور بعد"; else->"مرور دورها" }
            (next.getChildAt(next.childCount-1) as TextView).text=label
            next.contentDescription=label
            contentDescription=kit.n("حاکم "+match.names[ruler]+"، "+(0..1).joinToString("، ") {
                match.team(it)+"، "+totals[it]+" امتیاز"
            }+"، "+if(finished)result+"، "+reason else last)
            invalidate()
        }

        private fun change(undoing:Boolean=false,applyMove:()->Unit) {
            if(flight!=null || host.current!==this@HokmRefereeScreen)return
            fromRuler=ruler
            before=totals
            applyMove()
            totals=match.totals
            store.save(match,confirmEnd=false)
            transferring=!undoing && fromRuler!=match.table.leader
            if(!settings.general.animations || (before==totals && !transferring)) {
                progress=1f
                update()
                return
            }
            progress=0f
            val animator=ValueAnimator.ofFloat(0f,1f)
            flight=animator
            animator.duration=if(transferring)2450L else if(abs(before.sum()-totals.sum())>1)870L else 630L
            animator.interpolator=LinearInterpolator()
            animator.addUpdateListener { progress=it.animatedFraction; invalidate() }
            animator.addListener(object:AnimatorListenerAdapter(){
                override fun onAnimationEnd(animation:Animator) {
                    flight=null
                    progress=1f
                    update()
                }
            })
            animator.start()
        }
        fun finishFlight() { flight?.end() }
        override fun onDetachedFromWindow() { finishFlight();super.onDetachedFromWindow() }

        override fun onMeasure(wSpec:Int,hSpec:Int) {
            val w=MeasureSpec.getSize(wSpec)
            val h=MeasureSpec.getSize(hSpec)
            setMeasuredDimension(w,h)
            half=w*.5f
            mid=h*.5f
            unit=minOf(w/340f,h/338f,resources.displayMetrics.density*1.35f)
            val d=unit
            compact=h/d<492f
            band=min(65f*d,h*.136f)
            val innerH=h-2*band
            offset=w*.32f
            trayW=min(w*.276f,174f*d)
            trayH=min(innerH*(if(compact).34f else .393f),298f*d)
            val free=(innerH-trayH)*.5f
            buttonY=mid+trayH/2+free*.36f
            fun size(v:View,x:Float,y:Float) {
                v.measure(MeasureSpec.makeMeasureSpec(x.roundToInt(),MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(y.roundToInt(),MeasureSpec.EXACTLY))
            }
            val icon=min(42f*d,band*.82f)
            size(back,icon,icon);size(help,icon,icon)
            size(logo,icon*.70f,icon*.934f)
            (action+bonus).forEach { size(it,trayW,min(49*d,free*.345f)) }
            listOf(undo,next).forEach { size(it,min(171*d,half-15*d),min(48*d,band*.83f)) }
        }
        override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
            fun place(v:View,x:Float,y:Float) {
                val left=(x-v.measuredWidth/2f).roundToInt()
                val top=(y-v.measuredHeight/2f).roundToInt()
                v.layout(left,top,left+v.measuredWidth,top+v.measuredHeight)
            }
            val d=unit
            val edge=12*d+back.measuredWidth/2f
            place(back,width-edge,band/2)
            place(help,edge,band/2)
            place(logo,half+80*d,band/2)
            for(team in 0..1) {
                val x=half+(2*team-1)*offset
                place(action[team],x,buttonY)
                place(bonus[team],x,buttonY+action[team].measuredHeight+min(9*d,(mid-band-trayH/2)*.064f))
            }
            place(undo,half-undo.measuredWidth/2-5*d,height-band/2)
            place(next,half+next.measuredWidth/2+5*d,height-band/2)
        }
        private fun tint(color:Int)=paint.apply { shader=null;style=Paint.Style.FILL;this.color=color }
        private fun stroke(color:Int,w:Float)=tint(color).apply { style=Paint.Style.STROKE;strokeWidth=w*unit }
        private fun text(c:Canvas,label:String,x:Float,y:Float,size:Float,maxW:Float,color:Int,heavy:Boolean=true) {
            tint(color)
            paint.typeface=if(heavy)bold else regular
            paint.textSize=size*unit
            val value=kit.n(label)
            val measured=paint.measureText(value)
            if(measured>maxW)paint.textSize*=maxW/measured
            c.drawText(value,x,y-(paint.ascent()+paint.descent())*.5f,paint)
        }
        private fun frame(c:Canvas,x:Float,y:Float,w:Float,h:Float,r:Float,p:Paint) {
            c.drawRoundRect(x-w/2,y-h/2,x+w/2,y+h/2,r*unit,r*unit,p)
        }

        private fun segment(t:Float,a:Float,b:Float)=((t-a)/(b-a)).coerceIn(0f,1f)
        private fun ease(t:Float)=t*t*(3f-2f*t)

        override fun onDraw(c:Canvas) {
            val d=unit
            val area=height-band*2
            val widthF=width.toFloat()
            val moving=flight!=null
            val ceremony=moving && transferring
            val slide=if(ceremony)segment(progress,0f,.26f) else progress
            val bank=if(moving && slide<1f)before else totals
            val seat=if(ceremony && progress>.58f)match.table.leader else ruler
            val free=(area-trayH)*.5f
            val bottom=mid+trayH*.5f
            val size=min(widthF*.267f,trayH*.475f)
            c.drawColor(theme.bg[1])
            text(c,"دیوان امتیاز",half-9*d,band*.351f,17f,138*d,Royal.title)
            text(c,"حکم  •  داوری و ثبت امتیاز",half-9*d,band*.72f,11.5f,151*d,Royal.muted,false)
            frame(c,half,mid,widthF-12*d,area,23f,tint(theme.surface))
            frame(c,half,mid,widthF-12*d,area,23f,stroke(theme.border,1f))
            val centerW=widthF*.294f
            val head=band+free*.36f
            val r=min(28*d,free*.202f)
            val crownY=head-r*.95f
            for(team in 0..1) {
                val x=half+(2*team-1)*offset
                val color=if(seat%2==team)Royal.goldLight else Royal.ivory
                text(c,"تیم "+if(team==0)"یک" else "دو",x,band+free*.18f,if(compact)13f else 16f,trayW,color)
                text(c,match.team(team),x,band+free*.37f,12f,trayW,Royal.muted,false)
                text(c,bank[team].toString(),x,band+free*.625f,min(39f,free/d*.28f),trayW,color)
                text(c,"مجموع امتیاز",x,band+free*.852f,if(compact)10f else 12f,trayW,Royal.muted,false)
                frame(c,x,mid,trayW,trayH,15f,tint(theme.flatLow))
                frame(c,x,mid,trayW,trayH,15f,stroke(if(seat%2==team)theme.accent else theme.borderLow,1f))
            }
            c.drawCircle(half,head,r+2*d,tint(theme.accent))
            c.drawCircle(half,head,r,tint(theme.lapis))
            ink.portrait(c,match.avatars[seat],half,head,r*1.95f)
            if(!ceremony || progress<.23f)crown.draw(c,half,crownY,1.25f*r)
            text(c,"حاکم",half,band+free*.676f,11f,centerW,Royal.goldLight)
            text(c,match.names[seat],half,band+free*.856f,if(compact)13f else 16f,centerW,Royal.ivory)
            c.save()
            val zoom=.84f+.16f*entrance
            c.scale(zoom,zoom,half,mid)
            box.draw(c,half,mid,size,offset,trayW,trayH,if(moving)before else totals,totals,slide)
            c.restore()
            for(team in 0..1)if(bank[team]>=6) {
                val x=half+(2*team-1)*offset
                frame(c,x,mid,trayW-3*d,trayH-3*d,14f,tint(theme.flatLow))
                val pop=if(moving && before[team]!=totals[team])ease(segment(slide,.58f,1f)) else 1f
                text(c,bank[team].toString(),x,mid-trayH*.05f,min(62f,trayH/d*.49f)*(.66f+.34f*pop),trayW,Royal.goldLight)
                text(c,"دست",x,mid+trayH*.24f,13f,trayW,Royal.muted)
            }
            if(ended && !moving) {
                text(c,if(finished)result else last,half,bottom+free*.35f,if(compact)18f else 23f,widthF*.89f,Royal.goldLight)
                text(c,if(finished)reason else "پایان دور",half,bottom+free*.68f,14f,widthF*.9f,
                    if(match.overshot)Royal.crimsonLight else Royal.ivory)
            } else {
                text(c,"دور $round",half,bottom+free*.35f,if(compact)12f else 15f,centerW,Royal.ivory)
                text(c,"هدف  ${rules.hokmTarget}",half,bottom+free*.62f,13f,centerW,Royal.goldLight)
                val note=when {
                    partial -> "ادامهٔ دست ذخیره‌شده  •  ${match.tally.count(0)} و ${match.tally.count(1)}"
                    last.isNotEmpty() -> last
                    rules.exactHokm -> "عبور از هدف باخت است"
                    else -> "برد تیم را ثبت کنید"
                }
                text(c,note,half,bottom+free*.126f,if(compact)10f else 13f,widthF*.87f,Royal.muted)
                text(c,if(rules.step==1)"پادساعتگرد" else "ساعتگرد",half,bottom+free*.84f,11f,centerW,Royal.muted,false)
            }
            if(ceremony && progress>=.23f) transfer(c,crownY,r)
        }

        private fun transfer(c:Canvas,dest:Float,r:Float) {
            val p=progress
            val grow=ease(segment(p,.23f,.38f))
            val crack=segment(p,.395f,.55f)
            val appear=ease(segment(p,.54f,.64f))
            val land=ease(segment(p,.79f,.99f))
            val size=min(half*.73f,trayH*.65f)
            val fade=grow*(1-land)
            frame(c,half,mid,width-14*unit,height-2*band-2*unit,22f,tint(Royal.alpha(theme.surface,.955f*fade)))
            val y=mid-size*.18f
            if(p<.55f) {
                val w=r*1.25f+(size-r*1.25f)*grow
                val old=c.saveLayerAlpha(0f,0f,width.toFloat(),height.toFloat(),(255*(1-segment(crack,.62f,1f))).toInt())
                crown.draw(c,half,dest+(y-dest)*grow,w,crack)
                c.restoreToCount(old)
            }
            if(appear>0f) {
                val alpha=appear*(1-land)
                text(c,match.names[match.table.leader]+" حاکم شد",half,mid+size*.61f,
                    if(compact)17f else 22f,width*.86f,Royal.alpha(Royal.title,alpha))
                val flyY=y+(dest-y)*land
                crown.draw(c,half,flyY,(size*.74f*(1-land)+r*1.25f*land)*appear)
            }
        }
    }
}
