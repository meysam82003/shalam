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
    @Test fun fourDigitCoversNeverRepeatOrOverflow() {
        val mask=MenfiMask(72L,4501)
        val all=(0 until 4500).flatMap { row -> listOf(mask.code(row,0),mask.code(row,1)) }
        assertEquals((1000..9999).toSet(),all.toSet())
        assertNull(mask.code(4500,0))
        assertNull(mask.code(-1,1))
        assertNull(mask.code(0,2))
    }
    @Test fun appendedHandsAndReloadsKeepCodesIndependentOfResult() {
        val first=MenfiMask(91L,8)
        val extended=MenfiMask(91L,40)
        val another=MenfiMask(92L,8)
        for(i in 0..7)for(side in 0..1)assertEquals(first.code(i,side),extended.code(i,side))
        assertNotEquals((0..7).map{first.code(it,0)},(0..7).map{another.code(it,0)})
    }
    @Test fun swordsFollowActualHandPointsIncludingManualAndZero() {
        val hand=Round(RoundKind.MENFI_HAND,listOf(-10,6),outcome=MenfiEngine.MANUAL)
        assertEquals(MenfiEngine.B_ONLY,hand.duelOutcome())
        assertEquals(MenfiEngine.A_ONLY,hand.copy(scores=listOf(0,-1)).duelOutcome())
        assertEquals(MenfiEngine.NONE,hand.copy(scores=listOf(-2,-5)).duelOutcome())
        assertNull(hand.copy(scores=listOf(0,0),outcome=MenfiEngine.NONE).duelOutcome())
        assertNull(hand.copy(scores=listOf(10,6)).duelOutcome())
        assertNull(hand.copy(kind=RoundKind.PENALTY).duelOutcome())
        assertNull(menfiDuel(null))
        assertNull(menfiDuel(listOf(-1)))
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
