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
