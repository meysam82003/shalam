package com.meysam.divanemtiaz.dots

import kotlin.random.Random

internal enum class DotsLevel(val title: String, val budgetMs: Long) {
    EASY("آسان", 20), STANDARD("معمولی", 80), HARD("حرفه‌ای", 150)
}

internal object DotsBot {
    fun choose(match: DotsMatch, level: DotsLevel, random: Random = Random.Default, stopped: () -> Boolean = { false }): Int {
        val edges = ordered(match)
        val fallback = edges.first()
        if (stopped() || edges.size == 1) return fallback
        if (level == DotsLevel.EASY) return if (random.nextInt(5) == 0) edges.random(random) else fallback
        val deadline = System.nanoTime() + level.budgetMs * 1_000_000L
        var nodes = 0
        fun search(position: DotsMatch, depth: Int, low: Int, high: Int): Int {
            if (++nodes > 6_000 || stopped() || System.nanoTime() >= deadline) throw SearchEnd()
            val ownLead = (position.firstScore - position.secondScore) * if (position.turn == 1) 1 else -1
            if (position.result != null) return ownLead * 100
            if (depth == 0) return ownLead * 100 + position.board.sides.indices.count { position.boxSides(it) == 3 } * 12
            var alpha = low
            for (edge in ordered(position)) {
                val next = position.play(edge)
                val value = if (next.turn == position.turn) search(next, depth - 1, alpha, high)
                else -search(next, depth - 1, -high, -alpha)
                if (value >= high) return value
                alpha = maxOf(alpha, value)
            }
            return alpha
        }
        var best = fallback
        for (depth in 1..if (level == DotsLevel.HARD) 6 else 3) {
            var current = best
            var value = -4_000
            try {
                val candidates = listOf(best) + edges.filterNot { it == best }
                for (edge in candidates) {
                    val next = match.play(edge)
                    val score = if (next.turn == match.turn) search(next, depth - 1, value, 4_000)
                    else -search(next, depth - 1, -4_000, -value)
                    if (score > value) { current = edge; value = score }
                }
            } catch (_: SearchEnd) {
                break
            }
            best = current
        }
        return best
    }

    private fun ordered(match: DotsMatch): List<Int> = match.legalMoves().map { edge ->
        val score = match.board.neighbors[edge].fold(0) { total, box ->
            total + when (match.boxSides(box)) { 3 -> 100; 2 -> -15; else -> 0 }
        }
        edge to score
    }.sortedByDescending { it.second }.map { it.first }

    private class SearchEnd : RuntimeException()
}
