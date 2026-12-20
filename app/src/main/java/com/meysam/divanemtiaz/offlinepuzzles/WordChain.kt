package com.meysam.divanemtiaz.offlinepuzzles

import com.meysam.divanemtiaz.FamilyLexicon
import kotlin.random.Random

internal enum class ChainPenalty(val title: String) { POINT("کسر یک امتیاز"), OUT("حذف از بازی") }
internal enum class ChainChoice { VALID, WRONG_LETTERS, DUPLICATE, BAD_WORD, REVIEW }
internal data class ChainRules(val seats: Int, val matching: Int, val penalty: ChainPenalty, val seconds: Int, val limit: Int) {
    init { require(seats in 2..4 && matching in 1..2 && seconds in 10..120 && limit in 4..40) }
}

internal object ChainWords {
    private val known = (FamilyLexicon.entries.values.flatMap { it.split(' ') } +
        GuessWords.packs.values.flatten().map { it.value }).map(PuzzleInput::word).filter(::validFormat).toSet()

    fun validFormat(word: String) = word.length in 2..24 && word.all { it in PuzzleInput.letters }
    fun known(word: String) = word in known
    fun all(): Set<String> = known

    fun bot(run: WordChain, random: Random = Random.Default): String? {
        val candidates = known.filter { it.startsWith(run.required) && it !in run.used }
        if (candidates.isEmpty()) return null
        val playable = candidates.shuffled(random).firstOrNull { candidate ->
            val end = candidate.takeLast(run.rules.matching)
            known.any { it != candidate && it !in run.used && it.startsWith(end) }
        }
        return playable ?: candidates.random(random)
    }
}

/** Each record is one scored or penalized turn, so results can be replayed and validated. */
internal class WordChain private constructor(
    val rules: ChainRules, val started: PuzzleTime, val words: List<String?>,
    val scores: List<Int>, val active: Set<Int>, val turn: Int, val used: Set<String>
) {
    val required get() = words.lastOrNull()?.takeLast(rules.matching).orEmpty()
    val finished get() = words.size >= rules.limit || active.size <= 1
    val winners: List<Int> get() = if (!finished) emptyList() else active.filter { it in scores.indices && scores[it] == active.maxOf(scores::get) }

    fun remaining(now: PuzzleTime): Long = (rules.seconds * 1_000L - started.elapsed(now)).coerceAtLeast(0L)

    fun check(raw: String): ChainChoice {
        if (raw.length > 80) return ChainChoice.BAD_WORD
        val word = PuzzleInput.word(raw)
        return when {
            !ChainWords.validFormat(word) -> ChainChoice.BAD_WORD
            word in used -> ChainChoice.DUPLICATE
            !word.startsWith(required) -> ChainChoice.WRONG_LETTERS
            !ChainWords.known(word) -> ChainChoice.REVIEW
            else -> ChainChoice.VALID
        }
    }

    fun submit(raw: String, now: PuzzleTime, approved: Boolean = false): WordChain {
        require(!finished && remaining(now) > 0)
        val status = check(raw)
        require(status == ChainChoice.VALID || (status == ChainChoice.REVIEW && approved))
        return apply(PuzzleInput.word(raw), now)
    }

    fun pass(now: PuzzleTime): WordChain {
        require(!finished)
        return apply(null, now)
    }

    private fun apply(word: String?, now: PuzzleTime): WordChain {
        val nextScores = scores.toMutableList()
        var nextActive = active
        if (word != null) nextScores[turn]++
        else if (rules.penalty == ChainPenalty.POINT) nextScores[turn]--
        else nextActive = active - turn
        val nextSeat = (1..rules.seats).firstNotNullOfOrNull { offset ->
            ((turn + offset) % rules.seats).takeIf { it in nextActive }
        } ?: turn
        return WordChain(rules, now, words + word, nextScores, nextActive, nextSeat, if (word == null) used else used + word)
    }

    fun encode(): String = "chain-v1|${rules.seats}|${rules.matching}|${rules.penalty.name}|${rules.seconds}|${rules.limit}|${started.ticks}|${started.epoch}|${words.joinToString(",") { it ?: "-" }}"

    companion object {
        fun new(rules: ChainRules, now: PuzzleTime) = WordChain(rules, now, emptyList(), List(rules.seats) { 0 },
            (0 until rules.seats).toSet(), 0, emptySet())

        fun decode(raw: String): WordChain {
            require(raw.length <= 1_110)
            val fields = raw.split('|', limit = 9)
            require(fields.size == 9 && fields[0] == "chain-v1")
            val rules = ChainRules(fields[1].toInt(), fields[2].toInt(), ChainPenalty.valueOf(fields[3]), fields[4].toInt(), fields[5].toInt())
            val now = PuzzleTime(fields[6].toLong(), fields[7].toLong())
            var run = new(rules, now)
            if (fields[8].isNotEmpty()) for (token in fields[8].split(',')) {
                run = if (token == "-") run.pass(now) else run.submit(token, now, approved = true)
            }
            require(run.encode() == raw)
            return run
        }
    }
}
