package com.meysam.divanemtiaz.fieldgames

import org.junit.Assert.*
import org.junit.Test

class SevenStonesTest {
    private fun time(delta: Long) = FieldTime(10_000L + delta, 1_800_000_000_000L + delta)
    private fun match(limit: Int = 2) = FieldMatch.new(sevenStonesPreset, "تیم آبی", "تیم طلایی", 30_000L, limit)

    @Test fun rolesAlternateAndTwoCompletedRoundsProduceAReport() {
        var game = match().clock(true, time(0)).record("stack", time(6_000))
        assertEquals(1, game.firstRole())
        assertEquals(1, game.score(1))
        assertEquals(6_000L, game.current.marks.last().elapsedMs)
        assertFalse(game.complete)
        game = game.advance().clock(true, time(8_000)).record("stop", time(19_000))
        assertEquals(2, game.firstRole())
        assertTrue(game.complete)
        assertEquals(1, game.result)
        assertEquals(2, game.score(1))
        assertEquals(0, game.score(2))
        assertEquals(11_000L, game.current.marks.last().elapsedMs)
        assertEquals(game.encode(), FieldMatch.decode(sevenStonesPreset, game.encode()).encode())
        println("Seven Stones: 2 rounds, ${game.score(1)}-${game.score(2)}, winner ${game.result}")
    }

    @Test fun timerPersistsThroughPauseResumeAndRestore() {
        val running = match().clock(true, time(0))
        val resumedFromSave = FieldMatch.decode(sevenStonesPreset, running.encode())
        assertEquals(25_000L, resumedFromSave.current.clock.remaining(time(5_000)))
        val paused = resumedFromSave.clock(false, time(7_000))
        assertEquals(23_000L, paused.current.clock.remaining(time(300_000)))
        val again = paused.clock(true, time(10_000))
        assertEquals(20_000L, again.current.clock.remaining(time(13_000)))
        assertEquals(0L, again.current.clock.remaining(time(50_000)))
        assertEquals(0L, again.current.clock.remaining(FieldTime(25L, time(50_000).epoch)))
    }

    @Test fun refereeCanCorrectAClosedRoundAndRecordATimeout() {
        val scored = match(1).clock(true, time(0)).record("stack", time(5_000))
        assertTrue(scored.complete)
        assertEquals(1, scored.result)
        assertThrows(IllegalArgumentException::class.java) { scored.record("stop", time(7_000)) }
        val corrected = scored.undo()
        assertFalse(corrected.complete)
        assertEquals(0, corrected.score(1))
        val timeout = corrected.record("timeout", time(7_000))
        assertTrue(timeout.complete)
        assertEquals(0, timeout.result)
        assertThrows(IllegalArgumentException::class.java) { timeout.advance() }
    }

    @Test fun teamNamesRoundTripAndInvalidEscapesOrScoresAreRejected() {
        val game = FieldMatch.new(sevenStonesPreset, "آبی / الف", "سبز | ب", 90_000L, 3)
        val restored = FieldMatch.decode(sevenStonesPreset, game.encode())
        assertEquals(game.first, restored.first)
        assertEquals(game.second, restored.second)
        assertThrows(IllegalArgumentException::class.java) { FieldMatch.new(sevenStonesPreset, "یک", "یک", 90_000L, 3) }
        assertThrows(IllegalStateException::class.java) { game.record("invalid", time(0)) }
        assertThrows(IllegalArgumentException::class.java) { FieldMatch.decode(sevenStonesPreset, game.encode().replace("|90000|3|", "|9999|3|")) }
    }
}
