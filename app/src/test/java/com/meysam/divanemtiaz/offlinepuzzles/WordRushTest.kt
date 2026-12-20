package com.meysam.divanemtiaz.offlinepuzzles

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class WordRushTest {
    private fun moment(delta: Long, boot: Int? = 12, wallDelta: Long = delta) =
        RushMoment(PuzzleTime(10_000L + delta, 1_800_000_000_000L + wallDelta), boot)

    @Test fun unseenDeadlineIsDrawnWithinAnnouncedIntervalAndSurvivesRestore() {
        val first = RushGame.new(3, 3, RushWindow.QUICK).start(moment(0), Random(4))
        val round = checkNotNull(RushGame.decode(first.encode()).current)
        assertFalse(round.expired(moment(11_999)))
        assertTrue(round.expired(moment(22_000)))
        assertFalse(round.expired(moment(11_999, wallDelta = -700_000)))
        assertTrue(round.expired(moment(22_000, wallDelta = -700_000)))
        assertTrue(round.expired(moment(1_000, boot = 13)))
        assertTrue(round.expired(moment(1_000, boot = null, wallDelta = -700_000)))
    }

    @Test fun validCategoryWordAdvancesButInvalidOrRepeatedChoiceDoesNot() {
        var game = RushGame.new(2, 3, RushWindow.RELAXED).start(moment(0), Random(6))
        val topic = checkNotNull(game.current).topic
        val word = RushWords.unused(topic, emptyList()).first()
        assertEquals(RushCheck.BAD_WORD, checkNotNull(game.current).check("123"))
        assertEquals(RushCheck.UNKNOWN, checkNotNull(game.current).check("ناناسناساس"))
        assertThrows(IllegalArgumentException::class.java) { game.answer("ناناسناساس", moment(200)) }
        assertEquals(0, game.current?.turn(2))
        game = game.answer(word, moment(500))
        assertEquals(1, game.current?.turn(2))
        assertEquals(RushCheck.REPEATED, checkNotNull(game.current).check(word))
        assertEquals(1, game.score(0))
        assertTrue(checkNotNull(game.current).expired(moment(35_000)))
        assertThrows(IllegalArgumentException::class.java) { game.answer(word, moment(35_000)) }
    }

    @Test fun threeRoundsRunToAResultWithTimedPenaltyAndReopening() {
        var game = RushGame.new(3, 3, RushWindow.QUICK)
        for (i in 0 until 3) {
            val start = i * 30_000L
            game = game.start(moment(start), Random(i + 10))
            val round = checkNotNull(game.current)
            assertEquals(i, round.turn(game.seats))
            val answer = RushWords.unused(round.topic, emptyList()).first()
            game = RushGame.decode(game.answer(answer, moment(start + 300)).encode())
            game = game.expire(moment(start + 22_000))
            assertEquals((i + 1) % 3, game.current?.loser)
        }
        assertTrue(game.finished)
        assertEquals(listOf(0, 1, 2), game.winners())
        assertEquals(listOf(0, 0, 0), (0..2).map(game::score))
        assertThrows(IllegalArgumentException::class.java) { game.start(moment(99_000)) }
        println("Word Rush: three rounds, three saved restarts, all scores 0")
    }
}
