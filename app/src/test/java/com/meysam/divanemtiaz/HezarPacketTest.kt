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

class HezarPacketTest {
    private fun match(n:Int=4,rules:HezarLocalRules=HezarLocalRules(),seed:Int=11):HezarMatch{
        val roster=HezarRoster(List(n){"بازیکن $it"},List(n){10001+it},List(n){false},rules,"network",dealer=n-1)
        return HezarMatch(roster,initialDeck=(0 until rules.totalCards).shuffled(Random(seed))).apply{lockRoster()}
    }
    private fun assertView(m:HezarMatch,seat:Int,offer:HezarOffer,previous:HezarSeatState?=null):HezarSeatState{
        val raw=HezarPacket.state(m,seat);assertTrue(raw.toByteArray().size<=2048)
        val j=JSONObject(raw.removePrefix("state:view:"));assertTrue(listOf("orders","deck","journal","hands","stockCards").none{j.has(it)})
        val p=HezarPacket.read(raw,offer,previous);val v=m.view(seat)
        assertEquals(v.copy(ledger=v.ledger.takeLast(1)),p.view)
        for(i in m.roster.names.indices)if(i!=seat)assertTrue(p.view.hand.intersect(m.view(i).hand.toSet()).isEmpty())
        assertEquals(m.controllers,p.controllers);return p
    }
    @Test fun largestRosterAndPrivateProjection(){
        val m=match(12,HezarLocalRules(decks=4,jokers=24,team=true))
        for(i in 1 until 12){val offer=HezarOffer(m.roster,i,m.id);assertEquals(offer,HezarOffer.read(offer.message(),i));offer.verify(i,offer.ready());assertView(m,i,offer)}
        val offer=HezarOffer(m.roster,1,m.id)
        val j=JSONObject(HezarPacket.state(m,1).removePrefix("state:view:")).put("orders","secret")
        assertThrows(IllegalArgumentException::class.java){HezarPacket.read("state:view:$j",offer)}
        assertThrows(IllegalArgumentException::class.java){HezarPacket.read(HezarPacket.state(m,2),offer)}
    }
    @Test fun fullTwoRoundsAndResumeAndGuestValidation(){
        var m=match(2,HezarLocalRules(jokers=1,packet=2,target=0,roundLimit=2))
        val offer=HezarOffer(m.roster,1,m.id);var p=assertView(m,1,offer)
        repeat(2){
            while(!m.ended){
                val v=m.view(m.turn);val move=v.legal.first{it.action==HezarAction.DROP}
                if(v.seat==0)m.move(0,v.rev,move)
                else {
                    val raw=HezarPacket.command(v,move);assertTrue(HezarPacket.accept(m,1,raw))
                    assertFalse(HezarPacket.accept(m,1,raw))
                }
                p=assertView(m,1,offer,p)
            }
            if(it==0){m.next(m.rev);p=assertView(m,1,offer,p)}
        }
        assertTrue(m.needsTieRuling);m.resolveTie(m.rev,false);assertView(m,1,offer,p)
        m=HezarMatch.decode(m.encode());assertTrue(m.complete);assertEquals(1,m.starter);assertEquals(1,m.roster.dealer)
    }
    @Test fun rejectWrongSeatCurrentRevisionAndTamper(){
        val m=match(4);val host=m.view(0);m.move(0,host.rev,host.legal.first())
        val v=m.view(1);val raw=HezarPacket.command(v,v.legal.first());val before=m.encode()
        assertThrows(IllegalArgumentException::class.java){HezarPacket.accept(m,2,raw)}
        assertThrows(IllegalArgumentException::class.java){HezarPacket.accept(m,1,"move:${v.round}:${v.rev}:999:0:-1")}
        assertEquals(before,m.encode())
    }
    @Test fun allConnectedPeersMustConsentToCover(){
        val m=match();val v=HezarCoverVote(1,setOf(2,3))
        v.receive(2,v.reply(true));assertFalse(v.agreed)
        assertThrows(IllegalArgumentException::class.java){v.apply(m,setOf(2,3))}
        v.receive(3,v.reply(true));v.apply(m,setOf(2,3));assertTrue(m.controllers[1])
        assertEquals(m.controllers,HezarMatch.decode(m.encode()).controllers)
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
    private fun link(m:HezarMatch,seat:Int,hostStore:Store,guestStore:Store):Paired {
        val ip=InetAddress.getLoopbackAddress()
        ServerSocket(0,1,ip).use { listener ->
            val route=InetAddress.getByName("192.168.43.1") as Inet4Address
            val ticket=Invite.issue(route,listener.localPort,hezarTopic(seat))
            val parsed=Invite.parse(ticket.qr(),hezarTopic(seat))
            val gs=Socket(ip,parsed.port)
            val hs=listener.accept()
            listOf(gs,hs).forEach { it.soTimeout=5000;it.tcpNoDelay=true }
            val task=FutureTask {
                val pipe=LanPipe(hs,ticket.key,true)
                pipe to ConnectSession.accept(pipe,hostStore,hezarTopic(seat),m.id,m.roster.encode().toString())
            }
            val worker=thread(isDaemon=true) { task.run() }
            try {
                val gp=LanPipe(gs,parsed.key,false)
                val guest=ConnectSession.join(gp,guestStore,hezarTopic(seat))
                assertTrue(guest.matchesMatch(hezarTopic(seat),m.id))
                assertFalse(guest.matchesMatch(hezarTopic(seat),java.util.UUID.randomUUID().toString()))
                val (hp,host)=task.get(4,TimeUnit.SECONDS)
                assertEquals(host.channel,guest.channel)
                val pair=Paired(Wire(hs,hp,true,host.channel),Wire(gs,gp,false,guest.channel))
                val offer=HezarOffer(m.roster,seat,m.id)
                val received=HezarOffer.read(pair.fromHost(offer.message()),seat)
                offer.verify(seat,pair.fromGuest(received.ready()))
                host.approve()
                return pair
            } catch(t:Throwable) { hs.close();gs.close();throw t }
            finally { worker.join(3000) }
        }
    }


    @Test(timeout=20000) fun encryptedSocketReconnectKeepsSeatAndRevision(){
        var m=match(2,HezarLocalRules(jokers=1,packet=2,roundLimit=1))
        val hs=Store();val gs=Store();val pair=link(m,1,hs,gs);val offer=HezarOffer(m.roster,1,m.id)
        val start=HezarPacket.read(pair.fromHost(HezarPacket.state(m,1)),offer)
        val h=m.view(0);m.move(0,h.rev,h.legal.first())
        val p=HezarPacket.read(pair.fromHost(HezarPacket.state(m,1)),offer,start)
        val cmd=HezarPacket.command(p.view,p.view.legal.first())
        assertTrue(HezarPacket.accept(m,1,pair.fromGuest(cmd)))
        val played=HezarPacket.read(pair.fromHost(HezarPacket.state(m,1)),offer,p);val saved=m.encode()
        pair.disconnect();m=HezarMatch.decode(saved)
        val second=link(m,1,hs,gs)
        try{
            val resumed=HezarPacket.read(second.fromHost(HezarPacket.state(m,1)),offer,played)
            assertEquals(played,resumed);assertFalse(HezarPacket.accept(m,1,second.fromGuest(cmd)));assertEquals(saved,m.encode())
        }finally{second.disconnect()}
    }
    @Test fun completedResultChunksAndDedup(){
        val m=match(2,HezarLocalRules(jokers=1,packet=2,target=0,roundLimit=12))
        while(!m.complete){
            if(m.ended){if(m.needsTieRuling)m.resolveTie(m.rev,false)else m.next(m.rev)}
            else{val v=m.view(m.turn);m.move(v.seat,v.rev,v.legal.first{it.action==HezarAction.DROP})}
        }
        val offer=HezarOffer(m.roster,1,m.id);val state=assertView(m,1,offer)
        val frames=HezarResultWire.frames(m);val receiver=HezarResultWire.Receiver(offer)
        var r:HezarResult?=null
        for((i,frame) in frames.withIndex()){val (index,result)=receiver.accept(frame,state);assertEquals(i,index);r=result}
        assertEquals(HezarResult.from(m),r)
        val store=Store();val book=HezarBook(store)
        repeat(2){store.write(book.merge(org.json.JSONArray().put(JSONObject().put("at",1L).put("result",r!!.encode()))))}
        assertEquals(listOf(m.id),book.ids());assertEquals(r,book.result(m.id))
    }
}
