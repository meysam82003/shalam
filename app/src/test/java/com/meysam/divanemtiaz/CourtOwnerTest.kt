package com.meysam.divanemtiaz

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CourtOwnerTest {
    private val players=listOf("آوا","رضا","سپهر","علی")
    private val people=List(4) { false }
    private fun TableMatch.put(n:Int)=move(table.turn,table.revision,n)
    private fun auction():TableMatch {
        val m=TableMatch(TableRules(TableGame.SHALAM),players,people,false,initialDeck=(0..51).toList(),network=true)
        m.put(110); repeat(3) { m.put(0) }
        return m
    }
    @Test fun onlyTheSuccessfulBidderCanLiftTheKittyOnce() {
        val m=TableMatch.decode(auction().encode())
        val waiting=m.table.view(0)
        assertEquals(Phase.PICKUP,waiting.phase)
        assertEquals(listOf(TAKE_KITTY),waiting.legal)
        assertEquals(listOf(12,12,12,12),waiting.counts)
        for(i in 0..3) {
            val p=SeatPacket.decode(SeatPacket.forSeat(m,i).encode(),TableGame.SHALAM,i)
            assertFalse(p.view.hand.any { it>=48 })
            if(i!=0) assertTrue(p.view.legal.isEmpty())
        }
        val command=SeatPacket.forSeat(m,0).command(TAKE_KITTY)
        assertThrows(IllegalArgumentException::class.java) { SeatPacket.accept(m,1,command) }
        assertThrows(IllegalArgumentException::class.java) { m.put(0) }
        assertTrue(SeatPacket.accept(m,0,command))
        assertFalse(SeatPacket.accept(m,0,command))
        assertEquals(16,m.table.view(0).hand.size)
        assertEquals(listOf(48,49,50,51),m.table.view(0).hand.takeLast(4))
        for(i in 1..3) assertFalse(SeatPacket.forSeat(m,i).view.hand.any { it>=48 })
        assertThrows(IllegalArgumentException::class.java) { m.put(TAKE_KITTY) }
        for(i in 48..51) m.put(i)
        assertEquals(Phase.TRUMP,m.table.view(0).phase)
        assertEquals((0..51).toList(),m.table.inventory().sorted())
        assertEquals(m.table.view(0),TableMatch.decode(m.encode()).table.view(0))
    }
    @Test fun oldAutomaticPickupBecomesOneExplicitEvent() {
        val m=auction()
        m.put(TAKE_KITTY); m.put(51); m.put(50)
        val old=JSONObject(m.encode())
        old.remove("explicitKitty")
        old.getJSONArray("events").remove(4)
        val restored=TableMatch.decode(old.toString())
        assertEquals(m.table.view(0),restored.table.view(0))
        assertEquals(m.table.view(0),TableMatch.decode(restored.encode()).table.view(0))
    }
    @Test fun firstHalfIsMaybeAndHumanDetailsNeverLeak() {
        assertEquals(listOf(0,-1,2,3,4,5),estimateChoices(5))
        assertEquals(listOf(0),estimateChoices(0))
        assertEquals(listOf(0,-1),estimateChoices(1))
        val rules=TableRules(TableGame.MENFI,mode=BidMode.AUTO)
        val m=TableMatch(rules,players,people,false)
        m.put(-1); m.put(7)
        assertEquals(4,m.table.view(0).commitments[0])
        m.put(8); m.put(4)
        for(i in 0..3) {
            val j=JSONObject(SeatPacket.forSeat(m,i).encode())
            assertFalse(j.has("announced") || j.has("pair"))
            assertEquals(6,j.getJSONArray("teams").getInt(1))
        }
        val pair=TableMatch(rules,players,listOf(false,true,false,true),false)
        pair.put(-1); pair.put(7); pair.put(8)
        assertFalse(JSONObject(SeatPacket.forSeat(pair,0).encode()).has("announced"))
        pair.put(4)
        val result=SeatPacket.decode(SeatPacket.forSeat(pair,0).encode(),TableGame.MENFI,0)
        assertEquals(listOf(null,Estimate(8),null,Estimate(4)),result.announced)
    }
    @Test fun everyRemainingSuitCombinationMinimizesSameColorNeighbors() {
        for(mask in 1..15) for(trump in -1..3) {
            val suits=(0..3).filter { (mask shr it) and 1 == 1 }
            val order=TableDesign.tableOrder(suits.map { it*13 },trump,false).map { it/13 }
            assertEquals(suits,order.sorted())
            if(trump in suits) assertEquals(trump,order.first())
            fun clashes(row:List<Int>)=row.zipWithNext().count { (a,b) -> (a in 1..2)==(b in 1..2) }
            fun best(prefix:List<Int>,rest:List<Int>):Int=if(rest.isEmpty()) clashes(prefix)
                else rest.minOf { best(prefix+it,rest-it) }
            val pinned=suits.filter { it==trump }
            assertEquals(best(pinned,suits-pinned),clashes(order))
        }
    }
    @Test fun alternatingColorsWithTrumpFirstAndGroupDrag() {
        val all=(0..51).reversed().toList()
        for(trump in 0..3) for(reverse in listOf(false,true)) {
            val hand=TableDesign.tableOrder(all,trump,reverse)
            val suits=hand.map { it/13 }.distinct()
            assertEquals(trump,suits.first())
            assertTrue(suits.zipWithNext().all { (a,b) -> (a in 1..2)!=(b in 1..2) })
            assertTrue(hand.take(13).all { it/13==trump })
            val group=hand.subList(18,21)
            val moved=TableDesign.relocate(hand,group,70,trump)
            assertEquals(group,moved.takeLast(3))
            assertEquals(hand.take(13),TableDesign.relocate(moved,group,0,trump).take(13))
            assertEquals(all.sorted(),moved.sorted())
        }
        val hand=TableDesign.tableOrder(listOf(51,26,38,53,52,21,3),2,false)
        assertEquals(listOf(26,38,52,53),hand.take(4))
        assertThrows(IllegalArgumentException::class.java) { TableDesign.relocate(hand,listOf(26,3),0,2) }
    }
    @Test fun playEstablishedWinnersThenReturnPartnersSuitInBothDirections() {
        for(step in listOf(1,-1)) for(suit in 0..3) {
            val other=(suit+1)%4
            val trump=(suit+2)%4
            val hand=listOf(13*other+11,13*suit+2,13*trump+5)
            val row=WonTrick.read(List(4) { i -> Played((2+i*step+4)%4,13*suit+listOf(1,3,12,8)[i]) },trump)
            val ace=Played(1,13*other+12)
            val v=CardTable(TableRules(TableGame.HOKM,fixedSpades=true),(0..51).toList(),0).view(0)
                .copy(hand=hand,legal=hand,archive=listOf(row),exposed=row.cards+ace,trump=trump)
            for(skill in Skill.values().drop(1)) {
                assertEquals(hand.first(),SeatStrategy.choose(v,skill))
                val after=v.copy(hand=hand.drop(1),legal=hand.drop(1),exposed=v.exposed+Played(0,hand.first()))
                assertEquals(hand[1],SeatStrategy.choose(after,skill))
            }
        }
    }
    @Test fun oldNumericHalfFollowedByMaybeIsStillAnEditOnReplay() {
        val m=TableMatch(TableRules(TableGame.MENFI),players,people,false)
        m.put(4); m.put(6); m.put(5); m.revise(0,m.table.revision,-1)
        val old=JSONObject(m.encode())
        old.remove("explicitKitty")
        // Both 0.5 and maybe-one were distinct inputs in the earlier UI.
        old.getJSONArray("events").put(0,1)
        val after=TableMatch.decode(old.toString())
        assertEquals(m.table.view(0),after.table.view(0))
        assertEquals(after.table.view(0),TableMatch.decode(after.encode()).table.view(0))
        assertNull(after.table.view(0).bid!!.proposal)
        assertThrows(IllegalArgumentException::class.java) {
            TableMatch(TableRules(TableGame.MENFI),players,people,false).put(1)
        }
    }
    @Test fun noDuplicateHalfInGuestCorrections() {
        val m=TableMatch(TableRules(TableGame.MENFI),players,people,false,network=true)
        m.put(4); m.put(8); m.put(6)
        val before=m.table.view(0)
        val packet=SeatPacket.forSeat(m,0)
        assertThrows(IllegalArgumentException::class.java) {
            SeatPacket.accept(m,0,packet.command(1,edit=true))
        }
        assertEquals(before,m.table.view(0))
        assertTrue(SeatPacket.accept(m,0,packet.command(-1,edit=true)))
        val bid=requireNotNull(m.table.view(0).bid)
        assertEquals(Estimate(1,true),bid.mine(0))
        assertNull(bid.proposal)
        assertEquals(m.table.view(0),TableMatch.decode(m.encode()).table.view(0))
    }
    @Test fun sharingIsUnanimousScopedAndRevokedByAnEdit() {
        val rules=TableRules(TableGame.MENFI)
        fun start(first:Boolean,second:Boolean):TableMatch {
            val m=TableMatch(rules,players,people,false,network=true)
            fun declare(value:Int,share:Boolean) {
                val packet=SeatPacket.forSeat(m,m.table.turn)
                assertTrue(SeatPacket.accept(m,m.table.turn,packet.command(value,announce=share)))
            }
            declare(8,first)
            assertFalse(JSONObject(SeatPacket.forSeat(m,1).encode()).has("announced"))
            declare(4,second)
            m.put(6)
            return m
        }
        for(a in listOf(false,true)) for(b in listOf(false,true)) for(edit in listOf(false,true)) {
            var m=start(a,b)
            if(edit) { m.revise(0,m.table.revision,7); m.put(6) }
            m.put(6)
            assertFalse(JSONObject(SeatPacket.forSeat(m,1).encode()).has("announced"))
            m=TableMatch.decode(m.encode())
            m.put(5); m.put(5); m.put(5); m.put(5)
            val wire=SeatPacket.forSeat(m,1).encode()
            val p=SeatPacket.decode(wire,TableGame.MENFI,1)
            assertEquals(6,p.view.commitments.first())
            assertEquals(a && b && !edit,JSONObject(wire).has("announced"))
            if(a && b && !edit) assertEquals(listOf(Estimate(8),null,Estimate(4),null),p.announced)
            else assertTrue(p.announced.all { it==null })
            val current=SeatPacket.forSeat(m,0)
            assertThrows(IllegalArgumentException::class.java) {
                SeatPacket.accept(m,0,current.command(current.view.legal.first(),announce=true))
            }
        }
    }
}
