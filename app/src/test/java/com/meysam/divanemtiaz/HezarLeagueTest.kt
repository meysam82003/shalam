package com.meysam.divanemtiaz
import org.junit.Assert.*
import org.junit.Test

class HezarLeagueTest {
    private class Mem:KeyValueStore {
        val values=mutableMapOf<String,String>()
        override fun get(key:String)=values[key]
        override fun write(changes:Map<String,String?>){changes.forEach{(k,v)->if(v==null)values.remove(k)else values[k]=v}}
    }
    private fun cup(members:Int=1,format:CupFormat=CupFormat.KNOCKOUT,count:Int=2)=HezarLeague(
        "جام",DivanCup(count,1,format),List(count){i->CupEntry("Team $i",List(members){j->"P$i-$j"})},
        HezarLocalRules(decks=if(members>=4)2 else 1,jokers=1,packet=2,team=members>1,target=0,roundLimit=1))
    private fun play(m:HezarMatch,draw:Boolean=false) {
        if(m.roster.mode=="network")m.lockRoster()
        var steps=0
        while(!m.ended && steps++<2000){
            val v=m.view(m.turn)
            if(v.shortage!=null){m.resumeWithPacket(v.rev,2);continue}
            val move=if(draw || v.stockCount>0 || v.roster.teams[v.seat]!=0)v.legal.first{it.action==HezarAction.DROP}else
                v.legal.firstOrNull{it.action!=HezarAction.DROP}?:v.legal.first()
            m.move(v.seat,v.rev,move)
        }
        check(m.ended)
        if(m.needsTieRuling)m.resolveTie(m.rev,false)
        check(m.complete)
    }
    @Test fun teamsPlayOneInterleavedTableAndWonFixtureIsCountedOnce(){
        val store=Mem();val cups=HezarLeagues(store);val c=cup(3);cups.create(c)
        val b=cups.state(c).boards.single()
        val m=cups.start(c.id,b.key,"local")
        assertEquals(listOf("P0-0","P1-0","P0-1","P1-1","P0-2","P1-2"),m.roster.names)
        assertEquals(listOf(0,1,0,1,0,1),m.roster.teams)
        assertEquals(m.id,cups.start(c.id,b.key,"local").id)
        play(m,true);HezarBook(store).save(m)
        assertNull(cups.state(cups.read(c.id)).champion) // shared winners do not advance a fixture
        val second=cups.start(c.id,b.key,"local");assertNotEquals(m.id,second.id)
        assertEquals(2,cups.read(c.id).games[b.key]!!.size)
        // Do not export a fictitious winner; actual played result determines advancement.
        play(second);HezarBook(store).save(second)
        val winners=second.winners
        assertEquals(if(winners.size==1)winners.single()else null,cups.state(cups.read(c.id)).champion)
        val dest=GameRepository(Mem());val src=GameRepository(store)
        repeat(2){dest.importBackup(src.exportBackup(),false)}
        val restored=HezarLeagues(dest.store)
        assertEquals(cups.read(c.id),restored.read(c.id))
        assertEquals(cups.state(cups.read(c.id)),restored.state(restored.read(c.id)))
    }
    @Test fun activeNetworkFixtureIsNotExportedAndLobbyChangesAreNotAccepted(){
        val store=Mem();val cups=HezarLeagues(store);val c=cup();cups.create(c)
        val b=cups.state(c).boards.single();val m=cups.start(c.id,b.key,"network")
        assertTrue(cups.linked(m.id))
        val dest=GameRepository(Mem());dest.importBackup(GameRepository(store).exportBackup(),false)
        assertTrue(HezarLeagues(dest.store).read(c.id).games.isEmpty())
        assertNull(HezarBook(dest.store).read(m.id))
    }
    @Test fun newerPublicResultConcludesSavedCheckpointAndCannotRestartIt(){
        val store=Mem();val cups=HezarLeagues(store);val c=cup();cups.create(c)
        val b=cups.state(c).boards.single();val m=cups.start(c.id,b.key,"local")
        val src=GameRepository(store);val dest=GameRepository(Mem())
        dest.importBackup(src.exportBackup(),false)
        play(m,true);HezarBook(store).save(m)
        repeat(2){dest.importBackup(src.exportBackup(),false)}
        val book=HezarBook(dest.store)
        assertNull(book.read(m.id));assertEquals(HezarResult.from(m),book.result(m.id))
        assertNotEquals(m.id,HezarLeagues(dest.store).start(c.id,b.key,"local").id)
    }
}
