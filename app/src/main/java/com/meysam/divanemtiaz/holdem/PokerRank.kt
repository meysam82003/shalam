package com.meysam.divanemtiaz.holdem

internal enum class PokerCategory { HIGH, PAIR, TWO_PAIR, TRIPS, STRAIGHT, FLUSH, FULL_HOUSE, QUADS, STRAIGHT_FLUSH }

internal data class PokerRank(val score: Int) : Comparable<PokerRank> {
    val category get() = PokerCategory.entries[score / 759375]
    override fun compareTo(other: PokerRank) = score.compareTo(other.score)

    companion object {
        fun rank(card: Int) = card % 13 + 2
        fun best(cards: List<Int>): PokerRank {
            require(cards.size in 5..7 && cards.toSet().size == cards.size && cards.all { it in 0..51 })
            var best = PokerRank(0)
            for (a in 0 until cards.size - 4)
                for (b in a + 1 until cards.size - 3)
                    for (c in b + 1 until cards.size - 2)
                        for (d in c + 1 until cards.size - 1)
                            for (e in d + 1 until cards.size) {
                                best = maxOf(best, five(listOf(cards[a], cards[b], cards[c], cards[d], cards[e])))
                            }
            return best
        }

        private fun five(cards: List<Int>): PokerRank {
            val ranks = cards.map(::rank).sortedDescending()
            val groups = ranks.groupingBy { it }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenByDescending { it.key })
            val byGroup = groups.map { it.key }
            val flush = cards.all { it / 13 == cards.first() / 13 }
            val high = when {
                ranks == listOf(14, 5, 4, 3, 2) -> 5
                ranks.zipWithNext().all { (a, b) -> a - b == 1 } -> ranks.first()
                else -> 0
            }
            return when {
                flush && high > 0 -> score(PokerCategory.STRAIGHT_FLUSH, listOf(high))
                groups[0].value == 4 -> score(PokerCategory.QUADS, byGroup)
                groups[0].value == 3 && groups[1].value == 2 -> score(PokerCategory.FULL_HOUSE, byGroup)
                flush -> score(PokerCategory.FLUSH, ranks)
                high > 0 -> score(PokerCategory.STRAIGHT, listOf(high))
                groups[0].value == 3 -> score(PokerCategory.TRIPS, byGroup)
                groups[0].value == 2 && groups[1].value == 2 -> score(PokerCategory.TWO_PAIR, byGroup)
                groups[0].value == 2 -> score(PokerCategory.PAIR, byGroup)
                else -> score(PokerCategory.HIGH, ranks)
            }
        }

        private fun score(category: PokerCategory, keys: List<Int>): PokerRank =
            PokerRank((0..4).fold(category.ordinal) { total, index -> total * 15 + keys.getOrElse(index) { 0 } })
    }
}
