package com.meysam.divanemtiaz

/** The same coordinates drive both input and animation. Only the player's gutter can bear off. */
internal class NardLayout(private val mirror:Boolean) {
    fun x(p:Int):Float {
        val col=if(p>12) p-13 else 12-p
        val x=54f+28*col+if(col>=6) 32 else 0
        return if(mirror) 448-x else x
    }
    fun tray(side:Int)=if((side==1)!=mirror) 428f else 20f
    fun point(px:Float,y:Float,s:Int):Int {
        if(px !in 0f..448f || y !in 0f..316f) return -1
        val x=if(mirror) 448-px else px
        if(x<40 || x>=408) return if((x>=408)==(s==1)) 0 else -1
        if(x>=208f && x<240f) return if((y>158)==(s==1)) 25 else -1
        if(y in 132f..184f) return -1
        val col=((x-40-(if(x>=240) 32 else 0))/28).toInt()
        return if(y<158) col+13 else 12-col
    }
}

/** Table units, independent of the screen and of the dice used by the game. */
internal object NardThrow {
    fun height(t:Float):Float {
        fun arc(start:Float,end:Float):Float {
            val x=(t-start)/(end-start)
            return 4*x*(1-x)
        }
        return when {
            t<.4f -> arc(0f,.4f)
            t<.67f -> .45f*arc(.4f,.67f)
            t<.85f -> .19f*arc(.67f,.85f)
            t<.96f -> .07f*arc(.85f,.96f)
            else -> 0f
        }
    }
    fun radius(t:Float):Float {
        if(t<.4f) {
            val u=t/.4f
            return 57f-39f*u*(1.24f-.24f*u)
        }
        val q=(t-.4f)/.6f
        return 18f+q*(2-q)+42*q*(1-q)*(1-q)
    }
}
