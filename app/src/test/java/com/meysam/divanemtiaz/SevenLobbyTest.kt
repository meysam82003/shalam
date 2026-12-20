package com.meysam.divanemtiaz
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SevenLobbyTest {
    private class Mem:KeyValueStore {
        private val data=mutableMapOf<String,String?>()
        override fun get(key:String)=data[key]
        override fun write(changes:Map<String,String?>) { data.putAll(changes) }
    }
    @Test fun changingGuestSeatsRevokesConsentAndLocksCheckpointBeforePlay() {
        val roster=SevenRoster(listOf("میزبان","علی","رضا","بهار"),listOf(10,11,12,13),
            listOf(false,false,false,false),SevenRules(rounds=1),"network")
        val m=SevenMatch(roster)
        val book=SevenBook(Mem());book.save(m)
        val before=JSONObject(m.encode()).getJSONArray("orders").toString()
        val offer=SevenOffer(roster,2,m.id)
        m.configureLobby(listOf("میزبان","رضا","علی","بهار"),listOf(10,12,11,13),listOf(false,true,false,false))
        assertEquals(before,JSONObject(m.encode()).getJSONArray("orders").toString())
        assertEquals("علی",m.roster.names[2])
        assertEquals(listOf(false,true,false,false),m.controllers)
        val fresh=SevenOffer(m.roster,2,m.id)
        assertThrows(IllegalArgumentException::class.java){fresh.verify(2,offer.ready())}
        fresh.verify(2,fresh.ready())
        book.save(m)
        val old=requireNotNull(book.read(m.id))
        assertEquals(m.roster,old.roster)
        m.lockRoster()
        book.save(m)
        val restored=requireNotNull(book.read(m.id))
        assertTrue(restored.rosterLocked)
        assertThrows(IllegalArgumentException::class.java){restored.configureLobby(roster.names,roster.avatars,roster.bots)}
        assertThrows(IllegalArgumentException::class.java){book.save(old)}
        assertTrue(restored.conservesCards())
    }
}
