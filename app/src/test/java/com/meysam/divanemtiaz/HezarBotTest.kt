package com.meysam.divanemtiaz

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class HezarBotTest {
    private fun make(seed:Int):HezarMatch {
        val r=HezarRoster(listOf("one","two"),listOf(0,1),listOf(false,true),
            HezarLocalRules(jokers=1,packet=2,roundLimit=1))
        return HezarMatch(r,initialDeck=(0 until 53).shuffled(Random(seed)))
    }
    @Test fun allFivePoliciesReturnOnlyLegalMovesToCompletion() {
        for(skill in Skill.values()) for(seed in 0..5){
            val m=make(seed);val random=Random(seed+123)
            while(!m.ended) {
                assertNull(m.shortage)
                val v=m.view(m.turn);val move=HezarBot.choose(v,skill,random,12)!!
                assertTrue(move in v.legal);m.move(v.seat,v.rev,move)
                assertTrue(m.conservesCards())
            }
            assertEquals(1,m.ledger.size)
        }
    }
    @Test fun deterministicPolicyCannotDependOnHiddenAuthority() {
        val m=make(44);val v=m.view(m.turn)
        for(skill in Skill.values()) {
            val a=HezarBot.choose(v,skill,Random(9),1000)
            val b=HezarBot.choose(v.copy(),skill,Random(9),1000)
            assertEquals(a,b);assertTrue(a in v.legal)
        }
        assertNull(HezarBot.choose(m.view(-1)))
    }
    @Test fun cancellationUsesLegalFallback() {
        val m=make(5);val v=m.view(m.turn)
        assertTrue(HezarBot.choose(v,Skill.SULTAN,Random(1),0){true} in v.legal)
    }
}
