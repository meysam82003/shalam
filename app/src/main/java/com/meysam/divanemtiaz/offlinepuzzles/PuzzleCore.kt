package com.meysam.divanemtiaz.offlinepuzzles

import com.meysam.divanemtiaz.FamilyLexicon
import com.meysam.divanemtiaz.PersianText
import java.text.Normalizer
import kotlin.math.abs

internal object PuzzleInput {
    const val letters = FamilyLexicon.letters

    fun word(raw: String): String = FamilyLexicon.key(Normalizer.normalize(raw, Normalizer.Form.NFKC), false)
    fun integer(raw: String): Int? {
        val input = PersianText.toLatin(raw).trim()
        return input.takeIf { it.length in 1..11 && it.matches(Regex("[+-]?[0-9]+")) }?.toIntOrNull()
    }
}

/** A round keeps its deadline across a process restart and uses monotonic time on the same boot. */
internal data class PuzzleTime(val ticks: Long, val epoch: Long) {
    fun elapsed(now: PuzzleTime): Long {
        val ticksPassed = now.ticks - ticks
        val wallPassed = now.epoch - epoch
        return (if (ticksPassed >= 0 && abs(ticksPassed - wallPassed) < 120_000L) ticksPassed else wallPassed)
            .coerceIn(0L, 604_800_000L)
    }
}
