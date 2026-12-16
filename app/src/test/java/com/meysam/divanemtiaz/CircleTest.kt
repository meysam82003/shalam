package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class CircleTest {
    @Test fun noRepeatAndNoPenaltyForPassing() {
        for (dare in listOf(true, false)) {
            val round = CircleRound(listOf("آوا", "هانا"), false, true, Random(5))
            val pack = CircleCards.pack(dare, false)
            assertTrue(CircleCards.pack(dare, true).size > pack.size)
            val shown = mutableSetOf<String>()
            repeat(pack.size) {
                round.draw(dare)
                assertTrue(shown.add(requireNotNull(round.card)))
                assertThrows(IllegalArgumentException::class.java) { round.select(1) }
                round.resolve(round.turn == 1)
            }
            assertEquals(pack.toSet(), shown)
            assertEquals("هانا" to 6, round.ranking.first())
            assertEquals("آوا" to 0, round.ranking.last())
        }
    }

    @Test fun freeChoiceAndUnscoredPlay() {
        val game = CircleRound(listOf("آوا", "هانا"), true, false)
        game.select(1)
        game.draw(true)
        game.resolve(true)
        assertTrue(game.ranking.all { it.second == 0 })
        assertEquals(0, game.turn)
    }

    @Test fun varietyAndFullCycles() {
        val all=mutableSetOf<String>()
        for(theme in CircleTheme.values()) for(dare in listOf(false,true)) {
            val cards=theme.pool(dare,true)
            all.addAll(cards)
            assertEquals(cards.size,cards.toSet().size)
            val g=CircleRound(listOf("الف","ب","ج"),true,true,Random(782),theme)
            val shown=mutableSetOf<String>()
            var last=""
            repeat(cards.size) {
                g.draw(dare)
                last=requireNotNull(g.card)
                assertTrue(shown.add(last))
                g.resolve(false)
            }
            assertEquals(cards.toSet(),shown)
            g.draw(dare)
            assertNotEquals(last,g.card)
            assertTrue(g.ranking.all { it.second==0 })
        }
        assertEquals(156,all.size)
        assertEquals(3,CircleTheme.values().count { it.policy==null })
    }

    @Test fun customBankAndTimerSurviveMidCard() {
        var g=CircleRound(listOf("الف","ب"),false,true,Random(56),CircleTheme.ROAD,45,
            questions=listOf("یک پرسش تازه؟"),challenges=listOf("یک اجرای تازه"))
        assertEquals(1,g.another())
        g.select(1)
        val seen=mutableSetOf<String>()
        repeat(16) {
            g.draw(false)
            g.keepTime(13567)
            val restored=CircleRound.decode(g.encode())
            assertEquals(13567L,restored.remaining)
            assertEquals(g.turn,restored.turn)
            assertEquals(g.card,restored.card)
            assertTrue(seen.add(requireNotNull(restored.card)))
            restored.resolve(true)
            g=restored
        }
        assertTrue("یک پرسش تازه؟" in seen)
        assertEquals(16,g.turns)
        assertEquals(16,g.ranking.sumOf { it.second })
        assertThrows(IllegalArgumentException::class.java) { CircleRound.decode(g.encode().replace("ROAD","INVALID")) }
    }
}
