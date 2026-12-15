package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class CardTableTest {
    private val deck = (0..51).toList()
    private fun CardTable.put(n: Int) = move(turn, revision, n)
    private fun menfi(mode: BidMode = BidMode.BOTH) = CardTable(TableRules(TableGame.MENFI, mode = mode), deck, 0)
    private fun rejected(action: () -> Unit) = assertThrows(IllegalArgumentException::class.java, action)

    @Test fun privateAgreementAndStalePackets() {
        val t = menfi()
        t.put(5)
        assertNull(t.view(1).bid)
        assertEquals(Estimate(5), t.view(2).bid!!.first)
        rejected { t.move(0, 1, 4) }
        rejected { t.put(22) }
        t.put(4)
        assertEquals(4, t.view(0).bid!!.fallback)
        t.put(5)
        t.put(7)
        rejected { t.move(2, 2, 5) }
        t.put(7)
        assertEquals(listOf(7, null), t.view(1).commitments)
        assertNull(t.view(0).bid)
        rejected { t.expire(5) }
        t.put(-1)
        assertTrue(t.view(3).bid!!.first.uncertain)
        t.put(0)
        t.expire(t.revision)
        assertEquals(listOf(7,3), t.view(0).commitments)
    }

    @Test fun timeoutAndModes() {
        val t = menfi()
        t.put(5)
        rejected { t.expire(1) }
        t.put(4)
        t.put(7)
        t.expire(3)
        assertEquals(4, t.view(1).commitments[0])
        val c = menfi(BidMode.CAPTAIN)
        c.put(0); c.put(26)
        assertEquals(0, c.turn)
        c.put(13)
        assertEquals(13, c.view(1).commitments[0])
        val a = menfi(BidMode.AUTO)
        a.put(5); a.put(4)
        assertEquals(4, a.view(0).commitments[0])
    }

    @Test fun followSuitAndFiveCardChoice() {
        val h = CardTable(TableRules(TableGame.HOKM), deck, 0)
        assertEquals(5, h.view(0).hand.size)
        h.put(0)
        h.put(0)
        rejected { h.put(13) }
        assertEquals(listOf(1,5,9), h.view(1).legal)
        val fixed = CardTable(TableRules(TableGame.HOKM, fixedSpades = true), deck, 0)
        assertEquals(0, fixed.view(0).trump)
        assertEquals(Phase.PLAY, fixed.view(0).phase)
        assertEquals(listOf(0,3), Tricks.hokmScore(0,1,true,fixed.rules))
    }

    @Test fun seededGamesConserveCardsAndReachTerminal() {
        for (game in TableGame.values()) repeat(80) { seed ->
            val t = CardTable(TableRules(game, step = if (seed % 2 == 0) 1 else -1),
                deck.shuffled(Random(seed)), seed % 4, seed)
            while (true) {
                val v = t.view(t.turn)
                assertEquals(deck, t.inventory().sorted())
                assertTrue(t.view((t.turn + 1) % 4).legal.isEmpty())
                if (v.phase == Phase.END) {
                    assertNotNull(v.scores)
                    if (game == TableGame.SHALAM && v.contract != 0) assertEquals(165, v.points.sum())
                    if (game == TableGame.MENFI) assertEquals(13, v.wins.sum())
                    rejected { t.put(0) }
                    break
                }
                assertTrue(t.revision < 100)
                t.put(TableBot.choose(v))
            }
        }
    }

    @Test fun restoreEveryPhaseAndManualScore() {
        val names = listOf("آوا", "مینا", "کیان", "رضا")
        val bots = listOf(false, true, true, true)
        for (game in TableGame.values()) {
            val m = TableMatch(TableRules(game), names, bots, true, initialDeck = deck.shuffled(Random(99)))
            while (m.table.view(0).phase != Phase.END) {
                val v = m.table.view(m.table.turn)
                if (v.phase == Phase.AGREE) repeat(20) { m.second() }
                else m.move(v.turn, v.revision, TableBot.choose(v))
                val resumed = TableMatch.decode(m.encode())
                repeat(4) { assertEquals(m.table.view(it), resumed.table.view(it)) }
            }
            m.nextDeal()
            assertEquals(m.ledger(), TableMatch.decode(m.encode()).ledger())
        }
        val ref = TableMatch(TableRules(TableGame.HOKM, hokmTarget = 3), names, List(4) { false }, false, true)
        ref.referee(1, true)
        assertTrue(TableMatch.decode(ref.encode()).complete)
        assertEquals(listOf(0, 3), ref.totals)
        rejected { ref.nextDeal() }
    }
}
