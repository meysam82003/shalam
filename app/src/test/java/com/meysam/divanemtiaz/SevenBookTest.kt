package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SevenBookTest {
    private class Mem:KeyValueStore {
        val db=mutableMapOf<String,String?>()
        override fun get(key:String)=db[key]
        override fun write(changes:Map<String,String?>) { db.putAll(changes) }
    }
    private fun roster(mode:String="manual",rounds:Int=2)=SevenRoster(
        listOf("آوا","بهار"),listOf(10001,10002),listOf(false,false),
        SevenRules(rounds=rounds),mode)
    private fun copy(m:SevenMatch)=SevenMatch.decode(m.encode())

    @Test fun activeLocalCheckpointCanOnlyAdvanceAlongSameReplay() {
        val src=Mem();val book=SevenBook(src)
        val m=SevenMatch(roster())
        book.save(m)
        val fork=copy(m);val earlier=copy(m)
        m.record(m.rev,listOf(0,20)); book.save(m)
        fork.record(fork.rev,listOf(0,10))
        assertThrows(IllegalArgumentException::class.java) { book.save(earlier) }
        assertThrows(IllegalArgumentException::class.java) { book.save(fork) }
        val dest=Mem();val imported=SevenBook(dest)
        dest.write(imported.merge(book.backup()))
        assertEquals(m.encode(),imported.read(m.id)?.encode())
        val stale=Mem();val staleBook=SevenBook(stale);staleBook.save(earlier)
        dest.write(imported.merge(staleBook.backup()))
        assertEquals(m.encode(),imported.read(m.id)?.encode())
        val conflict=Mem(); val conflictBook=SevenBook(conflict); conflictBook.save(fork)
        assertThrows(IllegalArgumentException::class.java) { imported.merge(conflictBook.backup()) }
        assertEquals(m.encode(),imported.read(m.id)?.encode())
    }

    @Test fun finishedArchiveIsRedactedAndPublicImportIdempotent() {
        val m=SevenMatch(roster(rounds=1))
        m.record(m.rev,listOf(0,20));assertTrue(m.complete)
        val src=Mem();val book=SevenBook(src)
        book.save(m)
        val archive=book.backup().getJSONObject(0)
        assertFalse(archive.has("match"))
        val r=JSONObject(archive.getString("result"))
        assertEquals(setOf("schema","id","roster","round","rev","totals","out","ledger","winners","controllers","complete"),r.keys().asSequence().toSet())
        val dest=Mem();val imported=SevenBook(dest)
        repeat(2) { dest.write(imported.merge(book.backup())) }
        assertEquals(listOf(m.id),imported.ids())
        assertNull(imported.read(m.id))
        assertEquals(m.totals,imported.result(m.id)?.totals)
        assertEquals(ClubMode.PAPER,ClubGame.sevens(requireNotNull(imported.result(m.id)),1L).mode)
        val invalid=r.put("totals",JSONArray(listOf(0,21)))
        assertThrows(IllegalArgumentException::class.java) {
            imported.merge(JSONArray().put(JSONObject().put("at",1L).put("result",invalid.toString())))
        }
    }

    @Test fun networkAndPracticeActiveSavesNeverExport() {
        val s=Mem(); val book=SevenBook(s)
        val live=SevenMatch(roster("network"))
        val practice=SevenMatch(roster("practice").copy(bots=listOf(false,true)))
        book.save(live);book.save(practice)
        assertEquals(2,book.ids().size)
        assertEquals(0,book.backup().length())
        val dest=Mem()
        assertThrows(IllegalArgumentException::class.java) {
            SevenBook(dest).merge(JSONArray().put(JSONObject().put("at",1L).put("match",live.encode())))
        }
        assertTrue(dest.db.isEmpty())
    }

    @Test fun repositoryBackupRoundTripAndClubHistoryUsesSameCompletedId() {
        val m=SevenMatch(roster(rounds=1))
        m.record(m.rev,listOf(0,15))
        val src=GameRepository(Mem());SevenBook(src.store).save(m)
        val copy=GameRepository(Mem())
        val backup=src.exportBackup()
        copy.importBackup(backup,false);copy.importBackup(backup,false)
        assertEquals(listOf(m.id),SevenBook(copy.store).ids())
        val candidate=ClubBook(copy.store).candidates(copy).single { it.key=="sevens-"+m.id }
        assertEquals(listOf(0,15),candidate.scores)
        assertEquals(listOf(0),candidate.winners)
    }
}
