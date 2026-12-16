package com.meysam.divanemtiaz

import org.junit.Test
import org.junit.Assert.*
import kotlin.random.Random

class StrategyTest {
    @Test fun pairedOpeningsAgainstBaseline() {
        for(level in Skill.values()) {
            var wins=0
            var ties=0
            repeat(80) { seed ->
                val b=LineBoard(BoardKind.THREE)
                val me=1+seed%2
                b.place(1,0,b.legal()[java.util.Random(56120L+seed/2).nextInt(9)])
                while(b.result==null) {
                    val move=if(b.turn==me) BoardStrategy.choose(b,level,10000) else b.pick()
                    assertTrue(move in b.legal())
                    b.place(b.turn,b.revision,move)
                }
                when(b.result) { 0 -> ties++; me -> wins++ }
            }
            println("$level win=$wins draw=$ties lost=${80-wins-ties}")
            if(level==Skill.SULTAN || level==Skill.MASTER) assertEquals(80,wins+ties)
        }
    }
    @Test fun sameObservationCannotDiscloseAnotherHand() {
        val deck=(0 until 52).shuffled(Random(421))
        val other=deck.toMutableList()
        for(i in 1 until 52 step 4) {
            other[i]=deck[i+1]
            other[i+1]=deck[i]
        }
        val r=TableRules(TableGame.HOKM,fixedSpades=true)
        val a=CardTable(r,deck,0).view(0)
        val b=CardTable(r,other,0).view(0)
        assertEquals(a,b)
        for(level in Skill.values()) {
            assertEquals(SeatStrategy.choose(a,level,10000),SeatStrategy.choose(b,level,10000))
            assertTrue(SeatStrategy.choose(a,level,0) in a.legal)
            assertTrue(SeatStrategy.choose(a,level) { true } in a.legal)
        }
        val evidence=a.copy(exposed=listOf(Played(3,1),Played(0,13),Played(1,0),Played(2,40)))
        assertTrue(0 in SeatStrategy.voids(evidence)[0])
        assertTrue(0 !in SeatStrategy.voids(evidence)[1])
    }
    @Test fun everySeatLevelFinishesEveryGame() {
        for(level in Skill.values()) for(g in TableGame.values()) {
            val r=TableRules(g,fixedSpades=true,step=-1,shalam=ShalamTable(joker=g==TableGame.SHALAM))
            val t=CardTable(r,r.deck.shuffled(Random(318)),2)
            while(t.view(t.turn).phase!=Phase.END) {
                val v=t.view(t.turn)
                val move=SeatStrategy.choose(v,level,6)
                assertTrue(move in v.legal)
                t.move(v.turn,v.revision,move)
                assertTrue(t.revision<150)
            }
            assertEquals(r.deck,t.inventory().sorted())
        }
    }
    @Test fun boardSearchUsesCopiesAndHonorsDeadline() {
        for(k in BoardKind.values()) for(s in Skill.values()) {
            val b=LineBoard(k)
            repeat(4) {
                val snapshot=b.snapshot()
                val x=BoardStrategy.choose(b,s,10)
                assertEquals(snapshot,b.snapshot())
                assertTrue(x in b.legal())
                assertTrue(BoardStrategy.choose(b,s,0) in b.legal())
                b.place(b.turn,b.revision,x)
            }
        }
    }
    @Test fun resolveForkAndBlockImmediateThreat() {
        val fork=LineBoard.restore("THREE:0,4,8")
        assertTrue(BoardStrategy.choose(fork,Skill.SULTAN,5000) in listOf(1,3,5,7))
        val danger=LineBoard.restore("FOUR:35,41,36,34,37")
        for(s in Skill.values().drop(1)) assertEquals(38, BoardStrategy.choose(danger,s,1000))
    }
    @Test fun levelPolicyAndOldSaves() {
        val config=ProState.configJson
        try {
            ProState.configJson="{}"
            assertEquals(3,Skill.values().count { ProState.access(it.key).allowed })
            ProState.configJson="""{"features":{"ai.master":{"mode":"free"},"ai.strong":{"mode":"disabled"}}}"""
            assertTrue(ProState.access(Skill.MASTER.key).allowed)
            assertFalse(ProState.access(Skill.STRONG.key).allowed)
        } finally { ProState.configJson=config }
        val m=TableMatch(TableRules(TableGame.HOKM),listOf("A","B","C","D"),listOf(false,true,true,true),false,skill=Skill.MASTER)
        assertEquals(Skill.MASTER,TableMatch.decode(m.encode()).skill)
        val legacy=org.json.JSONObject(m.encode())
        listOf("avatars","skill","shalamRules").forEach { legacy.remove(it) }
        assertEquals(Skill.NORMAL,TableMatch.decode(legacy.toString()).skill)
    }
}
