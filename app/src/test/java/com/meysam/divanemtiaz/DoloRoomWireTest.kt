package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONArray
import org.json.JSONObject
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

class DoloRoomWireTest {
    private class Mem:KeyValueStore{
        private val data=mutableMapOf<String,String>()
        @Synchronized override fun get(key:String)=data[key]
        @Synchronized override fun write(changes:Map<String,String?>){changes.forEach{(k,v)->if(v==null)data.remove(k)else data[k]=v}}
    }
    private fun create(n:Int=3)=DoloMatch(DoloRoster(List(n){"بازیکن $it"},List(n){10001+it},List(n){it>1},
        DoloRules(0,0,0,handsPerRound=1),"network",finalTwoMinimum=0),firstDeck=DoloDeck.cards(n).shuffled(Random(78)))
    private fun reject(block:()->Unit){try{block();fail("invalid payload accepted")}catch(_:IllegalArgumentException){}}
    private fun play(m:DoloMatch,victim:Int?){
        m.chooseTrump(m.holder,m.rev,3)
        m.active.forEach{m.declare(it,m.rev,if(it==victim)m.handSize else 0)}
        while(m.phase==DoloPhase.PLAY){val v=m.view(m.turn);m.play(v.seat,v.rev,v.legal.first())}
    }
    private fun finish(m:DoloMatch){
        m.lockRoster()
        while(!m.complete){
            val probe=DoloMatch.decode(m.encode());play(probe,null)
            val loser=m.active.first{probe.view(-1).wins[it]<m.handSize}
            play(m,loser);m.eliminate(m.rev,listOf(loser))
        }
    }
    @Test fun offerIsSeatBoundAndCarriesNoPrivateCards(){
        val m=create(12);val o=DoloOffer(m.roster,1,m.id)
        assertTrue(o.message().toByteArray().size<=2048)
        val j=JSONObject(o.message().removePrefix("state:dolo-offer:"))
        assertEquals(setOf("r","s","id","k"),j.keys().asSequence().toSet())
        assertEquals(o,DoloOffer.read(o.message(),1));o.verify(1,o.ready())
        reject{o.verify(2,o.ready())};reject{o.verify(1,DoloOffer(m.roster,1,m.id).ready())}
        reject{DoloOffer.read(o.message(),2)}
        assertEquals("DOLO1.1",doloTopic(1))
    }
    @Test fun completedArchiveChunkedAndBoundToActualFinalProjection(){
        val m=create(5);finish(m)
        val o=DoloOffer(m.roster,1,m.id)
        val v=DoloPacket.read(DoloPacket.state(m,1),m.id,m.roster,1)
        val frames=DoloResultWire.frames(m);assertTrue(frames.size>1)
        val receiver=DoloResultWire.Receiver(o)
        var r:DoloResult?=null
        for((i,frame) in frames.withIndex()){
            assertTrue(frame.toByteArray().size<=2048)
            val (index,result)=receiver.accept(frame,v);assertEquals(i,index)
            assertEquals(i,DoloResultWire.ackIndex(DoloResultWire.ack(i)));r=result
        }
        assertEquals(DoloResult.from(m),r)
        val memory=Mem();val book=DoloBook(memory)
        val backup=JSONArray().put(JSONObject().put("at",1L).put("result",r!!.encode()))
        repeat(2){memory.write(book.merge(backup))}
        assertEquals(listOf(m.id),book.ids());assertEquals(r,book.result(m.id));assertNull(book.read(m.id))
        reject{receiver.accept(frames[0],v)}
        reject{DoloResultWire.Receiver(o).accept(frames.last(),v)}
        val other=DoloResultWire.Receiver(o)
        reject{for(frame in frames)other.accept(frame,v.copy(rev=v.rev+1))}
    }

    /** Exercise the real LAN AES-GCM pipe, pinned ConnectSession and v2 wire over local TCP.
     * This is NOT a two-phone, QR discovery or hotspot test. */
    private class PairChannel(val m:DoloMatch,val h:Mem,val g:Mem):AutoCloseable{
        private val server=ServerSocket(0)
        private val guestSocket=Socket("127.0.0.1",server.localPort)
        private val hostSocket=server.accept()
        private val invite=ByteArray(32).also{java.security.SecureRandom().nextBytes(it)}
        private val errors=AtomicReference<Throwable?>()
        private val hostIn=LinkedBlockingQueue<String>()
        private val guestIn=LinkedBlockingQueue<String>()
        private val hostOut=LinkedBlockingQueue<String>()
        private val guestOut=LinkedBlockingQueue<String>()
        private val ready=LinkedBlockingQueue<Boolean>()
        val topic=doloTopic(1)
        private val hostThread=Thread{
            try{
                val p=LanPipe(hostSocket,invite,true);val s=ConnectSession.accept(p,h,topic,m.id,m.roster.encode().toString())
                assertTrue(s.matchesMatch(topic,m.id));s.approve()
                ready.add(true)
                ConnectWire(p,true,s.channel){hostSocket.close()}.run(hostOut){hostIn.add(it)}
            }catch(e:Throwable){errors.compareAndSet(null,e);ready.offer(false);hostSocket.close()}
        }
        private val guestThread=Thread{
            try{
                val p=LanPipe(guestSocket,invite,false);val s=ConnectSession.join(p,g,topic)
                assertTrue(s.matchesMatch(topic,m.id));ready.add(true)
                ConnectWire(p,false,s.channel){guestSocket.close()}.run(guestOut){guestIn.add(it)}
            }catch(e:Throwable){errors.compareAndSet(null,e);ready.offer(false);guestSocket.close()}
        }
        init{
            hostSocket.soTimeout=5000;guestSocket.soTimeout=5000
            hostThread.isDaemon=true;guestThread.isDaemon=true
            hostThread.start();guestThread.start()
        }
        fun await(){repeat(2){assertEquals(errors.get()?.toString(),true,ready.poll(7,TimeUnit.SECONDS))}}
        fun hostSend(text:String):String{hostOut.add(text);return guestIn.poll(5,TimeUnit.SECONDS)?:error("guest timeout: "+errors.get())}
        fun guestSend(text:String):String{guestOut.add(text);return hostIn.poll(5,TimeUnit.SECONDS)?:error("host timeout: "+errors.get())}
        override fun close(){hostSocket.close();guestSocket.close();server.close();hostThread.join(2000);guestThread.join(2000)}
    }
    @Test fun encryptedTcpResultDeliveryThroughActualRoomController(){
        val m=create(5);finish(m)
        val h=Mem();val g=Mem();val book=DoloBook(h);val guestBook=DoloBook(g)
        book.save(m);val room=DoloRoomHost(m,book)
        room.invite(1)
        PairChannel(m,h,g).use{pair->
            pair.await();room.connected(1)
            val sent=room.offer(1);val offer=DoloOffer.read(pair.hostSend(sent.message()),1)
            room.ready(1,pair.guestSend(offer.ready()));room.approve(1);room.start{}
            val v=DoloPacket.read(pair.hostSend(room.state(1)),m.id,m.roster,1)
            val receiver=DoloResultWire.Receiver(offer)
            for((i,frame) in DoloResultWire.frames(m).withIndex()){
                val (index,result)=receiver.accept(pair.hostSend(frame),v)
                if(result!=null)g.write(guestBook.merge(JSONArray().put(JSONObject().put("at",1L).put("result",result.encode()))))
                assertEquals(i,DoloResultWire.ackIndex(pair.guestSend(DoloResultWire.ack(index))))
            }
            assertEquals(book.result(m.id),guestBook.result(m.id));assertNotNull(book.read(m.id))
            room.resultDelivered(1);assertEquals("state:dolo-delivered",pair.hostSend("state:dolo-delivered"))
            room.resultsDelivered();assertNull(book.read(m.id));assertNull(guestBook.read(m.id))
        }
    }
    @Test fun encryptedLoopbackRejoinSamePinnedSeatAndRejectStaleCommand(){
        val m=create();m.lockRoster();val h=Mem();val g=Mem()
        // Make the guest the declaring seat, irrespective of the trump holder.
        m.chooseTrump(m.holder,m.rev,2)
        val old:String
        PairChannel(m,h,g).use{pair->
            pair.await()
            val offer=DoloOffer(m.roster,1,m.id);assertEquals(offer,DoloOffer.read(pair.hostSend(offer.message()),1))
            offer.verify(1,pair.guestSend(offer.ready()))
            val state=DoloPacket.read(pair.hostSend(DoloPacket.state(m,1)),m.id,m.roster,1)
            assertEquals(m.view(1),state)
            old=DoloPacket.command(state,m.id,"declare",0)
            assertTrue(DoloPacket.accept(m,1,pair.guestSend(old)))
        }
        val rev=m.rev
        // New invitation/channel, same pinned device credential and same authority.
        PairChannel(m,h,g).use{pair->
            pair.await()
            val v=DoloPacket.read(pair.hostSend(DoloPacket.state(m,1)),m.id,m.roster,1)
            assertEquals(rev,v.rev);assertEquals(0,v.bids[1])
            assertFalse(DoloPacket.accept(m,1,pair.guestSend(old)));assertEquals(rev,m.rev)
        }
        // Possession of another invitation is not a substitute for the pinned guest secret.
        PairChannel(m,h,Mem()).use{pair->
            val denied=try{pair.await();false}catch(_:AssertionError){true};assertTrue("different guest credential accepted",denied)
        }
    }
}
