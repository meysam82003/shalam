package com.meysam.divanemtiaz

import android.graphics.*
import kotlin.math.*

/** Pen centre-lines, not outlines of typeset glyphs. Each path is one continuous stroke. */
private object InkAlphabet {
    private fun path(x:Int,y:Int,f:Path.()->Unit)=Path().apply { moveTo(x.toFloat(),y.toFloat());f() }
    private fun Path.l(x:Int,y:Int)=lineTo(x.toFloat(),y.toFloat())
    private fun Path.q(a:Int,b:Int,x:Int,y:Int)=quadTo(a.toFloat(),b.toFloat(),x.toFloat(),y.toFloat())
    val plus=path(1,10){l(13,10);l(7,10);l(7,4);l(7,16)}
    val scratch=path(1,5){l(12,14);l(2,10);l(13,7);l(3,14);l(10,4);l(5,16);l(14,9)}
    val minus=path(1,10){q(7,9,13,10)}
    val miss=path(1,3){l(14,17);l(7,10);l(14,3);l(1,17)}
    val check=path(0,10){q(2,12,5,16);q(9,8,16,2)}
    val fa=listOf(
        path(6,7){l(10,11);l(7,14);l(4,10);l(6,7);l(7,11)},
        path(5,1){q(8,9,8,19)},
        path(1,2){q(6,7,5,19);l(5,7);q(13,8,12,1)},
        path(0,2){q(4,7,4,19);l(4,7);q(8,7,8,2);q(8,7,11,6);q(14,6,14,1)},
        path(2,3){q(6,10,5,19);l(5,8);q(9,8,13,7);q(4,4,10,1)},
        path(7,2){q(-2,10,1,16);q(3,21,7,16);q(13,21,14,14);q(13,8,7,2)},
        path(10,2){q(5,-1,2,6);q(1,11,13,8);q(9,13,1,19)},
        path(0,2){q(3,10,7,19);q(9,12,14,1)},
        path(0,19){q(4,11,7,2);q(10,11,14,19)},
        path(10,8){q(1,11,2,6);q(6,-3,10,4);l(13,19)}
    )
    val en=listOf(
        path(8,1){q(1,0,1,10);q(1,20,7,19);q(14,19,13,9);q(13,1,8,1)},
        path(3,6){l(8,1);l(8,19)},
        path(1,5){q(6,-2,11,3);q(15,8,1,19);l(14,19)},
        path(1,3){q(15,-3,12,5);q(11,9,6,9);q(15,9,13,15);q(10,22,1,17)},
        path(10,19){l(10,1);l(0,13);l(14,13)},
        path(13,2){l(3,2);l(2,10);q(14,5,13,14);q(12,21,1,18)},
        path(11,1){q(2,5,1,13);q(2,22,10,18);q(17,12,9,9);q(3,8,1,14)},
        path(0,2){l(13,2);q(6,12,4,19)},
        path(6,9){q(18,3,8,1);q(-5,3,8,10);q(18,18,8,19);q(-5,18,6,9)},
        path(12,7){q(10,0,6,1);q(-1,2,2,9);q(6,14,12,7);q(11,14,4,19)}
    )
}

internal class WrittenScore(value:Int?,persian:Boolean,checked:Boolean,missed:Boolean=false,signed:Boolean=true) {
    private val negative=value!=null && value<0
    private val strokes=buildList {
        if(value!=null) {
            if(value<0 || (signed && value!=0))add(if(negative)InkAlphabet.minus else InkAlphabet.plus)
            val alphabet=if(persian)InkAlphabet.fa else InkAlphabet.en
            abs(value.toLong()).toString().forEach { add(alphabet[it-'0']) }
        } else if(checked)add(if(missed)InkAlphabet.miss else InkAlphabet.check)
    }
    private val measures=strokes.map { PathMeasure(it,false) }
    private val wrong=PathMeasure(InkAlphabet.plus,false)
    private val cross=PathMeasure(InkAlphabet.scratch,false)
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style=Paint.Style.STROKE
        strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND
    }
    private val partial=Path()
    private val loc=FloatArray(2)
    val empty=strokes.isEmpty()
    val width=max(16f,strokes.size*17f-3f)

    fun start(x:Float,y:Float,scale:Float,pos:FloatArray) {
        (if(negative)wrong else measures.firstOrNull())?.getPosTan(0f,loc,null)
        pos[0]=x+scale*(loc[0]-width*.5f)
        pos[1]=y+scale*(loc[1]-10f)
    }
    private fun trace(c:Canvas,path:PathMeasure,amount:Float) {
        val n=amount.coerceIn(0f,1f)*path.length
        partial.rewind()
        if(n>0) {
            path.getSegment(0f,n,partial,true)
            c.drawPath(partial,ink)
        }
        path.getPosTan(n,loc,null)
    }
    fun draw(c:Canvas,x:Float,y:Float,k:Float,phase:Float,color:Int,positive:Int,chalk:Boolean,out:FloatArray) {
        val left=x-k*width*.5f
        val top=y-10*k
        c.save();c.translate(left,top);c.scale(k,k)
        ink.strokeWidth=if(chalk)2.9f else 2.45f
        if(negative && phase<.47f) {
            ink.color=positive
            ink.alpha=(255*((.47f-phase)/.1f).coerceIn(0f,1f)).toInt()
            trace(c,wrong,phase/.15f)
            if(phase>.21f) {
                ink.strokeWidth=1.65f
                ink.color=color
                ink.alpha=(255*((.47f-phase)/.1f).coerceIn(0f,1f)).toInt()
                trace(c,cross,(phase-.21f)/.17f)
            }
        } else {
            val begin=if(negative).47f else 0f
            val progress=((phase-begin)/(.88f-begin)).coerceIn(0f,1f)*strokes.size
            ink.color=color
            for(i in strokes.indices) {
                c.save();c.translate(i*17f,0f)
                val f=progress-i
                trace(c,measures[i],f/.86f)
                if(chalk) {
                    ink.strokeWidth=.8f;ink.alpha=138
                    c.translate(.3f,1.52f);c.drawPath(partial,ink)
                    ink.strokeWidth=2.9f;ink.alpha=255
                }
                loc[0]+=17f*i
                c.restore()
                if(f<1f) {
                    if(f>.86f && i+1<strokes.size) {
                        val t=(f-.86f)/.14f
                        measures[i+1].getPosTan(0f,out,null)
                        loc[0]+=(out[0]+17*(i+1)-loc[0])*t
                        loc[1]+=(out[1]-loc[1])*t-sin(t*PI).toFloat()*4
                    }
                    break
                }
            }
        }
        c.restore()
        out[0]=left+k*loc[0];out[1]=top+k*loc[1]
    }
}
