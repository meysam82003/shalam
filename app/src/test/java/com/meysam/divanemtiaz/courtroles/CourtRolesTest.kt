package com.meysam.divanemtiaz.courtroles

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class CourtRolesTest {
    private fun deal(match: CourtMatch): CourtMatch {
        var game = match
        for (seat in 0..3) game = game.seal(seat)
        return game
    }

    @Test fun onlyCurrentSeatCanPeekAndAccusationRequiresMinister() {
        val first = CourtMatch.new(1, Random(17))
        assertThrows(IllegalArgumentException::class.java) { first.current.peek(1) }
        assertThrows(IllegalArgumentException::class.java) { first.current.revealed() }
        assertThrows(IllegalArgumentException::class.java) { first.current.king }
        assertThrows(IllegalArgumentException::class.java) { first.seal(1) }
        val round = deal(first).current
        assertEquals(2, round.candidates.size)
        assertFalse(round.king in round.candidates)
        assertFalse(round.minister in round.candidates)
        assertThrows(IllegalArgumentException::class.java) { round.accuse(round.king, round.candidates.first()) }
        assertThrows(IllegalArgumentException::class.java) { round.accuse(round.minister, round.king) }
    }

    @Test fun accurateAndInaccurateGuessesUseFamilyScoring() {
        var game = CourtMatch.new(3, Random(3))
        val roles = (0..3).map { seat ->
            val role = game.current.peek(seat)
            game = game.seal(seat)
            role
        }
        assertEquals(CourtRole.values().toSet(), roles.toSet())
        val king = roles.indexOf(CourtRole.KING)
        val minister = roles.indexOf(CourtRole.MINISTER)
        val thief = roles.indexOf(CourtRole.THIEF)
        val guard = roles.indexOf(CourtRole.GUARD)
        val found = game.accuse(minister, thief)
        assertTrue(found.current.found)
        assertEquals(1, found.points(king))
        assertEquals(2, found.points(minister))
        assertEquals(1, found.points(guard))
        assertEquals(0, found.points(thief))
        val missed = game.accuse(minister, guard)
        assertFalse(missed.current.found)
        assertEquals(2, missed.points(thief))
        assertEquals(0, missed.points(minister))
        assertEquals(roles, missed.current.revealed())
    }

    @Test fun fiveRoundGameReopensMidDealAndReachesFinalScore() {
        var match = CourtMatch.new(5, Random(43))
        repeat(5) { mod ->
            for (seat in 0..3) {
                val role = match.current.peek(seat)
                match = CourtMatch.decode(match.encode())
                assertEquals(role, match.current.peek(seat))
                match = match.seal(seat)
            }
            match = match.accuse(match.current.minister, match.current.candidates.first())
            if (mod < 4) match = match.next(Random(44 + mod))
        }
        assertTrue(match.done)
        assertTrue(match.winners().isNotEmpty())
        val restored = CourtMatch.decode(match.encode())
        assertEquals(match.winners(), restored.winners())
        assertEquals((0..3).map(match::points), (0..3).map(restored::points))
        assertThrows(IllegalArgumentException::class.java) { restored.next() }
        println("Court roles: 5 complete rounds, scores ${(0..3).map(match::points)}")
    }
}
