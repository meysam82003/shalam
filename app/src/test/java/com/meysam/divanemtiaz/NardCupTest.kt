package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class NardCupTest {
    private class Memory:KeyValueStore {
        val values=mutableMapOf<String,String?>()
        override fun get(key:String)=values[key]
        override fun write(changes:Map<String,String?>) { values.putAll(changes) }
    }
    private fun cup(plan:DivanCup)=NardCup("جام",plan,List(plan.count) { i ->
        CupEntry("تیم $i",List(plan.members) { j -> "$i-$j" })
    },NardRules(target=1))

    @Test fun allBracketSizesFinishWithExactlyOneChampionAndNoDuplicateByes() {
        for(n in 2..32) {
            val p=DivanCup(n,1,CupFormat.KNOCKOUT,third=n>=4)
            val scores=linkedMapOf<String,CupScore>()
            for(round in 0..6) {
                val state=p.project(scores)
                val available=state.boards.filterNot { it.key in scores }
                if(available.isEmpty()) break
                val seats=available.flatMap { listOf(it.home,it.away) }
                assertEquals(seats.size,seats.distinct().size)
                available.forEach { scores[it.key]=CupScore(1,0) }
            }
            val result=p.project(scores)
            assertEquals(n-1+(if(n>=4) 1 else 0),result.ties.size)
            assertTrue(result.ties.all { it.finished })
            assertEquals(0,result.champion)
            assertEquals(if(n>=4) 3 else 2,listOfNotNull(result.champion,result.runnerUp,result.bronze).distinct().size)
            assertEquals(result,p.project(scores))
        }
    }

    @Test fun groupWinnersCrossAndCaptainsBreakTiedHomeAndAwayMatches() {
        val p=DivanCup(7,2,CupFormat.GROUPS,groups=2,advance=2,returning=true,third=true)
        val scores=mutableMapOf<String,CupScore>()
        val first=p.project(scores)
        assertEquals(9,first.ties.size)
        assertEquals(36,first.boards.size)
        first.boards.forEach { scores[it.key]=CupScore(1,0) }
        val semi=p.project(scores)
        assertEquals(listOf(0 to 3,1 to 2),semi.ties.takeLast(2).map { it.a to it.b })
        assertEquals(3,semi.tables[0].first().points)
        semi.boards.forEach { scores[it.key]=CupScore(1,0) }
        val pending=p.project(scores).boards.filter { it.decider }
        assertEquals(2,pending.size)
        assertTrue(pending.all { it.player==0 })
        pending.forEach { scores[it.key]=CupScore(0,1) }
        val podium=p.project(scores)
        assertEquals(setOf("فینال","رده‌بندی"),podium.ties.takeLast(2).map { it.stage }.toSet())
        assertNull(podium.champion)
        for(t in podium.ties.takeLast(2)) for(b in t.boards)
            scores[b.key]=if(b.home==t.a) CupScore(3,1) else CupScore(1,3)
        val done=p.project(scores)
        assertEquals(3,done.champion)
        assertEquals(2,done.runnerUp)
        assertEquals(0,done.bronze)
    }

    @Test fun resumeDigitalBoardFinishRefereeBoardAndImportTwice() {
        val store=Memory()
        val repo=GameRepository(store)
        val cups=NardCups(store)
        val cup=cup(DivanCup(2,2,CupFormat.LEAGUE))
        cups.create(cup)
        val (a,b)=cups.state(cup).boards
        val g=cups.start(cup.id,a.key,NardMode.PAIR)
        val random=Random(11277)
        g.roll(0,random)
        NardBook(store).save(g)
        val resumed=cups.start(cup.id,a.key,NardMode.REFEREE)
        assertEquals(g.encode(),resumed.encode())
        assertFalse(resumed.manual)
        assertFalse(resumed.rules.practice)
        while(!resumed.complete && resumed.revision<1000) {
            if(resumed.canRoll) resumed.roll(resumed.revision,random)
            else resumed.play(resumed.revision,resumed.moves.first())
        }
        assertTrue(resumed.complete)
        NardBook(store).save(resumed)
        assertNull(cups.state(cups.read(cup.id)).champion)
        val manual=cups.start(cup.id,b.key,NardMode.REFEREE)
        assertEquals("1-1",manual.rules.first)
        manual.referee(0,-resumed.winner,1)
        repeat(2) { NardBook(store).save(manual) }
        val result=cups.state(cups.read(cup.id))
        assertEquals(if(resumed.winner==1) 0 else 1,result.champion)
        assertEquals(1,result.tables.single().first().played)
        val destination=GameRepository(Memory())
        val backup=repo.exportBackup()
        repeat(2) { destination.importBackup(backup,false) }
        val imported=NardCups(destination.store)
        assertEquals(listOf(cup.id),imported.ids)
        assertEquals(2,NardBook(destination.store).ids.size)
        assertEquals(result,imported.state(imported.read(cup.id)))
        val corrupt=repo.exportBackup()
        corrupt.getJSONArray("nardCups").getJSONObject(0).getJSONArray("games").getJSONArray(0).put(1,manual.id)
        val empty=GameRepository(Memory())
        assertThrows(IllegalArgumentException::class.java) { empty.importBackup(corrupt,false) }
        assertTrue(NardBook(empty.store).ids.isEmpty())
        assertThrows(NoSuchElementException::class.java) { cups.start(cup.id,"fake",NardMode.PAIR) }
    }

    @Test fun fixedLessonsUseBothLegalOrdersAndNeverAffectCompetition() {
        for(template in NardLesson.openings) for(reverse in listOf(false,true)) {
            val lesson=template.reset()
            assertFalse(lesson.tryMove(lesson.choices.first { it.to!=lesson.target }))
            assertEquals(1,lesson.g.revision)
            repeat(2) {
                val options=lesson.choices.filter { it.to==lesson.target }
                val move=if(reverse) options.last() else options.first()
                assertTrue(NardCoach.explain(lesson.g.board,1,move).contains("پیپ"))
                assertTrue(lesson.tryMove(move))
            }
            assertTrue(lesson.solved)
            assertTrue(lesson.choices.isEmpty())
        }
        val c=cup(DivanCup(2,1,CupFormat.LEAGUE))
        assertThrows(IllegalArgumentException::class.java) { c.copy(rules=c.rules.copy(practice=true)) }
    }

    @Test fun policyFallbackDoesNotForgetChosenSkinsOrStopGame() {
        val before=ProState.configJson
        val mem=Memory()
        try {
            ProState.configJson="""{"features":{"nard.boards":{"mode":"free"},"nard.pieces":{"mode":"free"},"nard.dice":{"mode":"free"},"cup.groups":{"mode":"free"}}}"""
            val requested=mapOf("board" to 3,"light" to 14,"dark" to 19,"dice" to 12)
            val f=NardFinish(mem)
            requested.forEach { (k,v) -> f.set(k,v) }
            assertTrue(ProState.access("cup.groups").allowed)
            val chosen=NardFinish(mem)
            assertEquals(listOf(3,14,19,12),listOf(chosen.board,chosen.light,chosen.dark,chosen.die))
            val game=NardGame(NardRules())
            game.roll(0,Random(55))
            NardBook(mem).save(game)
            ProState.configJson="{}"
            assertFalse(ProState.access("cup.groups").allowed)
            assertTrue(ProState.access("leagues").allowed)
            val fallback=NardFinish(mem)
            assertEquals(listOf(0,0,1,0),listOf(fallback.board,fallback.light,fallback.dark,fallback.die))
            requested.forEach { (k,v) -> assertEquals(v,fallback.get(k)) }
            assertEquals(game.encode(),NardBook(mem).read(game.id).encode())
            assertEquals(7,NardFinish.boards.indices.count { NardFinish.key("board",it)==null })
            assertEquals(12,NardFinish.pieces.indices.count { NardFinish.key("light",it)==null })
            assertEquals(9,NardFinish.dice.indices.count { NardFinish.key("dice",it)==null })
        } finally { ProState.configJson=before }
    }
}
