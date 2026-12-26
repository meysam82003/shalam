package com.meysam.divanemtiaz

/** Chronological order doubles as the physical index of each match in the drawer. */
internal data class HokmTally(val order:String="") {
    init {
        require(order.length<=13 && order.all { it=='0' || it=='1' })
        val beforeLast=order.dropLast(1)
        require(beforeLast.count { it=='0' }<7 && beforeLast.count { it=='1' }<7)
    }
    fun count(team:Int)=order.count { it-'0'==team }
    val remaining get()=13-order.length
    val winner:Int? get()=order.lastOrNull()?.let { it-'0' }?.takeIf { count(it)==7 }
    val shutout get()=winner!=null && order.length==7
    fun result(ruler:Int)=when {
        winner==null -> ""
        !shutout -> "برد عادی"
        ruler%2==winner -> "کوت"
        else -> "پرکوت"
    }
    fun add(team:Int):HokmTally {
        require(team in 0..1 && winner==null)
        return HokmTally(order+team)
    }
}
