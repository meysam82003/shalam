package com.meysam.divanemtiaz.checkers

import kotlin.math.abs
import kotlin.random.Random

internal enum class CheckersLevel(val title: String, val depth: Int, val budgetMs: Long) {
    EASY("آسان", 2, 45), NORMAL("معمولی", 5, 85), STRONG("حرفه‌ای", 8, 160)
}

internal object CheckersBot {
    private const val WIN = 100_000
    private const val NODE_LIMIT = 12_000

    fun choose(
        position: CheckersPosition,
        level: CheckersLevel,
        budgetMs: Long = level.budgetMs,
        random: Random = Random.Default,
        stopped: () -> Boolean = { false }
    ): CheckersMove {
        val moves = position.legalMoves()
        require(moves.isNotEmpty())
        if (moves.size == 1 || budgetMs <= 0 || stopped()) return moves.first()
        val search = Search(System.nanoTime() + budgetMs.coerceAtMost(level.budgetMs) * 1_000_000L, stopped)
        var best = moves.first()
        var easyAlternatives = emptyList<CheckersMove>()
        try {
            for (depth in 1..level.depth) {
                val ranked = ArrayList<Pair<CheckersMove, Int>>(moves.size)
                for (move in listOf(best) + moves.filter { it != best }) {
                    search.checkBudget()
                    ranked.add(move to -search.score(position.play(move), depth - 1, -WIN, WIN, 1))
                }
                ranked.sortByDescending { it.second }
                best = ranked.first().first
                val top = ranked.first().second
                if (top >= WIN - depth) return best
                easyAlternatives = ranked.drop(1).filter { it.second in top - 160..top }.map { it.first }
            }
        } catch (_: BudgetSpent) {
            // A partially searched depth cannot replace the last fully ranked choice.
        }
        if (level == CheckersLevel.EASY && easyAlternatives.isNotEmpty() && random.nextInt(5) == 0) {
            return easyAlternatives.random(random)
        }
        return best
    }

    private class Search(private val deadline: Long, private val stopped: () -> Boolean) {
        private var nodes = 0

        fun checkBudget() {
            if (++nodes > NODE_LIMIT || System.nanoTime() - deadline >= 0L || stopped()) throw BudgetSpent()
        }

        fun score(position: CheckersPosition, depth: Int, lower: Int, upper: Int, ply: Int): Int {
            checkBudget()
            position.result?.let { return if (it.winner == 0) 0 else -WIN + ply }
            if (depth == 0) return evaluate(position)
            var alpha = lower
            var best = -WIN
            for (move in position.legalMoves()) {
                val value = -score(position.play(move), depth - 1, -upper, -alpha, ply + 1)
                best = maxOf(best, value)
                alpha = maxOf(alpha, best)
                if (alpha >= upper) break
            }
            return best
        }

        private fun evaluate(position: CheckersPosition): Int {
            val size = position.size
            var black = 0
            for (square in 0 until size * size) {
                val piece = position.cell(square)
                if (piece == 0) continue
                val row = square / size
                val col = square % size
                val center = size * 2 - abs(2 * row - size + 1) - abs(2 * col - size + 1)
                val advance = if (piece > 0) row else size - 1 - row
                val value = if (abs(piece) == 2) 175 + center else 100 + 3 * advance + center
                black += if (piece > 0) value else -value
            }
            return if (position.turn == 1) black else -black
        }
    }

    private class BudgetSpent : RuntimeException()
}
