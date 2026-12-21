package com.meysam.divanemtiaz

import android.content.Context
import android.view.View
import android.view.ViewGroup
import kotlin.math.roundToInt

/** Each card keeps its distinct deck ID and its own drag and accessibility handlers. */
internal class SeatFan(context:Context,private val ids:List<Int>,private val raised:Int?,
                       private val large:Boolean,card:(Int)->View):ViewGroup(context) {
    private lateinit var fan:FanLayout
    init {
        clipChildren=false
        ids.forEach { addView(card(it)) }
    }
    override fun onMeasure(widthSpec:Int,heightSpec:Int) {
        val width=MeasureSpec.getSize(widthSpec)
        val d=resources.displayMetrics.density
        fan=FanLayout(width.toFloat(),d,ids,raised,true,(if(large)152f else 114f)*d)
        fun exact(x:Float)=MeasureSpec.makeMeasureSpec(x.roundToInt(),MeasureSpec.EXACTLY)
        fan.cards.forEachIndexed { i,p->getChildAt(i).measure(exact(p.w),exact(p.w*1.6f)) }
        setMeasuredDimension(width,fan.height)
    }
    override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
        fan.cards.forEachIndexed { i,p->
            val child=getChildAt(i)
            val x=(p.x-child.measuredWidth/2f).roundToInt()
            val y=(p.y-child.measuredHeight/2f).roundToInt()
            child.layout(x,y,x+child.measuredWidth,y+child.measuredHeight)
            child.rotation=p.degrees
        }
    }
}
