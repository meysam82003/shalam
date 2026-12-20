package com.meysam.divanemtiaz
import org.junit.Test
import org.junit.Assert.*

class HezarManualLedgerTest {
    private class Mem:KeyValueStore {
        private val data=mutableMapOf<String,String>()
        override fun get(key:String)=data[key]
        override fun write(changes:Map<String,String?>){changes.forEach{(k,v)->if(v==null)data.remove(k)else data[k]=v}}
    }
    private fun cup()=HezarLeague("جام",DivanCup(2,1,CupFormat.KNOCKOUT),
        listOf(CupEntry("الف",listOf("a","c")),CupEntry("ب",listOf("b","d"))),
        HezarLocalRules(team=true,target=0,roundLimit=1))
    @Test fun physicalTiePausesThenRefereeExtraRoundAndRealScoreAdvances(){
        val store=Mem();val cups=HezarLeagues(store);val c=cup();cups.create(c)
        val b=cups.state(c).boards.single();val r=c.forBoard(b,"local")
        val m=cups.manualStart(c.id,b.key)
        val tied=m.append(r,listOf(20,20,-50,-50));cups.manualUpdate(c.id,b.key,m,tied)
        assertTrue(tied.evaluate(r).tie);assertNull(cups.state(cups.read(c.id)).champion)
        try{tied.append(r,listOf(5,5,5,5));fail("needs referee")}catch(_:IllegalArgumentException){}
        val extra=tied.rule(r,true);cups.manualUpdate(c.id,b.key,tied,extra)
        val done=extra.append(r,listOf(100,50,5,5));cups.manualUpdate(c.id,b.key,extra,done)
        assertEquals(0,cups.state(cups.read(c.id)).champion)
        assertEquals(listOf(0),cups.physicalResults().single().club().winners)
        val dst=GameRepository(Mem())
        repeat(2){dst.importBackup(GameRepository(store).exportBackup(),false)}
        val copied=HezarLeagues(dst.store);assertEquals(cups.read(c.id),copied.read(c.id))
        assertEquals(0,copied.state(copied.read(c.id)).champion)
        val history=ClubBook(dst.store).candidates(dst).single{it.key=="hezar-paper-"+done.id}
        assertEquals(ClubMode.PAPER,history.mode);assertEquals(listOf(0),history.winners)
    }
    @Test fun manualValidationAndConflict(){
        val store=Mem();val cups=HezarLeagues(store);val c=cup();cups.create(c)
        val b=cups.state(c).boards.single();val r=c.forBoard(b,"local")
        val m=cups.manualStart(c.id,b.key)
        for(bad in listOf(listOf(400,400,5,5),listOf(0,5,5,5),listOf(-5,5,5,5))){
            try{m.append(r,bad);fail("bad points")}catch(_:IllegalArgumentException){}
        }
        try{cups.start(c.id,b.key,"local");fail("not mixed")}catch(_:IllegalArgumentException){}
        val tied=m.append(r,listOf(-50,-50,-50,-50));cups.manualUpdate(c.id,b.key,m,tied)
        val done=tied.rule(r,false);cups.manualUpdate(c.id,b.key,tied,done)
        assertNull(cups.state(cups.read(c.id)).champion)
        val second=cups.manualStart(c.id,b.key)
        assertNotEquals(m.id,second.id)
        try{cups.manualUpdate(c.id,b.key,m,tied);fail("stale")}catch(_:IllegalArgumentException){}
    }
}
