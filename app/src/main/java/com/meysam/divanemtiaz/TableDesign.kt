package com.meysam.divanemtiaz

/** The selected art changes neither the deck IDs nor the legal move order in the engine. */
enum class DeckArt(val title: String, val premium: Boolean) {
    QAJAR("قاجاری", false), CLASSIC("کلاسیک", false), ROYAL("سلطنتی", true), MODERN("مدرن", true);

    fun available(pro: Boolean) = !premium || pro
    companion object {
        fun resolve(saved: String?, pro: Boolean) = values().firstOrNull { it.name == saved && it.available(pro) } ?: QAJAR
    }
}

object TableDesign {
    private val ranks = listOf("دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نه", "ده", "سرباز", "بی‌بی", "شاه", "آس")
    val suits = listOf("پیک", "دل", "خشت", "گشنیز")
    private val faces = listOf(listOf(4,1,2), listOf(19,3,8), listOf(21,5,10), listOf(13,7,6))
    fun portrait(id: Int): Int? = if(id>=52) null else faces[id / 13].getOrNull(id % 13 - 9)?.let { 10000 + it }
    fun spoken(id: Int) = if(id==53) "جوکر قرمز" else if(id==52) "جوکر مشکی" else ranks[id % 13] + " " + suits[id / 13]

    // Seat order is anchored to the viewer, regardless of play direction. A bot never becomes the viewer.
    fun viewer(bots: List<Boolean>, turn: Int, previous: Int): Int {
        require(bots.size == 4 && turn in bots.indices && bots.any { !it })
        return when {
            !bots[turn] -> turn
            previous in bots.indices && !bots[previous] -> previous
            else -> bots.indexOf(false)
        }
    }
    fun position(viewer: Int, seat: Int) = (seat - viewer + 4) % 4
    fun ordered(hand: List<Int>, byRank: Boolean) =
        if (byRank) hand.sortedBy { if(it>=52) it else it % 13 * 4 + it / 13 } else hand.sorted()

    /** Physical left is index zero on the fan, even on an RTL device. */
    fun tableOrder(hand:List<Int>,trump:Int,byRank:Boolean,manual:List<Int> = emptyList()):List<Int> {
        val suits=listOf(0,1,3,2)
        val present=hand.map { Tricks.suit(it,trump) }.distinct()
        val remaining=suits.filter { it in present }.toMutableList()
        val lanes=mutableListOf<Int>()
        fun red(suit:Int)=suit in 1..2
        while(remaining.isNotEmpty()) {
            val last=lanes.lastOrNull()
            val next=when {
                last!=null -> remaining.firstOrNull { red(it)!=red(last) }
                trump in remaining -> trump
                remaining.count { red(it) }*2>remaining.size -> remaining.first { red(it) }
                else -> remaining.firstOrNull { !red(it) }
            } ?: remaining.first()
            lanes.add(next)
            remaining.remove(next)
        }
        fun lane(id:Int)=lanes.indexOf(Tricks.suit(id,trump))
        fun rank(id:Int)=if(id>=52) id else id%13
        val sorted=hand.sortedWith(compareBy<Int>({ lane(it) },{ if(byRank) -rank(it) else rank(it) }))
        val kept=manual.filter { it in hand }.distinct()
        val cards=if(kept.isEmpty()) sorted else kept+sorted.filterNot { it in kept }
        return pinTrump(cards,trump)
    }

    private fun pinTrump(ids:List<Int>,trump:Int):List<Int> {
        if(trump !in 0..3) return ids
        val (left,right)=ids.partition { Tricks.suit(it,trump)==trump }
        return left+right
    }
    fun relocate(ids:List<Int>,selection:List<Int>,index:Int,trump:Int):List<Int> {
        require(selection.isNotEmpty() && selection.all { it in ids } &&
            selection.map { Tricks.suit(it,trump) }.distinct().size==1)
        val (moved,rest)=ids.partition { it in selection }
        val destination=index.coerceIn(0,rest.size)
        return pinTrump(rest.take(destination)+moved+rest.drop(destination),trump)
    }

    // Locations in the 100 × 144 card, avoiding both corner indices.
    fun pips(value: Int): List<Pair<Int, Int>> {
        require(value in 2..10)
        val rows = when (value) {
            2,3 -> listOf(28,116)
            4,5 -> listOf(35,109)
            6,7,8 -> listOf(34,72,110)
            else -> listOf(30,58,86,114)
        }
        val result = mutableListOf<Pair<Int,Int>>()
        for (y in rows) if (value < 4) result.add(50 to y) else {
            result.add(37 to y)
            result.add(63 to y)
        }
        when (value) {
            3,5,9 -> result.add(50 to 72)
            7 -> result.add(50 to 53)
            8 -> { result.add(50 to 53); result.add(50 to 91) }
            10 -> { result.add(50 to 44); result.add(50 to 100) }
        }
        return result
    }
}
