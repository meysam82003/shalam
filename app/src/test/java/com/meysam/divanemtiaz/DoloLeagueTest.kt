package com.meysam.divanemtiaz

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class DoloLeagueTest {
    private class Memory:KeyValueStore{
        val data=mutableMapOf<String,String>()
        override fun get(key:String)=data[key]
        override fun write(changes:Map<String,String?>){changes.forEach{(k,v)->if(v==null)data.remove(k)else data[k]=v}}
    }
    private fun competition(format:DoloFormat,n:Int=3,rounds:Int=1)=DoloCompetition("Tournament",List(n){"Player "+it},format,rounds,
        DoloRules(0,0,0,handsPerRound=1))
    private fun play(m:DoloMatch,victim:Int?=null){
        m.chooseTrump(m.holder,m.rev,3)
        m.active.forEach{m.declare(it,m.rev,if(it==victim)m.handSize else 0)}
        while(m.phase==DoloPhase.PLAY){val v=m.view(m.turn);m.play(v.seat,v.rev,v.legal.first())}
    }
    private fun finish(book:DoloBook,m:DoloMatch){
        while(!m.complete){
            if(m.minimum<0){assertEquals(2,m.active.size);m.setMinimum(m.rev,0)}
            val probe=DoloMatch.decode(m.encode());play(probe)
            val victim=m.active.first{probe.view(-1).wins[it]<m.handSize}
            play(m,victim);book.save(m);m.eliminate(m.rev,listOf(victim));book.save(m)
        }
    }
    @Test fun leagueResumeAndResultAreExactlyOnceWithRealRepositoryBackup(){
        val store=Memory();val leagues=DoloLeagues(store);val book=DoloBook(store)
        val c=competition(DoloFormat.LEAGUE,rounds=2);leagues.create(c)
        val m=leagues.start(c.id,"r1");assertEquals(m.id,leagues.start(c.id,"r1").id)
        assertEquals(1,book.ids().size);assertEquals(0,leagues.state(leagues.read(c.id)).results.size)
        val target=Memory();val repoA=GameRepository(store);val repoB=GameRepository(target)
        repoB.importBackup(repoA.exportBackup(),false)
        assertEquals(m.encode(),DoloLeagues(target).start(c.id,"r1").encode())
        finish(book,m);val first=leagues.state(leagues.read(c.id));assertEquals(1,first.results.size)
        assertEquals(1,first.standings.sumOf{it.wins});assertEquals(3,first.standings.sumOf{it.played})
        assertFalse(first.complete);book.save(m);assertEquals(first,leagues.state(leagues.read(c.id)))
        try{leagues.start(c.id,"r1");fail("duplicate start")}catch(_:IllegalArgumentException){}
        repoB.importBackup(repoA.exportBackup(),false);repoB.importBackup(repoA.exportBackup(),false)
        assertEquals(first,DoloLeagues(target).state(DoloLeagues(target).read(c.id)))
        assertEquals(listOf(m.id),DoloBook(target).ids());assertEquals(c.id,DoloLeagues(target).owner(m.id)!!.id)
        finish(book,leagues.start(c.id,"r2"));val last=leagues.state(leagues.read(c.id))
        assertTrue(last.complete);assertEquals(2,last.results.size);assertEquals(2,last.standings.sumOf{it.wins})
        assertEquals(6,last.standings.sumOf{it.played});assertTrue(last.winners.isNotEmpty())
    }
    @Test fun cupGroupWinnersReachFinalAndNoTwoSeatStartingFixture(){
        val store=Memory();val leagues=DoloLeagues(store);val book=DoloBook(store);val c=competition(DoloFormat.CUP,13)
        leagues.create(c);val initial=leagues.state(c);assertEquals(3,initial.fixtures.size);assertTrue(initial.fixtures.all{it.seats.size in 3..12})
        val winners=mutableListOf<Int>()
        for(b in initial.fixtures){val m=leagues.start(c.id,b.key);finish(book,m);winners.add(b.seats[m.winners.single()])}
        val final=leagues.state(leagues.read(c.id)).fixtures.single{it.key=="final"}
        assertEquals(winners,final.seats);val m=leagues.start(c.id,final.key);finish(book,m)
        val state=leagues.state(leagues.read(c.id));assertTrue(state.complete);assertEquals(listOf(final.seats[m.winners.single()]),state.winners)
        assertEquals(4,state.results.size);assertEquals(4,book.ids().size)
    }
    @Test fun restoreRejectsUnreachableAndSharedFixtureWithoutModifyingLocalStore(){
        val store=Memory();val leagues=DoloLeagues(store);val c=competition(DoloFormat.CUP,13)
        leagues.create(c);val m=leagues.start(c.id,"g0")
        val before=store.data.toMap();val forged=c.copy(games=mapOf("final" to m.id))
        try{leagues.restore(JSONArray(listOf(forged.encode())),emptyMap());fail("unreachable or shared link")}catch(_:IllegalArgumentException){}
        assertEquals(before,store.data)
    }
    @Test fun smallTableBottomCardDoesNotCrossSeatCaption(){
        for(n in 3..6)for(viewer in 0 until n){
            val spot=DoloTableLayout.around(viewer,n,(0 until n).toList()).single{it.id==viewer}
            val h=DoloTableLayout.height(n);val cardBottom=spot.tableCard.y*h+DoloTableLayout.faceWidth(n)*.72
            val captionBaseline=spot.seat.y*h-33*.7-11
            assertTrue("players="+n,cardBottom+5<captionBaseline)
        }
    }
}
