package com.meysam.divanemtiaz

import android.view.View
import android.view.ViewGroup
import kotlin.math.roundToInt

/** Keep the entire board in one viewport. Reflow first, then fit short screens
 * uniformly so Android also applies the inverse transform to touch events. */
internal class CourtViewport(private val board:View):ViewGroup(board.context) {
    // Keep the upper seats visible above the centred bidding controls.
    var pinTableTop=false
    init { addView(board) }
    override fun onMeasure(w:Int,h:Int) {
        val width=MeasureSpec.getSize(w)
        val height=MeasureSpec.getSize(h)
        fun measureBoard(available:Int) {
            board.measure(MeasureSpec.makeMeasureSpec(available,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED))
        }
        measureBoard(width)
        if (height>0 && board.measuredHeight>height) {
            val wider=(width.toFloat()*board.measuredHeight/height).roundToInt()
            measureBoard(wider.coerceAtMost(width*2))
        }
        val fit=minOf(1f,width.toFloat()/board.measuredWidth.coerceAtLeast(1),
            height.toFloat()/board.measuredHeight.coerceAtLeast(1))
        board.pivotX=0f
        board.pivotY=0f
        board.scaleX=fit
        board.scaleY=fit
        setMeasuredDimension(width,height)
    }
    override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
        val x=((width-board.measuredWidth*board.scaleX)/2).roundToInt()
        val y=if(pinTableTop && height>=width) 0 else ((height-board.measuredHeight*board.scaleY)/2).roundToInt()
        board.layout(x,y,x+board.measuredWidth,y+board.measuredHeight)
    }
}

internal fun View.boardScale():Float {
    var v:View?=this
    var scale=1f
    while(v!=null) {
        scale*=v.scaleX
        v=v.parent as? View
    }
    return scale
}
