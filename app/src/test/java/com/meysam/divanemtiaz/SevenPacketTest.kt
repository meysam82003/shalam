package com.meysam.divanemtiaz

import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.random.Random
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SevenPacketTest {
    private fun match(n:Int=4,seed:Int=11):SevenMatch {
        val roster=SevenRoster(List(n) { "بازیکن $it" },List(n) { 10001+it },List(n){ false },
            SevenRules(rounds=2),"network")
        val deck=(0 until if(n>=6) 104 else 52).shuffled(Random(seed))
        return SevenMatch(roster,initialDeck=deck)
    }
    private fun assertView(m:SevenMatch,seat:Int,offer:SevenOffer,previous:SevenSeatState?=null):SevenSeatState {
        val raw=SevenPacket.state(m,seat)
        assertTrue(raw.toByteArray().size<=2048)
        val j=JSONObject(raw.removePrefix("state:view:"))
        assertTrue(listOf("deck","orders","journal","hands","stockCards","names","rules").none { j.has(it) })
        val p=SevenPacket.read(raw,offer,previous)
        val own=m.view(seat)
        assertEquals(own.hand,p.view.hand)
        assertEquals(own.legal.toSet(),p.view.legal.toSet())
        assertEquals(own,p.view.copy(legal=own.legal))
        assertEquals(m.controllers,p.controllers)
        for(i in m.roster.names.indices) if(i!=seat) assertTrue(p.view.hand.intersect(m.view(i).hand.toSet()).isEmpty())
        return p
    }

    @Test fun consentAndPrivateSnapshotForEveryRemoteSeat() {
        for(n in listOf(2,7)) {
            val m=match(n)
            for(seat in 1 until n) {
                val host=SevenOffer(m.roster,seat,m.id)
                val guest=SevenOffer.read(host.message(),seat)
                assertEquals(host,guest)
                host.verify(seat,guest.ready())
                assertThrows(IllegalArgumentException::class.java) { host.verify(0,guest.ready()) }
                assertThrows(IllegalArgumentException::class.java) { SevenOffer(m.roster,seat,m.id).verify(seat,guest.ready()) }
                assertView(m,seat,guest)
                if(n>2) assertThrows(IllegalArgumentException::class.java) {
                    SevenPacket.read(SevenPacket.state(m,seat),host.copy(seat=seat%6+1))
                }
            }
        }
        val m=match()
        val p=SevenPacket.state(m,1)
        val tampered=JSONObject(p.removePrefix("state:view:")).put("deck","secret")
        assertThrows(IllegalArgumentException::class.java){ SevenPacket.read("state:view:$tampered",SevenOffer(m.roster,1,m.id)) }
        val privateAsDiscard=JSONObject(p.removePrefix("state:view:"))
        privateAsDiscard.put("recent",privateAsDiscard.getString("h"))
        assertThrows(IllegalArgumentException::class.java){ SevenPacket.read("state:view:$privateAsDiscard",SevenOffer(m.roster,1,m.id)) }
    }

    @Test fun wrongSeatStaleMoveAndMalformedActionCannotChangeMatch() {
        val m=match()
        while(m.turn==0 && !m.ended) {
            val v=m.view(0)
            m.move(0,v.rev,v.legal.last())
        }
        assertFalse(m.ended)
        val seat=m.turn
        val v=m.view(seat)
        val move=v.legal.first()
        val raw=SevenPacket.command(v,move)
        val before=m.encode()
        val other=(1 until m.roster.names.size).first { it!=seat }
        assertThrows(IllegalArgumentException::class.java){ SevenPacket.accept(m,other,raw) }
        val forged="move:${v.round}:${v.rev}:999:4:7:1"
        assertThrows(IllegalArgumentException::class.java){ SevenPacket.accept(m,seat,forged) }
        assertEquals(before,m.encode())
        assertTrue(SevenPacket.accept(m,seat,raw))
        val after=m.encode()
        assertFalse(SevenPacket.accept(m,seat,raw))
        assertEquals(after,m.encode())
        m.cover(seat)
        assertThrows(IllegalArgumentException::class.java){ SevenPacket.accept(m,seat,raw) }
    }

    @Test fun sevenSeatsPlayAcrossRoundsWithCompactWireAndRestore() {
        var m=match(7,17)
        val offers=(1 until 7).associateWith { SevenOffer(m.roster,it,m.id) }
        val previous=mutableMapOf<Int,SevenSeatState>()
        var count=0
        while(!m.complete && count++<1600) {
            for((seat,offer) in offers) previous[seat]=assertView(m,seat,offer,previous[seat])
            if(m.ended) m.next(m.rev)
            else {
                val v=m.view(m.turn)
                val move=SevenBot.choose(v,Skill.STRONG)
                if(v.seat==0) m.move(0,v.rev,move)
                else assertTrue(SevenPacket.accept(m,v.seat,SevenPacket.command(v,move)))
            }
            if(count%37==0) m=SevenMatch.decode(m.encode())
            assertTrue(m.conservesCards())
        }
        assertTrue("Two-round network-mode game must finish",m.complete)
        for((seat,offer) in offers) assertTrue(assertView(m,seat,offer,previous[seat]).view.complete)
        assertEquals(2,m.ledger.size)
    }

    @Test fun coverConsentRequiresEveryOtherPresentHuman() {
        val m=match()
        val vote=SevenCoverVote(1,setOf(2,3))
        val stale=SevenCoverVote(1,setOf(2,3))
        assertThrows(IllegalArgumentException::class.java){ vote.receive(2,stale.reply(true)) }
        vote.receive(2,vote.reply(true))
        assertThrows(IllegalArgumentException::class.java){ vote.apply(m,setOf(2,3)) }
        assertThrows(IllegalArgumentException::class.java){ vote.receive(2,vote.reply(true)) }
        vote.receive(3,vote.reply(true))
        assertTrue(vote.agreed)
        assertThrows(IllegalArgumentException::class.java){ vote.apply(m,setOf(2)) }
        vote.apply(m,setOf(2,3))
        assertTrue(m.controllers[1])
        assertTrue(SevenMatch.decode(m.encode()).controllers[1])
    }

    private class Store:KeyValueStore {
        private val data=mutableMapOf<String,String>()
        @Synchronized override fun get(key:String)=data[key]
        @Synchronized override fun write(changes:Map<String,String?>) {
            for((k,v) in changes) if(v==null) data.remove(k) else data[k]=v
        }
    }
    private class Wire(val socket:Socket,pipe:LanPipe,host:Boolean,channel:String) {
        private val inq=ArrayBlockingQueue<String>(8)
        private val outq=ArrayBlockingQueue<String>(8)
        private val worker=thread(isDaemon=true) {
            try { ConnectWire(pipe,host,channel) { socket.close() }.run(outq) { inq.add(it) } }
            catch(_:IOException) { }
        }
        fun send(raw:String) { outq.add(raw) }
        fun read()=requireNotNull(inq.poll(3,TimeUnit.SECONDS))
        fun awaitClose() { worker.join(3000);assertFalse(worker.isAlive);assertTrue(socket.isClosed) }
    }
    private class Paired(val server:Wire,val client:Wire) {
        fun fromHost(raw:String):String { server.send(raw);return client.read() }
        fun fromGuest(raw:String):String { client.send(raw);return server.read() }
        fun disconnect() { client.socket.close();client.awaitClose();server.awaitClose() }
    }
    private fun link(m:SevenMatch,seat:Int,hostStore:Store,guestStore:Store):Paired {
        val ip=InetAddress.getLoopbackAddress()
        ServerSocket(0,1,ip).use { listener ->
            val route=InetAddress.getByName("192.168.43.1") as Inet4Address
            val ticket=Invite.issue(route,listener.localPort,sevenTopic(seat))
            val parsed=Invite.parse(ticket.qr(),sevenTopic(seat))
            val gs=Socket(ip,parsed.port)
            val hs=listener.accept()
            listOf(gs,hs).forEach { it.soTimeout=5000;it.tcpNoDelay=true }
            val task=FutureTask {
                val pipe=LanPipe(hs,ticket.key,true)
                pipe to ConnectSession.accept(pipe,hostStore,sevenTopic(seat),m.id,m.roster.encode().toString())
            }
            val worker=thread(isDaemon=true) { task.run() }
            try {
                val gp=LanPipe(gs,parsed.key,false)
                val guest=ConnectSession.join(gp,guestStore,sevenTopic(seat))
                assertTrue(guest.matchesMatch(sevenTopic(seat),m.id))
                assertFalse(guest.matchesMatch(sevenTopic(seat),java.util.UUID.randomUUID().toString()))
                val (hp,host)=task.get(4,TimeUnit.SECONDS)
                assertEquals(host.channel,guest.channel)
                val pair=Paired(Wire(hs,hp,true,host.channel),Wire(gs,gp,false,guest.channel))
                val offer=SevenOffer(m.roster,seat,m.id)
                val received=SevenOffer.read(pair.fromHost(offer.message()),seat)
                offer.verify(seat,pair.fromGuest(received.ready()))
                host.approve()
                return pair
            } catch(t:Throwable) { hs.close();gs.close();throw t }
            finally { worker.join(3000) }
        }
    }

    @Test(timeout=20000) fun encryptedSocketConsentAndReconnectKeepsSeatAndRevision() {
        var m=match(2,19)
        val hs=Store();val gs=Store()
        val first=link(m,1,hs,gs)
        val offer=SevenOffer(m.roster,1,m.id)
        val before=SevenPacket.read(first.fromHost(SevenPacket.state(m,1)),offer)
        while(m.turn==0 && !m.ended) {
            val own=m.view(0)
            m.move(0,own.rev,SevenBot.choose(own,Skill.STRONG))
        }
        assertEquals(1,m.turn)
        val own=SevenPacket.read(first.fromHost(SevenPacket.state(m,1)),offer,before)
        assertEquals(m.view(1).hand,own.view.hand)
        val move=SevenBot.choose(own.view,Skill.STRONG)
        assertTrue(SevenPacket.accept(m,1,first.fromGuest(SevenPacket.command(own.view,move))))
        val saved=m.encode()
        val played=SevenPacket.read(first.fromHost(SevenPacket.state(m,1)),offer,own)
        first.disconnect()
        m=SevenMatch.decode(saved)
        val second=link(m,1,hs,gs)
        try {
            val resumed=SevenPacket.read(second.fromHost(SevenPacket.state(m,1)),offer,played)
            assertEquals(played,resumed)
            assertFalse(SevenPacket.accept(m,1,second.fromGuest(SevenPacket.command(own.view,move))))
            assertEquals(saved,m.encode())
        } finally { second.disconnect() }
    }
    @Test(timeout=30000) fun publicCompletedResultTransfersInAcknowledgedChunksAndDeduplicatesOnGuest() {
        val n=7
        val roster=SevenRoster(List(n) { "بازیکن "+it+" دوستان هفت خبیث" },List(n){10001+it},List(n){false},
            SevenRules(rounds=30),"network")
        val m=SevenMatch(roster,initialDeck=(0..103).shuffled(Random(910)))
        var actions=0
        while(!m.complete && actions++<10000) {
            if(m.ended) m.next(m.rev) else {
                val v=m.view(m.turn)
                m.move(v.seat,v.rev,SevenBot.choose(v,Skill.STRONG,0))
            }
        }
        assertTrue(m.complete)
        val offer=SevenOffer(roster,1,m.id)
        val guestStore=Store()
        val pair=link(m,1,Store(),guestStore)
        try {
            val state=SevenPacket.read(pair.fromHost(SevenPacket.state(m,1)),offer)
            val frames=SevenResultWire.frames(m)
            assertTrue(frames.size>1)
            assertTrue(frames.all { it.toByteArray().size<=2048 })
            val receiver=SevenResultWire.Receiver(offer)
            assertThrows(IllegalArgumentException::class.java){receiver.accept(frames[1],state)}
            val premature=state.copy(view=state.view.copy(complete=false))
            assertThrows(IllegalArgumentException::class.java){receiver.accept(frames[0],premature)}
            var final:SevenResult?=null
            for((i,frame) in frames.withIndex()) {
                val (index,result)=receiver.accept(pair.fromHost(frame),state)
                assertEquals(i,index)
                assertEquals(i,SevenResultWire.ackIndex(pair.fromGuest(SevenResultWire.ack(index))))
                if(i==frames.lastIndex) final=result else assertNull(result)
            }
            val result=requireNotNull(final)
            assertEquals(SevenResult.read(m.archive()),result)
            val raw=JSONObject(result.encode())
            assertFalse(raw.has("orders"));assertFalse(raw.has("journal"));assertFalse(raw.has("hands"))
            val book=SevenBook(guestStore)
            val backup=org.json.JSONArray().put(JSONObject().put("at",1L).put("result",result.encode()))
            guestStore.write(book.merge(backup));guestStore.write(book.merge(backup))
            assertEquals(listOf(m.id),book.ids());assertEquals(result,book.result(m.id));assertNull(book.read(m.id))
            val wrong=SevenResultWire.Receiver(offer.copy(matchId=java.util.UUID.randomUUID().toString()))
            for(frame in frames.dropLast(1)) wrong.accept(frame,state)
            assertThrows(IllegalArgumentException::class.java){wrong.accept(frames.last(),state)}
        } finally { pair.disconnect() }
    }

}
