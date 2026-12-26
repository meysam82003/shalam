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
        kit.confirm("پایان بازی","با ثبت نهایی، نتیجه ذخیره می‌شود و دیگر نمی‌توان کبریت آخر را برگرداند.","ثبت نهایی") {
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
        private val cream=0xfffff6dc.toInt()
        private val gold=0xfff5cc84.toInt()
        private val ice=0xffa6dbe2.toInt()
        private val muted=0xffb3cabf.toInt()
        private val accent=intArrayOf(gold,ice)
        private val back=kit.iconButton(RoyalIcon.BACK,"بازگشت",ButtonKind.SECONDARY,42) { host.onBackPressedCompat() }
        private val history=kit.iconButton(RoyalIcon.HISTORY,"مرور دورها",ButtonKind.SECONDARY,42) {
            if(match.ledger().isNotEmpty()) host.push(CourtReviewScreen(host,match.review()))
        }
        private val logo=GameLogoView(host,"hokm")
        private val action=List(2) { side->
            kit.button("یک دست  +",if(side==0)ButtonKind.PRIMARY else ButtonKind.SUCCESS,height=42) {
                if(!ended)change { match.recordTrick(side) }
            }.apply {
                contentDescription="یک دست برای تیم "+kit.n(side+1)
                tag="trick-$side"
                setPadding(0,0,0,0)
                (getChildAt(0) as TextView).apply {
                    maxLines=1
                    textSize=kit.textSize(14f)
                    includeFontPadding=false
                }
            }
        }
        private val undo=kit.button("بازگردانی",ButtonKind.SECONDARY,RoyalIcon.UNDO,44) {
            if(match.canUndoTrick)change { match.undoTrick() }
        }.apply { tag="undo-trick" }
        private val next=kit.button("دور بعد",ButtonKind.SECONDARY,RoyalIcon.NEXT,44) {
            if(flight==null && ended) {
                if(match.complete)confirmFinal() else change { match.nextDeal() }
            }
        }.apply { tag="next-deal" }
        private val ended get()=match.table.view(0).phase==Phase.END
        private var flight:ValueAnimator?=null
        private var progress=1f
        private var before=match.tally
        private var fromRound=match.round
        private var fromRuler=match.table.leader
        private var fromTotals=match.totals
        private var totals=fromTotals
        private var done=ended
        private var finished=match.complete
        private var winner=if(done)match.ledger().last().indexOfFirst { it>0 } else -1
        private var points=if(done)match.ledger().last()[winner] else 0
        private var unit=1f
        private var half=0f
        private var mid=0f
        private var band=0f
        private var offset=0f
        private var trayW=0f
        private var trayH=0f
        private var buttonY=0f
        private var surface:Shader?=null
        private var compact=false

        init {
            setWillNotDraw(false)
            // Logical teams never swap sides under an RTL system locale.
            layoutDirection=LAYOUT_DIRECTION_LTR
            listOf(back,history,logo,action[0],action[1],undo,next).forEach {
                it.layoutDirection=LAYOUT_DIRECTION_RTL
                addView(it)
            }
            update()
        }
        private fun update() {
            done=ended
            finished=match.complete
            totals=match.totals
            val row=if(done)match.ledger().last() else null
            winner=row?.indexOfFirst { it>0 } ?: -1
            points=row?.getOrNull(winner) ?: 0
            fun enable(v:View,enabled:Boolean) {
                v.isEnabled=enabled
                v.alpha=if(enabled)1f else .42f
            }
            action.forEach { enable(it,!done) }
            enable(undo,match.canUndoTrick)
            enable(history,match.ledger().isNotEmpty())
            enable(next,done)
            val label=if(finished)"ثبت نهایی" else "دور بعد"
            (next.getChildAt(next.childCount-1) as TextView).text=label
            next.contentDescription=label
            contentDescription=kit.n("حاکم "+match.names[match.table.leader]+"، "+(0..1).joinToString("، ") {
                match.team(it)+"، "+totals[it]+" امتیاز، "+match.tally.count(it)+" دست"
            }+"، "+match.tally.remaining+" کبریت، "+match.tally.result(match.table.leader))
            invalidate()
        }
        private fun change(applyMove:()->Unit) {
            if(flight!=null || host.current!==this@HokmRefereeScreen)return
            before=match.tally
            fromRuler=match.table.leader
            fromRound=match.round
            fromTotals=totals
            applyMove()
            store.save(match,confirmEnd=false)
            val count=abs(before.order.length-match.tally.order.length)
            if(!settings.general.animations || count==0) {
                progress=1f
                update()
                return
            }
            progress=0f
            val animator=ValueAnimator.ofFloat(0f,1f)
            flight=animator
            animator.duration=if(count>1)1150L else 550L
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
            band=min(70f*d,h*.139f)
            val innerH=h-2*band
            offset=w*.324f
            trayW=min(w*.276f,174f*d)
            trayH=min(innerH*(if(compact).413f else .447f),316f*d)
            buttonY=h-band-min(43f*d,innerH*.107f)
            fun size(v:View,x:Float,y:Float) {
                v.measure(MeasureSpec.makeMeasureSpec(x.roundToInt(),MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(y.roundToInt(),MeasureSpec.EXACTLY))
            }
            val icon=min(42f*d,band*.82f)
            size(back,icon,icon);size(history,icon,icon)
            size(logo,icon*.70f,icon*.934f)
            action.forEach { size(it,trayW,min(49*d,innerH*.16f)) }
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
            place(history,edge,band/2)
            place(logo,half+80*d,band/2)
            place(action[0],half-offset,buttonY); place(action[1],half+offset,buttonY)
            place(undo,half-undo.measuredWidth/2-5*d,height-band/2)
            place(next,half+next.measuredWidth/2+5*d,height-band/2)
            surface=RadialGradient(half,mid,max(half,mid)*1.13f,0xff235748.toInt(),0xff0b2d26.toInt(),Shader.TileMode.CLAMP)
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

        override fun onDraw(c:Canvas) {
            val d=unit
            val area=height-band*2
            val widthF=width.toFloat()
            val old=progress<1f
            val state=if(old)before else match.tally
            val ruler=if(old)fromRuler else match.table.leader
            val round=if(old)fromRound else match.round
            val bank=if(old)fromTotals else totals
            val boxWidth=min(widthF*.264f,trayH*.465f)
            val top=mid-trayH*.5f
            val bottom=mid+trayH*.5f
            c.drawColor(0xff0a211d.toInt())
            text(c,"دیوان امتیاز",half-9*d,band*.351f,17f,138*d,cream)
            text(c,"حکم  •  داوری و ثبت امتیاز",half-9*d,band*.72f,11.5f,151*d,muted,false)
            frame(c,half,mid,widthF-12*d,area,23f,tint(0xff071c17.toInt()))
            frame(c,half,mid,widthF-12*d,area,23f,stroke(0x77988254,1f))
            frame(c,half,mid,widthF-22*d,area-10*d,19f,tint(Color.WHITE).apply { shader=surface })
            frame(c,half,mid,widthF-22*d,area-10*d,19f,stroke(0x50cbbb85,.85f))
            val head=top-band
            val showFaces=head>114*d
            for(team in 0..1) {
                val x=half+if(team==0)-offset else offset
                val color=accent[team]
                val win=winner==team
                val title="تیم "+if(team==0)"یک" else "دو"
                val nameTop=band+head*(if(showFaces).36f else .237f)
                if(showFaces) {
                    val radius=min(18*d,head*.118f)
                    for(i in 0..1) {
                        val seat=team+2*i
                        val x1=x+(2*i-1)*radius*1.14f
                        val y1=band+head*.176f
                        c.drawCircle(x1,y1,radius+1.6f*d,tint(if(seat==ruler)gold else 0x80618e83.toInt()))
                        c.drawCircle(x1,y1,radius,tint(0xff092823.toInt()))
                        ink.portrait(c,match.avatars[seat],x1,y1,1.9f*radius)
                    }
                }
                text(c,title,x,nameTop,if(compact)12f else 16f,trayW,color)
                if(head>102*d)text(c,match.team(team),x,band+head*(if(showFaces).49f else .39f),11f,trayW,muted,false)
                val numY=band+head*(if(showFaces).695f else if(head>102*d).60f else .54f)
                text(c,bank[team].toString(),x,numY,min(39f,head/d*.263f),trayW,if(win)color else cream)
                text(c,"مجموع امتیاز",x,band+head*(if(showFaces).882f else .828f),if(compact)10f else 11.5f,trayW,muted,false)
                frame(c,x,mid,trayW,trayH,15f,tint(if(win)0x3c937032 else 0x4d061e19))
                frame(c,x,mid,trayW,trayH,15f,stroke(if(win)color else 0x36d2e7cb,if(win)1.4f else .9f))
                val labelY=bottom+(buttonY-action[team].height/2-bottom)*.47f
                text(c,"${state.count(team)} از ۷ دست",x,labelY,if(compact)11f else 14f,trayW,color)
            }
            val centerW=widthF*.294f
            frame(c,half,band+head*.233f,centerW*.88f,min(31*d,head*.315f),14f,tint(0x66082620))
            text(c,"دور $round",half,band+head*.233f,if(compact)11f else 14f,centerW*.83f,gold)
            text(c,"حاکم",half,band+head*.56f,if(compact)10f else 12f,centerW,gold)
            text(c,match.names[ruler],half,band+head*.806f,if(compact)12f else 14.5f,centerW,cream)
            box.draw(c,half,mid,boxWidth,offset,trayW,trayH,
                if(old)before.order else state.order,match.tally.order,progress)
            val free=height-band-bottom
            if(done) {
                val result=state.result(ruler).ifEmpty { "نتیجهٔ دور" }
                val shade=when(result) { "کوت"->gold; "پرکوت"->0xffff9a7a.toInt(); else->0xff88ead0.toInt() }
                text(c,result,half,bottom+free*.21f,if(compact)13f else 18f,centerW,shade)
                text(c,"تیم ${winner+1}  •  $points امتیاز",half,bottom+free*.414f,12f,centerW,cream)
                text(c,if(finished)"پایان بازی" else "پایان دور",half,buttonY,12f,centerW,shade)
            } else {
                val countY=bottom+free*.218f
                text(c,state.remaining.toString(),half,countY,if(compact)17f else 23f,centerW,cream)
                text(c,"کبریت مانده",half,bottom+free*.424f,if(compact)10f else 11.5f,centerW,muted,false)
                text(c,"هدف  ${match.rules.hokmTarget}",half,buttonY,12f,centerW,gold)
            }
        }
    }
}
