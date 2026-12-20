package com.meysam.divanemtiaz.checkers

import kotlin.math.abs

/** A partially picked path is only a preview. The engine receives a whole legal turn. */
internal class CheckersSelection {
    private var prefix = emptyList<Int>()

    fun reset() { prefix = emptyList() }

    fun next(moves: List<CheckersMove>): Set<Int> = moves.asSequence()
        .filter { it.path.take(prefix.size) == prefix }
        .mapNotNull { it.path.getOrNull(prefix.size) }.toSet()

    fun selected(square: Int) = prefix.lastOrNull() == square

    fun display(position: CheckersPosition, square: Int): Int {
        if (prefix.isEmpty()) return position.cell(square)
        if (square == prefix.last()) return position.cell(prefix.first())
        if (square == prefix.first()) return 0
        if (prefix.zipWithNext().any { (from, to) -> abs(from / position.size - to / position.size) == 2 &&
                (from + to) / 2 == square }) return 0
        return position.cell(square)
    }

    fun tap(square: Int, moves: List<CheckersMove>): CheckersMove? {
        if (square in next(moves)) {
            prefix = prefix + square
            val complete = moves.firstOrNull { it.path == prefix }
            if (complete != null) reset()
            return complete
        }
        if (prefix.size <= 1) {
            prefix = if (selected(square)) emptyList() else listOf(square)
        }
        return null
    }

    fun clickable(square: Int, destinations: Set<Int>, starts: Set<Int>): Boolean =
        square in destinations || (prefix.size <= 1 && square in starts)
}
