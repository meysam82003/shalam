package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test

class StudioMotionTest {
    private fun game(high:Boolean=true,hidden:Boolean=false,players:Int=2)=MatchSession(
        GameDefinition(players=players,high=high,metrics=listOf(MetricDefinition(hidden=hidden))),
        List(players){Contestant("P$it")})
    @Test fun onlyAdverseVisibleChangesCount(){
        for(a in listOf(game(high=false),game(hidden=true),game())){
            val field=a.state.field()
            a.record(GameEvent(raw=-4.0))
            if(a.rule.high && !a.rule.metrics[0].hidden)
                assertEquals(MenfiEngine.B_ONLY,a.state.setback(field)?.duel)
            else assertNull(a.state.setback(field))
            a.record(GameEvent(raw=1.0))
            assertNull(a.state.setback(field))
        }
    }
    @Test fun respectPreEliminationLineup(){
        for(count in listOf(2,4)){
            val a=game(false,players=count)
            val field=a.state.field()
            a.record(GameEvent(Move.LOSE,1))
            val scene=requireNotNull(a.state.setback(field))
            assertEquals(setOf(1),scene.affected)
            if(count==2)assertEquals(MenfiEngine.A_ONLY,scene.duel) else assertNull(scene.duel)
        }
    }
    @Test fun ruleOverridesPointDirection(){
        val g=game(high=false)
        val field=g.state.field()
        g.record(GameEvent(raw=500.0))
        assertEquals(MenfiEngine.B_ONLY,g.state.setback(field)?.duel)
    }
    @Test fun manualFinishCanBeSavedReopenedAndUndone(){
        val g=game()
        g.record(GameEvent(raw=8.0))
        g.record(GameEvent(Move.END))
        assertTrue(g.state.finished)
        val restored=MatchSession.read(g.json())
        assertEquals(0,restored.state.resultLeader())
        restored.undo()
        assertFalse(restored.state.finished)
        assertNull(restored.state.resultLeader())
        assertEquals(8.0,restored.state.value(0),0.0)
    }
    @Test fun waitForJudgeAndOnlyShowTheAcceptedLoss(){
        for(policy in Policy.values()){
            val match=MatchSession(GameDefinition(players=2,policy=policy,rules=listOf(RuleDefinition(at=CheckAt.ROUND))),
                listOf(Contestant("P0"),Contestant("P1")))
            val field=match.state.field()
            for(i in field)match.record(GameEvent(player=i,raw=501.0))
            match.record(GameEvent(Move.ROUND))
            val scene=match.state.setback(field)
            when(policy){
                Policy.JUDGE,Policy.EXTRA->assertNull(scene)
                Policy.FIRST->assertEquals(setOf(0),scene?.affected)
                else->assertEquals(setOf(0,1),scene?.affected)
            }
        }
    }
}
