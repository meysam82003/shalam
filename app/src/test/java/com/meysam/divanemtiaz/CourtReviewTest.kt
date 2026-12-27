package com.meysam.divanemtiaz

import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class CourtReviewTest {
    private val names=listOf("آوا","بهار","آرش","شایان")
    private val humans=List(4){false}
    private fun repository()=GameRepository(object:KeyValueStore {
        val db=mutableMapOf<String,String?>()
        override fun get(key:String)=db[key]
        override fun write(changes:Map<String,String?>) { db.putAll(changes) }
    })
    private fun play(m:TableMatch) {
        while(true) {
            val v=m.table.view(m.table.turn)
            if(v.phase==Phase.END) return
            val n=when(v.phase) {
                Phase.AUCTION -> if(v.contract==0) m.rules.shalam.minimum else 0
                Phase.ESTIMATE -> if(v.bid==null) -1 else 5
                else -> TableBot.choose(v)
            }
            m.move(v.turn,v.revision,n)
        }
    }
    private fun menfi(hands:Int=1,practice:Boolean=false)=TableMatch(
        TableRules(TableGame.MENFI,step= -1,menfi=MenfiRules(hands=hands,tieBreak=false)),
        names,humans,practice,initialDeck=(0..51).toList().shuffled(Random(621)),first=2)

    @Test fun allTricksSurviveRoundTransitionLegacyResumeAndRestore() {
        var m=menfi(3)
        val results=mutableListOf<List<WonTrick>>()
        repeat(3) { i ->
            play(m)
            val v=m.table.view(0)
            results.add(v.archive)
            if(i<2) {
                m.nextDeal()
                val encoded=m.encode()
                m=TableMatch.decode(encoded)
                assertEquals(results,m.review(1).rounds.map { it.tricks })
                val legacy=JSONObject(encoded).apply { remove("played") }
                val resumed=TableMatch.decode(legacy.toString())
                assertEquals(m.totals,resumed.totals)
                play(resumed)
                val partial=CourtReview.read(resumed.review(5).encode())
                assertEquals(i+2,partial.rounds.single().number)
            }
        }
        assertTrue(m.complete)
        val repo=repository()
        val book=CourtBook(repo.store)
        book.finish(m,88)
        book.finish(m,99)
        assertEquals(88L,book.read(m.id).at)
        val snapshot=repo.exportBackup()
        val record=snapshot.getJSONArray("courtResults").getJSONObject(0)
        val publicKeys=setOf("v","id","game","names","rows","rounds","high","at","mode","portraits")
        assertEquals("HUMAN",record.getString("mode"))
        assertEquals(publicKeys,record.keys().asSequence().toSet())
        assertEquals(m.avatars,record.getJSONArray("portraits").points())
        for(key in listOf("events","deck","history","pair","proposal","estimate","remaining","mine","kitty"))
            assertFalse(record.toString().contains("\"$key\""))
        val target=repository()
        repeat(2) { target.importBackup(JSONObject(snapshot.toString()),false) }
        val restored=CourtBook(target.store)
        assertEquals(listOf(m.id),restored.ids)
        val report=restored.read(m.id)
        assertEquals(m.totals,report.total(3))
        assertEquals(m.ledger(),report.scores)
        assertEquals(39,report.taken.sum())
        assertEquals(results,report.rounds.map { it.tricks })
        assertTrue(report.rounds.all { it.bids==listOf(3,3) })
    }

    @Test fun rejectReusedCardsAndStripUnexpectedFieldsWithoutChangingTheStore() {
        val m=menfi()
        play(m)
        val raw=m.review(2).encode()
        raw.put("deck",JSONArray((0..51).toList()))
        val book=CourtBook(repository().store)
        val ok=book.merge(JSONArray().put(raw))
        assertFalse(ok.values.joinToString().contains("deck"))
        val cards=raw.getJSONArray("rounds").getJSONObject(0).getJSONArray("played")
        cards.put(7,cards.getInt(6))
        assertThrows(IllegalArgumentException::class.java) { book.merge(JSONArray().put(raw)) }
        assertTrue(book.ids.isEmpty())
    }

    @Test fun practiceAndActiveGamesDoNotLeakIntoPublicHistory() {
        val repo=repository()
        val book=CourtBook(repo.store)
        val practice=menfi(practice=true)
        play(practice)
        assertTrue(practice.complete)
        book.finish(practice,1)
        val live=menfi(2)
        play(live)
        book.finish(live,2)
        assertEquals(0,repo.exportBackup().getJSONArray("courtResults").length())
    }

    @Test fun publicReplayForHokmPassRefereeAndJokers() {
        for(step in listOf(1,-1)) for(g in listOf(TableGame.HOKM,TableGame.SHALAM)) {
            val r=TableRules(g,step=step,shalam=ShalamTable(joker=true,blackTwos=step==1))
            for(i in 0..15) {
                val m=TableMatch(r,names,humans,false,first=i%4,initialDeck=r.deck.shuffled(Random(i)))
                play(m)
                val review=m.review(33)
                assertEquals(review,CourtReview.read(review.encode()))
                assertEquals(m.table.view(0).bySeat,review.taken)
                assertEquals(m.table.view(0).exposed,review.rounds.single().tricks.flatMap { it.cards })
            }
            val short=TableMatch(r,names,humans,false,manual=g==TableGame.HOKM)
            if(short.manual) short.referee(1,true) else repeat(4) { short.move(short.table.turn,it,0) }
            val review=short.review(1)
            assertEquals(review,CourtReview.read(review.encode()))
            assertTrue(review.rounds.single().tricks.isEmpty())
        }
    }

    @Test fun shalamLimitUsesPreviousTotalEvenAfterRelaunch() {
        for(allow in listOf(false,true)) for(positive in listOf(false,true)) {
            var difference=false
            for(i in 0..40) {
                val s=ShalamTable(limitEnabled=true,limit=1000,allowFailed=allow,positiveOnly=positive,minimum=50)
                val rules=TableRules(TableGame.SHALAM,shalam=s)
                val base=TableMatch(rules,names,humans,false,initialDeck=rules.deck.shuffled(Random(i)))
                val j=JSONObject(base.encode()).put("history",JSONArray().put(JSONArray(listOf(0,1000))))
                val m=TableMatch.decode(j.toString())
                play(m)
                val view=m.table.view(0)
                val round=Round(RoundKind.SHALAM_HAND,emptyList(),contractTeam=0,bid=50,taken=view.points[1])
                val expected=ShalamEngine.scoreRound(round,s.scoreRules(),listOf(0,1000))
                assertEquals(expected,view.scores)
                assertEquals(view,TableMatch.decode(m.encode()).table.view(0))
                if(expected!=ShalamEngine.scoreRound(round,s.scoreRules(),listOf(0,0))) difference=true
            }
            assertTrue(difference)
        }
    }

    @Test fun landscapeFanRemainsSelectableAtBothHeightBudgets() {
        for(h in listOf(116f,146f)) for(n in 1..16) for(raised in listOf(null,n/2)) {
            val f=FanLayout(420f,1f,(0 until n).toList(),raised,true,h)
            assertTrue(f.height<=h)
            for(c in f.cards) {
                val (x,y)=c.corner()
                assertEquals(c.id,f.hit(x,y))
            }
        }
    }
}
