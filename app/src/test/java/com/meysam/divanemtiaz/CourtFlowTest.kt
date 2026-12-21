package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class CourtFlowTest {
    private val names=listOf("A","B","C","D")
    private val robots=listOf(false,true,true,true)
    private fun shalam(seed:Int=5) = TableMatch(TableRules(TableGame.SHALAM,shalam=ShalamTable(minimum=100)),
        names,robots,false,initialDeck=(0..51).toList().shuffled(Random(seed)))

    @Test fun botsCompeteAfterHumanPassWithoutMakingThePasserCaller() {
        var raises=0
        var passes=0
        var allPassed=0
        val contracts=mutableSetOf<Int>()
        repeat(300) { seed ->
            val m=shalam(seed)
            m.move(0,0,0)
            val t=m.table
            while(t.view(t.turn).phase==Phase.AUCTION) {
                val v=t.view(t.turn)
                assertNotEquals(0,v.turn)
                val n=SeatStrategy.choose(v,Skill.NORMAL)
                if(n==0)passes++ else {
                    assertTrue(n>v.contract && n>=100)
                    if(v.contract>0)raises++
                }
                m.move(v.turn,v.revision,n)
                assertTrue(t.revision<=40)
            }
            val v=t.view(t.turn)
            if(v.phase==Phase.PICKUP) {
                assertEquals(v.turn,v.caller)
                assertNotEquals(0,v.caller)
                contracts.add(v.contract)
            } else {
                assertEquals(Phase.END,v.phase)
                allPassed++
            }
            assertEquals(t.auctionCalls,TableMatch.decode(m.encode()).table.auctionCalls)
        }
        println("300 auctions: raises=$raises passes=$passes allPassed=$allPassed contracts=$contracts")
        assertTrue(raises>30 && passes>0 && contracts.size>=5 && allPassed<100)
    }

    @Test fun discardsCommitOnceOrLeaveTheEntireHandUntouched() {
        val m=shalam()
        listOf(100,0,0,0,TAKE_KITTY).forEach { m.move(m.table.turn,m.table.revision,it) }
        val v=m.table.view(0)
        val four=v.hand.take(4)
        for(bad in listOf(four.take(3),four.take(3)+four.first(),four.take(3)+99)) {
            assertThrows(IllegalArgumentException::class.java){ m.discard(0,v.revision,bad) }
            assertEquals(v,m.table.view(0))
        }
        m.discard(0,v.revision,four)
        val after=m.table.view(0)
        assertEquals(Phase.TRUMP,after.phase)
        assertEquals(v.hand.drop(4),after.hand)
        assertEquals(after,TableMatch.decode(m.encode()).table.view(0))
        assertThrows(IllegalArgumentException::class.java){m.discard(0,v.revision,four)}
    }

    @Test fun estimatesStayWithinThePartnershipUnlessBothOptIn() {
        val m=TableMatch(TableRules(TableGame.MENFI),names,List(4){false},false)
        m.move(0,0,5,true)
        assertEquals(Estimate(5),m.estimatesFor(2)[0])
        assertNull(m.estimatesFor(1)[0])
        m.move(2,1,7,false)
        m.move(2,2,6)
        m.move(0,3,6)
        assertEquals(Estimate(7),m.estimatesFor(0)[2])
        assertTrue(m.estimatesFor(1).all { it==null })
        assertEquals(6,m.table.view(1).commitments[0])
    }
}
