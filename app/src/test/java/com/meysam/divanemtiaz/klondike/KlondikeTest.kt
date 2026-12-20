package com.meysam.divanemtiaz.klondike

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class KlondikeTest {
    private fun withSlots(fixed: Map<Int, Int>): List<Int> {
        val remaining = (0..51).filter { it !in fixed.values }.iterator()
        return (0..51).map { fixed[it] ?: remaining.next() }
    }

    private fun verifyCards(game: KlondikeGame) {
        assertEquals(52, game.inventory().size)
        assertEquals((0..51).toSet(), game.inventory().toSet())
    }

    @Test fun triangularDealShowsOnlySevenCardsAndPreservesTheHiddenDeck() {
        val game = KlondikeGame.new(KlondikeDraw.ONE, (0..51).toList())
        val view = game.view()
        assertEquals((0..6).toList(), view.columns.map { it.hidden })
        assertEquals(listOf(0, 7, 13, 18, 22, 25, 27), view.columns.map { it.faceUp.single() })
        assertEquals(List(4) { 0 }, view.foundations)
        assertEquals(24, view.stock)
        assertNull(view.wasteTop)
        assertEquals(view, KlondikeGame.decode(game.encode()).view())
        assertFalse(view.won)
        verifyCards(game)
    }

    @Test fun onlyAlternatingDescendingRunsCanMoveAndEmptyColumnsRequireKing() {
        val deck = withSlots(mapOf(0 to 12, 7 to 24, 13 to 10, 18 to 23, 22 to 11, 25 to 22, 27 to 40))
        var game = KlondikeGame.new(KlondikeDraw.ONE, deck)
        fun shift(from: Int, to: Int) = KlondikeMove.Transfer(KlondikeSource.Column(from, 0), KlondikeTarget.Column(to))
        assertThrows(IllegalArgumentException::class.java) { game.play(shift(3, 1)) }
        val cover = KlondikeMove.Transfer(KlondikeSource.Column(0, 0), KlondikeTarget.Foundation(0))
        assertThrows(IllegalArgumentException::class.java) { game.play(cover.copy(target = KlondikeTarget.Foundation(3))) }
        game = game.play(cover)
        assertThrows(IllegalArgumentException::class.java) { game.play(shift(2, 0)) }
        game = game.play(shift(2, 1)).play(shift(5, 1))
        assertEquals(listOf(24, 10, 22), game.view().columns[1].faceUp)
        val before = game.view()
        game = game.play(shift(1, 0))
        assertEquals(listOf(24, 10, 22), game.view().columns[0].faceUp)
        assertEquals(0, game.view().columns[1].hidden)
        assertEquals(1, game.view().columns[1].faceUp.size)
        assertEquals(before, game.undo().view())
        assertEquals(before, KlondikeGame.decode(game.encode()).undo().view())
        verifyCards(game)
    }

    @Test fun threeCardDrawingExposesOnlyTopAndRecyclesInOriginalOrder() {
        val start = KlondikeGame.new(KlondikeDraw.THREE, (0..51).toList())
        var game = start.play(KlondikeMove.Draw)
        assertEquals(30, game.view().wasteTop)
        assertEquals(3, game.view().wasteSize)
        assertEquals(21, game.view().stock)
        assertEquals(start.view(), game.undo().view())
        repeat(7) { game = game.play(KlondikeMove.Draw); verifyCards(game) }
        assertEquals(51, game.view().wasteTop)
        assertEquals(0, game.view().stock)
        game = game.play(KlondikeMove.Draw)
        assertNull(game.view().wasteTop)
        assertEquals(24, game.view().stock)
        assertEquals(30, game.play(KlondikeMove.Draw).view().wasteTop)
    }

    @Test fun hintUsesVisibleStateAndDoesNotEndUnfinishedGames() {
        val original = KlondikeGame.new(KlondikeDraw.ONE, withSlots(mapOf(0 to 12)))
        val expected = KlondikeMove.Transfer(KlondikeSource.Column(0, 0), KlondikeTarget.Foundation(0))
        assertEquals(expected, original.view().hint())
        val newDeck = withSlots(mapOf(0 to 12))
        val changed = newDeck.toMutableList().apply { val first = this[28]; this[28] = this[51]; this[51] = first }
        val another = KlondikeGame.new(KlondikeDraw.ONE, changed)
        assertEquals(original.view(), another.view())
        assertEquals(original.view().hint(), another.view().hint())
        var game = another
        repeat(100) {
            assertFalse(game.won)
            game = game.play(KlondikeMove.Draw)
        }
    }

    @Test fun fullDealWinsInBothPresetsWithIdenticalRestoredPath() {
        for (preset in KlondikeDraw.entries) {
            var match = KlondikeMatch.new(preset, Random(73))
                .copy(game = KlondikeGame.new(preset, winningDeal(preset)))
            var saved: KlondikeMatch? = null
            while (!match.game.won) {
                val game = match.game
                if (game.moves == 20) saved = KlondikeMatch.decode(match.encode())
                val next = checkNotNull(game.view().hint())
                match = match.copy(game = game.play(next), elapsedMs = match.elapsedMs + 500)
                if (saved != null) {
                    saved = saved.copy(game = saved.game.play(checkNotNull(saved.game.view().hint())), elapsedMs = saved.elapsedMs + 500)
                    assertEquals(match.encode(), saved.encode())
                }
                verifyCards(match.game)
                assertTrue(match.game.moves <= 76)
            }
            assertEquals(List(4) { 13 }, match.game.view().foundations)
            val record = checkNotNull(match.result())
            assertEquals(625, record.score)
            assertEquals(if (preset == KlondikeDraw.ONE) 76 else 60, record.moves)
            assertEquals(record, saved?.result())
            assertEquals(record, KlondikeResult.decode(record.encode()))
            assertThrows(IllegalArgumentException::class.java) { match.game.play(KlondikeMove.Draw) }
            val results = emptyList<KlondikeResult>().addOnce(record)
            assertSame(results, results.addOnce(record))
            assertEquals(record, results.best(preset))
            assertNull(results.best(KlondikeDraw.entries.first { it != preset }))
            println("Klondike ${preset.cards}: won in ${record.moves} moves, score ${record.score}, four complete foundations")
        }
    }

    @Test fun undoRestoresStockScoreAndRecordComparisonUsesRealTime() {
        val original = KlondikeGame.new(KlondikeDraw.ONE, withSlots(mapOf(0 to 12)))
        val add = original.play(checkNotNull(original.view().hint()))
        assertEquals(10, add.score)
        assertEquals(original.view(), add.undo().view())
        val id = "b9e57c06-607e-4128-98e3-ba8c83985646"
        val earlier = KlondikeResult(id, KlondikeDraw.ONE, 615, 77, 12_000)
        val faster = earlier.copy(id = "f7980438-40cd-454e-93d6-6b591d500b52", score = 600, elapsedMs = 11_000)
        assertEquals(faster, listOf(earlier, faster).best(KlondikeDraw.ONE))
        assertThrows(IllegalArgumentException::class.java) { listOf(earlier).addOnce(earlier.copy(score = 600)) }
    }

    private fun winningDeal(preset: KlondikeDraw): List<Int> {
        val ranksFirst = (1..13).flatMap { rank -> (0..3).map { suit -> klondikeCard(suit, rank) } }
        var offset = 0
        val columns = List(7) { index ->
            val start = offset
            offset += index + 1
            ranksFirst.subList(start, offset).asReversed()
        }
        val dealt = buildList { for (row in 0..6) for (column in row..6) add(columns[column][row]) }
        val stock = ranksFirst.drop(28).chunked(preset.cards).flatMap { it.asReversed() }
        return dealt + stock
    }
}
