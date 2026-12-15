package com.meysam.divanemtiaz

import org.junit.Test
import org.junit.Assert.*

class TableDesignTest {
    @Test fun bottomAlwaysRepresentsTheHumanAndPartnerIsOpposite() {
        for (mask in 0..14) {
            val bots = List(4) { mask and (1 shl it) != 0 }
            for (prior in -1..3) for (turn in 0..3) {
                val viewer = TableDesign.viewer(bots,turn,prior)
                assertFalse(bots[viewer])
                if (!bots[turn]) assertEquals(turn,viewer)
                if (bots[turn] && prior>=0 && !bots[prior]) assertEquals(prior,viewer)
                assertEquals(0,TableDesign.position(viewer,viewer))
                assertEquals(2,TableDesign.position(viewer,(viewer+2)%4))
                assertEquals(setOf(0,1,2,3),bots.indices.map { TableDesign.position(viewer,it) }.toSet())
            }
        }
    }
    @Test fun eachSuitHasThreeDifferentPortraitsAndThirteenSpokenRanks() {
        val deck = (0..51).toList()
        assertEquals(52,deck.map(TableDesign::spoken).distinct().size)
        assertEquals(12,deck.mapNotNull(TableDesign::portrait).distinct().size)
        for (id in deck) assertEquals(id%13 in 9..11,TableDesign.portrait(id)!=null)
        for (value in 2..10) {
            val pips = TableDesign.pips(value)
            assertEquals(value,pips.distinct().size)
            assertTrue(pips.all { (x,y) -> x in 30..70 && y in 22..122 })
        }
    }
    @Test fun sortingNeverMutatesTheHand() {
        val original = listOf(51,13,1,39,26,0)
        val hand = original.toMutableList()
        assertEquals(listOf(0,13,26,39,1,51),TableDesign.ordered(hand,true))
        assertEquals(original.sorted(),TableDesign.ordered(hand,false))
        assertEquals(original,hand)
    }
    @Test fun newMatchUsesOnlyAllowedDecksAndRetainsSavedPreference() {
        for (art in DeckArt.values()) {
            assertEquals(art,DeckArt.resolve(art.name,true))
            assertEquals(if (art.premium) DeckArt.QAJAR else art, DeckArt.resolve(art.name,false))
        }
        assertEquals(DeckArt.QAJAR,DeckArt.resolve("unknown",true))
        assertEquals(setOf(DeckArt.QAJAR,DeckArt.CLASSIC),DeckArt.values().filter { it.available(false) }.toSet())
    }
}
