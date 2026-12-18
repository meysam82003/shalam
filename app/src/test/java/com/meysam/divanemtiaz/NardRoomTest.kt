package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class NardRoomTest {
    @Test fun onlyCurrentSeatCanRequestActionsAndHostOwnsTheRoll() {
        val g=NardGame(NardRules(doubling=true))
        assertThrows(IllegalArgumentException::class.java) { NardRoom.request(g,-1,"0:roll") }
        val mirror=NardGame.decode(g.encode())
        NardRoom.request(g,1,"0:roll")
        val roll=NardRoom.chunk(g,0)
        NardRoom.receive(mirror,roll)
        assertThrows(IllegalArgumentException::class.java) { NardRoom.receive(mirror,roll) }
        assertThrows(IllegalArgumentException::class.java) { NardRoom.request(g,g.turn,"1:66") }
        assertThrows(IllegalArgumentException::class.java) { NardRoom.request(g,g.turn,"1:roll") }
        assertThrows(IllegalArgumentException::class.java) { NardRoom.request(g,g.turn,"0:roll") }
        while(!g.canRoll) {
            val m=g.moves.first()
            val n=g.revision
            val cmd="$n:"+NardRoom.code(m)
            assertThrows(IllegalArgumentException::class.java) { NardRoom.request(g,-g.turn,cmd) }
            NardRoom.request(g,g.turn,cmd)
            assertEquals(m,NardRoom.receive(mirror,NardRoom.chunk(g,n)))
        }
        assertEquals(g.encode(),mirror.encode())
        NardRoom.request(g,g.actor,"${g.revision}:offer")
        NardRoom.request(g,g.actor,"${g.revision}:accept")
        assertEquals(2,g.cube)
    }

    @Test fun replayLongMatchOverBoundedFrames() {
        val g=NardGame(NardRules(target=5,holdHomeHits=true,triple=false))
        val r=Random(201)
        while(!g.complete) {
            if(g.winner!=0) g.next(g.revision)
            else if(g.canRoll) g.roll(g.revision,r)
            else g.play(g.revision,g.moves.random(r))
        }
        assertTrue(g.revision>180)
        val client=NardGame.decode(g.replay(0).encode())
        while(client.revision<g.revision) {
            val chunk=NardRoom.chunk(g,client.revision)
            assertTrue(chunk.toByteArray().size<=1200)
            NardRoom.receive(client,chunk)
        }
        assertEquals(g.encode(),client.encode())
    }
}
