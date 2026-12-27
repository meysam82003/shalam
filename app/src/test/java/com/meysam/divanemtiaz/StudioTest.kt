package com.meysam.divanemtiaz

import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*

class StudioTest {
    private val people=listOf("آوا","رضا","نادر","مریم").map{Contestant(it)}
    private class Store:KeyValueStore{
        val map=mutableMapOf<String,String?>()
        override fun get(key:String)=map[key]
        override fun write(changes:Map<String,String?>){map.putAll(changes)}
    }
    private fun session(r:RuleDefinition=RuleDefinition(),policy:Policy=Policy.ALL)=MatchSession(GameDefinition(rules=listOf(r),policy=policy),people)
    private fun MatchSession.score(n:Int,i:Int=0,k:Int=0)=record(GameEvent(player=i,metric=k,raw=n.toDouble()))
    @Test fun exactAndPassing(){
        for(delta in listOf(1,2)){
            val m=session()
            m.score(499);assertFalse(m.state.finished)
            m.score(delta);assertTrue(m.state.finished)
            assertEquals(499.0,m.state.losses[0]!!.before,0.0)
            assertEquals(499.0+delta,m.state.value(0),0.0)
            assertEquals(1,ReportSnapshot(m).losers().rows.size)
        }
    }
    @Test fun exclusiveAndExact(){
        val m=session(RuleDefinition(condition=ConditionGroup(op=TestOp.GT)))
        m.score(500);assertFalse(m.state.finished);m.score(1);assertTrue(m.state.finished)
        val a=session(RuleDefinition(condition=ConditionGroup(op=TestOp.EQ)))
        a.score(501);assertFalse(a.state.finished)
    }
    @Test fun roundLossPreservesEachPlayersPreviousValue(){
        val m=session(RuleDefinition(at=CheckAt.ROUND))
        m.score(430);m.score(499,1);m.score(71);m.score(1,1)
        m.record(GameEvent(Move.ROUND))
        assertEquals(430.0,m.state.losses.getValue(0).before,0.0)
        assertEquals(499.0,m.state.losses.getValue(1).before,0.0)
    }
    @Test fun concurrentAndJudge(){
        for(policy in Policy.values()){
            val m=session(RuleDefinition(at=CheckAt.ROUND),policy)
            m.score(500);m.score(530,1);m.record(GameEvent(Move.ROUND))
            when(policy){
                Policy.ALL->{assertEquals(setOf(0,1),m.state.out);assertEquals(2,ReportSnapshot(m).losers().rows.size)}
                Policy.FIRST->assertEquals(setOf(0),m.state.out)
                Policy.EXTRA->{assertEquals(setOf(0,1),m.state.overtime);assertFalse(m.state.finished);assertEquals(2,m.state.round)}
                Policy.JUDGE->{assertEquals(2,m.state.judge.size);m.record(GameEvent(Move.LOSE,1));assertEquals(setOf(1),m.state.out)}
                Policy.SURVIVE->{assertFalse(m.state.finished);assertEquals(listOf(2,3),m.state.field())}
            }
        }
    }
    @Test fun booleanBlocks(){
        val a=ConditionGroup(a=3.0);val b=ConditionGroup(1,a=2.0)
        for(join in Join.values()){
            val c=ConditionGroup(join=join,children=listOf(a,b))
            val d=GameDefinition(metrics=listOf(MetricDefinition(),MetricDefinition("خطا")),rules=listOf(RuleDefinition(condition=c)))
            val m=MatchSession(GameDefinition.read(JSONObject(d.json().toString())),people)
            m.score(4);assertEquals(join!=Join.AND,m.state.finished)
            if(!m.state.finished){m.score(2,0,1);assertEquals(setOf(0),m.state.out)}
        }
    }
    @Test fun roundAndStageAndTotal(){
        val m=MatchSession(GameDefinition(metrics=listOf(MetricDefinition(reset=true)),rules=emptyList(),
            stages=listOf(StageDefinition(rounds=2),StageDefinition("دوم",carry=false))),people)
        m.score(40);m.record(GameEvent(Move.ROUND));m.score(25)
        assertEquals(25.0,m.state.value(0,0,Window.ROUND),0.0)
        assertEquals(65.0,m.state.value(0,0,Window.STAGE),0.0)
        m.record(GameEvent(Move.ROUND))
        assertEquals(1,m.state.stage)
        assertEquals(0.0,m.state.value(0),0.0)
        assertEquals(65.0,m.state.value(0,0,Window.TOTAL),0.0)
        m.undo();assertEquals(0,m.state.stage)
        assertEquals(25.0,m.state.value(0),0.0)
    }
    @Test fun independentElimination(){
        val m=session(RuleDefinition(action=Effect.OUT))
        m.score(300,1);m.score(501,0)
        assertEquals(300.0,m.state.value(1),0.0)
        assertFalse(m.state.finished)
        assertThrows(IllegalArgumentException::class.java){m.score(1,0)}
        assertEquals(2,m.revision)
    }
    @Test fun oldCorrectionAndUndoAndAudit(){
        val m=session()
        m.score(120);m.score(110);m.score(300)
        val first=m.history.first()
        m.edit(first,40.0)
        assertFalse(m.state.finished)
        assertEquals(450.0,m.state.value(0),0.0)
        m.undo()
        val n=MatchSession.read(JSONObject(m.json().toString()))
        assertEquals(150.0,n.state.value(0),0.0)
        assertEquals(m.history,n.history)
        assertThrows(IllegalArgumentException::class.java){n.record(first)}
    }
    @Test fun variableTeams(){
        val p=listOf(Contestant("یک",group=true),Contestant("دو",group=true),Contestant("الف",team=0),Contestant("ب",team=0),Contestant("پ",team=1))
        val m=MatchSession(studioTemplates()[5],p)
        m.score(200,2);m.score(300,3)
        assertEquals(setOf(0),m.state.out)
        assertEquals(500.0,m.state.value(0),0.0)
        assertFalse(m.state.active(2))
    }
    @Test fun templatesAndBackup(){
        for(d in studioTemplates()){
            d.validate();assertEquals(d,GameDefinition.read(JSONObject(d.json().toString())))
        }
        val s=Store();val book=StudioBook(s);val v1=BuilderBook(s)
        val id=v1.save(Blueprint(TemplateKind.GRID))
        val key=book.save(GameDefinition())
        val m=MatchSession(book.template(key),people,key)
        m.score(488);book.store(m)
        book.save(GameDefinition(name="تغییر"),key)
        v1.save(Blueprint(TemplateKind.WORD))
        assertThrows(IllegalArgumentException::class.java){book.save(GameDefinition())}
        val backup=GameRepository(s).exportBackup()
        val dest=Store()
        repeat(2){GameRepository(dest).importBackup(JSONObject(backup.toString()),false)}
        val n=StudioBook(dest)
        assertEquals(listOf(key),n.ids);assertEquals(listOf(m.id),n.games)
        assertEquals("سقف ۵۰۰",n.load(m.id).rule.name)
        assertEquals("تغییر",n.template(key).name)
        assertEquals(488.0,n.load(m.id).state.value(0),0.0)
        assertEquals(TemplateKind.GRID,BuilderBook(dest).template(id).kind)
    }
    @Test fun timedPause(){
        val m=MatchSession(studioTemplates()[7],people,start=1000)
        m.record(GameEvent(raw=1.0,at=2000))
        m.record(GameEvent(Move.PAUSE,at=3000));m.record(GameEvent(Move.RESUME,at=13000))
        assertEquals(2,m.state.stageSeconds(13000))
        m.record(GameEvent(Move.TIMEOUT,at=71000))
        assertTrue(m.state.finished);assertEquals(setOf(1,2,3),m.state.out)
    }
    @Test fun report(){
        val m=session();m.score(155);m.score(123,1);m.record(GameEvent(Move.ROUND));m.score(346)
        val r=ReportSnapshot(m)
        assertEquals("501",r.table(2,true).rows.first()[2])
        assertEquals("501",r.rounds().rows.first().last())
        assertEquals(501.0,r.chart(0,0).last().value,.0)
        assertTrue(r.csv().contains("501"));assertTrue(r.csv().contains("سقف باخت"))
        assertEquals(1,ReportSnapshot(m,ReportFilter(0,0,2,Move.SCORE,"آوا")).records.size)
        assertEquals(m.history,MatchSession.read(r.json().getJSONObject("match")).history)
    }
    @Test fun hokmDrawAndFinal(){
        val teams=List(5){i->CupEntry("team$i",listOf("a$i","b$i"))}
        val league=HokmLeague("حکم",teams,TableRules(TableGame.HOKM),knockout=true,wins=2,modern=true)
        val s=league.project{it.home}
        assertEquals(4,s.ties.size);assertEquals(8,s.boards.size);assertNotNull(s.champion)
        val series=league.copy(knockout=false,returning=true,playFinal=true)
        val state=series.project{it.home}
        assertEquals(22,state.boards.size)
        assertEquals(22,state.boards.distinctBy{series.key(it)}.size)
        assertEquals(series,HokmLeague.read(JSONObject(series.encode().toString())))
        assertEquals(8,state.tables.single().first().played)
    }

    @Test fun stageAndPlayerFormula(){
        val d=GameDefinition(metrics=listOf(MetricDefinition(factor=3.0)),rules=emptyList(),
            stages=listOf(StageDefinition(carry=false,start=70.0),StageDefinition(carry=false,start=20.0)))
        val m=MatchSession(d,people.changed(0,people.first().copy(factor=2.0,offset=1.0)))
        m.score(10)
        assertEquals(131.0,m.state.value(0),0.0)
        m.record(GameEvent(Move.NEXT))
        assertEquals(20.0,m.state.value(0),0.0)
        assertEquals(61.0,m.state.value(0,0,Window.TOTAL),0.0)
        assertEquals(61.0,ReportSnapshot(m).chart(6,0).first().value,0.0)
    }
    @Test fun overtimeResolvesAndComparesPreviousRound(){
        val m=session(RuleDefinition(at=CheckAt.ROUND),Policy.EXTRA)
        m.score(500);m.score(500,1);m.record(GameEvent(Move.ROUND))
        m.score(5);m.score(8,1);m.record(GameEvent(Move.ROUND))
        assertEquals(setOf(1),m.state.losses.keys)
        assertTrue(m.state.finished)
        assertTrue(TestOp.CHANGE.pass(6.0,2.0,0.0,4.0))
        assertFalse(TestOp.CHANGE.pass(6.0,3.0,0.0,4.0))
    }
    @Test fun invalidChangesDoNotMutate(){
        val m=session()
        m.score(40)
        assertThrows(IllegalArgumentException::class.java){m.record(GameEvent(Move.CHANGE,1,person=people[0]))}
        assertEquals(people,m.state.people)
        assertEquals(1,m.history.size)
        assertEquals(40.0,m.state.value(0),0.0)
        val d=GameDefinition(rules=listOf(RuleDefinition(condition=ConditionGroup(children=listOf(ConditionGroup(),ConditionGroup(op=TestOp.LT,a=200.0))))))
        assertTrue(d.warnings().isNotEmpty())
    }
    @Test fun tableAggregation(){
        val p=listOf(Contestant("یک",group=true),Contestant("دو",group=true),Contestant("الف",team=0),Contestant("ب",team=0),Contestant("پ",team=1))
        val m=MatchSession(studioTemplates()[5],p)
        m.score(200,2);m.score(300,3)
        assertEquals("500",ReportSnapshot(m).rounds().rows.first().last())
        assertEquals("500",ReportSnapshot(m).losers().rows.first()[6])
    }
}
