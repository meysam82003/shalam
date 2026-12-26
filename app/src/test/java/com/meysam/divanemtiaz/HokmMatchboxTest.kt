package com.meysam.divanemtiaz

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HokmMatchboxTest {
    private val names=listOf("آوا","رضا","سارا","نیما")
    private fun game(first:Int=0,r:TableRules=TableRules(TableGame.HOKM))=
        TableMatch(r,names,List(4){false},false,manual=true,first=first)
    private fun restore(m:TableMatch)=TableMatch.decode(m.encode())

    @Test fun noScoreAtSixAndThirteenSticksConserved() {
        var m=game()
        assertEquals(13,m.tally.remaining)
        for(i in 0..11) {
            m.recordTrick(i%2)
            m=restore(m)
            assertEquals(12-i,m.tally.remaining)
            assertEquals(listOf(0,0),m.totals)
            assertTrue(m.ledger().isEmpty())
        }
        m.recordTrick(1)
        assertEquals(0,m.tally.remaining)
        assertEquals(listOf(0,1),restore(m).totals)
        assertEquals("برد عادی",m.tally.result(0))
        assertThrows(IllegalArgumentException::class.java){m.recordTrick(0)}
        m.undoTrick()
        assertEquals(listOf(0,0),m.totals)
        assertEquals(1,m.tally.remaining)
        m.recordTrick(0)
        assertEquals(listOf(1,0),m.totals)
    }

    @Test fun everyRulerBothDirectionsAndBothShutoutScores() {
        for(first in 0..3)for(step in listOf(1,-1))for(team in 0..1) {
            val r=TableRules(TableGame.HOKM,step=step,sweep=4,reverseSweep=5)
            val m=game(first,r)
            repeat(6) { m.recordTrick(team) }
            assertEquals(listOf(0,0),m.totals)
            m.recordTrick(team)
            val own=first%2==team
            assertEquals(if(own)"کوت" else "پرکوت",m.tally.result(first))
            assertEquals(if(own)4 else 5,m.totals[team])
            assertEquals(0,m.totals[1-team])
            val finished=m.tally
            m.nextDeal()
            val n=restore(m)
            assertEquals(13,n.tally.remaining)
            assertEquals(if(own)first else (first+step+4)%4,n.table.leader)
            val review=CourtReview.read(n.review().encode())
            assertEquals(finished,review.rounds.single().tally)
            n.undoTrick()
            assertEquals(first,n.table.leader)
            assertEquals(6,n.tally.count(team))
            assertEquals(1,n.round)
            assertEquals(listOf(0,0),n.totals)
            n.recordTrick(1-team)
            n.recordTrick(team)
            assertEquals(1,n.totals[team])
        }
    }

    @Test fun undoFinalPointSurvivesProcessRestart() {
        val m=game(2,TableRules(TableGame.HOKM,hokmTarget=3))
        repeat(7){m.recordTrick(1)}
        assertTrue(m.complete)
        val n=restore(m)
        assertEquals(listOf(0,3),n.totals)
        n.undoTrick()
        assertFalse(n.complete)
        repeat(6){n.undoTrick()}
        assertFalse(n.canUndoTrick)
        assertEquals(13,n.tally.remaining)
        assertThrows(IllegalArgumentException::class.java){ n.undoTrick() }
        repeat(7){n.recordTrick(0)}
        assertEquals(listOf(2,0),n.totals)
    }

    @Test fun previouslyScoredDealsDoNotInventTricks() {
        val m=game()
        m.referee(1,true)
        val n=restore(m)
        assertFalse(n.canUndoTrick)
        assertEquals(listOf(0,3),n.totals)
        n.nextDeal()
        n.recordTrick(0)
        val resumed=restore(n)
        resumed.undoTrick()
        assertFalse(resumed.canUndoTrick)
        assertEquals(listOf(0,3),resumed.totals)
    }

    @Test fun aPartialRoundCannotBeOverriddenOrRestoredWithADifferentWinner() {
        val m=game()
        repeat(6){m.recordTrick(0)}
        assertThrows(IllegalArgumentException::class.java){ m.referee(0,false) }
        m.recordTrick(0)
        m.nextDeal()
        val j=JSONObject(m.encode())
        j.getJSONArray("played").getJSONObject(0).put("hokmTricks","1111111")
        assertThrows(IllegalArgumentException::class.java){ TableMatch.decode(j.toString()) }
    }

    @Test fun invalidTracesAndConflictingResultsRejected() {
        for(s in listOf("00000001","11111111","0000000","001x","01010101010101")) {
            val j=JSONObject(game().encode()).put("hokmTricks",s)
            assertThrows(IllegalArgumentException::class.java){ TableMatch.decode(j.toString()) }
        }
        val m=TableMatch(TableRules(TableGame.HOKM),names,List(4){false},false)
        assertThrows(IllegalArgumentException::class.java){m.recordTrick(1)}
        assertThrows(IllegalArgumentException::class.java){m.undoTrick()}
    }
}
