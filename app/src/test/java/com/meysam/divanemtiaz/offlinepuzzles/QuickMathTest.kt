package com.meysam.divanemtiaz.offlinepuzzles

import org.junit.Assert.*
import org.junit.Test

class QuickMathTest {
    private fun time(delta: Long) = PuzzleTime(10_000L + delta, 1_800_000_000_000L + delta)

    @Test fun generatedExpressionsAgreeWithIndependentEvaluation() {
        fun eval(expression: String): Int {
            if (expression.startsWith('(')) {
                val close = expression.indexOf(')')
                val number = eval(expression.substring(1, close))
                return eval("$number${expression.substring(close + 1)}")
            }
            val clean = expression.trim().removePrefix("(").replace(")", "")
            val fields = clean.split(' ')
            if (fields.size == 1) return fields[0].toInt()
            val first = fields[0].toInt()
            val second = fields[2].toInt()
            return when (fields[1]) {
                "+" -> first + second
                "−" -> first - second
                "×" -> first * second
                "÷" -> { assertEquals(0, first % second); first / second }
                else -> error("Unknown arithmetic operation")
            }
        }
        for (level in MathLevel.values()) {
            val operations = mutableSetOf<String>()
            for (seed in -4L..4L) for (index in 0..79) {
                val problem = MathProblems.at(seed, index, level)
                assertEquals(problem.expression, eval(problem.expression), problem.answer)
                assertEquals(problem.working, eval(problem.working), problem.answer)
                operations.addAll(problem.expression.split(' ').filter { it in setOf("+", "−", "×", "÷") })
                if (level == MathLevel.EASY) assertTrue(problem.answer >= 0)
            }
            if (level != MathLevel.EASY) assertEquals(setOf("+", "−", "×", "÷"), operations)
        }
    }

    @Test fun acceptsPersianArabicAndLatinNumbersRejectingInvalidInput() {
        assertEquals(-12, PuzzleInput.integer(" −۱۲ "))
        assertEquals(23, PuzzleInput.integer("٢٣"))
        assertEquals(24, PuzzleInput.integer("+24"))
        assertNull(PuzzleInput.integer("۲ ۴"))
        assertNull(PuzzleInput.integer("۱۲٫۵"))
        assertNull(PuzzleInput.integer("۱۲۰۰۰۰۰۰۰۰۰۰"))
        assertNull(PuzzleInput.integer("۲x"))
    }

    @Test fun practiceCompletesTenQuestionsAndShowsWhichProblemWasMarked() {
        var run = MathRun.new(842, MathMode.PRACTICE, MathLevel.STANDARD, time(0))
        for (count in 0 until 10) {
            val problem = run.current
            val answer = when (count) { 0 -> problem.answer + 1; 1 -> null; else -> problem.answer }
            run = run.answer(answer, time((count + 1) * 1_000L))
            assertEquals(problem, run.previous)
            if (count == 4) run = MathRun.decode(run.encode())
        }
        assertTrue(run.finished)
        assertEquals(MathStanding(8, 1, 1, 10_000L), run.standings(time(12_000)))
        assertThrows(IllegalArgumentException::class.java) { run.answer(0, time(13_000)) }
        println("Quick math practice: 10 questions, 8 correct, 1 wrong, 1 skipped")
    }

    @Test fun rankedDeadlineSurvivesRestoreAndCannotScorePastSixtySeconds() {
        var run = MathRun.new(-90, MathMode.RANKED, MathLevel.HARD, time(0))
        repeat(5) { run = run.answer(run.current.answer, time((it + 1) * 7_000L)) }
        val restored = MathRun.decode(run.encode())
        assertEquals(run.current, restored.current)
        assertEquals(1_000L, restored.remaining(time(59_000)))
        assertEquals(0L, restored.remaining(PuzzleTime(5L, time(61_000).epoch)))
        assertThrows(IllegalArgumentException::class.java) { restored.answer(restored.current.answer, time(60_000)) }
        val result = restored.expire(time(60_100))
        assertEquals(MathStanding(5, 0, 0, 60_000L), result.standings(time(71_000)))
        assertTrue(result.finished)
    }

    @Test fun rankingCountsCorrectAnswersBeforeErrorsAndTime() {
        val scores = listOf(MathStanding(8, 0, 1, 30_000), MathStanding(9, 1, 0, 31_000), MathStanding(9, 0, 1, 32_000))
        assertEquals(listOf(scores[2], scores[1], scores[0]), scores.sorted())
    }
}
