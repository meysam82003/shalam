package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test

class ScoreDesignTest {
    private fun game(game:GameType,vararg data:Round):GameSession {
        val people=List(if(game.isTeamGame)2 else 4) { Side("نفر $it",it) }
        return GameSession(52L,game,people,data.toList(),GameRules()).also { GameEngine.recompute(it) }
    }
    @Test fun designsAreAvailableForEveryGame() {
        for(game in GameType.values()) {
            for(style in ScoreDesign.values())assertEquals(style,ScoreDesign.resolve(game,style.key))
            assertEquals(ScoreDesign.resolve(game,null),ScoreDesign.resolve(game,"unknown"))
        }
    }
    @Test fun hiddenNumbersAndLeaderNeverReachTheView() {
        val s=game(GameType.MENFI,Round(RoundKind.MENFI_HAND,emptyList(),outcome=MenfiEngine.MANUAL,raw=listOf(-5,9)))
        assertTrue(s.sheet(true).rows.all { it.points==null && it.total==null && !it.leading && it.stage==null })
        assertEquals(listOf(-5,9),s.sheet(false).rows.map { it.points })
        assertFalse(game(GameType.MENFI).sheet(true).hasEntry)
    }
    @Test fun editedHandAndUpdatedTotalsStaySeparateAndDoNotMutateHistory() {
        val s=game(GameType.SHALAM,Round(RoundKind.FIXED,listOf(-125,40)),
            Round(RoundKind.SHALAM_PASS,emptyList()),Round(RoundKind.ADJUST,emptyList(),raw=listOf(5,7)))
        val before=s.rounds.toList()
        assertEquals(listOf(-125,40),s.sheet(false,0).rows.map { it.points })
        assertEquals(listOf(-120,47),s.sheet(false,0).rows.map { it.total })
        assertEquals(listOf(0,0),s.sheet(false,1).rows.map { it.points })
        assertEquals(before,s.rounds)
        s.rounds.removeAt(2)
        assertEquals("پاس 2",s.sheet(false).caption)
    }
    @Test fun penaltiesFollowPlayersAfterRankingAndNeverComeFromRawValues() {
        val s=game(GameType.HEZARTAII,Round(RoundKind.HEZAR_ROUND,emptyList(),raw=listOf(0,100,10,20)))
        val rows=s.sheet(false).rows
        assertEquals(listOf(1,3,2,0),rows.map { it.side.avatar })
        assertEquals(-50,rows.last().points)
        assertEquals(100,rows.first().total)
        assertTrue(rows.first().leading)
    }
    @Test fun missedDeclarationsKeepNegativeSignAndRank() {
        val s=game(GameType.DOLO,Round(RoundKind.DOLO_HAND,emptyList(),numbers=listOf(3,5,4,3),raw=listOf(1,0,1,1)))
        val rows=s.sheet(false).rows
        assertEquals(listOf(4,3,3,-5),rows.map {it.points})
        assertEquals(listOf(1,2,3,4),rows.map { it.rank })
    }
}
