package com.meysam.divanemtiaz

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ConnectLobbyTest {
    private fun table(bots:List<Boolean> = List(4){false}) = TableMatch(
        TableRules(TableGame.MENFI,fixedSpades=true), listOf("ندا","حسن","علی","زهرا"),bots,false,network=true
    )

    @Test fun changingRosterPreservesDealAndInvalidatesPreviousConsent() {
        val m=table()
        val before=JSONObject(m.encode())
        val offer=ConnectLobby.offer(m,2,30)
        m.configureLobby(listOf("ندا","علی","حسن","زهرا"),listOf(10,12,11,13),listOf(false,true,false,false))
        val after=JSONObject(m.encode())
        assertEquals(before.getString("id"),after.getString("id"))
        assertEquals(before.getJSONArray("deck").toString(),after.getJSONArray("deck").toString())
        assertEquals(m.names,TableMatch.decode(m.encode()).names)
        assertEquals(m.avatars,TableMatch.decode(m.encode()).avatars)
        assertEquals(m.bots,TableMatch.decode(m.encode()).bots)
        assertEquals(m.bots,m.controllers)
        val newOffer=ConnectLobby.offer(m,2,30)
        assertEquals("حسن",newOffer.names[2])
        assertThrows(IllegalArgumentException::class.java){newOffer.verify(2,offer.ready())}
        assertThrows(IllegalArgumentException::class.java){ConnectLobby.offer(m,1,30)}
        newOffer.verify(2,newOffer.ready())
        assertThrows(IllegalArgumentException::class.java){m.configureLobby(m.names,m.avatars,listOf(false,true,true,true))}
        m.lockRoster()
        val saved=TableMatch.decode(m.encode())
        assertTrue(saved.rosterLocked)
        assertThrows(IllegalArgumentException::class.java){saved.configureLobby(m.names,m.avatars,m.bots)}
    }

    @Test fun rosterBeforeReadyHasRulesButNoPrivateState() {
        val m=table()
        val offer=ConnectLobby.offer(m,2,30)
        val raw=offer.encode()
        val j=JSONObject(raw)
        assertEquals(setOf("game","seat","names","avatars","bots","rules","grace","token"),j.keys().asSequence().toSet())
        assertTrue(offer.rules.contains("شاید ۱"))
        val guest=ConnectLobby.decode(raw,m.rules.game,2)
        assertEquals(offer,guest)
        offer.verify(2,guest.ready())
        assertThrows(IllegalArgumentException::class.java){ offer.verify(1,guest.ready()) }
        assertThrows(IllegalArgumentException::class.java){ ConnectLobby.offer(m,2,60).verify(2,guest.ready()) }
        assertThrows(IllegalArgumentException::class.java){ ConnectLobby.decode(raw,m.rules.game,3) }
        assertThrows(IllegalArgumentException::class.java){ ConnectLobby.decode(raw,TableGame.HOKM,2) }
        assertThrows(IllegalArgumentException::class.java){ ConnectLobby.offer(m,3,0) }
        assertThrows(IllegalArgumentException::class.java){ ConnectLobby.offer(table(listOf(false,true,false,false)),1,30) }
    }
    @Test fun graceUsesMonotonicTimeAndNeverRoundsDownEarly() {
        for(grace in listOf(15,30,60,120)) {
            val t=1000_000L
            val end=t+grace*1000L
            assertEquals(grace,ConnectLobby.waitSeconds(grace,t,t))
            assertEquals(1,ConnectLobby.waitSeconds(grace,t,end-1))
            assertEquals(0,ConnectLobby.waitSeconds(grace,t,end))
            assertEquals(0,ConnectLobby.waitSeconds(grace,t,end+999))
            assertThrows(IllegalArgumentException::class.java){ ConnectLobby.waitSeconds(grace,t,t-1) }
        }
    }
    @Test fun rejectionReplayOrDisconnectCannotReplaceAHuman() {
        val m=table()
        val present=setOf(1,3)
        val vote=CoverVote(2,present)
        val first=CoverVote.parse(vote.query(),1)
        assertThrows(IllegalArgumentException::class.java){ CoverVote.parse(vote.query(),2) }
        assertThrows(IllegalArgumentException::class.java){ vote.receive(2,first.reply(true)) }
        vote.receive(1,first.reply(true))
        assertThrows(IllegalArgumentException::class.java){ vote.receive(1,first.reply(true)) }
        assertThrows(IllegalArgumentException::class.java){ vote.apply(m,present) }
        vote.receive(3,first.reply(false))
        assertTrue(vote.rejected)
        assertThrows(IllegalArgumentException::class.java){ vote.apply(m,present) }
        val again=CoverVote(2,present)
        assertThrows(IllegalArgumentException::class.java){ again.receive(1,first.reply(true)) }
        present.forEach { again.receive(it,again.reply(true)) }
        assertThrows(IllegalArgumentException::class.java){ again.apply(m,setOf(1)) }
        assertEquals(m.bots,m.controllers)
        again.apply(m,present)
        assertTrue(TableMatch.decode(m.encode()).controllers[2])
    }
    @Test fun allOtherHumansMustBePresent() {
        val m=table()
        assertThrows(IllegalArgumentException::class.java){ CoverVote(1,emptySet()).apply(m,emptySet()) }
        val two=table(listOf(false,true,true,false))
        CoverVote(3,emptySet()).apply(two,emptySet())
        assertEquals(listOf(false,true,true,true),two.controllers)
    }
}
