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

internal fun hokmWinName(ruler:Int,team:Int,sweep:Boolean)=when {
    !sweep -> "برد عادی"
    ruler%2==team -> "کوت"
    else -> "پرکوت"
}

// The sixth point is a numeral. No rack ever holds a sixth match.
internal fun rackSize(points:Int)=if(points in 1..5)points else 0

internal fun hokmDirection(names:List<String>,seat:Int,rules:TableRules):String {
    val way=if(rules.step==1)"پادساعتگرد، نفر سمت راست" else "ساعتگرد، نفر سمت چپ"
    return "با برد تیم حاکم، ${names[seat]} حاکم می‌ماند. با باخت او، ${names[rules.nextHokmRuler(seat)]} حاکم می‌شود ($way)."
}
internal fun hokmLimit(rules:TableRules)=if(rules.exactHokm)
    "فقط رسیدن به ${rules.hokmTarget} برد است. عبور از آن باخت است."
else "اولین تیمی که به ${rules.hokmTarget} یا بیشتر برسد برنده است."

// Menfi numbers teammates 0/1 and 2/3. Hokm keeps them at 0/2 and 1/3.
// This permutation is its own inverse. Never reorder names in a league fixture.
internal fun hokmIndex(i:Int)=when(i){1->2;2->1;else->i}
internal fun TableRules.rulerPlan(first:Int)=MenfiDeal.fromSeats(hokmSeats.map(::hokmIndex),hokmIndex(first),
    if(step==1)MenfiDirection.COUNTERCLOCKWISE else MenfiDirection.CLOCKWISE)
internal fun TableRules.applyPlan(plan:MenfiDeal)=copy(hokmSeats=plan.seats.map(::hokmIndex),
    step=if(plan.direction==MenfiDirection.COUNTERCLOCKWISE)1 else -1)
internal fun TableRules.rulers(first:Int)=rulerPlan(first).order.map(::hokmIndex)
