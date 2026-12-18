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
}
