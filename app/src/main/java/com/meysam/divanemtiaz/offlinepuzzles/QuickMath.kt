package com.meysam.divanemtiaz.offlinepuzzles

import kotlin.random.Random

internal enum class MathLevel(val title: String) { EASY("آسان"), STANDARD("معمولی"), HARD("پیشرفته") }
internal enum class MathMode(val title: String, val maxQuestions: Int, val deadline: Long?) {
    PRACTICE("تمرین آموزشی", 10, null), RANKED("آزمون سرعتی", 30, 60_000L)
}
internal enum class MathMark(val code: Char) { CORRECT('c'), WRONG('w'), SKIPPED('s') }

internal data class MathProblem(val expression: String, val answer: Int, val working: String)

internal object MathProblems {
    fun at(seed: Long, index: Int, level: MathLevel): MathProblem {
        require(index >= 0)
        val random = Random(seed + 13_799L * index)
        return when (level) {
            MathLevel.EASY -> simple(random, random.nextInt(2), 20, false)
            MathLevel.STANDARD -> simple(random, random.nextInt(4), 60, true)
            MathLevel.HARD -> when (random.nextInt(3)) {
                0 -> {
                    val left = random.nextInt(4, 25)
                    val right = random.nextInt(3, 10)
                    val shift = random.nextInt(12, 100)
                    val product = left * right
                    if (random.nextBoolean()) MathProblem("($left × $right) + $shift", product + shift, "$product + $shift")
                    else MathProblem("($left × $right) − $shift", product - shift, "$product − $shift")
                }
                1 -> {
                    val divisor = random.nextInt(3, 14)
                    val quotient = random.nextInt(3, 24)
                    val tail = random.nextInt(3, 12)
                    MathProblem("(${divisor * quotient} ÷ $divisor) × $tail", quotient * tail, "$quotient × $tail")
                }
                else -> {
                    val left = random.nextInt(12, 75)
                    val right = random.nextInt(12, 75)
                    val factor = random.nextInt(2, 8)
                    MathProblem("($left − $right) × $factor", (left - right) * factor, "(${left - right}) × $factor")
                }
            }
        }
    }

    private fun simple(random: Random, kind: Int, range: Int, negative: Boolean): MathProblem {
        val problem = when (kind) {
            0 -> {
                val left = random.nextInt(1, range + 1)
                val right = random.nextInt(1, range + 1)
                "$left + $right" to left + right
            }
            1 -> {
                val left = random.nextInt(1, range + 1)
                val right = random.nextInt(1, if (negative) range + 1 else left + 1)
                "$left − $right" to left - right
            }
            2 -> {
                val left = random.nextInt(2, 13)
                val right = random.nextInt(2, 13)
                "$left × $right" to left * right
            }
            else -> {
                val divisor = random.nextInt(2, 13)
                val quotient = random.nextInt(2, 13)
                "${divisor * quotient} ÷ $divisor" to quotient
            }
        }
        return MathProblem(problem.first, problem.second, problem.first)
    }
}

internal data class MathStanding(val correct: Int, val wrong: Int, val skipped: Int, val elapsedMs: Long) : Comparable<MathStanding> {
    init { require(correct in 0..30 && wrong in 0..30 && skipped in 0..30 && correct + wrong + skipped <= 30 && elapsedMs >= 0) }
    override fun compareTo(other: MathStanding) = compareValuesBy(this, other, { -it.correct }, MathStanding::wrong, MathStanding::elapsedMs)
    fun encode() = "$correct,$wrong,$skipped,$elapsedMs"
    companion object {
        fun decode(raw: String): MathStanding {
            val fields = raw.split(',')
            require(fields.size == 4)
            return MathStanding(fields[0].toInt(), fields[1].toInt(), fields[2].toInt(), fields[3].toLong())
        }
    }
}

internal class MathRun private constructor(
    val seed: Long, val mode: MathMode, val level: MathLevel, val started: PuzzleTime,
    val marks: List<MathMark>, val stoppedAt: Long?
) {
    val finished get() = stoppedAt != null
    val current get() = MathProblems.at(seed, marks.size, level)
    val previous get() = marks.lastOrNull()?.let { MathProblems.at(seed, marks.size - 1, level) }

    fun remaining(now: PuzzleTime): Long? = mode.deadline?.let { (it - (stoppedAt ?: started.elapsed(now))).coerceAtLeast(0L) }
    fun standings(now: PuzzleTime) = MathStanding(marks.count { it == MathMark.CORRECT }, marks.count { it == MathMark.WRONG },
        marks.count { it == MathMark.SKIPPED }, stoppedAt ?: started.elapsed(now))

    fun answer(answer: Int?, now: PuzzleTime): MathRun {
        require(!finished && marks.size < mode.maxQuestions && remaining(now) != 0L)
        val mark = when (answer) { null -> MathMark.SKIPPED; current.answer -> MathMark.CORRECT; else -> MathMark.WRONG }
        val next = marks + mark
        return MathRun(seed, mode, level, started, next, if (next.size == mode.maxQuestions) started.elapsed(now) else null)
    }

    fun expire(now: PuzzleTime): MathRun {
        require(!finished && remaining(now) == 0L)
        return MathRun(seed, mode, level, started, marks, mode.deadline)
    }

    fun encode() = "math-v1|$seed|${mode.name}|${level.name}|${started.ticks}|${started.epoch}|${marks.joinToString("") { it.code.toString() }}|${stoppedAt ?: ""}"

    companion object {
        fun new(seed: Long, mode: MathMode, level: MathLevel, now: PuzzleTime) = MathRun(seed, mode, level, now, emptyList(), null)

        fun decode(raw: String): MathRun {
            require(raw.length <= 135)
            val fields = raw.split('|', limit = 8)
            require(fields.size == 8 && fields[0] == "math-v1")
            val mode = MathMode.valueOf(fields[2])
            val marks = fields[6].map { code -> MathMark.values().firstOrNull { it.code == code } ?: error("Invalid math mark") }
            val stop = fields[7].takeIf(String::isNotEmpty)?.toLong()
            require(marks.size <= mode.maxQuestions && (stop != null || marks.size < mode.maxQuestions))
            if (stop != null) {
                require(stop >= 0 && (mode.deadline == null || stop <= mode.deadline))
                require(stop == mode.deadline || marks.size == mode.maxQuestions)
            }
            return MathRun(fields[1].toLong(), mode, MathLevel.valueOf(fields[3]), PuzzleTime(fields[4].toLong(), fields[5].toLong()), marks, stop)
                .also { require(it.encode() == raw) }
        }
    }
}
