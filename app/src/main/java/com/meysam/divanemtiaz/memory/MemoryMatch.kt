package com.meysam.divanemtiaz.memory

import kotlin.random.Random

internal class MemoryMatch private constructor(
    private val deck: List<Int>, val scores: List<Int>, val turn: Int, val moves: Int,
    val matched: Set<Int>, val first: Int?, val second: Int?, private val seen: List<Int>
) {
    val size get() = deck.size
    val pairs get() = size / 2
    val finished get() = matched.size == size
    val showingPair get() = second != null
    val winners: List<Int> get() = if (!finished) emptyList() else scores.indices.filter { scores[it] == scores.max() }

    fun visible(card: Int): Int? = deck[card].takeIf { card in matched || card == first || card == second }
    fun canFlip(card: Int) = !finished && !showingPair && card in deck.indices && card !in matched && card != first

    fun flip(card: Int): MemoryMatch {
        require(canFlip(card))
        val learned = seen.filterNot { it == card } + card
        return if (first == null) MemoryMatch(deck, scores, turn, moves, matched, card, null, learned)
        else MemoryMatch(deck, scores, turn, moves + 1, matched, first, card, learned)
    }

    fun resolve(): MemoryMatch {
        val left = requireNotNull(first)
        val right = requireNotNull(second)
        if (deck[left] != deck[right]) {
            return MemoryMatch(deck, scores, (turn + 1) % scores.size, moves, matched, null, null, seen)
        }
        val found = matched + left + right
        val nextScores = scores.mapIndexed { seat, score -> if (seat == turn) score + 1 else score }
        return MemoryMatch(deck, nextScores, turn, moves, found, null, null, seen.filterNot { it in found })
    }

    /** The bot sees a limited list of recently revealed cards, never the private deck. */
    fun observe(capacity: Int): MemoryObservation {
        require(capacity >= 0 && !showingPair && !finished)
        val remembered = seen.takeLast(capacity).associateWith { deck[it] }
        return MemoryObservation(deck.indices.filter(::canFlip), remembered, first?.let { deck[it] })
    }

    fun encode(): String = listOf(
        "memory-v1", deck.joinToString(","), scores.joinToString(","), turn, moves,
        matched.sorted().joinToString(","), first ?: "", second ?: "", seen.joinToString(",")
    ).joinToString("|")

    companion object {
        val sizes = listOf(12, 16, 20)

        fun new(size: Int, players: Int, random: Random = Random.Default): MemoryMatch {
            require(size in sizes && players in 1..4)
            val deck = ((0 until size / 2).toList() + (0 until size / 2)).shuffled(random)
            return MemoryMatch(deck, List(players) { 0 }, 0, 0, emptySet(), null, null, emptyList())
        }

        fun decode(raw: String): MemoryMatch {
            require(raw.length <= 280)
            val fields = raw.split('|', limit = 9)
            require(fields.size == 9 && fields[0] == "memory-v1")
            val deck = ints(fields[1])
            val scores = ints(fields[2])
            val turn = fields[3].toInt()
            val moves = fields[4].toInt()
            val found = ints(fields[5]).toSet()
            val first = fields[6].takeIf(String::isNotEmpty)?.toInt()
            val second = fields[7].takeIf(String::isNotEmpty)?.toInt()
            val seen = ints(fields[8])
            require(deck.size in sizes && deck.groupingBy { it }.eachCount() == (0 until deck.size / 2).associateWith { 2 })
            require(scores.size in 1..4 && turn in scores.indices && scores.all { it in 0..deck.size / 2 })
            require(found.all { it in deck.indices } && found.size % 2 == 0 && scores.sum() * 2 == found.size)
            require(found.groupBy { deck[it] }.values.all { it.size == 2 })
            require(moves >= scores.sum() + (if (second != null) 1 else 0))
            require(first == null || (first in deck.indices && first !in found && first in seen))
            require(second == null || (first != null && first != second && second in deck.indices && second !in found && second in seen))
            require(seen.size == seen.toSet().size && seen.all { it in deck.indices && it !in found })
            val match = MemoryMatch(deck, scores, turn, moves, found, first, second, seen)
            require(match.encode() == raw)
            return match
        }

        private fun ints(raw: String): List<Int> = if (raw.isEmpty()) emptyList() else raw.split(',').map(String::toInt)
    }
}

internal enum class MemoryLevel(val title: String, val capacity: Int) { EASY("آسان", 3), STANDARD("معمولی", 8), HARD("حرفه‌ای", 14) }
internal data class MemoryObservation(val available: List<Int>, val remembered: Map<Int, Int>, val openFace: Int?)

internal object MemoryBot {
    fun choose(observation: MemoryObservation, random: Random = Random.Default): Int {
        val candidates = observation.available
        require(candidates.isNotEmpty())
        val known = observation.remembered.filterKeys { it in candidates }
        val face = observation.openFace
        if (face != null) known.entries.firstOrNull { it.value == face }?.let { return it.key }
        else known.keys.groupBy { known.getValue(it) }.values.firstOrNull { it.size >= 2 }?.let { return it.first() }
        return candidates.filterNot { it in known }.ifEmpty { candidates }.random(random)
    }
}

internal data class MemoryResult(val elapsedMs: Long, val moves: Int) : Comparable<MemoryResult> {
    init { require(elapsedMs >= 0 && moves >= 0) }
    override fun compareTo(other: MemoryResult): Int = compareValuesBy(this, other, MemoryResult::elapsedMs, MemoryResult::moves)
}
