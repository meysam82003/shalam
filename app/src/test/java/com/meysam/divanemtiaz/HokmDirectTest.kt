package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test

class HokmDirectTest {
    private val names=listOf("آوا","رضا","سارا","نیما")
    private fun game(first:Int=0,r:TableRules=TableRules(TableGame.HOKM))=
        TableMatch(r,names,List(4){false},false,true,first=first)
    private fun restore(m:TableMatch)=TableMatch.decode(m.encode())
    private class Store:KeyValueStore {
        private val data=mutableMapOf<String,String>()
        override fun get(key:String)=data[key]
        override fun write(changes:Map<String,String?>) {
            changes.forEach { (k,v)->if(v==null)data.remove(k) else data[k]=v }
        }
    }

    @Test fun directResultAndUndoForEachRulerDirectionAndType() {
        for(first in 0..3)for(step in listOf(1,-1))for(team in 0..1)for(sweep in listOf(false,true)) {
            val m=game(first,TableRules(TableGame.HOKM,step=step,sweep=4,reverseSweep=5))
            val own=team==first%2
            val pts=if(!sweep)1 else if(own)4 else 5
            m.awardHokm(team,sweep)
            val n=restore(m)
            assertEquals(2,n.round)
            assertEquals(if(own)first else (first+step+4)%4,n.table.leader)
            assertEquals(pts,n.totals[team])
            assertEquals(sweep,n.lastManualSweep)
            assertEquals(sweep,CourtReview.read(n.review().encode()).rounds.single().manualSweep)
            n.undoResult()
            assertEquals(first,n.table.leader)
            assertEquals(1,n.round)
            assertFalse(n.canUndoResult)
            assertEquals(listOf(0,0),n.totals)
        }
    }
    private fun nineThree(m:TableMatch) {
        repeat(6){m.awardHokm(0,false)}
        repeat(3){m.awardHokm(1,false)}
        assertEquals(0,rackSize(m.totals[0]))
        assertEquals(3,rackSize(m.totals[1]))
        assertFalse(m.complete)
        m.awardHokm(0,true)
        assertTrue(m.complete)
        assertEquals(listOf(9,3),m.totals)
    }
    @Test fun overflowRuleDefaultAndReversal() {
        assertFalse(TableRules(TableGame.HOKM).exactHokm)
        for(exact in listOf(false,true)) {
            val m=game(r=TableRules(TableGame.HOKM,exactHokm=exact))
            nineThree(m)
            val n=restore(m)
            assertEquals(exact,n.overshot)
            assertEquals(!exact,n.highWins)
            n.undoResult()
            assertEquals(listOf(6,3),n.totals)
            assertFalse(n.complete)
            assertEquals(1,n.table.leader)
            n.awardHokm(0,false)
            assertTrue(n.complete && n.highWins)
            assertEquals(listOf(7,3),n.totals)
        }
    }
    @Test fun fiveToEightSixToEightAndFiveToSeven() {
        for(i in 0..21)assertEquals(if(i<=5)i else 0,rackSize(i))
        for(initial in listOf(5,6))for(own in listOf(true,false)) {
            val m=game(r=TableRules(TableGame.HOKM,exactHokm=true))
            repeat(initial){m.awardHokm(0,false)}
            if(!own)m.awardHokm(1,false)
            m.awardHokm(0,true)
            assertEquals(initial+if(own)2 else 3,m.totals[0])
            assertEquals(initial==5 && own,m.highWins)
            assertTrue(m.complete)
        }
    }
    @Test fun leagueCreditsCorrectWinnerOnceAndSurvivesBackup() {
        for(exact in listOf(true,false)) {
            val store=Store()
            val leagues=HokmLeagues(store)
            val c=HokmLeague("لیگ",listOf(CupEntry("یک",listOf("آوا","سارا")),CupEntry("دو",listOf("رضا","نیما"))),
                TableRules(TableGame.HOKM,exactHokm=exact))
            leagues.create(c)
            val b=leagues.state(c).boards.single()
            assertEquals(names,c.players(b))
            val m=TableMatch(c.rules,c.players(b),List(4){false},false,true,id=c.key(b))
            nineThree(m)
            assertNull(leagues.state(c).champion)
            repeat(2){CourtBook(store).finish(m,55L)}
            val target=Store()
            val json=GameRepository(store).exportBackup()
            repeat(2){GameRepository(target).importBackup(json,false)}
            val book=HokmLeagues(target)
            val state=book.state(book.read(c.id))
            assertEquals(if(exact)1 else 0,state.champion)
            assertEquals(3,state.tables.single().sumOf { it.points })
            assertEquals(listOf(9,3),book.result(c,b)!!.total(10))
        }
    }
}
