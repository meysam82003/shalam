package com.meysam.divanemtiaz.rummy

import kotlin.random.Random

internal enum class RummyPhase { DRAW, BUILD, SCORED }
internal enum class RummyEnd { OUT, TURN_LIMIT }
internal data class RummyMeld(val owner: Int, val cards: List<Int>)
internal data class RummyHandResult(val winners: List<Int>, val deadwood: List<Int>, val scores: List<Int>, val reason: RummyEnd)

internal object RummyRules {
    const val ID = "basic-rummy-ace-low-v1"
    const val TURN_CAP = 120
    fun rank(card: Int) = if (card % 13 == 12) 1 else card % 13 + 2
    fun value(card: Int) = rank(card).coerceAtMost(10)
    fun canLeave(cards: List<Int>, barred: Int?, table: List<RummyMeld>): Boolean =
        barred == null || cards != listOf(barred) || table.any { valid(it.cards + barred) }

    fun valid(cards: List<Int>): Boolean {
        if (cards.size !in 3..13 || cards.any { it !in 0..51 } || cards.toSet().size != cards.size) return false
        val ranks = cards.map(::rank).sorted()
        if (cards.size <= 4 && ranks.first() == ranks.last()) return true
        return cards.map { it / 13 }.distinct().size == 1 && ranks.zipWithNext().all { (a, b) -> b == a + 1 }
    }
}

internal sealed interface RummyMove {
    val seat: Int
    data class Draw(override val seat: Int, val discard: Boolean) : RummyMove
    data class Meld(override val seat: Int, val cards: List<Int>) : RummyMove
    data class Add(override val seat: Int, val index: Int, val card: Int) : RummyMove
    data class Discard(override val seat: Int, val card: Int) : RummyMove

    fun encode(): String = when (this) {
        is Draw -> "d$seat.${if (discard) 1 else 0}"
        is Meld -> "m$seat.${cards.joinToString(".") { it.toString(36) }}"
        is Add -> "a$seat.${index.toString(36)}.${card.toString(36)}"
        is Discard -> "x$seat.${card.toString(36)}"
    }

    companion object {
        fun decode(raw: String): RummyMove {
            require(raw.length in 4..41)
            val fields = raw.drop(1).split('.')
            val seat = fields.first().toInt()
            require(seat in 0..3)
            val params = fields.drop(1).map { it.toInt(36).also { id -> require(id in 0..51) } }
            val move = when (raw.first()) {
                'd' -> Draw(seat, params.single() == 1)
                'm' -> Meld(seat, params).also { require(params == params.distinct().sorted() && RummyRules.valid(params)) }
                'a' -> Add(seat, params[0], params[1]).also { require(params.size == 2) }
                'x' -> Discard(seat, params.single())
                else -> error("Unknown Rummy move")
            }
            require(move.encode() == raw)
            return move
        }
    }
}

internal data class RummySeat(val seat: Int, val players: Int, val handNumber: Int, val dealLimit: Int, val revision: Int,
                              val turn: Int, val phase: RummyPhase, val hand: List<Int>, val counts: List<Int>, val stockCount: Int,
                              val top: Int?, val canStock: Boolean, val melds: List<RummyMeld>, val barred: Int?, val canMeld: Boolean,
                              val turns: Int, val totals: List<Int>, val result: RummyHandResult?) {
    val active get() = phase != RummyPhase.SCORED && seat == turn
    val complete get() = phase == RummyPhase.SCORED && handNumber + 1 == dealLimit
    fun winners(): List<Int> = if (!complete) emptyList() else totals.indices.filter { totals[it] == totals.max() }
}

internal class RummyHand private constructor(
    val number: Int, private val deal: List<Int>, private val hands: List<List<Int>>, private val stock: List<Int>,
    private val discards: List<Int>, private val melds: List<RummyMeld>, val turn: Int, val phase: RummyPhase,
    private val barred: Int?, private val formed: Boolean, val turns: Int, val moves: List<RummyMove>, val result: RummyHandResult?
) {
    val revision get() = moves.size
    private val stockAvailable get() = stock.isNotEmpty() || discards.size > 1
    internal fun allCards(): Set<Int> = (hands.flatten() + stock + discards + melds.flatMap { it.cards }).toSet()
    internal fun cardCount(): Int = hands.sumOf { it.size } + stock.size + discards.size + melds.sumOf { it.cards.size }

    fun view(seat: Int, totals: List<Int>, limit: Int): RummySeat {
        require(seat in hands.indices)
        return RummySeat(seat, hands.size, number, limit, number * 512 + revision, turn, phase, hands[seat], hands.map { it.size },
            stock.size, discards.lastOrNull(), stockAvailable, melds, barred.takeIf { turn == seat }, !formed && turn == seat && phase == RummyPhase.BUILD,
            turns, totals, result)
    }

    fun play(move: RummyMove): RummyHand {
        require(move.seat == turn && result == null)
        return when (move) {
            is RummyMove.Draw -> draw(move)
            is RummyMove.Meld -> meld(move)
            is RummyMove.Add -> add(move)
            is RummyMove.Discard -> discard(move)
        }
    }

    private fun draw(move: RummyMove.Draw): RummyHand {
        require(phase == RummyPhase.DRAW)
        if (move.discard) {
            val card = requireNotNull(discards.lastOrNull())
            return RummyHand(number, deal, replaceHand(hands[turn] + card), stock, discards.dropLast(1), melds,
                turn, RummyPhase.BUILD, card, false, turns, moves + move, null)
        }
        require(stockAvailable)
        val available = stock.ifEmpty { discards.dropLast(1) }
        val topPile = if (stock.isEmpty()) discards.takeLast(1) else discards
        return RummyHand(number, deal, replaceHand(hands[turn] + available.first()), available.drop(1), topPile, melds,
            turn, RummyPhase.BUILD, null, false, turns, moves + move, null)
    }

    private fun meld(move: RummyMove.Meld): RummyHand {
        require(phase == RummyPhase.BUILD && !formed && RummyRules.valid(move.cards) && hands[turn].containsAll(move.cards))
        val cards = move.cards.sorted()
        return afterBuild(move.copy(cards = cards), hands[turn] - cards.toSet(), melds + RummyMeld(turn, cards), true)
    }

    private fun add(move: RummyMove.Add): RummyHand {
        require(phase == RummyPhase.BUILD && move.index in melds.indices && move.card in hands[turn])
        val cards = (melds[move.index].cards + move.card).sorted()
        require(RummyRules.valid(cards))
        val updated = melds.mapIndexed { index, row -> if (index == move.index) row.copy(cards = cards) else row }
        return afterBuild(move, hands[turn] - move.card, updated, formed)
    }

    private fun afterBuild(move: RummyMove, remaining: List<Int>, table: List<RummyMeld>, built: Boolean): RummyHand {
        require(RummyRules.canLeave(remaining, barred, table))
        val next = replaceHand(remaining)
        val ending = if (remaining.isEmpty()) score(next, RummyEnd.OUT) else null
        return RummyHand(number, deal, next, stock, discards, table, turn, if (ending == null) RummyPhase.BUILD else RummyPhase.SCORED,
            barred, built, turns, moves + move, ending)
    }

    private fun discard(move: RummyMove.Discard): RummyHand {
        require(phase == RummyPhase.BUILD && move.card in hands[turn] && move.card != barred)
        val remaining = hands[turn] - move.card
        val next = replaceHand(remaining)
        val nextTurns = turns + 1
        val reason = when { remaining.isEmpty() -> RummyEnd.OUT; nextTurns >= RummyRules.TURN_CAP -> RummyEnd.TURN_LIMIT; else -> null }
        val result = reason?.let { score(next, it) }
        val nextTurn = if (result == null) (turn + 1) % hands.size else turn
        return RummyHand(number, deal, next, stock, discards + move.card, melds, nextTurn,
            if (result == null) RummyPhase.DRAW else RummyPhase.SCORED, null, false, nextTurns, moves + move, result)
    }

    private fun replaceHand(next: List<Int>) = hands.mapIndexed { seat, owned -> if (seat == turn) next.sorted() else owned }

    private fun score(hands: List<List<Int>>, reason: RummyEnd): RummyHandResult {
        val deadwood = hands.map { deck -> deck.sumOf(RummyRules::value) }
        val winners = deadwood.indices.filter { deadwood[it] == deadwood.min() }
        val scores = List(hands.size) { seat -> if (winners.singleOrNull() == seat) deadwood.sum() - deadwood[seat] else 0 }
        return RummyHandResult(winners, deadwood, scores, reason)
    }

    fun encode(): String = "${deal.joinToString(",") { it.toString(36) }}~${moves.joinToString(",") { it.encode() }}"

    companion object {
        fun new(number: Int, players: Int, deal: List<Int>): RummyHand {
            require(number >= 0 && players in 2..4 && deal.size == 52 && deal.toSet() == (0..51).toSet())
            val count = if (players == 2) 10 else 7
            val cards = deal.take(players * count)
            val stock = deal.drop(cards.size)
            val hands = List(players) { seat -> cards.filterIndexed { index, _ -> index % players == seat }.sorted() }
            return RummyHand(number, deal.toList(), hands, stock.drop(1), listOf(stock.first()), emptyList(), number % players,
                RummyPhase.DRAW, null, false, 0, emptyList(), null)
        }

        fun decode(number: Int, players: Int, raw: String): RummyHand {
            require(raw.length <= 4_000 && '~' in raw)
            var hand = new(number, players, raw.substringBefore('~').split(',').map { it.toInt(36) })
            val actions = raw.substringAfter('~')
            if (actions.isNotEmpty()) for (action in actions.split(',')) hand = hand.play(RummyMove.decode(action))
            require(hand.encode() == raw)
            return hand
        }
    }
}

internal class RummyMatch private constructor(val players: Int, val limit: Int, val past: List<List<Int>>, val hand: RummyHand) {
    val complete get() = past.size + 1 == limit && hand.result != null
    val revision get() = hand.number * 512 + hand.revision
    val totals get() = List(players) { seat -> past.sumOf { it[seat] } + (hand.result?.scores?.get(seat) ?: 0) }
    fun view(seat: Int) = hand.view(seat, totals, limit)

    fun play(revision: Int, move: RummyMove): RummyMatch {
        require(!complete && revision == this.revision)
        return RummyMatch(players, limit, past, hand.play(move))
    }

    fun advance(random: Random = Random.Default): RummyMatch {
        val result = requireNotNull(hand.result)
        require(!complete)
        return RummyMatch(players, limit, past + listOf(result.scores), RummyHand.new(hand.number + 1, players, (0..51).shuffled(random)))
    }

    fun encode(): String = "${RummyRules.ID}|$players|$limit|${past.joinToString("/") { it.joinToString(",") }}|${hand.encode()}"

    companion object {
        fun new(players: Int, limit: Int, random: Random = Random.Default): RummyMatch {
            require(players in 2..4 && limit in listOf(1, 3))
            return RummyMatch(players, limit, emptyList(), RummyHand.new(0, players, (0..51).shuffled(random)))
        }

        fun decode(raw: String): RummyMatch {
            require(raw.length <= 4_200)
            val fields = raw.split('|', limit = 5)
            require(fields.size == 5 && fields[0] == RummyRules.ID)
            val players = fields[1].toInt()
            val limit = fields[2].toInt()
            require(players in 2..4 && limit in listOf(1, 3))
            val past = fields[3].takeIf(String::isNotEmpty)?.split('/')?.map { line ->
                line.split(',').map(String::toInt).also { scores ->
                    require(scores.size == players && scores.all { it in 0..360 } && scores.count { it > 0 } <= 1)
                }
            }.orEmpty()
            require(past.size < limit)
            return RummyMatch(players, limit, past, RummyHand.decode(past.size, players, fields[4])).also { require(it.encode() == raw) }
        }
    }
}
