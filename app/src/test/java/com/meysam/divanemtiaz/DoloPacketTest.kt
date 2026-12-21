package com.meysam.divanemtiaz

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class DoloPacketTest {
    private fun create(n:Int,seed:Int=78):DoloMatch{
        val r=DoloRoster(List(n){"p$it"},List(n){10001+it},List(n){false},DoloRules(0,0,0,handsPerRound=1),"network",finalTwoMinimum=0)
        return DoloMatch(r,firstDeck=DoloDeck.cards(n).shuffled(Random(seed))).also{it.lockRoster()}
    }
    private fun reject(block:()->Unit){try{block();fail("invalid packet accepted")}catch(_:IllegalArgumentException){}}
    private fun verify(m:DoloMatch,seen:MutableMap<Int,DoloView>){
        for(seat in 1 until m.roster.names.size){
            val raw=DoloPacket.state(m,seat);assertTrue(raw.toByteArray().size<=2048)
            val j=JSONObject(raw.removePrefix("state:dolo:"));assertFalse(j.has("orders"));assertFalse(j.has("journal"));assertFalse(j.has("allHands"))
            val v=DoloPacket.read(raw,m.id,m.roster,seat,seen[seat]);assertEquals(m.view(seat),v);seen[seat]=v
        }
    }
    @Test fun packetRoundTripPrivateAtAllSeatCountsAndActualMoves(){
        for(n in listOf(3,5,12)){
            val m=create(n);val seen=mutableMapOf<Int,DoloView>();verify(m,seen)
            fun action(seat:Int,kind:String,value:Int){if(seat==0){when(kind){"trump"->m.chooseTrump(seat,m.rev,value);"declare"->m.declare(seat,m.rev,value);"play"->m.play(seat,m.rev,value)}}
                else assertTrue(DoloPacket.accept(m,seat,DoloPacket.command(m.view(seat),m.id,kind,value)));verify(m,seen)}
            action(m.holder,"trump",3)
            for(s in m.active.reversed())action(s,"declare",0)
            while(m.phase==DoloPhase.PLAY){val v=m.view(m.turn);action(v.seat,"play",v.legal.first())}
            assertEquals(DoloPhase.CUT,m.phase);assertEquals(n,m.view(-1).cut!!.tied.size)
            m.extend(m.rev);verify(m,seen)
        }
    }
    @Test fun staleForgedSeatUnknownActionAndHiddenExtraRejected(){
        val m=create(4);val guest=1;val raw=DoloPacket.state(m,guest)
        reject{DoloPacket.read(raw,m.id,m.roster,2)}
        val injected=JSONObject(raw.removePrefix("state:dolo:")).put("orders","secret")
        reject{DoloPacket.read("state:dolo:$injected",m.id,m.roster,guest)}
        val bad=JSONObject(raw.removePrefix("state:dolo:"));bad.getJSONArray("own").put(99)
        reject{DoloPacket.read("state:dolo:$bad",m.id,m.roster,guest)}
        m.chooseTrump(m.holder,m.rev,1);val v=m.view(guest);val cmd=DoloPacket.command(v,m.id,"declare",0)
        assertTrue(DoloPacket.accept(m,guest,cmd));assertFalse(DoloPacket.accept(m,guest,cmd))
        val rev=m.rev;reject{DoloPacket.accept(m,2,"move:dolo:${m.id}:${m.handNumber}:$rev:min:4")};assertEquals(rev,m.rev)
        reject{DoloPacket.accept(m,0,"move:dolo:${m.id}:${m.handNumber}:$rev:declare:0")}
    }
    @Test fun projectionOfEliminatedGuestAndCompletionRetainsOnlyPublicCards(){
        val m=create(3);val seen=mutableMapOf<Int,DoloView>();verify(m,seen)
        fun drive(q:DoloMatch,victim:Int?){q.chooseTrump(q.holder,q.rev,0);q.active.forEach{q.declare(it,q.rev,if(it==victim)q.handSize else 0)};while(q.phase==DoloPhase.PLAY){val v=q.view(q.turn);q.play(v.seat,v.rev,v.legal.first())}}
        while(!m.complete){val copy=DoloMatch.decode(m.encode());drive(copy,null);val victim=m.active.first{copy.view(-1).wins[it]<m.handSize}
            drive(m,victim);verify(m,seen);m.eliminate(m.rev,listOf(victim));verify(m,seen)}
        assertEquals(1,m.winners.size);assertTrue((1..2).all{seen[it]!!.hand.isEmpty()})
    }
    @Test fun logicalTableOwnSeatBottomAndRightwardRotationAllRosters(){
        for(n in 3..12)for(viewer in 0 until n){
            val seats=DoloTableLayout.around(viewer,n,(0 until n).toList())
            assertEquals(viewer,seats[0].id);assertTrue(abs(seats[0].seat.x-.5)<1e-8);assertTrue(seats[0].seat.y>.5)
            assertEquals((viewer+1)%n,seats[1].id);assertTrue(seats[1].seat.x>.5)
            assertEquals(n,seats.map{it.seat}.toSet().size)
            for(s in seats){assertTrue(s.seat.x in 0.0..1.0&&s.seat.y in 0.0..1.0);assertTrue(abs(s.tableCard.x-.5)<=abs(s.seat.x-.5)+1e-8);assertTrue(abs(s.tableCard.y-.5)<=abs(s.seat.y-.5)+1e-8)}
        }
        val after=DoloTableLayout.around(2,5,listOf(1,2,4));assertEquals(listOf(2,4,1),after.filter{it.active}.map{it.id})
    }
}
