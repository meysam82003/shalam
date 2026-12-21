package com.meysam.divanemtiaz

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Platform-neutral table geometry only, not a final visual design. The renderer can choose
 * its own dimensions, artwork, responsive card sizing, touch gestures and animation. */
internal object DoloTableLayout {
    data class Point(val x:Double,val y:Double)
    data class Seat(val id:Int,val relative:Int,val seat:Point,val tableCard:Point,val active:Boolean)
    fun height(players:Int)=if(players>6)320f else 265f
    fun faceWidth(players:Int)=when{players>6->27f;players>=5->27f;else->34f}
    fun around(viewer:Int,players:Int,active:List<Int>):List<Seat>{
        require(players in 3..12&&viewer in 0 until players&&active.isNotEmpty()&&active.distinct().size==active.size&&active.all{it in 0 until players})
        fun point(relative:Int,r:Double):Point{
            val angle=2*PI*relative/players
            return Point(.5+r*sin(angle),.5+r*cos(angle))
        }
        return (0 until players).map{relative->val id=(viewer+relative)%players
            Seat(id,relative,point(relative,.4),point(relative,if(players<=6).15 else .20),id in active)}
    }
}
