package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class TableCoverTest {
    private val humans = List(4) { false }
    private fun match(rules: TableRules, bots: List<Boolean> = humans, network: Boolean = true) =
        TableMatch(rules, listOf("ایلیا", "نازنین", "علی", "لیلا"), bots, false,
            initialDeck = rules.deck.shuffled(Random(51)), network = network)

    private fun rejected(action: () -> Unit) = assertThrows(IllegalArgumentException::class.java, action)

    private fun TableMatch.finishDeal() {
        while (table.view(0).phase != Phase.END) {
            val view = table.view(table.turn)
            assertTrue(view.revision < 150)
            move(view.turn, view.revision, TableBot.choose(view))
        }
    }

    @Test fun disconnectedSeatLosesReadAndCommandAccessWithoutAChangeOfTurn() {
        val rules = TableRules(TableGame.HOKM, fixedSpades = true, hokmTarget = 1)
        val m = match(rules)
        m.move(0, 0, m.table.view(0).legal.first())
        val old = SeatPacket.forSeat(m, 1)
        val command = old.command(old.view.legal.first())
        val before = List(4) { m.table.view(it) }
        m.cover(1)
        for (host in listOf(m, TableMatch.decode(m.encode()))) {
            assertEquals(humans, host.bots)
            assertEquals(listOf(false, true, false, false), host.controllers)
            rejected { host.cover(1) }
            rejected { SeatPacket.forSeat(host, 1) }
            rejected { SeatPacket.accept(host, 1, command) }
            assertEquals(before, List(4) { host.table.view(it) })
            val remaining = SeatPacket.forSeat(host, 2)
            assertEquals(host.controllers, remaining.bots)
            assertEquals(before[2].hand, remaining.view.hand)
            assertFalse(JSONObject(remaining.encode()).has("coveredAt"))
            host.finishDeal()
            assertTrue(host.complete)
            rejected { host.cover(3) }
            assertEquals(ClubMode.ROBOT, host.review().mode)
            val finished = TableMatch.decode(host.encode())
            assertEquals(host.controllers, finished.controllers)
            assertEquals(host.ledger(), finished.ledger())
        }
    }

    @Test fun originalConsentSurvivesReplacementButPrivateBidsStayPrivate() {
        val rules = TableRules(TableGame.MENFI, mode = BidMode.AUTO)
        for (consent in listOf(true, false)) {
            val m = match(rules)
            m.move(0, 0, 6, true)
            m.move(2, 1, -1, consent)
            m.cover(2)
            m.move(1, 2, 4)
            m.cover(1)
            m.move(3, 3, 5, true)
            val expected = if (consent) listOf(Estimate(6), null, Estimate(1, true), null) else List(4) { null }
            val restored = TableMatch.decode(m.encode())
            assertEquals(expected, restored.announcements())
            assertEquals(expected, SeatPacket.forSeat(restored, 3).announced)
            assertNull(SeatPacket.forSeat(restored, 0).view.bid)
            assertEquals(m.controllers, restored.controllers)
        }
    }

    @Test fun replacementCannotGiveConsentOrRewriteAHumanEstimate() {
        val m = match(TableRules(TableGame.MENFI))
        m.move(0, 0, 6, true)
        m.cover(2)
        rejected { m.move(2, 1, 3, true) }
        m.move(2, 1, 3)
        m.second()
        val r = TableMatch.decode(m.encode())
        assertEquals(m.remaining, r.remaining)
        assertEquals(m.table.view(2), r.table.view(2))
        rejected { r.revise(2, 2, 4) }
        r.move(2, 2, 4)
        r.move(0, 3, 4)
        r.finishDeal()
        assertTrue(r.announcements().all { it == null })
    }

    @Test fun multipleReplacementsSurviveDealBoundaryAndHostRestart() {
        for (game in TableGame.values()) {
            val rules = TableRules(game, step = -1, shalam = ShalamTable(joker = true))
            val m = match(rules)
            m.cover(2)
            m.cover(3)
            m.finishDeal()
            m.nextDeal()
            val r = TableMatch.decode(m.encode())
            assertEquals(2, r.round)
            assertEquals(listOf(false, false, true, true), r.controllers)
            assertEquals(m.ledger(), r.ledger())
            assertEquals(m.table.view(2), r.table.view(2))
            r.cover(1)
            r.finishDeal()
            val recovered = TableMatch.decode(r.encode())
            assertEquals(listOf(false, true, true, true), recovered.controllers)
            assertEquals(r.ledger(), recovered.ledger())
            assertEquals(m.id, recovered.id)
        }
    }

    @Test fun rejectsInvalidSeatOrSaveBoundaryAndReadsOldSaves() {
        val rules = TableRules(TableGame.MENFI)
        rejected { match(rules, network = false).cover(1) }
        val m = match(rules, listOf(false, true, false, false))
        for (seat in listOf(-1, 0, 1, 4)) rejected { m.cover(seat) }
        m.move(0, 0, 6)
        m.move(2, 1, 3, true)
        val old = JSONObject(m.encode())
        old.remove("coveredAt")
        assertEquals(m.bots, TableMatch.decode(old.toString()).controllers)
        for (invalid in listOf("[0,-1,-1,-1]", "[-1,0,-1,-1]", "[-1,-1,1,-1]",
            "[-1,-1,3,-1]", "[-1,-1,-2,-1]", "[-1,-1,1.5,-1]", "[-1,-1,-1]")) {
            old.put("coveredAt", JSONArray(invalid))
            rejected { TableMatch.decode(old.toString()) }
        }
    }
}
