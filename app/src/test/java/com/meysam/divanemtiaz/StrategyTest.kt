package com.meysam.divanemtiaz

import org.junit.Test
import org.junit.Assert.*
import kotlin.random.Random

class StrategyTest {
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
