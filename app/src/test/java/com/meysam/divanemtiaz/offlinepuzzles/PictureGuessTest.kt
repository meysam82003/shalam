package com.meysam.divanemtiaz.offlinepuzzles

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class PictureGuessTest {
    private fun time(delta: Long) = PuzzleTime(10_000L + delta, 1_800_000_000_000L + delta)

    @Test fun bothPacksHaveDistinctCluesAndAcceptPersianAliases() {
        for (pack in PicturePack.values()) {
            val clues = PictureClues.get(pack)
            assertEquals(10, clues.size)
            assertEquals(10, clues.map { it.answer }.toSet().size)
            for (clue in clues) {
                assertTrue(clue.accepts(clue.answer))
                assertTrue(clue.aliases.all(clue::accepts))
                assertFalse(clue.accepts("کلمهٔ نامرتبط"))
            }
        }
        assertTrue(PictureClues.get(PicturePack.SKY)[5].accepts("رنگين كمان"))
        assertTrue(PictureClues.get(PicturePack.EMOJI)[1].accepts("شربت ليمو"))
    }

    @Test fun teamGameHasEqualTurnsAndSurvivesRestore() {
        var run = PictureRun.new(PicturePack.EMOJI, 4, 20, Random(5))
        val prompts = mutableSetOf<Int>()
        val seats = mutableListOf<Int>()
        for (i in 0 until 8) {
            seats.add(run.team)
            prompts.add(checkNotNull(run.index))
            val start = i * 50_000L
            run = run.ready(time(start))
            val clue = checkNotNull(run.clue)
            if (i == 3) run = PictureRun.decode(run.encode())
            val answer = if (run.team == 0) clue.aliases.first() else "رد"
            run = run.guess(answer, time(start + 9_000))
        }
        assertEquals(8, prompts.size)
        assertEquals(listOf(0, 1, 2, 3, 0, 1, 2, 3), seats)
        assertTrue(run.finished)
        assertEquals(listOf(0), run.winners())
        assertEquals(listOf(24, 0, 0, 0), (0..3).map(run::score))
        assertEquals(run.encode(), PictureRun.decode(run.encode()).encode())
        println("Picture guess: 8 rounds, 4 teams, winner ${run.winners().single() + 1}")
    }

    @Test fun timeoutAndSkipHaveNoPointsEvenIfLateAnswerWouldBeCorrect() {
        var run = PictureRun.new(PicturePack.SKY, 1, 15, Random(3)).ready(time(0))
        val answer = checkNotNull(run.clue).answer
        run = run.guess(answer, time(15_000))
        assertEquals(PictureMark.TIMEOUT, run.marks.last())
        run = run.ready(time(20_000)).guess(null, time(21_000))
        assertEquals(PictureMark.SKIP, run.marks.last())
        assertEquals(0, run.score(0))
    }
}
