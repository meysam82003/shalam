package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test

class SevenLeagueTest {
    private class Mem:KeyValueStore {
        private val db=mutableMapOf<String,String?>()
        override fun get(key:String)=db[key]
        override fun write(changes:Map<String,String?>) { db.putAll(changes) }
    }
    private fun league(rules:SevenRules=SevenRules(rounds=2))=SevenLeague(
        "جام دوستان",DivanCup(2,1,CupFormat.LEAGUE),
        listOf(CupEntry("آوا",listOf("آوا")),CupEntry("بهار",listOf("بهار"))),rules)
    private fun finish(m:SevenMatch,book:SevenBook,tied:Boolean) {
        m.record(m.rev,listOf(0,20)); book.save(m)
        if(!m.complete) {
            m.next(m.rev)
            m.record(m.rev,if(tied) listOf(20,0) else listOf(0,20))
            book.save(m)
        }
    }

    @Test fun meetingRetainsTiedResultAndCountsOnlyDecidedRematch() {
        val store=Mem();val cups=SevenLeagues(store);val book=SevenBook(store)
        val c=league();cups.create(c)
        val k=cups.state(c).boards.single().key
        val first=cups.start(c.id,k,"manual")
        assertEquals(first.id,cups.start(c.id,k,"local").id)
        finish(first,book,true)
        assertEquals(listOf(0,1),first.winners)
        assertNull(cups.state(cups.read(c.id)).champion)
        val second=cups.start(c.id,k,"manual")
        assertNotEquals(first.id,second.id)
        finish(second,book,false)
        assertEquals(0,cups.state(cups.read(c.id)).champion)
        assertEquals(listOf(first.id,second.id),cups.read(c.id).games[k])
        assertThrows(IllegalArgumentException::class.java) { cups.start(c.id,k,"manual") }
        assertThrows(IllegalArgumentException::class.java) { book.delete(first.id) }

        val repo=GameRepository(store);val dest=GameRepository(Mem())
        dest.importBackup(repo.exportBackup(),false)
        val restored=SevenLeagues(dest.store)
        assertEquals(cups.read(c.id),restored.read(c.id))
        assertEquals(0,restored.state(restored.read(c.id)).champion)
        assertEquals(2,SevenBook(dest.store).ids().size)
    }

    @Test fun importingLaterFixtureExtendsSameLeagueWithoutDuplicatingScores() {
        val store=Mem();val cups=SevenLeagues(store);val book=SevenBook(store)
        val c=league();cups.create(c);val k=cups.state(c).boards.single().key
        val first=cups.start(c.id,k,"manual")
        finish(first,book,true)
        val old=GameRepository(store).exportBackup()
        val dest=GameRepository(Mem());dest.importBackup(old,false)
        val second=cups.start(c.id,k,"manual")
        finish(second,book,false)
        val updated=GameRepository(store).exportBackup()
        dest.importBackup(updated,false)
        dest.importBackup(updated,false)
        dest.importBackup(old,false)
        val restored=SevenLeagues(dest.store)
        assertEquals(listOf(first.id,second.id),restored.read(c.id).games[k])
        assertEquals(2,SevenBook(dest.store).ids().size)
        assertEquals(0,restored.state(restored.read(c.id)).champion)
    }
    @Test fun activeNetworkFixtureDoesNotLeakIntoBackupOrBreakLeagueRestore() {
        val store=Mem();val cups=SevenLeagues(store);val c=league();cups.create(c)
        val k=cups.state(c).boards.single().key
        val m=cups.start(c.id,k,"network")
        val backup=GameRepository(store).exportBackup()
        assertEquals(0,backup.getJSONArray("sevens").length())
        val dest=GameRepository(Mem());dest.importBackup(backup,false)
        val restored=SevenLeagues(dest.store)
        assertTrue(restored.read(c.id).games.isEmpty())
        assertNull(SevenBook(dest.store).read(m.id))
        assertEquals(m.id,requireNotNull(SevenBook(store).read(m.id)).id)
        assertEquals(k,restored.state(restored.read(c.id)).boards.single().key)
    }
}
