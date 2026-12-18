package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random
import org.json.JSONObject

class NardTest {
    @Test fun initialAndBlockedBar() {
        val start=NardPosition.opening()
        for(s in listOf(1,-1)) {
            assertEquals(167,start.pip(s))
            assertEquals(0,start.off(s))
        }
        val p=NardPosition.position(mapOf(24 to -2,23 to -2,2 to 1),1)
        assertTrue(p.legal(1,listOf(1,2)).isEmpty())
        assertEquals(listOf(NardMove(25,22,3)),p.legal(1,listOf(1,3)))
        val q=NardPosition.position(mapOf(3 to 1),blackBar=1)
        val hit=q.after(-1,q.legal(-1,listOf(3)).single())
        assertEquals(1,hit.bar(1))
        assertEquals(-1,hit.stack(3))
        assertEquals(0,hit.bar(-1))
    }
    @Test fun mandatoryUseAndHigherDie() {
        val p=NardPosition.position(mapOf(1 to 1))
        assertEquals(listOf(NardMove(1,0,6)),p.legal(1,listOf(1,6)))
        val q=NardPosition.position(mapOf(3 to 1))
        assertEquals(listOf(NardMove(3,2,1)),q.legal(1,listOf(1,3)))
        assertEquals(listOf(NardMove(3,0,6)),NardPosition.position(mapOf(3 to 1,1 to 2)).legal(1,listOf(6)))
        val r=NardPosition.position(mapOf(7 to 1,1 to 1))
        assertEquals(listOf(NardMove(7,6,1)),r.legal(1,listOf(1)))
        assertEquals(listOf(NardMove(22,0,6)),NardPosition.position(mapOf(22 to -1,24 to -1)).legal(-1,listOf(6)))
    }
    @Test fun scoreClasses() {
        assertEquals(1,NardPosition.position(mapOf(1 to -14)).multiplier(1))
        assertEquals(2,NardPosition.position(mapOf(7 to -15)).multiplier(1))
        assertEquals(3,NardPosition.position(mapOf(6 to -1,7 to -14)).multiplier(1))
        assertEquals(3,NardPosition.position(mapOf(10 to 14),1).multiplier(-1))
    }
    @Test fun manualCrawfordOnce() {
        val g=NardGame(NardRules(5,true,true,NardMode.REFEREE))
        g.referee(0,1,2,2)
        g.next(1)
        assertTrue(g.protectedGame)
        assertThrows(IllegalArgumentException::class.java) { g.referee(2,-1,1,2) }
        g.referee(2,-1,1)
        g.next(3)
        assertFalse(g.protectedGame)
        g.referee(4,-1,1,4)
        assertTrue(g.complete)
        assertEquals(5,NardGame.decode(g.encode()).score(-1))
        assertThrows(IllegalArgumentException::class.java) { g.next(5) }
    }

    @Test fun acceptedAndRefusedDoubles() {
        val g=NardGame(NardRules(7,true))
        g.roll(0,Random(123))
        assertFalse(g.canOffer)
        while(g.moves.isNotEmpty()) g.play(g.revision,g.moves.first())
        val side=g.turn
        g.offer(g.revision)
        val reloaded=NardGame.decode(g.encode())
        assertEquals(-side,reloaded.actor)
        assertFalse(reloaded.canRoll)
        reloaded.reply(reloaded.revision,false)
        assertEquals(1,reloaded.score(side))
        g.reply(g.revision,true)
        assertEquals(-side,g.owner)
        assertEquals(2,g.cube)
        assertFalse(g.canOffer)
        g.roll(g.revision,Random(45))
        while(g.moves.isNotEmpty()) g.play(g.revision,g.moves.first())
        assertTrue(g.canOffer)
    }

    @Test fun diceAreIndependentOfLevelAndUseFourOnDoubles() {
        val counts=IntArray(7)
        for(seed in 0 until 12000) {
            val g=NardGame(NardRules(level=Skill.EASY))
            g.roll(0,Random(seed))
            assertNotEquals(g.dice.first(),g.dice.last())
            counts[g.lastRoll.first()]++
            val other=NardGame(NardRules(level=Skill.SULTAN))
            other.roll(0,Random(seed))
            assertEquals(g.lastRoll,other.lastRoll)
        }
        for(i in 1..6) assertTrue(counts[i] in 1800..2200)
        val g=NardGame(NardRules())
        g.roll(0,Random(12))
        while(g.moves.isNotEmpty()) g.play(g.revision,g.moves.first())
        val j=JSONObject(g.encode())
        j.getJSONArray("events").put(33)
        assertEquals(listOf(3,3,3,3),NardGame.decode(j.toString()).dice)
    }

    @Test fun fullGamesConserveAndReplay() {
        repeat(20) { seed ->
            val rng=Random(seed)
            val g=NardGame(NardRules(target=1))
            while(!g.complete) {
                val rev=g.revision
                if(g.canRoll) g.roll(rev,rng) else g.play(rev,g.moves.random(rng))
                for(s in listOf(1,-1)) {
                    assertTrue(g.board.off(s) in 0..15)
                    assertTrue(g.board.pip(s) in 0..375)
                }
                assertTrue(g.revision<5000)
            }
            val copy=NardGame.decode(g.encode())
            assertEquals(g.points,copy.points)
            assertEquals(g.winner,copy.winner)
            assertEquals(15,copy.board.off(copy.winner))
            assertThrows(IllegalArgumentException::class.java) { g.roll(0) }
        }
    }

    @Test fun allLevelsStayLegalWithoutChangingTheBoard() {
        val p=NardPosition.opening()
        for(skill in Skill.values()) for(side in listOf(1,-1)) {
            val dice=listOf(5,3)
            val move=NardStrategy.choose(p,side,dice,skill,120)
            assertTrue(move in p.legal(side,dice))
            assertTrue(NardStrategy.choose(p,side,dice,skill,0) { true } in p.legal(side,dice))
            assertEquals(167,p.pip(side))
        }
    }
    @Test fun savedDiceCannotBeRerolledAndBackupsMergeById() {
        fun memory()=object: KeyValueStore {
            val values=mutableMapOf<String,String?>()
            override fun get(key:String)=values[key]
            override fun write(changes:Map<String,String?>) { values.putAll(changes) }
        }
        val original=GameRepository(memory())
        val copy=GameRepository(memory())
        val first=NardBook(original.store)
        val second=NardBook(copy.store)
        val g=NardGame(NardRules(mode=NardMode.BOT,level=Skill.MASTER))
        g.roll(0,Random(17))
        first.save(g)
        val snapshot=original.exportBackup()
        repeat(2) { copy.importBackup(snapshot,false) }
        assertEquals(listOf(g.id),second.ids)
        val resumed=second.read(g.id)
        assertEquals(g.rules,resumed.rules)
        assertEquals(g.moves,resumed.moves)
        assertThrows(IllegalArgumentException::class.java) { resumed.roll(1) }
        resumed.play(1,resumed.moves.first())
        second.save(resumed)
        copy.importBackup(snapshot,true)
        assertEquals(2,second.read(g.id).revision)
    }
    @Test fun ownBoardRestrictionLastsOneTurnAndDoesNotBindCover() {
        for(s in listOf(1,-1)) {
            fun at(i:Int)=NardPosition.distance(s,i)
            val a=mapOf(at(6) to 2*s,at(5) to -s)
            fun hit(hold:Boolean)=NardPosition.position(a,holdHomeHits=hold)
                .after(s,NardMove(at(6),at(5),1))
            val move=NardMove(at(5),at(3),2)
            assertFalse(move in hit(true).legal(s,listOf(2)))
            assertTrue(move in hit(false).legal(s,listOf(2)))
            assertTrue(move in hit(true).endTurn().legal(s,listOf(2)))
            val cover=hit(true).after(s,NardMove(at(6),at(5),1))
            assertTrue(move in cover.legal(s,listOf(2)))
            assertTrue(cover.after(s,move).legal(s,listOf(2)).none { it.from==at(5) })
        }
    }

    @Test fun rollWeightsAndTargetsInBothDirections() {
        assertEquals(36,NardStrategy.rolls.sumOf { it.second })
        assertEquals(6,NardStrategy.rolls.count { it.first.size==4 && it.second==1 })
        for(mirror in listOf(false,true)) for(s in listOf(-1,1)) {
            val l=NardLayout(mirror)
            for(p in 1..24) assertEquals(p,l.point(l.x(p),if(p>12) 36f else 270f,s))
            assertEquals(-1,l.point(120f,158f,s))
            assertEquals(0,l.point(l.tray(s),158f,s))
            assertEquals(-1,l.point(l.tray(-s),158f,s))
            assertEquals(25,l.point(224f,158f+53*s,s))
        }
    }

    @Test fun fullBotGamesAndHistoryAcrossBothPresets() {
        for(level in Skill.values()) for(local in listOf(false,true)) {
            val g=NardGame(NardRules(target=1,holdHomeHits=local,triple=!local,level=level,traditional=local))
            val rng=Random(700+level.ordinal)
            while(!g.complete) {
                val n=g.revision
                if(g.canRoll) g.roll(n,rng)
                else g.play(n,NardStrategy.choose(g.board,g.turn,g.dice,level,5))
                assertTrue("$level $local ${g.board.pip(1)} ${g.board.pip(-1)}",g.revision<2000)
            }
            assertEquals(g.encode(),NardGame.decode(g.encode()).encode())
            assertEquals(g.encode(),g.replay(g.revision).encode())
            assertEquals(167,g.replay(0).board.pip(1))
            if(local) assertTrue(g.points<=2)
        }
    }

    @Test fun localManualScoreAndEventsAreValidated() {
        val g=NardGame(NardRules(mode=NardMode.REFEREE,triple=false))
        assertThrows(IllegalArgumentException::class.java) { g.referee(0,1,3) }
        g.referee(0,1,2)
        g.next(1)
        assertEquals(2,NardGame.decode(g.encode()).round)
        val corrupt=JSONObject(g.encode())
        corrupt.getJSONArray("events").put(Int.MIN_VALUE)
        assertThrows(IllegalArgumentException::class.java) { NardGame.decode(corrupt.toString()) }
    }

    @Test fun traditionalRerollAndNoWasteIncludingReplay() {
        val g=NardGame(NardRules(holdHomeHits=true,traditional=true,triple=false))
        g.roll(0,Random(55))
        val side=g.turn
        assertTrue(g.openingDecided && g.canRoll && !g.canOffer && g.moves.isEmpty())
        val copy=NardGame.decode(g.encode())
        assertTrue(copy.openingDecided)
        copy.roll(1,Random(7))
        assertEquals(side,copy.turn)
        assertFalse(copy.openingDecided || copy.canRoll)
        for(s in listOf(1,-1)) {
            val p=NardPosition.distance(s,3)
            val a=NardPosition.position(mapOf(p to s),strictOff=true)
            assertEquals(listOf(NardMove(p,0,5)),a.legal(s,listOf(2,5)))
            assertEquals(listOf(NardMove(p,0,5)),a.legal(s,listOf(5,2)))
            val b=NardPosition.position(mapOf(p to s))
            assertEquals(2,b.legal(s,listOf(2,5)).single().die)
        }
    }

    @Test fun throwMeetsThenReboundsAndSettlesWithoutChangingTheFaces() {
        for(i in 0..1000) {
            val t=i/1000f
            assertTrue(NardThrow.height(t) in 0f..1.001f)
            assertTrue(NardThrow.radius(t) in 18f..57f)
        }
        assertEquals(18f,NardThrow.radius(.4f),.001f)
        assertTrue(NardThrow.radius(.55f)>19f)
        assertEquals(19f,NardThrow.radius(1f),.001f)
        for(t in listOf(0f,.4f,.67f,.85f,.96f,1f)) assertEquals(0f,NardThrow.height(t),.001f)
        for(side in listOf(-1f,1f)) for(top in 1..6) {
            val pose=Die.Pose(top,1f,side)
            assertEquals(top,(0..5).maxBy { pose.basis(it).first().z }+1)
        }
    }
}
