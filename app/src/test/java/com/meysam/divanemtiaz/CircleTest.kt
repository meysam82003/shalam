package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class CircleTest {
    @Test fun noRepeatAndNoPenaltyForPassing() {
        for (dare in listOf(true, false)) {
            val round = CircleRound(listOf("آوا", "هانا"), false, true, Random(5))
            val pack = CircleCards.pack(dare, false)
            assertTrue(CircleCards.pack(dare, true).size > pack.size)
            val shown = mutableSetOf<String>()
            repeat(pack.size) {
                round.draw(dare)
                assertTrue(shown.add(requireNotNull(round.card)))
                assertThrows(IllegalArgumentException::class.java) { round.select(1) }
                round.resolve(round.turn == 1)
            }
            assertEquals(pack.toSet(), shown)
            assertEquals("هانا" to 6, round.ranking.first())
            assertEquals("آوا" to 0, round.ranking.last())
        }
    }

    @Test fun freeChoiceAndUnscoredPlay() {
        val game = CircleRound(listOf("آوا", "هانا"), true, false)
        game.select(1)
        game.draw(true)
        game.resolve(true)
        assertTrue(game.ranking.all { it.second == 0 })
        assertEquals(0, game.turn)
    }
}
