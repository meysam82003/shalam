package com.meysam.divanemtiaz
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test
class SevenStrengthTest {
    @Test(timeout=90000) fun pairedDecksCompareAdjacentSkills() {
        val roster=SevenRoster(listOf("A","B"),listOf(1,2),listOf(false,false),SevenRules(rounds=1))
        for((strong,weak) in listOf(Skill.NORMAL to Skill.EASY,Skill.STRONG to Skill.NORMAL,
            Skill.MASTER to Skill.STRONG,Skill.SULTAN to Skill.MASTER)) {
            var a=0;var b=0;var penA=0;var penB=0
            repeat(64) { i ->
                val seat=i%2
                val m=SevenMatch(roster,initialDeck=(0..51).shuffled(Random(9837+i/2)))
                var count=0
                while(!m.complete && count++<2000) {
                    val v=m.view(m.turn)
                    val action=SevenBot.choose(v,if(m.turn==seat) strong else weak,12)
                    assertTrue(action in v.legal)
                    m.move(v.seat,v.rev,action)
                    assertTrue(m.conservesCards())
                }
                assertTrue(m.complete)
                if(seat in m.winners) a++
                if(1-seat in m.winners) b++
                penA+=m.totals[seat];penB+=m.totals[1-seat]
            }
            assertTrue(a+b>=64)
            println(strong.name+" vs "+weak.name+": wins "+a+"/"+b+", penalty "+penA+"/"+penB)
        }
    }
}
