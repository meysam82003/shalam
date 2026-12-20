package com.meysam.divanemtiaz.offlinepuzzles

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class WordMakerTest {
    private fun time(delta: Long) = PuzzleTime(10_000L + delta, 1_800_000_000_000L + delta)

    @Test fun randomRackAlwaysProducesAtLeastOneDictionaryWord() {
        val dictionary = ChainWords.all()
        for (i in 0..24) {
            val rack = MakerTiles.random(Random(i))
            assertEquals(8, rack.length)
            assertTrue(dictionary.any { MakerTiles.allows(rack, it) })
        }
        assertTrue(MakerTiles.allows("کتابخانه", "کتاب"))
        assertFalse(MakerTiles.allows("کتابخانه", "نان"))
    }

    @Test fun normalizationAndWordReviewDoNotBypassTheRack() {
        var run = WordMaker.new("کتابخانه", 1, null).start(time(0))
        assertEquals(MakerCheck.VALID, run.check("كتاب"))
        run = run.submit("كتاب", time(40))
        assertEquals(MakerCheck.REPEATED, run.check("کـتاب"))
        assertEquals(MakerCheck.MISSING_LETTERS, run.check("نان"))
        assertThrows(IllegalArgumentException::class.java) { run.submit("نان", time(60), approved = true) }
        assertEquals(MakerCheck.REVIEW, run.check("خانب"))
        run = run.submit("خانب", time(60), approved = true)
        assertEquals(listOf(8), run.scores())
    }

    @Test fun harderLettersScoreMoreAndTrainingHasNoDeadline() {
        assertEquals(5, MakerTiles.score("ژاله"))
        assertEquals(4, MakerTiles.score("کتاب"))
        val practice = WordMaker.new("کتابخانه", 1, null).start(time(0))
        assertNull(practice.remaining(time(900_000)))
        assertEquals(listOf(4), practice.submit("کتاب", time(900_000)).scores())
    }

    @Test fun multiplayerContinuesAcrossRestoreAndFinishesWithIndependentScores() {
        var run = WordMaker.new("کتابخانه", 3, 60).start(time(0))
        run = run.submit("کتاب", time(1_000)).endTurn()
        assertFalse(run.ready)
        assertEquals(1, run.turn)
        run = WordMaker.decode(run.encode()).start(time(4_000))
        run = run.submit("کتابخانه", time(5_000)).endTurn().start(time(7_000))
        assertEquals(1_000L, run.remaining(time(66_000)))
        assertThrows(IllegalArgumentException::class.java) { run.submit("کتاب", time(67_000)) }
        run = run.endTurn()
        assertTrue(run.finished)
        assertEquals(listOf(4, 8, 0), run.scores())
        assertEquals(listOf(1), run.winners())
        assertEquals(run.encode(), WordMaker.decode(run.encode()).encode())
        println("Word maker: three turns, scores ${run.scores()}, winner ${run.winners().single() + 1}")
    }
}
