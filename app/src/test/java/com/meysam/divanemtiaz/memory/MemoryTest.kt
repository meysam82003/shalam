package com.meysam.divanemtiaz.memory

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class MemoryTest {
    private fun deck(match: MemoryMatch): List<Int> = match.encode().split('|')[1].split(',').map(String::toInt)

    @Test fun boardSizesShuffleExactlyTwoCopiesAndHideUntouchedCards() {
        for (size in MemoryMatch.sizes) {
            val match = MemoryMatch.new(size, 1, Random(355))
            assertEquals(size, match.size)
            assertEquals((0 until size / 2).associateWith { 2 }, deck(match).groupingBy { it }.eachCount())
            assertTrue((0 until size).all { match.visible(it) == null })
            assertTrue(match.observe(14).remembered.isEmpty())
        }
        assertThrows(IllegalArgumentException::class.java) { MemoryMatch.new(11, 2) }
        assertThrows(IllegalArgumentException::class.java) { MemoryMatch.new(12, 5) }
    }

    @Test fun aRestoredMismatchClosesBothCardsAndPassesTurnOnce() {
        val game = MemoryMatch.new(12, 3, Random(44))
        val deck = deck(game)
        val different = deck.indices.first { deck[it] != deck[0] }
        val first = game.flip(0)
        assertEquals(deck[0], first.visible(0))
        assertThrows(IllegalArgumentException::class.java) { first.flip(0) }
        val second = first.flip(different)
        assertEquals(1, second.moves)
        assertTrue(second.showingPair)
        val next = MemoryMatch.decode(second.encode()).resolve()
        assertEquals(1, next.turn)
        assertEquals(1, next.moves)
        assertNull(next.visible(0))
        assertNull(next.visible(different))
        assertThrows(IllegalArgumentException::class.java) { next.resolve() }
    }

    @Test fun successfulPairRemainsVisibleAndKeepsThePlayersTurn() {
        val game = MemoryMatch.new(16, 2, Random(82))
        val deck = deck(game)
        val twin = deck.indices.first { it != 0 && deck[it] == deck[0] }
        val found = game.flip(0).flip(twin).resolve()
        assertEquals(listOf(1, 0), found.scores)
        assertEquals(0, found.turn)
        assertEquals(deck[0], found.visible(0))
        assertEquals(deck[0], found.visible(twin))
        assertFalse(found.canFlip(twin))
        assertTrue(found.observe(14).remembered.isEmpty())
    }

    @Test fun botActsFromBoundedPublicMemoryAndUsesAKnownTwin() {
        var game = MemoryMatch.new(20, 2, Random(68))
        val deck = deck(game)
        val seen = (0 until 8).map { value -> deck.indexOf(value) }
        for (pair in seen.chunked(2)) game = game.flip(pair[0]).flip(pair[1]).resolve()
        val easy = game.observe(MemoryLevel.EASY.capacity)
        val hard = game.observe(MemoryLevel.HARD.capacity)
        assertEquals(3, easy.remembered.size)
        assertEquals(8, hard.remembered.size)
        val face = deck[seen.last()]
        val twin = deck.indices.first { it != seen.last() && deck[it] == face }
        val observation = game.flip(twin).observe(MemoryLevel.HARD.capacity)
        assertEquals(seen.last(), MemoryBot.choose(observation, Random(123)))
        assertFalse(observation.available.contains(twin))
    }

    @Test fun completeBotGameFinishesAndKeepsTheResultAcrossRestore() {
        var game = MemoryMatch.new(20, 2, Random(64))
        val random = Random(11)
        while (!game.finished) {
            assertTrue(game.moves < 100)
            val level = if (game.turn == 0) MemoryLevel.STANDARD else MemoryLevel.HARD
            repeat(2) { game = game.flip(MemoryBot.choose(game.observe(level.capacity), random)) }
            if (game.moves == 5) game = MemoryMatch.decode(game.encode())
            game = game.resolve()
        }
        assertEquals(10, game.scores.sum())
        assertEquals(20, game.matched.size)
        assertEquals(game.winners, MemoryMatch.decode(game.encode()).winners)
        assertTrue(game.winners.isNotEmpty())
        println("Memory: ${game.moves} attempts, pairs ${game.scores}, winners ${game.winners.map { it + 1 }}")
    }

    @Test fun rankingsPreferElapsedTimeThenMoves() {
        val ranked = listOf(MemoryResult(8_000, 10), MemoryResult(7_999, 13), MemoryResult(8_000, 9)).sorted()
        assertEquals(MemoryResult(7_999, 13), ranked[0])
        assertEquals(MemoryResult(8_000, 9), ranked[1])
    }
}
