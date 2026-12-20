package com.meysam.divanemtiaz.holdem

import com.meysam.divanemtiaz.Skill
import java.util.UUID
import kotlin.random.Random

internal const val HOLDEM_RULES = "holdem-fixed-2-4-v1"
internal const val HAND_POINTS = 100
internal enum class PokerStreet(val count: Int, val raise: Int) {
    PREFLOP(0, 2), FLOP(3, 2), TURN(4, 4), RIVER(5, 4)
}
internal enum class PokerAction { FOLD, CHECK, CALL, RAISE }

internal data class PokerPayout(val winners: List<Int>, val paid: List<Int>, val ranks: Map<Int, PokerRank>) {
    fun net(contributions: List<Int>) = paid.zip(contributions) { won, spent -> won - spent }
}

internal data class PokerView(
    val seat: Int, val revision: Int, val handNumber: Int, val limit: Int,
    val dealer: Int, val street: PokerStreet, val actor: Int?, val own: List<Int>, val community: List<Int>,
    val folds: Set<Int>, val contributions: List<Int>, val stakes: List<Int>, val increases: Int,
    val reveals: Map<Int, List<Int>>, val payout: PokerPayout?, val totals: List<Int>
) {
    val pot get() = contributions.sum()
    val due get() = stakes.max() - stakes[seat]
    val active get() = actor == seat
    val complete get() = payout != null && handNumber + 1 == limit
    fun points(at: Int) = HAND_POINTS - contributions[at] + (payout?.paid?.get(at) ?: 0)
    fun legal() = if (!active) emptySet() else pokerOptions(due, increases)
}

private fun pokerOptions(due: Int, increases: Int) = buildSet {
    add(PokerAction.FOLD)
    add(if (due == 0) PokerAction.CHECK else PokerAction.CALL)
    if (increases < 4) add(PokerAction.RAISE)
}

internal class PokerHand private constructor(
    private val deck: List<Int>, private val hands: List<List<Int>>, private val board: List<Int>,
    val dealer: Int, val street: PokerStreet, val actor: Int?, private val waiting: Set<Int>,
    private val folds: Set<Int>, private val contributions: List<Int>, private val stakes: List<Int>,
    private val increases: Int, val moves: List<Pair<Int, PokerAction>>, val payout: PokerPayout?
) {
    private val seats = hands.indices
    private fun after(seat: Int, set: Set<Int>) = (1..hands.size).map { (seat + it) % hands.size }.first { it in set }

    fun view(seat: Int, number: Int, limit: Int, totals: List<Int>): PokerView {
        require(seat in seats)
        val revealed = payout?.ranks?.keys.orEmpty().associateWith { hands[it] }
        return PokerView(seat, number * 128 + moves.size, number, limit, dealer, street, actor, hands[seat],
            board.take(street.count), folds, contributions, stakes, increases, revealed, payout, totals)
    }

    fun inventory() = hands.flatten() + board + deck.filter { card -> card !in board && hands.none { card in it } }
    fun net(): List<Int> = checkNotNull(payout).net(contributions)

    fun play(seat: Int, move: PokerAction): PokerHand {
        require(seat == actor && payout == null)
        val due = stakes.max() - stakes[seat]
        require(move in pokerOptions(due, increases))
        val bet = when (move) { PokerAction.CALL -> due; PokerAction.RAISE -> due + street.raise; else -> 0 }
        val spent = contributions.toMutableList().apply { this[seat] += bet }.toList()
        require(spent[seat] < HAND_POINTS)
        val round = stakes.toMutableList().apply { this[seat] += bet }.toList()
        val dropped = if (move == PokerAction.FOLD) folds + seat else folds
        val live = seats.toSet() - dropped
        val raises = increases + if (move == PokerAction.RAISE) 1 else 0
        val pending = if (move == PokerAction.RAISE) live - seat else waiting - seat
        val played = moves + (seat to move)
        if (live.size == 1 || (pending.isEmpty() && street == PokerStreet.RIVER)) {
            val result = award(live, spent.sum())
            return PokerHand(deck, hands, board, dealer, street, null, emptySet(), dropped, spent, round, raises, played, result)
        }
        if (pending.isEmpty()) {
            val next = PokerStreet.entries[street.ordinal + 1]
            return PokerHand(deck, hands, board, dealer, next, after(dealer, live), live, dropped, spent, List(hands.size) { 0 }, 0, played, null)
        }
        return PokerHand(deck, hands, board, dealer, street, after(seat, pending), pending, dropped, spent, round, raises, played, null)
    }

    private fun award(live: Set<Int>, pot: Int): PokerPayout {
        val ranks = if (live.size == 1) emptyMap() else live.associateWith { PokerRank.best(hands[it] + board) }
        val best = if (ranks.isEmpty()) live else ranks.filterValues { it == ranks.values.max() }.keys
        val order = (1..hands.size).map { (dealer + it) % hands.size }.filter { it in best }
        val paid = List(hands.size) { seat ->
            val index = order.indexOf(seat)
            if (index < 0) 0 else pot / order.size + if (index < pot % order.size) 1 else 0
        }
        return PokerPayout(order, paid, ranks)
    }

    fun encode() = pokerCards(deck) + "~" + moves.joinToString(",") { (seat, move) -> "$seat${move.ordinal}" }

    companion object {
        fun new(players: Int, dealer: Int, source: List<Int>): PokerHand {
            require(players in 2..6 && dealer in 0 until players && source.size == 52 && source.toSet() == (0..51).toSet())
            val hands = List(players) { seat ->
                val position = (seat - dealer - 1 + players) % players
                listOf(source[position], source[players + position])
            }
            val base = players * 2
            val board = listOf(1, 2, 3, 5, 7).map { source[base + it] }
            val small = if (players == 2) dealer else (dealer + 1) % players
            val big = (small + 1) % players
            val blinds = List(players) { if (it == small) 1 else if (it == big) 2 else 0 }
            return PokerHand(source.toList(), hands, board, dealer, PokerStreet.PREFLOP, (big + 1) % players,
                hands.indices.toSet(), emptySet(), blinds, blinds, 1, emptyList(), null)
        }

        fun decode(players: Int, dealer: Int, raw: String): PokerHand {
            val fields = raw.split('~')
            require(fields.size == 2)
            var hand = new(players, dealer, readPokerCards(fields[0]))
            for (action in fields[1].split(',').filter(String::isNotEmpty)) {
                require(action.length == 2)
                hand = hand.play(action[0].digitToInt(), PokerAction.entries[action[1].digitToInt()])
            }
            require(raw == hand.encode())
            return hand
        }
    }
}

internal data class PokerMatch(
    val id: String, val bots: List<Boolean>, val skill: Skill, val limit: Int, val button: Int,
    val past: List<List<Int>>, val hand: PokerHand
) {
    init { require(UUID.fromString(id).toString() == id && bots.size in 2..6 && button in bots.indices && limit in listOf(1, 3) && past.size < limit) }
    val complete get() = hand.payout != null && past.size + 1 == limit
    val revision get() = past.size * 128 + hand.moves.size
    val totals get() = bots.indices.map { seat -> past.sumOf { it[seat] } + if (hand.payout != null) hand.net()[seat] else 0 }

    fun view(seat: Int) = hand.view(seat, past.size, limit, totals)
    fun play(revision: Int, seat: Int, move: PokerAction): PokerMatch {
        require(revision == this.revision)
        return copy(hand = hand.play(seat, move))
    }
    fun next(random: Random = Random.Default): PokerMatch {
        require(hand.payout != null && !complete)
        return copy(past = past + listOf(hand.net()), hand = PokerHand.new(bots.size, (hand.dealer + 1) % bots.size, (0..51).shuffled(random)))
    }
    fun result() = if (complete) PokerResult(id, limit, totals) else null
    fun encode() = listOf(HOLDEM_RULES, id, bots.joinToString("") { if (it) "1" else "0" }, skill.name, limit, button,
        past.joinToString("/") { it.joinToString(",") }, hand.encode()).joinToString("|")

    companion object {
        fun new(bots: List<Boolean>, skill: Skill, limit: Int, random: Random = Random.Default) =
            PokerMatch(UUID.randomUUID().toString(), bots.toList(), skill, limit, 0, emptyList(), PokerHand.new(bots.size, 0, (0..51).shuffled(random)))
        fun decode(raw: String): PokerMatch {
            require(raw.length <= 1_024)
            val f = raw.split('|')
            require(f.size == 8 && f[0] == HOLDEM_RULES && f[2].all { it in "01" })
            val bots = f[2].map { it == '1' }
            require(bots.size in 2..6)
            val start = f[5].toInt()
            val past = f[6].split('/').filter(String::isNotEmpty).map { row ->
                row.split(',').map(String::toInt).also { require(it.size == bots.size && it.sum() == 0 && it.all { p -> p in -48..240 }) }
            }
            val hand = PokerHand.decode(bots.size, (start + past.size) % bots.size, f[7])
            return PokerMatch(f[1], bots, Skill.valueOf(f[3]), f[4].toInt(), start, past, hand).also { require(it.encode() == raw) }
        }
    }
}

internal data class PokerResult(val id: String, val hands: Int, val points: List<Int>) {
    init { require(UUID.fromString(id).toString() == id && hands in listOf(1, 3) && points.size in 2..6 && points.sum() == 0) }
    val winners get() = points.indices.filter { points[it] == points.max() }
    fun encode() = "$id:$hands:${points.joinToString(",")}"
    companion object {
        const val GAME_ID = "texas-holdem"
        fun decode(raw: String): PokerResult {
            val fields = raw.split(':')
            require(fields.size == 3)
            return PokerResult(fields[0], fields[1].toInt(), fields[2].split(',').map(String::toInt))
        }
    }
}

internal fun pokerCards(cards: List<Int>) = cards.joinToString(".") { it.toString(36) }
internal fun readPokerCards(raw: String) = raw.takeIf(String::isNotEmpty)?.split('.')?.map { it.toInt(36).also { id -> require(id in 0..51) } }.orEmpty()

internal fun List<PokerResult>.addPokerOnce(result: PokerResult): List<PokerResult> {
    val previous = firstOrNull { it.id == result.id }
    if (previous == null) return (listOf(result) + this).take(16)
    require(previous == result)
    return this
}
