package com.meysam.divanemtiaz.offlinepuzzles

import com.meysam.divanemtiaz.FamilyLexicon
import kotlin.math.abs
import kotlin.random.Random

internal enum class RushWindow(val low: Int, val high: Int) { QUICK(12, 22), RELAXED(20, 35) }
internal enum class RushTopic(val title: String) { ANIMAL("حیوان"), FOOD("غذا"), OBJECT("اشیا"), FRUIT("میوه"), CITY("شهر") }
internal enum class RushCheck { VALID, UNKNOWN, REPEATED, BAD_WORD }

internal data class RushMoment(val time: PuzzleTime, val boot: Int?) {
    /** A changed clock cannot extend a turn. A reboot or uncertain clock discontinuity ends it. */
    fun elapsedSince(start: RushMoment): Long? {
        if (boot != null && start.boot != null && boot != start.boot) return null
        val ticks = time.ticks - start.time.ticks
        if (ticks < 0) return null
        val confirmedBoot = boot != null && boot == start.boot
        if (!confirmedBoot && abs(ticks - (time.epoch - start.time.epoch)) > 5_000L) return null
        return ticks
    }
}

internal object RushWords {
    private val categories = RushTopic.values().associateWith { topic ->
        FamilyLexicon.entries.getValue(topic.title).split(' ').map(PuzzleInput::word).filter(ChainWords::validFormat).toSet()
    }

    fun known(topic: RushTopic, word: String) = word in categories.getValue(topic)
    fun unused(topic: RushTopic, used: List<String>): List<String> = categories.getValue(topic).filterNot { it in used }
}

internal class RushRound private constructor(
    val topic: RushTopic, val first: Int, val start: RushMoment,
    private val seconds: Int, val answers: List<String>, val loser: Int?
) {
    fun turn(seats: Int) = (first + answers.size) % seats
    fun expired(now: RushMoment): Boolean = (now.elapsedSince(start) ?: Long.MAX_VALUE) >= seconds * 1_000L

    fun check(raw: String): RushCheck {
        if (raw.length > 64) return RushCheck.BAD_WORD
        val word = PuzzleInput.word(raw)
        return when {
            !ChainWords.validFormat(word) -> RushCheck.BAD_WORD
            word in answers -> RushCheck.REPEATED
            !RushWords.known(topic, word) -> RushCheck.UNKNOWN
            else -> RushCheck.VALID
        }
    }

    fun answer(raw: String, now: RushMoment): RushRound {
        require(loser == null && !expired(now) && check(raw) == RushCheck.VALID)
        return RushRound(topic, first, start, seconds, answers + PuzzleInput.word(raw), null)
    }

    fun close(now: RushMoment, seats: Int): RushRound {
        require(loser == null && expired(now))
        return RushRound(topic, first, start, seconds, answers, turn(seats))
    }

    fun encode(): String = "${topic.name}:$first:${start.time.ticks}:${start.time.epoch}:${start.boot ?: ""}:$seconds:${loser ?: ""}:${answers.joinToString(",")}"

    companion object {
        fun new(first: Int, range: RushWindow, now: RushMoment, random: Random): RushRound =
            RushRound(RushTopic.values().random(random), first, now, random.nextInt(range.low, range.high + 1), emptyList(), null)

        fun decode(raw: String, seats: Int, range: RushWindow): RushRound {
            val fields = raw.split(':', limit = 8)
            require(fields.size == 8)
            val topic = RushTopic.valueOf(fields[0])
            val first = fields[1].toInt()
            val start = RushMoment(PuzzleTime(fields[2].toLong(), fields[3].toLong()), fields[4].takeIf(String::isNotEmpty)?.toInt())
            val limit = fields[5].toInt()
            val loser = fields[6].takeIf(String::isNotEmpty)?.toInt()
            val answers = fields[7].takeIf(String::isNotEmpty)?.split(',').orEmpty()
            require(first in 0 until seats && limit in range.low..range.high)
            require(answers.size == answers.toSet().size && answers.all { RushWords.known(topic, it) })
            val round = RushRound(topic, first, start, limit, answers, loser)
            require(loser == null || loser == round.turn(seats))
            require(round.encode() == raw)
            return round
        }
    }
}

internal class RushGame private constructor(val seats: Int, val limit: Int, val window: RushWindow, val rounds: List<RushRound>) {
    val current get() = rounds.lastOrNull()
    val finished get() = rounds.size == limit && current?.loser != null
    fun score(seat: Int): Int = rounds.sumOf { round ->
        val words = round.answers.indices.count { word -> (round.first + word) % seats == seat }
        words - if (round.loser == seat) 1 else 0
    }
    fun winners(): List<Int> = if (!finished) emptyList() else (0 until seats).let { all -> all.filter { score(it) == all.maxOf(::score) } }

    fun start(now: RushMoment, random: Random = Random.Default): RushGame {
        require(!finished && (current == null || current?.loser != null))
        return RushGame(seats, limit, window, rounds + RushRound.new(rounds.size % seats, window, now, random))
    }

    fun answer(raw: String, now: RushMoment): RushGame = replace(checkNotNull(current).answer(raw, now))
    fun expire(now: RushMoment): RushGame = replace(checkNotNull(current).close(now, seats))
    private fun replace(next: RushRound) = RushGame(seats, limit, window, rounds.dropLast(1) + next)
    fun encode() = "rush-v1|$seats|$limit|${window.name}|${rounds.joinToString("/") { it.encode() }}"

    companion object {
        fun new(seats: Int, limit: Int, window: RushWindow): RushGame {
            require(seats in 2..6 && limit in 1..5)
            return RushGame(seats, limit, window, emptyList())
        }

        fun decode(raw: String): RushGame {
            require(raw.length <= 8_500)
            val fields = raw.split('|', limit = 5)
            require(fields.size == 5 && fields[0] == "rush-v1")
            val base = new(fields[1].toInt(), fields[2].toInt(), RushWindow.valueOf(fields[3]))
            val rounds = fields[4].takeIf(String::isNotEmpty)?.split('/')?.map { RushRound.decode(it, base.seats, base.window) }.orEmpty()
            require(rounds.size <= base.limit && rounds.dropLast(1).all { it.loser != null })
            require(rounds.withIndex().all { (i, round) -> round.first == i % base.seats })
            val next = RushGame(base.seats, base.limit, base.window, rounds)
            require(next.encode() == raw)
            return next
        }
    }
}
