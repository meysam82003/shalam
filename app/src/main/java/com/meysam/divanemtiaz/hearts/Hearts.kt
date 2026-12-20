package com.meysam.divanemtiaz.hearts

import kotlin.random.Random

internal enum class HeartsPass(val title: String, val shift: Int) {
    LEFT("سه کارت به نفر سمت چپ", 1), RIGHT("سه کارت به نفر سمت راست", 3), ACROSS("سه کارت به نفر روبه‌رو", 2), HOLD("بدون تبادل", 0)
}
internal enum class HeartsPhase { PASS, PLAY, SCORE }
internal data class HeartPlay(val seat: Int, val card: Int)

internal object HeartsRules {
    const val ID = "hearts-four-v1"
    const val TWO_CLUBS = 39
    const val QUEEN_SPADES = 10
    fun suit(card: Int) = card / 13
    fun rank(card: Int) = card % 13
    fun penalty(card: Int) = when { card == QUEEN_SPADES -> 13; suit(card) == 1 -> 1; else -> 0 }
    fun pass(hand: Int): HeartsPass = HeartsPass.values()[hand % 4]

    fun legal(hand: List<Int>, trick: List<HeartPlay>, firstTrick: Boolean, broken: Boolean): List<Int> {
        if (trick.isEmpty() && firstTrick) return hand.filter { it == TWO_CLUBS }
        if (trick.isEmpty()) return if (broken) hand else hand.filter { suit(it) != 1 }.ifEmpty { hand }
        val following = hand.filter { suit(it) == suit(trick.first().card) }
        if (following.isNotEmpty()) return following
        return if (firstTrick) hand.filter { penalty(it) == 0 }.ifEmpty { hand } else hand
    }

    fun trickWinner(trick: List<HeartPlay>): HeartPlay = trick.filter { suit(it.card) == suit(trick.first().card) }.maxBy { rank(it.card) }

    fun handScores(points: List<Int>): List<Int> {
        require(points.size == 4 && points.all { it in 0..26 } && points.sum() == 26)
        return if (26 !in points) points else points.map { if (it == 26) 0 else 26 }
    }
}

internal sealed interface HeartMove {
    val seat: Int
    data class Pass(override val seat: Int, val cards: List<Int>) : HeartMove
    data class Play(override val seat: Int, val card: Int) : HeartMove

    fun encode(): String = when (this) {
        is Pass -> "p$seat.${cards.joinToString(".") { it.toString(36) }}"
        is Play -> "c$seat.${card.toString(36)}"
    }

    companion object {
        fun decode(raw: String): HeartMove {
            require(raw.length in 4..12)
            val fields = raw.drop(1).split('.')
            val seat = fields.first().toInt()
            require(seat in 0..3)
            val cards = fields.drop(1).map { it.toInt(36).also { id -> require(id in 0..51) } }
            val action = when (raw.first()) {
                'p' -> Pass(seat, cards).also { require(cards.size == 3 && cards == cards.distinct().sorted()) }
                'c' -> Play(seat, cards.single())
                else -> error("Unknown Hearts move")
            }
            require(action.encode() == raw)
            return action
        }
    }
}

/** This object is the complete data boundary for guests and AI. */
internal data class HeartsSeat(
    val seat: Int, val round: Int, val revision: Int, val phase: HeartsPhase, val direction: HeartsPass,
    val turn: Int, val hand: List<Int>, val legal: List<Int>, val passed: Set<Int>, val exposed: List<HeartPlay>,
    val handPoints: List<Int>, val totals: List<Int>, val limit: Int
) {
    val trick get() = exposed.takeLast(exposed.size % 4)
    val heartsBroken get() = exposed.any { HeartsRules.suit(it.card) == 1 }
    val winners: List<Int> get() = if (phase != HeartsPhase.SCORE || totals.max() < limit) emptyList()
        else totals.indices.filter { totals[it] == totals.min() }
}

internal class HeartsHand private constructor(
    val number: Int, private val deal: List<Int>, private val hands: List<List<Int>>, private val passes: List<List<Int>?>,
    val turn: Int, val exposed: List<HeartPlay>, private val trick: List<HeartPlay>, private val points: List<Int>,
    val moves: List<HeartMove>
) {
    val direction get() = HeartsRules.pass(number)
    val phase get() = when {
        exposed.size == 52 -> HeartsPhase.SCORE
        direction != HeartsPass.HOLD && passes.any { it == null } -> HeartsPhase.PASS
        else -> HeartsPhase.PLAY
    }
    val revision get() = moves.size
    fun handScores(): List<Int> = HeartsRules.handScores(points).also { check(phase == HeartsPhase.SCORE) }
    fun passed(): Set<Int> = passes.indices.filter { passes[it] != null }.toSet()
    private fun legal(seat: Int): List<Int> = if (phase == HeartsPhase.PLAY && seat == turn)
        HeartsRules.legal(hands[seat], trick, exposed.size < 4, exposed.any { HeartsRules.suit(it.card) == 1 }) else emptyList()

    fun view(seat: Int, totals: List<Int>, limit: Int): HeartsSeat {
        require(seat in 0..3)
        return HeartsSeat(seat, number, number * 64 + revision, phase, direction, turn, hands[seat], legal(seat), passed(), exposed,
            if (phase == HeartsPhase.SCORE) handScores() else points, totals, limit)
    }

    fun apply(action: HeartMove): HeartsHand = when (action) {
        is HeartMove.Pass -> pass(action)
        is HeartMove.Play -> play(action)
    }

    private fun pass(action: HeartMove.Pass): HeartsHand {
        require(phase == HeartsPhase.PASS && action.seat in 0..3 && passes[action.seat] == null)
        val cards = action.cards.distinct().sorted()
        require(cards.size == 3 && action.cards.size == 3 && hands[action.seat].containsAll(cards))
        val updated = passes.mapIndexed { seat, old -> if (seat == action.seat) cards else old }
        val accepted = HeartMove.Pass(action.seat, cards)
        if (updated.any { it == null }) return HeartsHand(number, deal, hands, updated, -1, exposed, trick, points, moves + accepted)
        val settled = hands.mapIndexed { seat, owned ->
            val received = checkNotNull(updated[(seat + 4 - direction.shift) % 4])
            (owned - checkNotNull(updated[seat]).toSet() + received).sorted()
        }
        return HeartsHand(number, deal, settled, updated, settled.indexOfFirst { HeartsRules.TWO_CLUBS in it }, exposed, trick, points, moves + accepted)
    }

    private fun play(action: HeartMove.Play): HeartsHand {
        require(action.seat in 0..3 && action.card in legal(action.seat))
        val updated = hands.mapIndexed { seat, hand -> if (seat == action.seat) hand - action.card else hand }
        val card = HeartPlay(action.seat, action.card)
        val nextTrick = trick + card
        val nextExposed = exposed + card
        if (nextTrick.size < 4) return HeartsHand(number, deal, updated, passes, (turn + 1) % 4, nextExposed, nextTrick, points, moves + action)
        val winner = HeartsRules.trickWinner(nextTrick).seat
        val penalty = nextTrick.sumOf { HeartsRules.penalty(it.card) }
        val nextPoints = points.mapIndexed { seat, score -> if (seat == winner) score + penalty else score }
        return HeartsHand(number, deal, updated, passes, winner, nextExposed, emptyList(), nextPoints, moves + action)
    }

    fun encode(): String = "${deal.joinToString(",") { it.toString(36) }}~${moves.joinToString(",") { it.encode() }}"

    companion object {
        fun new(number: Int, deck: List<Int>): HeartsHand {
            require(number >= 0 && deck.size == 52 && deck.toSet() == (0..51).toSet())
            val hands = List(4) { seat -> deck.filterIndexed { index, _ -> index % 4 == seat }.sorted() }
            val first = if (HeartsRules.pass(number) == HeartsPass.HOLD) hands.indexOfFirst { HeartsRules.TWO_CLUBS in it } else -1
            return HeartsHand(number, deck.toList(), hands, List(4) { null }, first, emptyList(), emptyList(), List(4) { 0 }, emptyList())
        }

        fun decode(number: Int, raw: String): HeartsHand {
            require(raw.length <= 550 && '~' in raw)
            var hand = new(number, raw.substringBefore('~').split(',').map { it.toInt(36) })
            val moves = raw.substringAfter('~')
            if (moves.isNotEmpty()) for (move in moves.split(',')) hand = hand.apply(HeartMove.decode(move))
            require(hand.encode() == raw)
            return hand
        }
    }
}

internal class HeartsMatch private constructor(val limit: Int, val past: List<List<Int>>, val hand: HeartsHand) {
    val totals: List<Int> get() = List(4) { seat -> past.sumOf { it[seat] } + if (hand.phase == HeartsPhase.SCORE) hand.handScores()[seat] else 0 }
    val complete get() = hand.phase == HeartsPhase.SCORE && totals.max() >= limit
    val revision get() = hand.number * 64 + hand.revision
    fun view(seat: Int): HeartsSeat = hand.view(seat, totals, limit)

    fun play(revision: Int, action: HeartMove): HeartsMatch {
        require(revision == this.revision && !complete)
        return HeartsMatch(limit, past, hand.apply(action))
    }

    fun advance(random: Random = Random.Default): HeartsMatch {
        require(hand.phase == HeartsPhase.SCORE && !complete)
        return HeartsMatch(limit, past + listOf(hand.handScores()), HeartsHand.new(hand.number + 1, (0..51).shuffled(random)))
    }

    fun encode(): String = "${HeartsRules.ID}|$limit|${past.joinToString("/") { it.joinToString(",") }}|${hand.encode()}"

    companion object {
        val limits = listOf(50, 100)
        fun new(limit: Int, random: Random = Random.Default): HeartsMatch {
            require(limit in limits)
            return HeartsMatch(limit, emptyList(), HeartsHand.new(0, (0..51).shuffled(random)))
        }

        fun decode(raw: String): HeartsMatch {
            require(raw.length <= 850)
            val fields = raw.split('|', limit = 4)
            require(fields.size == 4 && fields[0] == HeartsRules.ID)
            val limit = fields[1].toInt()
            require(limit in limits)
            val past = fields[2].takeIf(String::isNotEmpty)?.split('/')?.map { line ->
                line.split(',').map(String::toInt).also { scores ->
                    require(scores.size == 4 && scores.all { it in 0..26 })
                    require((scores.sum() == 26 && scores.max() < 26) || scores.sorted() == listOf(0, 26, 26, 26))
                }
            }.orEmpty()
            require(past.size <= 16 && (0..3).all { seat -> past.sumOf { it[seat] } < limit })
            val match = HeartsMatch(limit, past, HeartsHand.decode(past.size, fields[3]))
            require(match.encode() == raw)
            return match
        }
    }
}
