package com.meysam.divanemtiaz.offlinepuzzles

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class LetterGuessTest {
    @Test fun concealedWordAndRepeatedLettersAreRevealedByOnePick() {
        val word = LetterGuess.new("انار", 6, 1)
        assertEquals(listOf(null, null, null, null), word.slots)
        val first = word.pick('ا')
        assertEquals(listOf('ا', null, 'ا', null), first.slots)
        assertEquals(6, first.remaining)
        assertThrows(IllegalArgumentException::class.java) { first.pick('ا') }
    }

    @Test fun persianSpellingNormalizesArabicLettersAndZwnj() {
        val match = LetterGuess.new("كاهوي", 4, 0).pick('ك').pick('ي')
        assertEquals("کاهوی", match.secret)
        assertEquals(listOf('ک', null, null, null, 'ی'), match.slots)
        assertEquals("گلکلم", PuzzleInput.word("گل‌كلم"))
        assertThrows(IllegalArgumentException::class.java) { LetterGuess.new("123", 4, 0) }
    }

    @Test fun hintsAreOptionalAndHaveABoundedCount() {
        val off = LetterGuess.new("بادام", 4, 0)
        assertFalse(off.canHint)
        assertThrows(IllegalArgumentException::class.java) { off.hint() }
        val one = LetterGuess.new("بادام", 4, 1).hint()
        assertEquals(1, one.appliedHints)
        assertFalse(one.canHint)
        assertEquals(4, one.remaining)
        assertEquals('ب', one.slots.first())
    }

    @Test fun fullWinAndLossRestoreAndRejectChangesAfterFinish() {
        var won = LetterGuess.new("درخت", 6, 1)
        for (letter in "درخت") {
            won = won.pick(letter)
            if (letter == 'ر') won = LetterGuess.decode(won.encode())
        }
        assertEquals(GuessResult.WIN, won.result)
        assertEquals(listOf('د', 'ر', 'خ', 'ت'), won.slots)
        assertThrows(IllegalArgumentException::class.java) { won.pick('م') }
        var lost = LetterGuess.new("درخت", 4, 0)
        for (letter in "بابجس".toSet()) lost = lost.pick(letter)
        assertEquals(GuessResult.LOSS, lost.result)
        assertEquals(0, lost.remaining)
        assertEquals(lost.encode(), LetterGuess.decode(lost.encode()).encode())
        println("Letter guess: a four-letter win after restore and a four-attempt loss")
    }

    @Test fun curatedPacksProducePlayableWordsAndHaveDistinctHintedChoices() {
        for (theme in GuessTheme.values()) {
            val entries = GuessWords.packs.getValue(theme)
            assertTrue(entries.size >= 10)
            assertEquals(entries.size, entries.map { PuzzleInput.word(it.value) }.toSet().size)
            for (entry in entries) {
                val round = LetterGuess.new(entry.value, 5, 1)
                assertFalse(entry.hint.contains(round.secret))
                assertEquals(entry.hint, GuessWords.hint(theme, round.secret))
                assertNotEquals(round.secret, PuzzleInput.word(GuessWords.pick(theme, round.secret, Random(45)).value))
            }
        }
    }
}
