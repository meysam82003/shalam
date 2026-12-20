package com.meysam.divanemtiaz.fieldgames

import org.junit.Assert.*
import org.junit.Test

class VasatiTest {
    private fun time(delta: Long) = FieldTime(10_000L + delta, 1_800_000_000_000L + delta)
    private fun match(limit: Int = 2) = FieldMatch.new(vasatiPreset, "تیم بهار", "تیم تابستان", 60_000L, limit)

    @Test fun wholeGameRecordsOutCatchReturnAndRoleSwap() {
        var game = match().clock(true, time(0)).record("out", time(5_000)).record("catch", time(10_000))
        game = game.record("return", time(12_000)).record("close", time(30_000))
        assertEquals(1, game.score(1))
        assertEquals(1, game.score(2))
        assertEquals(4, game.current.marks.size)
        game = FieldMatch.decode(vasatiPreset, game.encode()).advance().clock(true, time(34_000))
        assertEquals(2, game.firstRole())
        game = game.record("out", time(40_000)).record("catch", time(49_000)).record("catch", time(50_000)).record("close", time(60_000))
        assertTrue(game.complete)
        assertEquals(2, game.result)
        assertEquals(2, game.score(1))
        assertEquals(3, game.score(2))
        assertEquals(6_000L, game.current.marks.first().elapsedMs)
        assertEquals(game.encode(), FieldMatch.decode(vasatiPreset, game.encode()).encode())
        println("Vasati: ${game.rounds.size} rounds, ${game.score(1)}-${game.score(2)}, winner ${game.result}")
    }

    @Test fun scoreCanBeCorrectedAndPresetCannotReadSevenStonesSave() {
        val game = match().clock(true, time(0)).record("out", time(3_000)).record("catch", time(4_000))
        val corrected = game.undo()
        assertEquals(0, corrected.score(1))
        assertEquals(1, corrected.score(2))
        assertEquals("out", corrected.current.marks.last().id)
        assertThrows(IllegalArgumentException::class.java) { FieldMatch.decode(sevenStonesPreset, corrected.encode()) }
    }

    @Test fun roundCanStillCloseAtTheEventLimit() {
        var game = match(1)
        repeat(99) { game = game.record("catch", time(it.toLong())) }
        assertFalse(game.canRecord(game.decision("catch")))
        assertTrue(game.canRecord(game.decision("close")))
        game = game.record("close", time(1_000))
        assertTrue(game.complete)
        assertEquals(100, game.current.marks.size)
    }
}
