package com.meysam.divanemtiaz.offlinepuzzles

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class WordChainTest {
    private fun time(delta: Long) = PuzzleTime(10_000L + delta, 1_800_000_000_000L + delta)
    private fun new(matching: Int = 1, penalty: ChainPenalty = ChainPenalty.POINT, limit: Int = 6, seats: Int = 2) =
        WordChain.new(ChainRules(seats, matching, penalty, 20, limit), time(0))

    @Test fun chainsLastLetterAndRejectsDuplicateOrWrongPrefix() {
        var run = new().submit("انار", time(1_000))
        assertEquals("ر", run.required)
        assertEquals(ChainChoice.WRONG_LETTERS, run.check("انگور"))
        assertEquals(ChainChoice.DUPLICATE, run.check("انار"))
        run = run.submit("رودخانه", time(5_000))
        assertEquals("ه", run.required)
        run = run.submit("هندوانه", time(8_000))
        assertEquals(listOf(2, 1), run.scores)
    }

    @Test fun customTwoLetterRuleAndManualReviewWork() {
        var run = new(2).submit("انار", time(300))
        assertEquals("ار", run.required)
        assertEquals(ChainChoice.WRONG_LETTERS, run.check("رودخانه"))
        assertEquals(ChainChoice.REVIEW, run.check("ارغوانیگُل"))
        assertThrows(IllegalArgumentException::class.java) { run.submit("ارغوانیگُل", time(500)) }
        run = run.submit("ارغوانیگُل", time(700), approved = true)
        assertEquals("گل", run.required)
        assertEquals(ChainChoice.DUPLICATE, run.check("ارغوانیگُل"))
        assertEquals(run.encode(), WordChain.decode(run.encode()).encode())
    }

    @Test fun timerRestoresAndPenaltyOrEliminationAdvancesTheSeat() {
        val scored = new().submit("انار", time(0))
        val restored = WordChain.decode(scored.encode())
        assertEquals(1_000L, restored.remaining(time(19_000)))
        assertThrows(IllegalArgumentException::class.java) { restored.submit("رودخانه", time(20_000)) }
        val penalized = restored.pass(time(20_000))
        assertEquals(listOf(1, -1), penalized.scores)
        assertEquals(0, penalized.turn)
        assertTrue(penalized.required.isEmpty())
        val eliminated = new(penalty = ChainPenalty.OUT).pass(time(20_000))
        assertTrue(eliminated.finished)
        assertEquals(listOf(1), eliminated.winners)
        assertThrows(IllegalArgumentException::class.java) { eliminated.pass(time(40_000)) }
    }

    @Test fun wholeGameWithBotOnceRestoredFinishesAndKeepsScores() {
        var run = new(limit = 12)
        for (i in 0 until 12) {
            val next = ChainWords.bot(run, Random(i + 73))
            val now = time((i + 1) * 1_000L)
            if (next != null) {
                assertEquals(ChainChoice.VALID, run.check(next))
                run = run.submit(next, now)
            } else run = run.pass(now)
            if (i == 5) run = WordChain.decode(run.encode())
        }
        assertTrue(run.finished)
        assertEquals(12, run.words.size)
        assertEquals(run.used.size, run.words.filterNotNull().size)
        assertEquals(run.scores, WordChain.decode(run.encode()).scores)
        assertTrue(run.winners.isNotEmpty())
        println("Word chain: ${run.words.size} turns, scores ${run.scores}, accepted ${run.used.size}")
    }
}
