package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test

class HezarLocalModelTest {
    private fun roster(n:Int=4,rules:HezarLocalRules=HezarLocalRules(),dealer:Int=n-1,mode:String="local")=
        HezarRoster(List(n){"player ${it+1}"},List(n){it},List(n){false},rules,mode,dealer=dealer)
    private fun deck(r:HezarRoster,first:List<List<Int>>,center:Int):List<Int> {
        val fixed=first.flatten()+center
        require(fixed.toSet().size==fixed.size)
        val unused=(0 until r.rules.totalCards).filter{it !in fixed}.toMutableList()
        val shares=first.map{h->h+List(6-h.size){unused.removeAt(0)}}
        val order=List(r.names.size){(r.dealer+it+1)%r.names.size}
        return unused+ (order.flatMap{shares[it]}+center).asReversed()
    }
    private fun play(m:HezarMatch,seat:Int,card:Int,action:HezarAction) {
        val v=m.view(seat);m.move(seat,v.rev,v.legal.single{it.card==card && it.action==action})
        assertTrue(m.conservesCards())
    }
    private fun reject(call:()->Unit) {try{call();fail("invalid action accepted")}catch(_:IllegalArgumentException){}}
    @Test fun packetSwitchOnlyAtWholeShareBoundary() {
        val plan=HezarDealPlanner.plan((0..11).toList(),(100..119).toList(),(0..5).toList(),4)
        assertNull(plan.shortage)
        assertEquals(listOf(11,10,9,8),plan.shares[0]);assertEquals(listOf(3,2,1,0),plan.shares[2])
        assertEquals(listOf(119,118,117,116),plan.shares[3]);assertEquals(8,plan.middle.size)
        val short=HezarDealPlanner.plan((0..13).toList(),(100..119).toList(),(0..5).toList(),4)
        assertEquals(HezarShortage.PARTIAL_STOCK,short.shortage);assertEquals(3,short.shortageSeat)
        assertEquals((0..13).toList(),short.stock);assertTrue(short.shares.isEmpty())
        val middleShort=HezarDealPlanner.plan((0..11).toList(),(100..110).toList(),(0..5).toList(),4)
        assertEquals(HezarShortage.SHORT_MIDDLE,middleShort.shortage);assertEquals(5,middleShort.shortageSeat)
        assertEquals((0..11).toList(),middleShort.stock);assertEquals((100..110).toList(),middleShort.middle)
    }
    @Test fun initialDealAndUniqueJokers() {
        val r=roster(6,HezarLocalRules(decks=2,jokers=5,team=true),dealer=3)
        val m=HezarMatch(r)
        assertEquals(4,m.turn);assertEquals(4,m.starter);assertEquals(3,m.roster.dealer)
        val h=(0..5).flatMap{m.view(it).hand}
        assertEquals(36,h.size);assertEquals(h.size,h.toSet().size)
        assertEquals(72,m.view(0).stockCount);assertEquals(1,m.view(0).middleCount)
        assertTrue(m.conservesCards());assertEquals(40,m.points(104));assertEquals(40,m.points(108))
        assertEquals(5,m.points(0));assertEquals(10,m.points(8));assertEquals(20,m.points(12))
        assertTrue(m.view(-1).hand.isEmpty());assertTrue(m.view(-1).legal.isEmpty())
        assertTrue(m.view(0).legal.isEmpty())
    }
    @Test fun allInitiallyExposedMatchingSourcesCapturedOwnAndAllyWithoutCascade() {
        val r=roster(4,HezarLocalRules(decks=2,team=true))
        // top 2. P0 captures 2; P1 drops 3; P2 captures 3; P3 drops 2.
        // P0 captures 3 and covers own twos; P1 captures middle 2; P2 captures 3
        // from P0 revealing 2; P3 drops 2; P0 takes all exposed twos including own.
        val d=deck(r,listOf(listOf(0,1,52),listOf(14,26),listOf(27,40),listOf(13,65)),39)
        val m=HezarMatch(r,initialDeck=d)
        play(m,0,0,HezarAction.MIDDLE);play(m,1,14,HezarAction.DROP)
        play(m,2,27,HezarAction.MIDDLE);play(m,3,13,HezarAction.DROP)
        play(m,0,1,HezarAction.RAID);assertEquals(listOf(1,27,14).toSet(),m.view(0).exposed[0].toSet())
        play(m,1,26,HezarAction.MIDDLE);play(m,2,40,HezarAction.RAID)
        assertEquals(setOf(0,39),m.view(0).exposed[0].toSet())
        play(m,3,65,HezarAction.DROP);play(m,0,52,HezarAction.MIDDLE)
        assertEquals(setOf(0,39,13,26,65,52),m.view(0).exposed[0].toSet())
        assertTrue(m.view(0).exposed[1].isEmpty());assertEquals(4,m.view(0).capturedCounts[2])
        assertEquals(6,m.view(0).capturedCounts[0]);assertTrue(m.view(0).middleTop==null)
    }
    @Test fun voluntaryDropIsIrreversibleAndAllContiguousMiddleTaken() {
        val r=roster();val m=HezarMatch(r,initialDeck=deck(r,listOf(listOf(0),listOf(13),listOf(26),emptyList()),39))
        val old=m.rev;play(m,0,0,HezarAction.DROP)
        reject{m.move(0,old,HezarMove(0,HezarAction.MIDDLE))}
        play(m,1,13,HezarAction.DROP);play(m,2,26,HezarAction.MIDDLE)
        assertEquals(setOf(0,13,26,39),m.view(2).exposed[2].toSet());assertNull(m.view(2).middleTop)
    }
    @Test fun coveredRanksNotLegalAndJokerOnlyMatchesJoker() {
        val r=roster(4,HezarLocalRules(decks=2,jokers=2))
        val m=HezarMatch(r,initialDeck=deck(r,listOf(listOf(0,104),listOf(13),listOf(105),emptyList()),39))
        play(m,0,0,HezarAction.MIDDLE)
        assertFalse(m.view(1).legal.any{it.card==13 && it.action==HezarAction.MIDDLE})
        assertTrue(m.view(1).legal.any{it.card==13 && it.action==HezarAction.RAID})
        play(m,1,13,HezarAction.DROP)
        val v=m.view(2);assertEquals(listOf(HezarMove(105,HezarAction.DROP)),v.legal.filter{it.card==105})
        play(m,2,105,HezarAction.DROP)
    }
    @Test fun dealPausedAndRefereeChoosesValidPacket() {
        val r=roster(6,HezarLocalRules(packet=4))
        val m=HezarMatch(r)
        repeat(36){val v=m.view(m.turn);m.move(v.seat,v.rev,v.legal.first{it.action==HezarAction.DROP})}
        val v=m.view(0)
        assertEquals(HezarShortage.PARTIAL_STOCK,v.shortage);assertEquals(15,v.stockCount);assertEquals(37,v.middleCount)
        val raw=m.encode()
        reject{m.resumeWithPacket(v.rev,6)}
        assertEquals(raw,m.encode())
        // 15 % 2 !=0 but whole table shares 12 can be dealt without crossing source.
        m.resumeWithPacket(v.rev,2)
        assertEquals(2,m.view(0).packetSize);assertEquals(3,m.view(0).stockCount)
        assertEquals(List(6){2},m.view(0).counts);assertTrue(m.conservesCards())
        assertEquals(m.view(0),HezarMatch.decode(m.encode()).view(0))
    }
    @Test fun finalMiddleUnscoredPenaltyAndFixedDealerRotatingStarter() {
        val r=roster(2,HezarLocalRules(jokers=1,packet=2,target=1000,roundLimit=3),dealer=0)
        val m=HezarMatch(r)
        repeat(2){
            val expectedStarter=(1+it)%2
            assertEquals(expectedStarter,m.starter);assertEquals(0,m.roster.dealer)
            while(!m.ended && m.shortage==null){val v=m.view(m.turn);m.move(v.seat,v.rev,v.legal.first{it.action==HezarAction.DROP})}
            assertTrue(m.ended);assertEquals(listOf(-50,-50),m.ledger.last());assertEquals(53,m.view(0).middleCount)
            val snapshot=HezarMatch.decode(m.encode())
            assertEquals(m.view(0),snapshot.view(0));assertTrue(snapshot.conservesCards())
            assertFalse(snapshot.reviewFrame(snapshot.rev).view.hand.isNotEmpty())
            m.next(m.rev)
        }
        assertEquals(1,m.starter);assertEquals(0,m.roster.dealer)
    }
    @Test fun teamPenaltyAndPrivateReplay() {
        val r=roster(4,HezarLocalRules(jokers=5,packet=2,team=true))
        val m=HezarMatch(r)
        while(!m.ended && m.shortage==null){val v=m.view(m.turn);m.move(v.seat,v.rev,v.legal.first{it.action==HezarAction.DROP})}
        assertTrue(m.ended);assertEquals(listOf(-100,-100),m.sideTotals);assertEquals(listOf(-50,-50,-50,-50),m.ledger.last())
        val restored=HezarMatch.decode(m.encode());assertEquals(m.view(2),restored.view(2));assertTrue(m.isPrefixOf(restored))
        for(i in 0..m.rev){val f=m.reviewFrame(i);assertTrue(f.view.hand.isEmpty());assertTrue(f.view.legal.isEmpty())}
    }
    @Test fun networkRosterLockSeatAndRevisionAreAuthoritative() {
        val m=HezarMatch(roster(mode="network"));val v=m.view(m.turn)
        reject{m.move(v.seat,v.rev,v.legal.first())}
        m.lockRoster();reject{m.move((v.seat+1)%4,v.rev,v.legal.first())};reject{m.move(v.seat,v.rev+1,v.legal.first())}
        m.move(v.seat,v.rev,v.legal.first());reject{m.move(v.seat,v.rev,v.legal.first())}
        assertEquals(m.view(1),HezarMatch.decode(m.encode()).view(1))
    }
}
