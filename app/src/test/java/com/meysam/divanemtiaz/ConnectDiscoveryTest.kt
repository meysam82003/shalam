package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test

class ConnectDiscoveryTest {
    private val label = "000913"
    private val type = ConnectListing.TYPE

    @Test fun publicDirectoryRoundTripsEverySupportedSeatWithoutCredentials() {
        val topics = BoardKind.values().map { it.name } + NardRoom.TOPIC +
            TableGame.values().flatMap { game -> (1..3).map { tableTopic(game,it) } } +
            (1..7).map { FamilySeal.topic(it) } + (1..7).map { "SEVENS1.$it" } + (1..11).map(::doloTopic)
        val names = topics.map { ConnectListing.create(label,it).name }
        assertEquals(topics.size,names.distinct().size)
        for ((topic,name) in topics.zip(names)) {
            assertEquals("Divan2-000913-" + topic.replace('.','-'),name)
            for (variant in listOf(type, type.dropLast(1), "." + type.dropLast(1))) {
                val parsed = requireNotNull(ConnectListing.parse(variant,name))
                assertEquals(label,parsed.label)
                assertEquals(topic,parsed.topic)
            }
        }
    }

    @Test fun malformedNamesAndUnexpectedFieldsAreRejected() {
        val good = "Divan2-000913-COURT2-HOKM-1"
        assertNull(ConnectListing.parse("_example._tcp.",good))
        assertNull(ConnectListing.parse(null,null))
        for (name in listOf("", "Divan1-000913-THREE", "Divan2-000913-COURT2.HOKM.1",
            "$good (2)", "$good|key", "Divan2-000913-FAMILY1-8", "Divan2-000913-COURT2-HOKM-0",
            "Divan2-000913-COURT2-MENFI-4", "Divan2-000913-NARD-2", "Divan2-000913-SEVENS1-0", "Divan2-000913-DOLO1-0", "Divan2-000913-DOLO1-12",
            "Divan2-00091a-THREE", "Divan2-000913-THREE\n", "a".repeat(9000))) {
            assertNull(name,ConnectListing.parse(type,name))
        }
        assertThrows(IllegalArgumentException::class.java) { ConnectListing.create("000913_","THREE") }
        assertThrows(IllegalArgumentException::class.java) { ConnectListing.create(label,"THREE-user") }
    }

    @Test fun duplicateLostAndWrongResolutionCannotRewriteAnActiveEndpoint() {
        val queue = ConnectQueue<Int>()
        val rooms = (1..4).map { ConnectListing.create("00000$it","FOUR") }
        rooms.forEachIndexed { index,room ->
            queue.offer(room,index)
            queue.offer(room,991)
        }
        assertEquals(0,queue.next())
        assertNull(queue.next())
        queue.lost(rooms[0].name)
        queue.lost(rooms[1].name)
        assertFalse(queue.finish(rooms[0].name))
        assertEquals(2,queue.next())
        assertFalse(queue.finish(rooms[1].name))
        assertEquals(3,queue.next())
        assertTrue(queue.finish(rooms[3].name))
        assertNull(queue.next())
        assertFalse(queue.finish(null))
    }

    @Test fun discoveryWorkIsCappedEvenIfEveryResolutionFails() {
        val queue = ConnectQueue<Int>()
        repeat(200) { queue.offer(ConnectListing.create(it.toString().padStart(6,'0'),"THREE"),it) }
        repeat(24) {
            assertEquals(it,queue.next())
            assertFalse(queue.finish(null))
        }
        queue.offer(ConnectListing.create("999999","FLIP"),777)
        assertNull(queue.next())
    }

    @Test fun roomReturningWithNewEndpointCannotBeShadowedByOldResolution() {
        val q=ConnectQueue<Int>()
        val r=ConnectListing.create(label,"COURT2.HOKM.1")
        q.offer(r,1024)
        assertEquals(1024,q.next())
        q.lost(r.name)
        q.offer(r,2048)
        assertFalse(q.finish(r.name))
        assertEquals(2048,q.next())
        assertTrue(q.finish(r.name))
        q.lost(r.name)
        q.offer(r,4096)
        assertEquals(4096,q.next())
        assertTrue(q.finish(r.name))
        repeat(30) {
            q.lost(r.name)
            q.offer(r,5000+it)
            if(it<21) { assertEquals(5000+it,q.next()); assertTrue(q.finish(r.name)) }
            else assertNull(q.next())
        }
    }
}
