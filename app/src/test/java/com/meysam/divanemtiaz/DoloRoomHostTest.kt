package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class DoloRoomHostTest {
    private class Mem:KeyValueStore{
        private val data=mutableMapOf<String,String>()
        var failWrites=false
        override fun get(key:String)=data[key]
        override fun write(changes:Map<String,String?>){
            check(!failWrites)
            changes.forEach{(k,v)->if(v==null)data.remove(k)else data[k]=v}
        }
    }
    private fun create(n:Int=3)=DoloMatch(DoloRoster(List(n){"p$it"},List(n){10001+it},List(n){false},
        DoloRules(0,0,0,handsPerRound=1),"network",finalTwoMinimum=0),firstDeck=DoloDeck.cards(n).shuffled(Random(78)))
    private fun reject(block:()->Unit){try{block();fail("invalid action accepted")}catch(_:IllegalArgumentException){}}
    private fun ready(room:DoloRoomHost,seat:Int){
        room.invite(seat);room.connected(seat);val o=room.offer(seat);room.ready(seat,o.ready());room.approve(seat)
    }
    @Test fun noPrivatePacketBeforeApprovalAndLockThenResumeAtSameRevision(){
        val m=create();val book=DoloBook(Mem());book.save(m);val room=DoloRoomHost(m,book)
        reject{room.state(1)};reject{room.start{}}
        room.invite(1);room.connected(1);val offer=room.offer(1)
        reject{room.ready(2,offer.ready())};reject{room.ready(1,DoloOffer(m.roster,1,m.id).ready())}
        room.ready(1,offer.ready());room.approve(1);ready(room,2)
        assertTrue(room.canStart);val pinned=mutableListOf<Int>();room.start{pinned+=it}
        assertEquals(listOf(1,2),pinned);assertTrue(book.read(m.id)!!.rosterLocked)
        assertEquals(m.view(1),DoloPacket.read(room.state(1),m.id,m.roster,1))
        room.localMove(m.rev){m.chooseTrump(m.holder,m.rev,3)}
        val v=m.view(1);val command=DoloPacket.command(v,m.id,"declare",0)
        assertTrue(room.guestMove(1,command));val rev=m.rev;assertEquals(rev,book.read(m.id)!!.rev)
        room.lose(1);assertFalse(room.live);reject{room.state(2)};reject{room.guestMove(1,command)}
        assertFalse(room.localMove(rev){fail("paused host move")})
        room.close()
        val restored=book.read(m.id)!!;val resumed=DoloRoomHost(restored,book)
        ready(resumed,1);ready(resumed,2);resumed.start{}
        assertEquals(rev,restored.rev);assertEquals(0,restored.view(1).bids[1])
        assertFalse(resumed.guestMove(1,command));assertEquals(rev,restored.rev)
    }
    @Test fun completedPrivateCheckpointPersistsOnlyUntilEveryRecipientAcknowledges(){
        val m=create();val book=DoloBook(Mem());val room=DoloRoomHost(m,book)
        ready(room,1);ready(room,2);room.start{}
        fun drive(q:DoloMatch,victim:Int?){
            q.chooseTrump(q.holder,q.rev,0);q.active.forEach{q.declare(it,q.rev,if(it==victim)q.handSize else 0)}
            while(q.phase==DoloPhase.PLAY){val v=q.view(q.turn);q.play(v.seat,v.rev,v.legal.first())}
        }
        while(!m.complete){
            val probe=DoloMatch.decode(m.encode());drive(probe,null)
            val victim=m.active.first{probe.view(-1).wins[it]<m.handSize}
            assertTrue(room.localMove(m.rev){drive(m,victim)})
            assertTrue(room.localMove(m.rev){m.eliminate(m.rev,listOf(victim))})
        }
        assertEquals(DoloResult.from(m),book.result(m.id))
        assertTrue(book.read(m.id)!!.complete)
        assertTrue(book.backup().getJSONObject(0).has("result"))
        assertFalse(book.backup().getJSONObject(0).has("match"))
        assertEquals(listOf(1,2),room.guests)
        reject{room.resultsDelivered()}
        // Simulate process loss before the acknowledgements.
        room.close()
        val recovered=DoloRoomHost(book.read(m.id)!!,book);ready(recovered,1);ready(recovered,2);recovered.start{}
        recovered.resultDelivered(1);assertEquals(listOf(2),recovered.guests)
        recovered.lose(1);assertTrue(recovered.live)
        recovered.close()
        val resumed=DoloRoomHost(book.read(m.id)!!,book);assertEquals(listOf(2),resumed.guests)
        ready(resumed,2);resumed.start{}
        val v=DoloPacket.read(resumed.state(2),m.id,m.roster,2)
        val receiver=DoloResultWire.Receiver(DoloOffer(m.roster,2,m.id));var result:DoloResult?=null
        for(frame in DoloResultWire.frames(resumed.match))result=receiver.accept(frame,v).second
        assertEquals(book.result(m.id),result)
        resumed.resultDelivered(2);resumed.resultsDelivered()
        assertNull(book.read(m.id));assertNotNull(book.result(m.id))
        book.save(resumed.match);assertNull(book.read(m.id));assertEquals(1,book.ids().size)
    }
    @Test fun replacementRequiresGraceAndUnanimousCurrentSeatConsent(){
        var now=1000L
        val m=create(4);val book=DoloBook(Mem());val room=DoloRoomHost(m,book){now}
        for(i in 1..3)ready(room,i)
        room.start{};room.lose(1)
        assertTrue(room.mayCover(1));assertEquals(30,room.seconds(1));reject{room.proposeCover(1)}
        now+=30_000;assertEquals(0,room.seconds(1))
        val denied=room.proposeCover(1)
        assertFalse(room.canStart);reject{room.invite(1)}
        reject{room.voteReply(1,denied.reply(true))}
        assertEquals(DoloRoomHost.VoteResult.PENDING,room.voteReply(2,denied.reply(true)))
        assertEquals(DoloRoomHost.VoteResult.DECLINED,room.voteReply(3,denied.reply(false)))
        assertFalse(m.controllers[1])
        val cancelled=room.proposeCover(1);room.lose(2)
        assertNull(room.vote);assertFalse(m.controllers[1]);assertFalse(room.mayCover(1))
        ready(room,2)
        val accepted=room.proposeCover(1)
        assertNotEquals(cancelled.token,accepted.token);reject{room.voteReply(2,cancelled.reply(true))}
        assertEquals(accepted.query(),DoloCoverVote.read(accepted.query(),2,4).query())
        assertEquals(DoloRoomHost.VoteResult.PENDING,room.voteReply(2,accepted.reply(true)))
        assertEquals(DoloRoomHost.VoteResult.COVERED,room.voteReply(3,accepted.reply(true)))
        assertTrue(m.controllers[1]);assertTrue(book.read(m.id)!!.controllers[1])
        assertEquals(listOf(2,3),room.guests);reject{room.invite(1)};assertTrue(room.canStart)
        room.start{};assertTrue(room.live)
        reject{room.state(1)}
    }
    @Test fun pinFailureAndStorageFailureNeverPublishUncommittedHands(){
        val m=create();val mem=Mem();val book=DoloBook(mem);val room=DoloRoomHost(m,book)
        ready(room,1);ready(room,2)
        try{room.start{if(it==2)error("pin failed")};fail("pin failure accepted")}catch(_:IllegalStateException){}
        assertFalse(room.live);assertTrue(book.read(m.id)!!.rosterLocked);reject{room.state(1)}
        room.close();val restored=book.read(m.id)!!;val resumed=DoloRoomHost(restored,book)
        ready(resumed,1);ready(resumed,2);resumed.start{}
        val rev=restored.rev;mem.failWrites=true
        try{resumed.localMove(rev){restored.chooseTrump(restored.holder,rev,1)};fail("write failure ignored")}catch(_:IllegalStateException){}
        assertTrue(resumed.damaged);assertFalse(resumed.live);assertEquals(rev,book.read(m.id)!!.rev);reject{resumed.state(2)}
    }
}
