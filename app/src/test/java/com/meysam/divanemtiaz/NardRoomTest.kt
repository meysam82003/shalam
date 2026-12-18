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

    @Test(timeout=20000) fun encryptedGuestTurnThenReconnectFromSavedRoll() {
        val loopback=java.net.InetAddress.getLoopbackAddress()
        val g=NardGame(NardRules(target=3))
        val rng=Random(708)
        while(g.turn!=-1 || g.canRoll) {
            if(g.canRoll) g.roll(g.revision,rng) else g.play(g.revision,g.moves.first())
        }
        val rev=g.revision
        repeat(2) { connection ->
            val secret=ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
            java.net.ServerSocket(0,1,loopback).use { server ->
                val work=java.util.concurrent.FutureTask {
                    server.accept().use { socket ->
                        socket.soTimeout=5000
                        val link=LanPipe(socket,secret,true)
                        link.send("state:begin:"+g.replay(0).encode())
                        assertEquals("move:ack:0",link.read())
                        link.send(NardRoom.chunk(g,0))
                        assertEquals("move:ack:"+g.revision,link.read())
                        link.send("state:play:"+g.revision)
                        if(connection==0) {
                            val msg=link.read()
                            require(msg.startsWith("move:"))
                            NardRoom.request(g,-1,msg.drop(5))
                            link.send(NardRoom.chunk(g,rev))
                        }
                        g.encode()
                    }
                }
                Thread(work).start()
                java.net.Socket(loopback,server.localPort).use { socket ->
                    socket.soTimeout=5000
                    val link=LanPipe(socket,secret,false)
                    val mirror=NardGame.decode(link.read().removePrefix("state:begin:"))
                    link.send("move:ack:0")
                    NardRoom.receive(mirror,link.read())
                    link.send("move:ack:"+mirror.revision)
                    assertEquals("state:play:"+mirror.revision,link.read())
                    if(connection==0) {
                        val m=mirror.moves.first()
                        link.send("move:$rev:"+NardRoom.code(m))
                        assertEquals(m,NardRoom.receive(mirror,link.read()))
                    }
                    assertEquals(rev+1,mirror.revision)
                    assertEquals(work.get(6,java.util.concurrent.TimeUnit.SECONDS),mirror.encode())
                    assertEquals(g.dice,mirror.dice)
                }
            }
        }
    }
}
