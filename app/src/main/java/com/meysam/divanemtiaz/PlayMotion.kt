package com.meysam.divanemtiaz

import android.os.SystemClock
import kotlin.math.*

/** A monotonic, bounded presentation interval. Outcomes are committed before it starts. */
internal class PlayMotion(val duration:Int,private val start:Long=SystemClock.uptimeMillis()) {
    fun fraction(now:Long=SystemClock.uptimeMillis()) =
        if(duration<=0) 1f else ((now-start).toFloat()/duration).coerceIn(0f,1f)
    val running get()=fraction()<1f
    companion object {
        fun ease(t:Float)=1-(1-t)*(1-t)*(1-t)
        fun rotation(count:Int,from:Int,to:Int,t:Float):Float {
            require(count in 2..16 && from in 0 until count && to in 0 until count)
            val step=360f/count
            return -from*step + (1080f+(from-to)*step)*ease(t)
        }
    }
}

internal object Die {
    // A single orientation for all rolls. Opposite sides always add up to seven.
    data class V(val x:Float,val y:Float,val z:Float) {
        operator fun times(k:Float)=V(x*k,y*k,z*k)
        operator fun plus(v:V)=V(x+v.x,y+v.y,z+v.z)
    }
    private val x=V(1f,0f,0f)
    private val y=V(0f,1f,0f)
    private val z=V(0f,0f,1f)
    val normals=listOf(z,x,y,y*-1f,x*-1f,z*-1f)
    private val patterns=listOf("4","08","048","0268","02468","023568")
    val dots=patterns.map { indices -> indices.map { val i=it-'0'; (i%3-1)*.52f to (i/3-1)*.52f } }
    class Pose(result:Int,phase:Float,sign:Float) {
        private val spin=1-PlayMotion.ease(phase)
        private val a=(when(result){3->1;4-> -1;6->2;else->0}*.5+spin*4)*PI+.19
        private val b=(when(result){2-> -1;5->1;else->0}*.5+spin*2)*PI-sign*.19
        private val ca=cos(a).toFloat()
        private val sa=sin(a).toFloat()
        private val cb=cos(b).toFloat()
        private val sb=sin(b).toFloat()
        fun rotate(p:V):V {
            val depth=p.y*sa+p.z*ca
            return V(p.x*cb+depth*sb,p.y*ca-p.z*sa,depth*cb-p.x*sb)
        }
        fun basis(i:Int):List<V> = listOf(rotate(normals[i]),rotate(if(i==1||i==4) z else x),
            rotate(if(i==2||i==3) z else y))
    }
}
