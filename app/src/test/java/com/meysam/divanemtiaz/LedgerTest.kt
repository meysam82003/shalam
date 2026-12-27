package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test

class LedgerTest {
    @Test fun designsRemainDistinctAcrossUpgrades() {
        assertEquals(24,ScoreDesign.values().map { it.key }.toSet().size)
        assertEquals(10,partyDesigns.toSet().size)
        assertEquals(24,ScoreDesign.values().map{it.delivery}.toSet().size)
        assertEquals(10,partyDesigns.map{it.delivery}.toSet().size)
        assertEquals(ScoreDesign.CHALK,ScoreDesign.resolve(GameType.SHALAM,"chalk"))
        assertEquals(ScoreDesign.SEAL,ScoreDesign.resolve(GameType.MENFI,"seal"))
    }
    @Test fun signsMatchOutcomeWithoutPublishingNumbers() {
        val round=Round(RoundKind.MENFI_HAND,listOf(-10,6))
        assertEquals("×",round.markFor(0,true))
        assertEquals("✓",round.markFor(1,true))
        assertEquals("-10",round.markFor(0,false))
        assertEquals("—",round.copy(scores=listOf(0,0)).markFor(0,true))
    }
    @Test fun handNumbersAndIndexesSurviveAdjustmentAndRemoval(){
        val hand=Round(RoundKind.FIXED,listOf(100,-55))
        val s=GameSession(12,GameType.SHALAM,listOf(Side("الف",1),Side("ب",2)),
            listOf(hand,hand.copy(kind=RoundKind.ADJUST),hand),GameRules())
        val rows=s.linesForBook()
        assertEquals(listOf(2,1,0),rows.map { it.index })
        assertEquals(listOf("دست 2","اصلاح","دست 1"),rows.map { it.label })
        s.rounds.removeAt(1)
        assertEquals(listOf(1,0),s.linesForBook().map { it.index })
    }
}
