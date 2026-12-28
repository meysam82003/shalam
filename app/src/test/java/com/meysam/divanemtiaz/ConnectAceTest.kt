package com.meysam.divanemtiaz

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class ConnectAceTest {
    private val deck=(0..51).toList()
    private val low=deck.filter{it%13!=12}
    private val aces=deck-low
    private val people=listOf("آوا","رضا","سارا","نیما")

    @Test fun everyPossibleFirstAcePositionInBothDirections(){
        for(step in listOf(1,-1))for(index in 0..48){
            val cards=FirstAce.turn(low.take(index)+aces+low.drop(index))
            assertEquals(low.take(index)+12,cards)
            assertEquals((index*step+52)%4,FirstAce.owner(cards,step))
        }
        for(invalid in listOf(emptyList(),listOf(3,3,12),listOf(12,25),listOf(52,12),listOf(1)))
            assertThrows(IllegalArgumentException::class.java){FirstAce.owner(invalid,1)}
        assertThrows(IllegalArgumentException::class.java){FirstAce.turn(List(52){0})}
    }

    @Test fun firstAceFramesFollowTheDealAndDoNotRepeat(){
        for(step in listOf(-1,1))for(last in 0..48){
            val draw=low.take(last)+aces.first()
            val cue=TableMoment(500L,FirstAce.owner(draw,step),draw,step)
            assertEquals(-1,cue.recipient(cue.start+749))
            draw.indices.forEach { i->
                val now=cue.start+750+i*cue.interval
                assertEquals((52+i*step)%4,cue.recipient(now))
                assertTrue(cue.active(now))
            }
            assertEquals(cue.seat,cue.recipient(cue.end-1))
            assertFalse(cue.active(cue.end))
        }
    }

    @Test fun publicOpeningAndPrivateFivePersistButDoNotReplayOnRejoin(){
        for(step in listOf(1,-1)){
            val draw=FirstAce.turn(low.take(47)+aces+low.drop(47))
            val first=FirstAce.owner(draw,step)
            val m=TableMatch(TableRules(TableGame.HOKM,step=step),people,List(4){false},false,
                first=first,initialDeck=deck.reversed(),network=true,opening=draw)
            val restored=TableMatch.decode(m.encode())
            assertEquals(draw,restored.opening)
            assertEquals(first,restored.table.turn)
            val hands=(0..3).map{seat->
                val json=SeatPacket.forSeat(restored,seat).encode()
                assertFalse(JSONObject(json).has("deck"))
                val p=SeatPacket.decode(json,TableGame.HOKM,seat)
                assertEquals(draw,p.opening)
                assertEquals(first,p.leader)
                assertTrue(SeatPacket.forSeat(restored,seat,false).opening.isEmpty())
                assertEquals(seat==first,p.view.legal.isNotEmpty())
                assertEquals(5,p.view.hand.size)
                p.view.hand
            }
            assertEquals(20,hands.flatten().toSet().size)
            restored.move(first,0,restored.table.view(first).legal.first())
            assertEquals(deck,(0..3).flatMap{restored.table.view(it).hand}.sorted())
            assertTrue(SeatPacket.forSeat(restored,0).opening.isEmpty())
            assertEquals(Phase.PLAY,TableMatch.decode(restored.encode()).table.view(0).phase)
        }
    }

    @Test fun legacyAndManualTablesStillUseTheirChosenLeader(){
        val m=TableMatch(TableRules(TableGame.HOKM),people,List(4){false},false,manual=true,first=3)
        assertEquals(3,TableMatch.decode(m.encode()).table.leader)
        assertTrue(m.opening.isEmpty())
    }

    @Test fun hotspotOwnerJoinsOnlyHisOwnSubnet(){
        fun ip(s:String)=InetAddress.getByName(s)
        val local=WifiRoute.candidate(ip("192.168.43.1"),24)!!
        val wifi=WifiRoute.candidate(ip("192.168.4.2"),24)!!
        fun choose(s:String)=WifiRoute.choose(listOf(wifi),listOf(local),ip(s),false,true)
        assertSame(local,choose("192.168.43.22"))
        assertSame(wifi,choose("192.168.4.55"))
        assertSame(wifi,WifiRoute.choose(listOf(wifi),listOf(local),null,false,true,true))
        for(bad in listOf("192.168.43.1","192.168.43.255","192.168.44.40","1.1.1.1"))
            assertTrue(runCatching{choose(bad)}.isFailure)
    }

    @Test fun pairedInvitesRoundTripAndStreamsCarryFrames(){
        val topic=tableTopic(TableGame.HOKM,1)
        val a=Invite.bluetooth(topic)
        val b=Invite.parse(a.qr(),topic)
        assertTrue(b.radio)
        assertEquals(a.service(),b.service())
        assertEquals(a.qr(),Invite.fromAddress(a.manualAddress(),a.code(),listOf(topic)).qr())
        assertNotEquals(a.service(),Invite.bluetooth(topic).service())
        assertTrue(runCatching{Invite.parse(a.qr(),tableTopic(TableGame.HOKM,2))}.isFailure)
        val local=InetAddress.getLoopbackAddress()
        ServerSocket(0,1,local).use{listener->
            Socket(local,listener.localPort).use{guest->
                listener.accept().use{host->
                    host.soTimeout=5000;guest.soTimeout=5000
                    val side=FutureTask{
                        val pipe=LanPipe(host.getInputStream(),host.getOutputStream(),a.key,true)
                        val command=pipe.readFrame()
                        pipe.sendFrame("state:تأیید")
                        command
                    }
                    thread{side.run()}
                    val pipe=LanPipe(guest.getInputStream(),guest.getOutputStream(),b.key,false)
                    pipe.sendFrame("move:1:0:play:2")
                    assertEquals("state:تأیید",pipe.readFrame())
                    assertEquals("move:1:0:play:2",side.get(5,TimeUnit.SECONDS))
                }
            }
        }
    }

    @Test fun outcomeIsDeterminedByCommitmentsNotScoreSigns(){
        val v=TableMatch(TableRules(TableGame.MENFI),people,List(4){false},false).table.view(0)
            .copy(phase=Phase.END,wins=listOf(6,7))
        for(i in 0..3)assertEquals(i,v.copy(commitments=listOf(6+i/2,7+i%2)).menfiOutcome())
    }

    @Test fun interimHiddenTotalsNeverTravelAndShownTotalsMatch(){
        for(hidden in listOf(true,false)){
            val rules=TableRules(TableGame.MENFI,menfi=MenfiRules(hidden=hidden))
            val m=TableMatch(rules,people,List(4){false},false,initialDeck=deck,network=true)
            while(m.table.view(0).phase!=Phase.END){
                val v=m.table.view(m.table.turn)
                require(v.revision<155)
                m.move(v.turn,v.revision,TableBot.choose(v))
            }
            val p=SeatPacket.decode(SeatPacket.forSeat(m,2).encode(),TableGame.MENFI,2)
            assertEquals(hidden,p.concealed)
            assertEquals(!hidden,p.showResult)
            assertEquals(if(hidden)listOf(0,0) else m.totals,p.totals)
        }
    }

    @Test fun continuousLedgerForEveryLength(){
        for(game in listOf(GameType.MENFI,GameType.SHALAM))for(n in listOf(1,5,6,9,24,80)){
            val rows=GameSession(77,game,listOf(Side("ما",1),Side("اونا",2)),
                List(n){Round(RoundKind.FIXED,listOf(it,-it))},GameRules()).linesForBook()
            assertEquals((n-1 downTo 0).toList(),rows.map{it.index})
            assertEquals((n downTo 1).toList(),rows.map{it.number})
        }
    }
}
