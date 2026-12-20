package com.meysam.divanemtiaz.blackjack

import com.meysam.divanemtiaz.Skill
import java.util.UUID
import kotlin.random.Random

internal const val BLACKJACK_RULES = "blackjack-s17-v1"
internal enum class TwentyOneMove { HIT, STAND }
internal enum class TwentyOneResult { WIN, LOSS, PUSH }

internal data class TwentyOneValue(val total: Int, val soft: Boolean, val natural: Boolean) {
    val bust get() = total > 21

    companion object {
        fun card(id: Int) = if (id % 13 == 12) 1 else (id % 13 + 2).coerceAtMost(10)
        fun of(cards: List<Int>): TwentyOneValue {
            val low = cards.sumOf(::card)
            val soft = cards.any { card(it) == 1 } && low + 10 <= 21
            val total = low + if (soft) 10 else 0
            return TwentyOneValue(total, soft, cards.size == 2 && total == 21)
        }
    }
}

internal data class TwentyOneStats(val wins: Int = 0, val losses: Int = 0, val pushes: Int = 0) {
    val total get() = wins + losses + pushes
    fun add(result: TwentyOneResult) = when (result) {
        TwentyOneResult.WIN -> copy(wins = wins + 1)
        TwentyOneResult.LOSS -> copy(losses = losses + 1)
        TwentyOneResult.PUSH -> copy(pushes = pushes + 1)
    }
    fun encode() = "$wins.$losses.$pushes"
    companion object {
        fun decode(raw: String): TwentyOneStats {
            val counts = raw.split('.').map(String::toInt)
            require(counts.size == 3 && counts.all { it in 0..5 })
            return TwentyOneStats(counts[0], counts[1], counts[2])
        }
    }
}

internal data class TwentyOneView(
    val seat: Int, val handNumber: Int, val limit: Int, val revision: Int, val turn: Int?,
    val hand: List<Int>, val dealer: List<Int>, val counts: List<Int>, val shown: List<List<Int>>,
    val outcomes: List<TwentyOneResult>, val stats: List<TwentyOneStats>
) {
    val scored get() = outcomes.isNotEmpty()
    val complete get() = scored && handNumber + 1 == limit
    val active get() = turn == seat
    val value get() = TwentyOneValue.of(hand)
}

internal class TwentyOneHand private constructor(
    private val deal: List<Int>, private val hands: List<List<Int>>, private val dealer: List<Int>,
    private val stock: List<Int>, val turn: Int?, val moves: List<Pair<Int, TwentyOneMove>>
) {
    val outcomes: List<TwentyOneResult> get() = if (turn != null) emptyList() else hands.map { cards ->
        val player = TwentyOneValue.of(cards)
        val house = TwentyOneValue.of(dealer)
        when {
            player.bust -> TwentyOneResult.LOSS
            player.natural && house.natural -> TwentyOneResult.PUSH
            player.natural -> TwentyOneResult.WIN
            house.natural -> TwentyOneResult.LOSS
            house.bust || player.total > house.total -> TwentyOneResult.WIN
            player.total < house.total -> TwentyOneResult.LOSS
            else -> TwentyOneResult.PUSH
        }
    }

    fun view(seat: Int, number: Int, limit: Int, stats: List<TwentyOneStats>): TwentyOneView {
        require(seat in hands.indices)
        val scored = turn == null
        return TwentyOneView(seat, number, limit, number * 64 + moves.size, turn, hands[seat],
            if (scored) dealer else dealer.take(1), hands.map { it.size }, if (scored) hands else emptyList(), outcomes, stats)
    }

    fun inventory() = hands.flatten() + dealer + stock

    fun play(seat: Int, command: TwentyOneMove): TwentyOneHand {
        require(turn == seat)
        val hit = command == TwentyOneMove.HIT
        val nextHands = if (hit) hands.mapIndexed { i, cards -> if (i == seat) cards + stock.first() else cards } else hands
        val nextStock = if (hit) stock.drop(1) else stock
        val nextTurn = if (hit && TwentyOneValue.of(nextHands[seat]).total < 21) seat
        else nextHands.indices.drop(seat + 1).firstOrNull { !TwentyOneValue.of(nextHands[it]).natural }
        return settle(deal, nextHands, dealer, nextStock, nextTurn, moves + (seat to command))
    }

    fun encode() = pack(deal) + "~" + moves.joinToString(",") { (seat, move) -> "$seat${move.name.first()}" }

    companion object {
        fun new(players: Int, deal: List<Int>): TwentyOneHand {
            require(players in 1..4 && deal.size == 52 && deal.toSet() == (0..51).toSet())
            val group = players + 1
            val hands = List(players) { listOf(deal[it], deal[group + it]) }
            val dealer = listOf(deal[players], deal[group + players])
            val turn = if (TwentyOneValue.of(dealer).natural) null else hands.indices.firstOrNull { !TwentyOneValue.of(hands[it]).natural }
            return settle(deal.toList(), hands, dealer, deal.drop(group * 2), turn, emptyList())
        }

        private fun settle(deal: List<Int>, hands: List<List<Int>>, dealer: List<Int>, stock: List<Int>, turn: Int?,
                           moves: List<Pair<Int, TwentyOneMove>>): TwentyOneHand {
            if (turn != null) return TwentyOneHand(deal, hands, dealer, stock, turn, moves)
            var shown = dealer
            while (TwentyOneValue.of(shown).total < 17 && hands.any { !TwentyOneValue.of(it).bust }) {
                shown = shown + stock[shown.size - dealer.size]
            }
            return TwentyOneHand(deal, hands, shown, stock.drop(shown.size - dealer.size), null, moves)
        }

        fun decode(players: Int, raw: String): TwentyOneHand {
            val f = raw.split('~')
            require(f.size == 2)
            var hand = new(players, unpack(f[0]))
            for (move in f[1].split(',').filter(String::isNotEmpty)) {
                require(move.length == 2 && move[1] in "HS")
                hand = hand.play(move[0].digitToInt(), if (move[1] == 'H') TwentyOneMove.HIT else TwentyOneMove.STAND)
            }
            require(raw == hand.encode())
            return hand
        }
    }
}

internal data class BlackjackTable(
    val id: String, val bots: List<Boolean>, val skill: Skill, val limit: Int,
    val past: List<List<TwentyOneResult>>, val hand: TwentyOneHand
) {
    init { require(UUID.fromString(id).toString() == id && bots.size in 1..4 && limit in listOf(1, 5) && past.size < limit) }
    val complete get() = hand.turn == null && past.size + 1 == limit
    val revision get() = past.size * 64 + hand.moves.size
    val stats get() = bots.indices.map { seat ->
        (past + listOf(hand.outcomes)).mapNotNull { it.getOrNull(seat) }.fold(TwentyOneStats(), TwentyOneStats::add)
    }

    fun view(seat: Int) = hand.view(seat, past.size, limit, stats)
    fun play(revision: Int, seat: Int, move: TwentyOneMove): BlackjackTable {
        require(revision == this.revision)
        return copy(hand = hand.play(seat, move))
    }
    fun next(random: Random = Random.Default): BlackjackTable {
        require(hand.turn == null && !complete)
        return copy(past = past + listOf(hand.outcomes), hand = TwentyOneHand.new(bots.size, (0..51).shuffled(random)))
    }
    fun result() = if (complete) BlackjackResult(id, stats) else null
    fun encode() = listOf(BLACKJACK_RULES, id, bots.joinToString("") { if (it) "1" else "0" }, skill.name, limit,
        past.joinToString("/") { row -> row.joinToString("") { it.name.first().toString() } }, hand.encode()).joinToString("|")

    companion object {
        fun new(bots: List<Boolean>, skill: Skill, limit: Int, random: Random = Random.Default) =
            BlackjackTable(UUID.randomUUID().toString(), bots.toList(), skill, limit, emptyList(), TwentyOneHand.new(bots.size, (0..51).shuffled(random)))
        fun decode(raw: String): BlackjackTable {
            require(raw.length <= 640)
            val f = raw.split('|')
            require(f.size == 7 && f[0] == BLACKJACK_RULES && f[2].all { it in "01" })
            val bots = f[2].map { it == '1' }
            val past = f[5].split('/').filter(String::isNotEmpty).map { row ->
                require(row.length == bots.size)
                row.map { token -> TwentyOneResult.entries.single { it.name.first() == token } }
            }
            val table = BlackjackTable(f[1], bots, Skill.valueOf(f[3]), f[4].toInt(), past, TwentyOneHand.decode(bots.size, f[6]))
            require(table.encode() == raw)
            return table
        }
    }
}

internal data class BlackjackResult(val id: String, val stats: List<TwentyOneStats>) {
    init {
        require(UUID.fromString(id).toString() == id && stats.size in 1..4 && stats.first().total in listOf(1, 5))
        require(stats.all { it.total == stats.first().total && minOf(it.wins, it.losses, it.pushes) >= 0 })
    }
    fun encode() = "$id/${stats.joinToString(",", transform = TwentyOneStats::encode)}"
    companion object {
        const val GAME_ID = "blackjack"
        fun decode(raw: String) = BlackjackResult(raw.substringBefore('/'), raw.substringAfter('/').split(',').map(TwentyOneStats::decode))
    }
}

internal fun List<BlackjackResult>.addOnce(result: BlackjackResult): List<BlackjackResult> {
    val previous = firstOrNull { it.id == result.id }
    if (previous == null) return (listOf(result) + this).take(16)
    require(previous == result)
    return this
}

internal fun blackjackBot(view: TwentyOneView, skill: Skill): TwentyOneMove {
    require(view.active)
    val dealer = TwentyOneValue.card(view.dealer.single())
    val hand = view.value
    val hit = when (skill) {
        Skill.EASY -> hand.total < 15
        Skill.NORMAL -> hand.total < 17
        else -> if (hand.soft) hand.total < 18 || (hand.total == 18 && dealer in listOf(1, 9, 10))
        else hand.total < 12 || (hand.total < 17 && dealer !in 2..6) || (hand.total == 12 && dealer in 2..3)
    }
    return if (hit) TwentyOneMove.HIT else TwentyOneMove.STAND
}

internal fun pack(cards: List<Int>) = cards.joinToString(".") { it.toString(36) }
internal fun unpack(raw: String) = raw.split('.').map { it.toInt(36).also { id -> require(id in 0..51) } }
