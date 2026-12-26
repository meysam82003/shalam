package com.meysam.divanemtiaz

import android.os.SystemClock

/** A monotonic, bounded presentation interval. Outcomes are committed before it starts. */
internal class PlayMotion(val duration:Int,private val start:Long=SystemClock.uptimeMillis()) {
    fun fraction(now:Long=SystemClock.uptimeMillis()) =
        if(duration<=0) 1f else ((now-start).toFloat()/duration).coerceIn(0f,1f)
    val running get()=fraction()<1f
    companion object {
        fun ease(t:Float)=1-(1-t)*(1-t)*(1-t)
    }
}
