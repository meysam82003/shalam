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
    override val adTarget get()="hokm"
    override val fitCourt get()=true
    override val rotateTable get()=true
    private val store=LocalTables(host)
    private val teamNames=courtTeams(match.id,match.names)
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
                if(match.practice)host.pop() else host.replace(HokmReportScreen(host,match.review(),true))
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
        private val help=kit.iconButton(RoyalIcon.CHART,"گزارش حکم",ButtonKind.SECONDARY,42) {
            if(flight==null)host.push(HokmReportScreen(host,match.review(),match.complete))
        }
        private fun showOrder() {
            val panel=kit.vertical()
            rules.rulers(ruler).forEachIndexed { index,player->
                val role=when(index){0->"حاکم فعلی";1->"حاکم بعدی";else->"نفر "+kit.n(index+1)}
                panel.addView(kit.horizontal().apply {
                    addView(kit.avatar(match.avatars[player],38).apply {
                        contentDescription="تغییر عکس "+match.names[player]
                        setOnClickListener { kit.dismissDialogs(); pickTablePicture(match,player) }
                    })
                    addView(kit.hgap(8))
                    addView(kit.weight(kit.text(match.names[player],TextStyle.BODY_BOLD)))
                    addView(kit.text(role,TextStyle.LABEL_BOLD,Royal.goldLight))
                },kit.spaced(4))
            }
            kit.dialog("ترتیب حکومت",kit.n(hokmDirection(match.names,ruler,rules)+"\n"+hokmLimit(rules)),
                panel,listOf(DialogAction("بستن"))).show()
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
        private val next=kit.button("ترتیب حاکم‌ها",ButtonKind.SECONDARY,RoyalIcon.CROWN,44) {
            if(flight==null)when {
                match.complete -> confirmFinal()
                ended -> change { match.nextDeal() }
                else -> showOrder()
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
            enable(next,true)
            val label=when { finished->"ثبت نهایی"; ended->"دور بعد"; else->"ترتیب حاکم‌ها" }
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
            animator.duration=if(transferring)3250L else if(abs(before.sum()-totals.sum())>1)870L else 630L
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
            // Reserve a separate band above the portrait for the entire crown, including its rim.
            val head=band+free*.485f
            val radius=min(28*d,free*.161f)
            val crownY=head-radius*1.68f-2*d
            val rackH=trayH*.59f
            val oldSeat=if(ceremony)fromRuler else seat
            val newSeat=if(ceremony)match.table.leader else seat
            val returning=if(ceremony)ease(segment(progress,.405f,.635f)) else 0f
            val arriving=if(ceremony)ease(segment(progress,.60f,.84f)) else 0f
            val shift=if(ceremony)ease(segment(progress,.455f,.77f)) else 0f
            val sideRadius=min(18*d,free*.104f)
            fun slotY(player:Int,center:Int)=band+free*(if(player%2==center%2).418f else if(player<2).297f else .545f)
            fun avatar(player:Int,x:Float,y:Float,r:Float,focus:Float) {
                val ring=Royal.mix(theme.borderLow,theme.accent,focus)
                c.drawCircle(x,y,r+1.4f*d,tint(ring))
                c.drawCircle(x,y,r,tint(theme.lapis))
                ink.portrait(c,match.avatars[player],x,y,1.92f*r)
            }
            for(team in 0..1) {
                val x=half+(2*team-1)*offset
                val color=if(seat%2==team)Royal.goldLight else Royal.ivory
                text(c,teamNames.getOrElse(team){"تیم "+if(team==0)"یک" else "دو"},x,band+free*.12f,if(compact)12f else 16f,trayW,color)
                text(c,bank[team].toString(),x,band+free*.849f,min(36f,free/d*.25f),trayW,color)
                text(c,"مجموع امتیاز",x,band+free*1.044f,if(compact)9f else 12f,trayW,Royal.muted,false)
                frame(c,x,mid,trayW,rackH,13f,tint(theme.flatLow))
                frame(c,x,mid,trayW,rackH,13f,stroke(if(seat%2==team)theme.accent else theme.borderLow,1f))
            }
            // Each identity is drawn exactly once, even while the two rulers trade places.
            for(player in 0..3) {
                val sideX=half+(2*(player%2)-1)*offset
                val sideY=slotY(player,oldSeat)*(1-shift)+slotY(player,newSeat)*shift
                val focus=when(player) {
                    oldSeat -> 1f-returning
                    newSeat -> arriving
                    else -> 0f
                }
                val startX=sideX+trayW*.5f-sideRadius-d*2
                val nameWidth=trayW-2*sideRadius-8*d
                val sideAlpha=1f-segment(focus,0f,.3f)
                if(sideAlpha>0) text(c,match.names[player],sideX-sideRadius-2*d,sideY,if(compact)10f else 12f,
                    nameWidth,Royal.alpha(Royal.ivory,sideAlpha))
                val arc=4*focus*(1-focus)
                avatar(player,startX+(half-startX)*focus,sideY+(head-sideY)*focus+arc*free*.16f,
                    sideRadius+(radius-sideRadius)*focus,focus)
                val centerAlpha=segment(focus,.72f,1f)
                if(centerAlpha>0f) {
                    text(c,"حاکم",half,band+free*.757f,if(compact)10f else 12f,centerW,Royal.alpha(Royal.goldLight,centerAlpha))
                    text(c,match.names[player],half,band+free*.952f,if(compact)12f else 16f,centerW,Royal.alpha(Royal.ivory,centerAlpha))
                }
            }
            if(!ceremony || progress<.19f)crown.draw(c,half,crownY,1.25f*radius)
            c.save()
            val zoom=.84f+.16f*entrance
            c.scale(zoom,zoom,half,mid)
            box.draw(c,half,mid,size,offset,trayW,trayH,if(moving)before else totals,totals,slide)
            c.restore()
            for(team in 0..1)if(bank[team]>=6) {
                val x=half+(2*team-1)*offset
                frame(c,x,mid,trayW-3*d,rackH-3*d,12f,tint(theme.flatLow))
                val pop=if(moving && before[team]!=totals[team])ease(segment(slide,.58f,1f)) else 1f
                text(c,bank[team].toString(),x,mid-rackH*.09f,min(58f,rackH/d*.51f)*(.66f+.34f*pop),trayW,Royal.goldLight)
                text(c,"دست",x,mid+rackH*.27f,if(compact)9f else 13f,trayW,Royal.muted)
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
            if(ceremony && progress>=.19f) transfer(c,crownY,radius)
        }

        private fun transfer(c:Canvas,dest:Float,r:Float) {
            val p=progress
            val grow=ease(segment(p,.19f,.32f))
            val crack=segment(p,.35f,.515f)
            val appear=ease(segment(p,.53f,.635f))
            val land=ease(segment(p,.82f,.995f))
            val size=min(half*.73f,trayH*.55f)
            val fade=grow*(1-land)
            val y=mid-size*.16f
            frame(c,half,mid,width-20*unit,trayH*1.02f,20f,tint(Royal.alpha(theme.surface,.975f*fade)))
            // Route the crown around the face. The two halves rotate apart at the seam.
            if(p<.515f) {
                val old=c.saveLayerAlpha(0f,0f,width.toFloat(),height.toFloat(),(255*(1-segment(crack,.62f,1f))).toInt())
                val pathX=half+sin(grow*PI).toFloat()*min(half*.5f,100*unit)
                crown.draw(c,pathX,dest+(y-dest)*grow*grow,r*1.25f+(size-r*1.25f)*grow,crack)
                c.restoreToCount(old)
                text(c,match.names[fromRuler]+" از حکومت افتاد",half,mid+size*.66f,
                    if(compact)15f else 18f,width*.86f,Royal.alpha(Royal.crimsonLight,grow*(1-segment(p,.46f,.515f))))
            }
            if(appear>0f) {
                text(c,match.names[match.table.leader]+" حاکم شد",half,mid+size*.66f,
                    if(compact)16f else 21f,width*.86f,Royal.alpha(Royal.title,appear*(1-land)))
                val pathX=half-sin(land*PI).toFloat()*min(half*.5f,100*unit)
                crown.draw(c,pathX,dest+(y-dest)*(1-land)*(1-land),(size*.74f*(1-land)+r*1.25f*land)*appear)
            }
        }
    }
}
