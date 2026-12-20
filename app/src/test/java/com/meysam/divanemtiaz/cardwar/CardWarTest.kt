package com.meysam.divanemtiaz.cardwar

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class CardWarTest {
    @Test fun highRankCollectsBothIgnoringSuit() {
        val first = CardWar.fromStacks(listOf(12, 3), listOf(24, 7), 3).reveal().view()
        assertEquals(3, first.firstCount)
        assertEquals(1, first.secondCount)
        assertEquals(1, first.last?.awarded)
        assertEquals(2, first.last?.collected)
        assertNull(first.result)
    }

    @Test fun repeatedTiesAppropriateToThePresetHideBurnedCards() {
        val first = listOf(0, 1, 4, 5, 9)
        val second = listOf(13, 16, 17, 20, 21)
        val game = CardWar.fromStacks(first, second, 2).reveal()
        val view = game.view()
        val last = checkNotNull(view.last)
        assertEquals(listOf(WarReveal(0, 13), WarReveal(4, 17), WarReveal(9, 21)), last.revealed)
        assertEquals(10, last.collected)
        assertEquals(WarResult(1, WarEnd.ALL_CARDS), view.result)
        assertEquals((first + second).toSet(), game.allCards())
    }

    @Test fun shortageResolvesForEitherSideOrDrawsWhenBothAreShort() {
        val oneShort = CardWar.fromStacks(listOf(0), listOf(13, 2, 7), 3).reveal().view()
        assertEquals(WarResult(2, WarEnd.ALL_CARDS), oneShort.result)
        assertEquals(4, oneShort.secondCount)
        val bothShort = CardWar.fromStacks(listOf(0, 5), listOf(13, 7), 3).reveal()
        assertEquals(WarResult(0, WarEnd.SHORT_TIE), bothShort.view().result)
        assertEquals(2, bothShort.view().poolCount)
        assertEquals(setOf(0, 5, 13, 7), bothShort.allCards())
    }

    @Test fun limitCountsEachBattleOnceAndUsesCardCountWithNoPostGameMove() {
        val tied = CardWar.fromStacks(listOf(12, 2), listOf(10, 11, 4, 0), 1).reveal()
        assertEquals(1, tied.view().revision)
        assertEquals(WarResult(0, WarEnd.LIMIT), tied.view().result)
        val first = CardWar.fromStacks(listOf(12, 2, 4), listOf(10, 11, 0), 1).reveal()
        assertEquals(WarResult(1, WarEnd.LIMIT), first.view().result)
        assertThrows(IllegalStateException::class.java) { first.reveal() }
    }

    @Test fun completeFiftyTwoCardHandAgreesWithRestoredRunAtEverySubsequentTurn() {
        val id = "b50ba8a4-cd56-423d-9406-a2dd56ad212d"
        var match = WarMatch(id, CardWar.new(60, Random(9174)))
        assertEquals(26, match.game.view().firstCount)
        assertEquals(26, match.game.view().secondCount)
        assertNull(match.game.view().last)
        assertNull(match.event())
        var restored: WarMatch? = null
        while (match.event() == null) {
            match = match.reveal()
            val view = match.game.view()
            assertEquals(52, view.firstCount + view.secondCount + view.poolCount)
            assertEquals((0..51).toSet(), match.game.allCards())
            restored = if (view.revision == 20) WarMatch.decode(match.encode()) else restored?.reveal()
            restored?.let { assertEquals(view, it.game.view()) }
        }
        assertEquals(WarResultEvent(id, 60, 32, 20, WarResult(1, WarEnd.LIMIT)), match.event())
        assertEquals(match.event(), restored?.event())
        println("War: 60 turns, 32–20 cards, first wins. Saved at turn 20 and replay agreed at every subsequent turn.")
    }

    @Test fun resultAdapterAndHistoryAreIdempotentAndContainNoPrivateDeck() {
        val event = WarResultEvent("b50ba8a4-cd56-423d-9406-a2dd56ad212d", 60, 32, 20, WarResult(1, WarEnd.LIMIT))
        val recorded = emptyList<WarResultEvent>().recordWarOnce(event)
        assertSame(recorded, recorded.recordWarOnce(event))
        assertThrows(IllegalArgumentException::class.java) { recorded.recordWarOnce(event.copy(rounds = 61)) }
        assertEquals(event, WarResultEvent.decode(event.encode()))
        assertEquals(6, event.encode().split(':').size)
    }
}
