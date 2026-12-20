package com.meysam.divanemtiaz

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class SevenModelTest {
    private fun roster(n:Int=3,r:SevenRules=SevenRules(rounds=1),mode:String="local") =
        SevenRoster(List(n){"Player "+it},List(n){10001+it},List(n){false},r,mode)
    private fun rig(h:List<List<Int>>,top:Int,r:SevenRules=SevenRules(rounds=1)):SevenMatch {
        val deal=(0..6).flatMap { k->h.map { it[k] } }+top
        require(deal.size==deal.toSet().size)
        val cards=(0 until if(h.size>=6) 104 else 52).filterNot { it in deal }
        return SevenMatch(roster(h.size,r),initialDeck=cards+deal.reversed())
    }
    private fun play(m:SevenMatch,card:Int,suit:Int=-1,target:Int=-1,call:Boolean=false) {
        m.move(m.turn,m.rev,SevenMove(card,suit,target,call))
    }
    @Test fun replayBoundaryShowsOnlyPublicStateWithoutChangingLiveGame() {
        val m=rig(listOf(listOf(5,1,2,3,4,6,7),listOf(18,14,15,16,17,19,20),
            listOf(27,28,29,30,32,33,34)),0)
        val before=m.reviewFrame(0)
        assertEquals(0,before.view.top)
        assertNull(before.action)
        play(m,5);play(m,18)
        val saved=m.encode()
        val first=m.reviewFrame(1)
        assertEquals(5,first.view.top)
        assertEquals(2,first.view.debt)
        assertEquals(0,first.action?.seat)
        assertTrue(first.view.hand.isEmpty());assertTrue(first.view.legal.isEmpty())
        val end=m.reviewFrame(m.rev)
        assertEquals(m.view(0).copy(hand=emptyList(),legal=emptyList()),end.view)
        assertEquals(saved,m.encode())
        assertThrows(IllegalArgumentException::class.java){m.reviewFrame(m.rev+1)}
    }
    @Test fun stackingSevenDrawsExactlyDebtAndRejectsOutOfTurn() {
        val m=rig(listOf(listOf(5,1,2,3,4,6,7),listOf(18,14,15,16,17,19,20),
            listOf(27,28,29,30,32,33,34)),0)
        assertThrows(IllegalArgumentException::class.java){m.move(1,m.rev,SevenMove(18))}
        play(m,5);assertEquals(2,m.view(1).debt)
        play(m,18); assertEquals(4,m.view(2).debt)
        assertEquals(listOf(SevenMove(-1)),m.view(2).legal)
        play(m,-1)
        assertEquals(11,m.view(2).hand.size)
        assertEquals(0,m.view(0).debt);assertEquals(0,m.turn)
        assertTrue(m.conservesCards())
    }
    @Test fun jackChangesSuitEightKeepsTurnTenReversesAceSkipsAndTwoGifts() {
        val m=rig(listOf(listOf(6,8,9,10,11,12,0),listOf(13,14,15,16,17,18,19),
            listOf(26,27,28,29,30,31,32)),1)
        play(m,6);assertEquals(0,m.turn)
        play(m,8);assertEquals(2,m.turn);assertEquals(-1,m.view(2).direction)
        // Seat 2 cannot match a spade 10, so draw and pass if needed.
        play(m,-1);play(m,-2);assertEquals(1,m.turn)
        play(m,-1);play(m,-2);assertEquals(0,m.turn)
        play(m,12);assertEquals(1,m.turn)
        play(m,-1);play(m,-2);assertEquals(0,m.turn)
        play(m,0,target=2);assertEquals(9,m.view(2).counts[2])
        assertTrue(m.conservesCards())
        val j=rig(listOf(listOf(9,1,2,3,4,6,7),listOf(13,14,15,16,17,19,20),
            listOf(27,28,29,30,32,33,34)),0)
        assertThrows(IllegalArgumentException::class.java){play(j,9)}
        play(j,9,suit=1)
        assertEquals(1,j.view(1).suit)
        assertTrue(j.view(1).legal.any { it.card==14 })
    }
    @Test fun lastCallPenaltyAndNoStackPreset() {
        val n=6
        val eights=(0 until 8).map { 6+13*it }
        val spare=(0..103).filterNot { it in eights }
        val hands=listOf(eights.take(7))+List(n-1){i->spare.subList(i*7,(i+1)*7)}
        val announced=rig(hands,eights.last())
        val missed=rig(hands,eights.last())
        repeat(5) {
            play(announced,eights[it]);play(missed,eights[it])
        }
        assertEquals(2,announced.view(0).hand.size)
        play(announced,eights[5],call=true)
        play(missed,eights[5])
        assertEquals(1,announced.view(0).hand.size)
        assertEquals(3,missed.view(0).hand.size)
        play(announced,eights[6])
        assertTrue(announced.complete)
        assertEquals(listOf(0),announced.winners)
        val forced=rig(listOf(listOf(5,1,2,3,4,6,7),listOf(18,14,15,16,17,19,20),
            listOf(27,28,29,30,32,33,34)),0,SevenRules(rounds=1,stack=false))
        play(forced,5)
        assertEquals(listOf(SevenMove(-1)),forced.view(1).legal)
        play(forced,-1)
        assertEquals(9,forced.view(1).hand.size)
    }
    @Test fun fullMatchesFromTwoThroughSevenSeatsConserveCardsAndReplay() {
        for(n in 2..7) for(seed in 0..3) {
            var m=SevenMatch(roster(n,SevenRules(rounds=2,stack=seed%2==0,doubleJack=seed%2==1)),
                initialDeck=(0 until if(n>=6)104 else 52).shuffled(Random(seed*11+n)))
            repeat(5000) { i ->
                if(!m.complete) {
                    if(m.ended) m.next(m.rev) else {
                        val v=m.view(m.turn)
                        val action=SevenBot.choose(v,Skill.STRONG,0)
                        assertTrue(action in v.legal)
                        m.move(v.seat,v.rev,action)
                    }
                    assertTrue(m.conservesCards())
                    // The publicly known face-up discard excludes the private hand.
                    // This invariant holds even after a stock recycle and across rounds.
                    val public=m.view(0)
                    assertEquals(if(n>=6) 104 else 52,public.counts.sum()+public.stock+public.recent.size)
                    assertEquals(public.top,public.recent.last())
                    assertEquals(public.recent.size,public.recent.distinct().size)
                    for(seat in 0 until n) assertTrue(m.view(seat).hand.none { it in public.recent })
                    if(i%70==0) {
                        val restored=SevenMatch.decode(m.encode())
                        for(seat in 0 until n) assertEquals(m.view(seat),restored.view(seat))
                        assertTrue(m.isPrefixOf(restored))
                        m=restored
                    }
                }
            }
            assertTrue("n="+n+" seed="+seed,m.complete)
            assertEquals(2,m.ledger.size)
            assertTrue(m.winners.isNotEmpty())
            assertFalse(JSONObject(m.archive()).has("orders"))
            assertFalse(JSONObject(m.archive()).has("journal"))
        }
    }
    @Test fun manualEliminationAndDeadlineSave() {
        val m=SevenMatch(roster(3,SevenRules(limit=20,eliminate=true),"manual"))
        m.record(0,listOf(0,22,10))
        assertEquals(listOf(false,true,false),m.out)
        assertFalse(m.complete)
        val restored=SevenMatch.decode(m.encode())
        restored.next(restored.rev)
        assertThrows(IllegalArgumentException::class.java){restored.record(restored.rev,listOf(0,1,15))}
        restored.record(restored.rev,listOf(0,0,15))
        assertEquals(listOf(0),restored.winners)
        assertTrue(restored.complete)
        assertTrue(m.isPrefixOf(restored))
    }
    @Test fun everySkillFinishesPairedGamesWithoutAccessToOpponentHand() {
        for(skill in Skill.values()) {
            var wins=0;var penalty=0
            repeat(8) { i ->
                val seat=i%2
                val m=SevenMatch(roster(2),initialDeck=(0..51).shuffled(Random(700+i/2)))
                var moves=0
                while(!m.complete && moves++<2000) {
                    val v=m.view(m.turn)
                    val decision=SevenBot.choose(v,if(m.turn==seat) skill else Skill.EASY,15)
                    m.move(v.seat,v.rev,decision)
                    assertTrue(m.conservesCards())
                }
                assertTrue("level "+skill+" never ended",m.complete)
                if(seat in m.winners) wins++
                penalty+=m.totals[seat]
            }
            // Comparative evidence, not a statistically significant ranking claim.
            println(skill.name+" against EASY: "+wins+"/8 wins; "+penalty+" penalty")
        }
    }
    @Test fun robotLevelsOnlyChooseVisibleLegalActionsAndHonorCancellation() {
        val m=SevenMatch(roster(7),initialDeck=(0..103).shuffled(Random(17)))
        val v=m.view(m.turn)
        for(skill in Skill.values()) {
            assertTrue(SevenBot.choose(v,skill,1){true} in v.legal)
            assertTrue(SevenBot.choose(v,skill,15) in v.legal)
        }
        assertTrue(m.view(1).legal.isEmpty())
        assertTrue(m.view(0).hand.intersect(m.view(1).hand.toSet()).isEmpty())
    }
}
