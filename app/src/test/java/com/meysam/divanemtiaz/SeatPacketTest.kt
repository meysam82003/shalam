package com.meysam.divanemtiaz

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SeatPacketTest {
    private fun game(g:TableGame=TableGame.MENFI,seed:Int=42):TableMatch {
        val rules=TableRules(g,shalam=ShalamTable(joker=g==TableGame.SHALAM,minimum=50))
        return TableMatch(rules,List(4) { "بازیکن $it" },List(4) { false },false,
            initialDeck=rules.deck.shuffled(Random(seed)),network=true)
    }
    @Test fun packetScopeAndAllThreeGames() {
        for(g in TableGame.values()) for(seed in 1..6) {
            val m=game(g,seed)
            while(true) {
                for(s in 0..3) {
                    val wire=SeatPacket.forSeat(m,s).encode()
                    val json=JSONObject(wire)
                    assertFalse(listOf("deck","events","history","kitty","hands").any { json.has(it) })
                    val p=SeatPacket.decode(wire,g,s)
                    val v=m.table.view(s)
                    assertEquals(v.archive,p.view.archive)
                    assertEquals(v.scores,p.view.scores)
                    assertEquals(v.wins,List(2) { v.bySeat[it]+v.bySeat[it+2] })
                    assertEquals(v.hand,p.view.hand)
                    assertEquals(v.trick,p.view.trick)
                    assertEquals(v.legal,p.view.legal)
                    assertEquals(v.bid,p.view.bid)
                    if(s%2!=v.turn%2) assertFalse(json.has("pair"))
                    if(s!=v.turn) assertTrue(p.view.legal.isEmpty())
                }
                val v=m.table.view(m.table.turn)
                if(v.phase==Phase.END) break
                val cmd=SeatPacket.forSeat(m,v.turn).command(TableBot.choose(v))
                assertTrue(SeatPacket.accept(m,v.turn,cmd))
                assertFalse(SeatPacket.accept(m,v.turn,cmd))
            }
        }
    }

    @Test fun opponentCannotDistinguishPrivateValuesOrPermutedHands() {
        val a=game()
        val b=game()
        a.move(0,0,-1)
        b.move(0,0,7)
        fun wire(m:TableMatch,s:Int)=SeatPacket.forSeat(m,s).encode()
        for(s in listOf(1,3)) assertEquals(wire(a,s),wire(b,s))
        assertNotEquals(wire(a,2),wire(b,2))
        val x=TableMatch(TableRules(TableGame.HOKM),a.names,a.bots,false,initialDeck=(0..51).toList(),network=true)
        val other=(0..51).toMutableList()
        for(i in 0..48 step 4) { other[i+1]=i+2; other[i+2]=i+1 }
        val y=TableMatch(x.rules,x.names,x.bots,false,initialDeck=other,network=true)
        assertEquals(wire(x,0),wire(y,0))
        assertEquals(5,SeatPacket.decode(wire(x,1),TableGame.HOKM,1).view.hand.size)
    }

    @Test fun reviseReconnectAndRejectForgedTurn() {
        val m=game()
        assertThrows(IllegalArgumentException::class.java) { SeatPacket.accept(m,1,"move:1:0:play:3") }
        assertThrows(IllegalArgumentException::class.java) { SeatPacket.accept(m,0,"move:1:0:play:30") }
        assertThrows(IllegalArgumentException::class.java) { SeatPacket.accept(m,1,"move:1:0:0:play:3") }
        assertEquals(0,m.table.revision)
        m.move(0,0,5); m.move(2,1,4); m.move(2,2,6)
        val stale=SeatPacket.forSeat(m,0).command(6)
        repeat(4) { m.second() }
        assertTrue(SeatPacket.accept(m,0,SeatPacket.forSeat(m,0).command(6,true)))
        val saved=TableMatch.decode(m.encode())
        assertTrue(saved.network)
        assertEquals(16,saved.remaining)
        assertNull(saved.table.view(0).bid!!.proposal)
        assertFalse(SeatPacket.accept(saved,0,stale))
        assertFalse(SeatPacket.accept(saved,0,"move:2:4:play:7"))
        assertTrue(SeatPacket.accept(saved,0,"move:1:4:play:7"))
        assertTrue(SeatPacket.accept(saved,2,"move:1:5:play:7"))
        assertEquals(7,saved.table.view(1).commitments.first())
    }

    @Test(timeout=15000) fun threeSeparateEncryptedGuests() {
        val m=game()
        m.move(0,0,-1)
        val local=InetAddress.getLoopbackAddress()
        ServerSocket(0,3,local).use { server ->
            val keys=List(3){ i -> ByteArray(32) { (i*32+it).toByte() } }
            val host=FutureTask {
                val sockets=keys.map { server.accept().apply { soTimeout=5000 } }
                try {
                    val pipes=sockets.mapIndexed { i,s -> LanPipe(s,keys[i],true) }
                    pipes.forEachIndexed { i,p -> p.send("state:"+SeatPacket.forSeat(m,i+1).encode()) }
                    assertTrue(SeatPacket.accept(m,2,pipes[1].read()))
                    m.table.revision
                } finally { sockets.forEach { it.close() } }
            }
            Thread(host).start()
            val sockets=keys.map { Socket(local,server.localPort).apply { soTimeout=5000 } }
            try {
                val guests=sockets.mapIndexed { i,s -> LanPipe(s,keys[i],false) }
                guests.forEachIndexed { i,pipe ->
                    val raw=pipe.read().removePrefix("state:")
                    val v=SeatPacket.decode(raw,TableGame.MENFI,i+1)
                    if(i==1) {
                        assertTrue(v.view.bid!!.first.uncertain)
                        pipe.send(v.command(4))
                    } else assertFalse(JSONObject(raw).has("pair"))
                }
                assertEquals(2,host.get(6,TimeUnit.SECONDS))
            } finally { sockets.forEach { it.close() } }
        }
    }

    @Test fun invitationsBindGameAndSeat() {
        val topic=tableTopic(TableGame.MENFI,2)
        val qr=Invite(InetAddress.getByName("192.168.1.5"),12000,ByteArray(32),topic).qr()
        assertEquals(topic,Invite.parse(qr,topic).topic)
        assertThrows(IllegalArgumentException::class.java) { Invite.parse(qr,tableTopic(TableGame.MENFI,1)) }
        assertThrows(IllegalArgumentException::class.java) { Invite.parse(qr,tableTopic(TableGame.HOKM,2)) }
    }

    @Test fun allHumanBotSeatAssignmentsBothDirectionsRestoreWithoutChangingViews() {
        var deals=0
        for(g in TableGame.values()) for(mask in 1..15) for(step in listOf(-1,1)) {
            val bots=List(4) { mask and (1 shl it)==0 }
            val rules=TableRules(g,step=step,shalam=ShalamTable(joker=g==TableGame.SHALAM && mask%2==1))
            var m=TableMatch(rules,List(4) { "P$it" },bots,false,initialDeck=rules.deck.shuffled(Random(++deals)),
                first=mask%4,network=!bots[0] && bots.count { !it }>1)
            while(true) {
                val seat=m.table.turn
                val v=m.table.view(seat)
                if(v.phase==Phase.END) break
                if(v.revision%11==0) {
                    val restored=TableMatch.decode(m.encode())
                    for(i in 0..3) assertEquals(m.table.view(i),restored.table.view(i))
                    m=restored
                }
                val n=TableBot.choose(v)
                if(bots[seat]) m.move(seat,v.revision,n)
                else {
                    val wire=SeatPacket.forSeat(m,seat).encode()
                    val visible=SeatPacket.decode(wire,g,seat)
                    assertTrue(n in visible.view.legal)
                    assertTrue(SeatPacket.accept(m,seat,visible.command(n)))
                }
                assertEquals(rules.deck,m.table.inventory().sorted())
                assertTrue(m.table.revision<=150)
            }
            assertEquals(m.totals,TableMatch.decode(m.encode()).totals)
        }
        assertEquals(90,deals)
    }
}
