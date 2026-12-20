package com.meysam.divanemtiaz.seabattle

import kotlin.random.Random

internal enum class SeaLevel(val title: String) { EASY("آسان"), STANDARD("معمولی"), HARD("حرفه‌ای") }

/** Receives only public results of its own past shots. The opponent fleet is not an input. */
internal object SeaBot {
    fun choose(shots: List<SeaShot>, level: SeaLevel, random: Random = Random.Default): Int {
        val tried = shots.mapTo(mutableSetOf()) { it.cell }
        val available = (0 until SeaRules.AREA).filterNot { it in tried }
        require(available.isNotEmpty())
        if (level == SeaLevel.EASY) return available.random(random)
        val sunk = shots.flatMap { it.sunk }.toSet()
        val hits = shots.filter { it.hit && it.cell !in sunk }.mapTo(mutableSetOf()) { it.cell }
        val excluded = shots.filterNot { it.hit }.mapTo(mutableSetOf()) { it.cell }.apply { addAll(sunk) }
        val lengths = SeaRules.ships.toMutableList()
        for (shot in shots) if (shot.sunk.isNotEmpty()) lengths.remove(shot.sunk.size)
        val scores = IntArray(SeaRules.AREA)
        for (length in lengths) for (cell in 0 until SeaRules.AREA) for (vertical in listOf(false, true)) {
            val ship = SeaRules.line(cell, length, vertical) ?: continue
            if (ship.any { it in excluded }) continue
            val known = ship.count { it in hits }
            val weight = if (known == 0) 1 else if (level == SeaLevel.HARD) 4 + 8 * known * known else 4 + 3 * known
            for (target in ship) if (target !in tried) scores[target] += weight
        }
        val best = available.maxOf { scores[it] }
        return available.filter { scores[it] == best }.random(random)
    }
}
