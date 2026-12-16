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
        assertEquals(listOf(5,5,5,5), h.view(0).counts)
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

    @Test fun estimateEditInvalidatesTheOfferPreservesTimeAndResumesPrivately() {
        val rules = TableRules(TableGame.MENFI,halfRule=HalfRule.CEIL,maxProposals=3)
        val m = TableMatch(rules,listOf("a","b","c","d"),List(4){false},false,initialDeck=deck)
        m.move(0,0,5); m.move(2,1,4)
        assertEquals(5,m.table.view(0).bid!!.fallback)
        m.move(2,2,7); m.second()
        val old = m.table.view(0)
        rejected { m.revise(1,3,7) }
        rejected { m.revise(0,3,23) }
        m.revise(0,3,6)
        assertEquals(19,m.remaining)
        assertNull(m.table.view(0).bid!!.proposal)
        assertEquals(6,m.table.view(2).bid!!.first.halves)
        assertNull(m.table.view(3).bid)
        rejected { m.move(0,old.revision,7) }
        val restored = TableMatch.decode(m.encode())
        assertEquals(3,restored.rules.maxProposals)
        assertEquals(HalfRule.CEIL, restored.rules.halfRule)
        assertEquals(m.table.view(2),restored.table.view(2))
        assertEquals(19,restored.remaining)
        restored.move(0,4,7)
        restored.move(2,5,7)
        assertEquals(7,restored.table.view(1).commitments[0])
        rejected { restored.revise(2,6,2) }
    }

    @Test fun proposalLimitAndBackwardCompatibleRoundingArePredictable() {
        val table = CardTable(TableRules(TableGame.MENFI,maxProposals=1),deck,0)
        table.put(5); table.put(4); table.put(7); table.put(6)
        assertEquals(4,table.view(0).commitments[0])
        for (total in 0..26) {
            val e = Estimate(total)
            assertEquals((total/2).coerceIn(3,13), Negotiation(e,null,null).fallback)
            assertEquals(((total+1)/2).coerceIn(3,13), Negotiation(e,null,null,HalfRule.CEIL).fallback)
        }
        val m = TableMatch(TableRules(TableGame.MENFI),listOf("a","b","c","d"),List(4){false},false,initialDeck=deck)
        val previous = org.json.JSONObject(m.encode())
        previous.remove("maxProposals"); previous.remove("halfRule")
        assertEquals(m.rules,TableMatch.decode(previous.toString()).rules)
    }

    @Test fun onlyOneConcurrentProposalForARevisionCanWin() {
        val t = menfi()
        t.put(5); t.put(4)
        val signal = java.util.concurrent.CountDownLatch(1)
        val accepted = java.util.concurrent.atomic.AtomicInteger()
        val threads = (3..13).map { n ->
            kotlin.concurrent.thread {
                signal.await()
                try { t.move(2,2,n); accepted.incrementAndGet() }
                catch (_:IllegalArgumentException) { /* obsolete */ }
            }
        }
        signal.countDown()
        threads.forEach { it.join() }
        assertEquals(1,accepted.get())
        assertEquals(3,t.revision)
        assertNull(t.view(1).bid)
    }

    @Test fun agreementReplayAcrossAllSeatsDirectionsAndPolicies() {
        for (first in 0..3) for (step in listOf(1,-1)) for (mode in BidMode.values())
            for (half in HalfRule.values()) for (maybe in 0..2) {
                val rules = TableRules(TableGame.MENFI, step=step, mode=mode, maybeHalf=maybe, halfRule=half)
                val m = TableMatch(rules, listOf("a","b","c","d"), List(4){false}, false,
                    initialDeck=deck, first=first)
                fun put(n: Int) = m.move(m.table.turn, m.table.revision, n)
                for (team in 0..1) {
                    val leader = (first + step * team + 4) % 4
                    assertEquals(leader, m.table.turn)
                    put(-1)
                    val partner = (leader + 2) % 4
                    assertEquals(partner, m.table.turn)
                    assertEquals(Estimate(maybe, true), m.table.view(partner).bid!!.first)
                    for (other in listOf((leader+1)%4, (leader+3)%4)) assertNull(m.table.view(other).bid)
                    put(9)
                    val expected = (9 + maybe + if (half == HalfRule.CEIL) 1 else 0) / 2
                    if (mode != BidMode.AUTO) {
                        assertEquals(if (mode == BidMode.CAPTAIN) leader else partner, m.table.turn)
                        assertEquals(expected, m.table.view(leader).bid!!.fallback)
                        repeat(rules.timeout) { m.second() }
                    }
                    assertEquals(expected, m.table.view(leader).commitments[leader % 2])
                    val restored = TableMatch.decode(m.encode())
                    repeat(4) { assertEquals(m.table.view(it), restored.table.view(it)) }
                }
                assertEquals(Phase.PLAY, m.table.view(first).phase)
                assertEquals(first, m.table.turn)
            }
    }

    @Test fun menfiMatchesPersistIndividualTricksAndTheConfiguredOvertimeBlock() {
        val zero=List(11){0}
        val scoring=MenfiRules(hands=1,success=zero,failure=zero,tieBreak=true,tieExtraHands=2,highWins=false)
        val rules=TableRules(TableGame.MENFI,mode=BidMode.AUTO,menfi=scoring)
        var match=TableMatch(rules,List(4){"s$it"},List(4){false},false,initialDeck=deck)
        fun playDeal() {
            while(true) {
                val v=match.table.view(match.table.turn)
                if(v.phase==Phase.END) break
                match.move(v.turn,v.revision,if(v.phase==Phase.ESTIMATE) 5 else v.legal.first())
            }
            val v=match.table.view(0)
            assertEquals(13,v.bySeat.sum())
            assertEquals(52,v.archive.flatMap { it.cards }.map { it.card }.distinct().size)
            assertEquals(listOf(5,5),v.commitments)
            for(i in 0..1) {
                assertEquals(v.wins[i],v.bySeat[i]+v.bySeat[i+2])
                assertEquals(v.wins[i]<5,v.unreachable(i))
            }
            assertEquals(zero.take(2),v.scores)
            match=TableMatch.decode(match.encode())
            assertEquals(v,match.table.view(0))
            assertEquals(scoring,match.rules.menfi)
            assertFalse(match.highWins)
        }
        playDeal()
        assertFalse(match.complete)
        match.nextDeal()
        playDeal()
        assertEquals(3,match.target)
        assertFalse(match.complete)
        assertTrue(MenfiEngine.isComplete(1,listOf(0,0),scoring.copy(tieBreak=false)))
    }
}
