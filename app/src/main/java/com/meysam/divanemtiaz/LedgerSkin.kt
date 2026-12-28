package com.meysam.divanemtiaz

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import kotlin.math.roundToInt
import kotlin.math.max

internal fun ScoreDesign.mix(other:Int,weight:Float):Int {
    fun channel(offset:Int):Int = (((ground shr offset) and 255)*(1-weight)+((other shr offset) and 255)*weight).toInt()
    return Color.rgb(channel(16),channel(8),channel(0))
}

internal fun ScoreDesign.face(u:Float,fill:Int,edge:Int,radius:Float=11f)=GradientDrawable().apply {
    setColor(fill);setStroke(max(1,u.roundToInt()),edge)
    cornerRadius=u*when(this@face) {ScoreDesign.NEWS,ScoreDesign.PLAN->2f;ScoreDesign.TICKET->5f;else->radius}
}

internal val partyGames=linkedMapOf("panto" to "پانتومیم","spy" to "جاسوس","mafia" to "راوی مافیا")
internal val partyDesigns=listOf(ScoreDesign.PAPER,ScoreDesign.CHALK,ScoreDesign.SEAL,ScoreDesign.BLOOM,
    ScoreDesign.PLAN,ScoreDesign.POST,ScoreDesign.PALACE,ScoreDesign.LEATHER,ScoreDesign.STARS,ScoreDesign.NEON)
internal fun MainActivity.skin(key:String):ScoreDesign {
    GameType.values().firstOrNull { it.key==key }?.let { return design(it) }
    val chosen=scorePrefs.getString(key,null)
    if(key=="builder")return ScoreDesign.values().firstOrNull{it.key==chosen} ?: ScoreDesign.WOOD
    return partyDesigns.firstOrNull { it.key==chosen } ?: when(key) {
        "mafia"->ScoreDesign.LEATHER
        "spy"->ScoreDesign.PLAN
        else->ScoreDesign.PAPER
    }
}
