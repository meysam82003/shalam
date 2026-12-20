package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONArray

class HezarBookTest {
    private class Mem:KeyValueStore{
        private val data=mutableMapOf<String,String>()
        override fun get(key:String)=data[key]
        override fun write(changes:Map<String,String?>){changes.forEach{(k,v)->if(v==null)data.remove(k)else data[k]=v}}
    }
    private fun game(mode:String="local")=HezarMatch(HezarRoster(listOf("a","b"),listOf(0,1),listOf(false,false),
        HezarLocalRules(jokers=1,packet=2,target=0,roundLimit=1),mode))
    private fun step(m:HezarMatch){val v=m.view(m.turn);m.move(v.seat,v.rev,v.legal.first{it.action==HezarAction.DROP})}
    @Test fun activeCheckpointBackupRestoreAndStaleReplay(){
        val store=Mem();val b=HezarBook(store);val m=game();b.save(m)
        val old=b.read(m.id)!!;repeat(5){step(m)};b.save(m)
        val other=Mem();val restored=HezarBook(other);other.write(restored.merge(b.backup()))
        assertEquals(m.view(0),restored.read(m.id)!!.view(0))
        try{b.save(old);fail("stale")}catch(_:IllegalArgumentException){}
        assertEquals(m.rev,b.read(m.id)!!.rev)
    }
    @Test fun tieRequiresRefereeAndCompletedBackupContainsOnlyPublicScores(){
        val m=game();val store=Mem();val b=HezarBook(store)
        while(!m.ended)step(m)
        assertTrue(m.needsTieRuling);assertFalse(m.complete)
        m.resolveTie(m.rev,false);assertTrue(m.complete);b.save(m)
        val data=b.backup();assertFalse(data.toString().contains("journal"));assertFalse(data.toString().contains("orders"))
        val other=Mem();val dest=HezarBook(other);other.write(dest.merge(data));other.write(dest.merge(data))
        assertEquals(listOf(m.id),dest.ids());assertNull(dest.read(m.id));assertEquals(HezarResult.from(m),dest.result(m.id))
    }
    @Test fun practiceAndActiveNetworkAreNotExported(){
        val store=Mem();val b=HezarBook(store);b.save(game("practice"));b.save(game("network"))
        assertEquals(0,b.backup().length())
    }
    @Test fun repositoryBackupRoundTripAndClubHistoryAreIdempotent(){
        val m=game();while(!m.ended)step(m);m.resolveTie(m.rev,false)
        val src=GameRepository(Mem());HezarBook(src.store).save(m)
        val copy=GameRepository(Mem());val backup=src.exportBackup()
        repeat(2){copy.importBackup(backup,false)}
        assertEquals(listOf(m.id),HezarBook(copy.store).ids())
        val candidate=ClubBook(copy.store).candidates(copy).single{it.key=="hezar-"+m.id}
        assertEquals(listOf(-50,-50),candidate.scores);assertEquals(listOf(0,1),candidate.winners)
    }
}
