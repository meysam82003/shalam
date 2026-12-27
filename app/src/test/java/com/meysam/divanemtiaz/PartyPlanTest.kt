package com.meysam.divanemtiaz

import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*

class PartyPlanTest {
    private val group=listOf("آوا","رضا","سارا","مانی").mapIndexed{i,n->Contestant(n,10001+i)}
    private fun game(d:GameDefinition=partyIdeas().first())=MatchSession(d,group,start=0)
    private fun MatchSession.draw(deck:Int=0)=record(state.party!!.draw(state,time+1,deck))
    private fun MatchSession.reply(button:Int=0)=record(state.party!!.response(button,time+1))
    private fun MatchSession.reload()=MatchSession.read(JSONObject(json().toString()))
    @Test fun samplesAndCustomDecks(){
        for(d in partyIdeas()) {
            d.validate()
            assertEquals(d,GameDefinition.read(JSONObject(d.json().toString())))
        }
        val custom=DeckSpec("بگو",listOf("کلمه‌ات چیست؟|آتش","جایزه"),listOf(Reply("حذف کن",ResultKind.OUT)))
        val m=game(freshParty(PartyPlan(listOf(custom),DrawOrder.NEXT)))
        m.draw();m.draw();m.reply()
        assertEquals(setOf(0),m.state.out)
        assertFalse(m.state.finished)
        m.draw();assertEquals(1,m.state.party!!.actor)
        assertEquals(m.history,m.reload().history)
    }
    @Test fun noReplacementInTwoIndependentPools(){
        val m=game()
        val actors=mutableListOf<Int>()
        val cards=mutableListOf<Int>()
        repeat(24){
            m.draw();actors+=m.state.party!!.actor!!
            m.draw();cards+=m.state.party!!.card
            m.reply()
        }
        assertTrue(actors.chunked(4).all{it.toSet()==setOf(0,1,2,3)})
        assertTrue(cards.chunked(3).all{it.toSet()==setOf(0,1,2)})
        assertEquals(actors,m.reload().history.filter{it.kind==Move.DRAW}.map{it.player})
        assertEquals(List(4){6.0},ReportSnapshot(m).chart(8,0).map{it.value})
        assertEquals(72,ReportSnapshot(m).story().rows.size)
    }
    @Test fun restoreAndUndoKeepTheSameQuestion(){
        val m=game();m.draw();m.draw(1)
        val selected=m.state.party!!.prompt
        val b=m.reload()
        assertEquals(selected,b.state.party!!.prompt)
        assertEquals(m.state.party!!.lastPool,b.state.party!!.lastPool)
        b.reply(1);b.undo()
        assertEquals(selected,b.state.party!!.prompt)
        assertEquals(m.state.party!!.lastPool,b.state.party!!.lastPool)
        assertEquals(m.state.party!!.actor,b.state.party!!.actor)
        b.reply(0)
        val r=ReportSnapshot(b.reload())
        assertTrue(r.csv().contains(selected!!))
        assertTrue(r.csv().contains("انجام داد"))
        assertFalse(r.csv().contains("عملکرد کل"))
    }
    @Test fun drawEndsImmediatelyAndIsReversible(){
        for(mode in listOf(DrawPurpose.WIN,DrawPurpose.LOSE)){
            val m=game(freshParty(PartyPlan(purpose=mode)))
            m.draw()
            val player=m.history.single().player
            val s=m.reload().state
            assertTrue(s.finished)
            if(mode==DrawPurpose.WIN)assertEquals(player,s.winner)else assertEquals(setOf(player),s.out)
            m.undo();assertFalse(m.state.finished);assertNull(m.state.party!!.actor)
        }
    }
    @Test fun teamDrawIncludesOnlyActiveTeams(){
        val sides=listOf(Contestant("الف",group=true),Contestant("ب",group=true),Contestant("ج",group=true,reserve=true))+group.mapIndexed{i,p->p.copy(team=i%2)}
        val m=MatchSession(partyIdeas()[2],sides)
        m.draw();m.reply();m.draw();m.reply()
        assertEquals(setOf(0,1),m.history.map{it.player}.toSet())
        assertEquals(3,m.state.round)
    }
    @Test fun outcomesTriggerRealRulesAndStages(){
        val d=partyIdeas()[3].copy(stages=listOf(StageDefinition(rounds=1),StageDefinition("دوم",2)),rules=listOf(RuleDefinition(condition=ConditionGroup(op=TestOp.LE,a=-1.0))))
        val m=game(d)
        m.draw();m.draw();m.reply()
        assertEquals(1,m.state.stage)
        assertEquals(1.0,m.state.value(0),0.0)
        m.draw();m.draw();m.reply(1)
        assertTrue(m.state.finished)
        assertEquals(setOf(1),m.reload().state.out)
        assertEquals("رضا",ReportSnapshot(m).losers().rows.single().first())
    }
    @Test fun staleSelectionRejected(){
        val m=game()
        val draw=m.state.party!!.draw(m.state,1)
        assertTrue(runCatching{m.record(draw.copy(note="توضیح جعلی"))}.isFailure)
        m.record(draw)
        assertTrue(runCatching{m.record(draw.copy(id=studioId()))}.isFailure)
        assertEquals(1,m.revision)
        m.draw()
        val wrong=m.state.party!!.response(1,3).copy(raw=50.0)
        assertTrue(runCatching{m.record(wrong)}.isFailure)
        assertEquals(2,m.revision)
        m.reply()
        assertFalse(m.state.finished)
    }
    @Test fun cycleHonorsActivePlayers(){
        assertEquals(listOf(1,2),PartyDraw.available(listOf(0,1,2),listOf(0,3),DrawOrder.CYCLE))
        assertEquals(listOf(0),PartyDraw.available(listOf(0,1),listOf(1),DrawOrder.NEXT))
        assertEquals(listOf(0,1),PartyDraw.available(listOf(0,1),listOf(0),DrawOrder.FREE))
    }
    @Test fun scoringDesignsStillReadWithoutParty(){
        val classic=GameDefinition()
        assertFalse(classic.json().has("party"))
        assertEquals(classic,GameDefinition.read(classic.json()))
        assertTrue(runCatching{freshParty().validate()}.isFailure)
        assertTrue(runCatching{freshParty(PartyPlan(listOf(DeckSpec("تست",listOf("الف","الف"))))).validate()}.isFailure)
    }
    @Test fun archivedFacesAndOlderRecords(){
        val faces=listOf(10004,10003,10002,10001)
        val m=TableMatch(TableRules(TableGame.HOKM),group.map{it.name},List(4){false},false,true,avatars=faces)
        m.awardHokm(0,true)
        val raw=m.review().encode()
        assertEquals(faces,CourtReview.read(raw).avatars)
        raw.remove("portraits")
        assertTrue(CourtReview.read(raw).avatars.isEmpty())
        val classic=BuiltMatch(Blueprint(TemplateKind.SCORE),listOf("یکی","دو"),avatars=faces.take(2))
        classic.play(0,83)
        val encoded=classic.json()
        assertEquals(faces.take(2),BuiltMatch.decode(encoded).avatars)
        encoded.remove("portraits")
        assertEquals(listOf(83),BuiltMatch.decode(encoded).playedMoves())
    }
}
