package com.meysam.divanemtiaz

import org.junit.Test
import org.junit.Assert.*
import kotlin.random.Random

class CourtExpansionTest {
    @Test fun allExposedIndicesRemainTouchable() {
        for(w in listOf(280,320,352,410,600)) for(n in 1..16) for(fanned in listOf(true,false)) {
            for(selected in listOf(null,0,n/2,n-1)) {
                val fan=FanLayout(w.toFloat(),1f,(0 until n).toList(),selected,fanned)
                for(card in fan.cards) {
                    val (x,y)=card.corner()
                    assertTrue(x in 0f..w.toFloat() && y in 0f..fan.height.toFloat())
                    assertEquals("width=$w n=$n raised=$selected fan=$fanned",card.id,fan.hit(x,y))
                    assertEquals(card.id,fan.index(card.x))
                }
            }
        }
    }
    @Test fun shalamVariantsReplayAndExactlyMatchExistingScoring() {
        var count=0
        for(joker in listOf(true,false)) for(black in listOf(true,false)) for(packet in listOf(1,4,6,12))
            for(positive in listOf(true,false)) for(special in listOf(0,5,10)) for(step in listOf(-1,1)) {
                val s=ShalamTable(joker,positive,packet,blackTwos=black)
                val rules=TableRules(TableGame.SHALAM,step=step,shalam=s)
                val t=TableMatch(rules,listOf("A","B","C","D"),List(4){false},false,
                    initialDeck=rules.deck.shuffled(Random(++count)), first=count%4,avatars=listOf(10009,10008,10003,10016))
                val bid=if(special==0) s.minimum else s.maximum+special
                val team=t.table.turn%2
                assertEquals(52,rules.deck.distinct().size)
                assertTrue(bid in t.table.view(t.table.turn).legal)
                t.move(t.table.turn,0,bid)
                while(t.table.view(0).phase!=Phase.END) {
                    val view=t.table.view(t.table.turn)
                    assertEquals(rules.deck,t.table.inventory().sorted())
                    t.move(view.turn,view.revision,if(view.phase==Phase.AUCTION) 0 else TableBot.choose(view))
                }
                val end=t.table.view(0)
                assertEquals(48,end.exposed.distinct().size)
                assertEquals(s.maximum,end.points.sum())
                val kind=when(special) { 5->RoundKind.SHALAM_SHELEM; 10->RoundKind.SHALAM_DOUBLE_SHELEM; else->RoundKind.SHALAM_HAND }
                val expected=ShalamEngine.scoreRound(Round(kind,emptyList(),contractTeam=team,bid=minOf(bid,s.maximum),
                    taken=end.points[1-team]),s.scoreRules(),listOf(0,0))
                assertEquals(expected,end.scores)
                if(positive) assertTrue(expected.all { it>=0 })
                val restored=TableMatch.decode(t.encode())
                assertEquals(t.avatars,restored.avatars)
                assertEquals(rules,restored.rules)
                assertEquals(end,restored.table.view(0))
            }
        assertEquals(192,count)
    }
    @Test fun jokerHasAnExplicitTrumpSuitAndRank() {
        for(trump in 0..3) {
            assertEquals(trump,Tricks.suit(52,trump))
            assertTrue(Tricks.power(53,0,trump)>Tricks.power(52,0,trump))
            assertTrue(Tricks.power(52,0,trump)>Tricks.power(trump*13+12,0,trump))
        }
        assertEquals(listOf(15,20),listOf(52,53).map(Tricks::points))
        assertEquals(54,(0..53).map(TableDesign::spoken).distinct().size)
        assertThrows(IllegalArgumentException::class.java) { ShalamTable(packet=5) }
    }
}
