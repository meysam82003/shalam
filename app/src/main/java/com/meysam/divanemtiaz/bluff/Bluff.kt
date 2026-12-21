package com.meysam.divanemtiaz.bluff

import com.meysam.divanemtiaz.Skill
import java.util.UUID
import kotlin.random.Random

internal const val BLUFF_RULES = "cheat-ascending-v1"
internal const val BLUFF_LIMIT = 180
internal enum class BluffPhase(val duration: Long) { PLACE(0), OBJECT(6000), SHOW(3200), END(0) }

internal data class BluffClaim(val seat: Int, val rank: Int, val count: Int)
internal data class BluffReveal(val challenger: Int, val pickup: Int, val cards: List<Int>)

internal data class BluffPublic(
    val plays: Int, val turn: Int, val phase: BluffPhase, val counts: List<Int>, val pileSize: Int,
    val claim: BluffClaim?, val reveal: BluffReveal?, val winners: List<Int>
) {
    val rank get() = plays % 13
}

internal data class BluffView(val seat: Int, val revision: Int, val hand: List<Int>, val table: BluffPublic)

internal sealed interface BluffAction {
    data class Place(val seat: Int, val cards: List<Int>) : BluffAction
    data class Object(val seat: Int) : BluffAction
    data object Elapse : BluffAction

    fun encode(): String = when (this) {
        is Place -> "p$seat.${bluffCards(cards)}"
        is Object -> "o$seat"
        Elapse -> "t"
    }

    companion object {
        fun decode(raw: String): BluffAction {
            require(raw.length in 1..16)
            if (raw == "t") return Elapse
            val seat = raw[1].digitToInt()
            require(seat in 0..5)
            val action = when (raw[0]) {
                'p' -> Place(seat, readBluffCards(raw.substring(3)).also { require(it.size in 1..4 && it == it.distinct().sorted()) })
                'o' -> Object(seat)
                else -> error("Invalid Bluff action")
            }
            require(raw == action.encode())
            return action
        }
    }
}

internal class BluffGame private constructor(
    private val deal: List<Int>, private val hands: List<List<Int>>, private val pile: List<Int>,
    val turn: Int, val phase: BluffPhase, val plays: Int, private val claim: BluffClaim?,
    private val reveal: BluffReveal?, val winners: List<Int>, val moves: List<BluffAction>
) {
    val revision get() = moves.size
    val inventory get() = hands.flatten() + pile
    fun public() = BluffPublic(plays, turn, phase, hands.map { it.size }, pile.size, claim, reveal, winners)
    fun view(seat: Int) = BluffView(seat, revision, hands[seat], public())

    fun play(revision: Int, move: BluffAction, remaining: Long = phase.duration): BluffGame {
        require(revision == this.revision && phase != BluffPhase.END)
        val played = moves + move
        return when (move) {
            is BluffAction.Place -> {
                require(phase == BluffPhase.PLACE && move.seat == turn && move.cards.size in 1..4)
                require(move.cards == move.cards.distinct().sorted() && hands[turn].containsAll(move.cards))
                val next = hands.mapIndexed { seat, hand -> if (seat == turn) hand - move.cards.toSet() else hand }
                BluffGame(deal, next, pile + move.cards, turn, BluffPhase.OBJECT, plays,
                    BluffClaim(turn, plays % 13, move.cards.size), null, emptyList(), played)
            }
            is BluffAction.Object -> {
                require(phase == BluffPhase.OBJECT && remaining > 0 && move.seat in hands.indices && move.seat != turn)
                val announced = checkNotNull(claim)
                val cards = pile.takeLast(announced.count)
                val correct = cards.all { bluffRank(it) == announced.rank }
                val pickup = if (correct) move.seat else turn
                val next = hands.mapIndexed { seat, hand -> if (seat == pickup) (hand + pile).sorted() else hand }
                BluffGame(deal, next, emptyList(), turn, BluffPhase.SHOW, plays, announced, BluffReveal(move.seat, pickup, cards), emptyList(), played)
            }
            BluffAction.Elapse -> {
                require(remaining <= 0 && phase in setOf(BluffPhase.OBJECT, BluffPhase.SHOW))
                val finished = plays + 1
                val winners = when {
                    hands[turn].isEmpty() -> listOf(turn)
                    finished == BLUFF_LIMIT -> hands.indices.filter { hands[it].size == hands.minOf(List<Int>::size) }
                    else -> emptyList()
                }
                val next = if (winners.isEmpty()) (turn + 1) % hands.size else turn
                BluffGame(deal, hands, pile, next, if (winners.isEmpty()) BluffPhase.PLACE else BluffPhase.END,
                    finished, null, null, winners, played)
            }
        }
    }

    fun encode() = bluffCards(deal) + "~" + moves.joinToString(",", transform = BluffAction::encode)

    companion object {
        fun new(players: Int, deck: List<Int>): BluffGame {
            require(players in 2..6 && deck.size == 52 && deck.toSet() == (0..51).toSet())
            val hands = List(players) { seat -> deck.filterIndexed { index, _ -> index % players == seat }.sorted() }
            return BluffGame(deck.toList(), hands, emptyList(), 0, BluffPhase.PLACE, 0, null, null, emptyList(), emptyList())
        }

        fun decode(players: Int, raw: String): BluffGame {
            val f = raw.split('~')
            require(f.size == 2)
            var game = new(players, readBluffCards(f[0]))
            for (record in f[1].split(',').filter(String::isNotEmpty)) {
                val move = BluffAction.decode(record)
                game = game.play(game.revision, move, if (move == BluffAction.Elapse) 0 else game.phase.duration)
            }
            require(raw == game.encode())
            return game
        }
    }
}

internal data class BluffMatch(val id: String, val bots: List<Boolean>, val skill: Skill, val game: BluffGame, val remaining: Long) {
    init {
        require(UUID.fromString(id).toString() == id && bots.size == game.public().counts.size && remaining in 0..game.phase.duration)
    }
    val complete get() = game.phase == BluffPhase.END
    fun apply(revision: Int, move: BluffAction, left: Long = remaining): BluffMatch {
        require(left in 0..game.phase.duration)
        val next = game.play(revision, move, left)
        return copy(game = next, remaining = next.phase.duration)
    }
    fun result() = if (complete) BluffResult(id, game.plays, game.winners, game.public().counts) else null
    fun encode() = listOf(BLUFF_RULES, id, bots.joinToString("") { if (it) "1" else "0" }, skill.name, remaining, game.encode()).joinToString("|")

    companion object {
        fun new(bots: List<Boolean>, skill: Skill, random: Random = Random.Default) =
            BluffMatch(UUID.randomUUID().toString(), bots.toList(), skill, BluffGame.new(bots.size, (0..51).shuffled(random)), 0)

        fun decode(raw: String): BluffMatch {
            require(raw.length <= 6_400)
            val f = raw.split('|')
            require(f.size == 6 && f[0] == BLUFF_RULES && f[2].all { it in "01" })
            val bots = f[2].map { it == '1' }
            return BluffMatch(f[1], bots, Skill.valueOf(f[3]), BluffGame.decode(bots.size, f[5]), f[4].toLong()).also { require(it.encode() == raw) }
        }
    }
}

internal data class BluffResult(val id: String, val turns: Int, val winners: List<Int>, val counts: List<Int>) {
    init {
        require(UUID.fromString(id).toString() == id && turns in 1..BLUFF_LIMIT && counts.size in 2..6 && counts.all { it in 0..52 } && counts.sum() <= 52)
        require(winners.isNotEmpty() && winners == counts.indices.filter { counts[it] == counts.min() })
        require(counts.min() == 0 || turns == BLUFF_LIMIT)
    }
    fun encode() = "$id:$turns:${winners.joinToString(",")}:${counts.joinToString(",")}"

    companion object {
        const val GAME_ID = "bluff-cheat"
        fun decode(raw: String): BluffResult {
            val f = raw.split(':')
            require(f.size == 4)
            return BluffResult(f[0], f[1].toInt(), bluffInts(f[2]), bluffInts(f[3]))
        }
    }
}

internal fun List<BluffResult>.addOnce(result: BluffResult): List<BluffResult> {
    val previous = firstOrNull { it.id == result.id }
    if (previous == null) return (listOf(result) + this).take(16)
    require(previous == result)
    return this
}

internal fun bluffPlace(view: BluffView, skill: Skill, random: Random = Random.Default): BluffAction.Place {
    require(view.table.phase == BluffPhase.PLACE && view.table.turn == view.seat)
    val truth = view.hand.filter { bluffRank(it) == view.table.rank }
    val cards = when {
        truth.isNotEmpty() -> if (skill == Skill.EASY) truth.take(1) else truth.take(4)
        skill == Skill.STRONG && view.hand.size > 2 && view.table.pileSize >= 5 -> view.hand.groupBy(::bluffRank).values.maxBy(List<Int>::size).take(2)
        else -> listOf(view.hand.random(random))
    }
    return BluffAction.Place(view.seat, cards.sorted())
}

internal fun bluffObject(table: BluffPublic, seat: Int, skill: Skill, random: Random = Random.Default): Boolean {
    val claim = checkNotNull(table.claim)
    require(table.phase == BluffPhase.OBJECT && claim.seat != seat && seat in table.counts.indices)
    val chance = when (skill) {
        Skill.EASY -> 1
        Skill.NORMAL -> if (claim.count >= 3 || table.counts[claim.seat] == 0) 4 else 0
        else -> when {
            table.counts[claim.seat] == 0 -> 9
            claim.count >= 3 -> 6
            table.pileSize >= 10 && table.counts[seat] <= 4 -> 0
            else -> 2
        }
    }
    return random.nextInt(10) < chance
}

internal fun bluffRank(card: Int) = (card % 13 + 1) % 13
internal fun bluffCards(cards: List<Int>) = cards.joinToString(".") { it.toString(36) }
internal fun readBluffCards(raw: String) = raw.takeIf(String::isNotEmpty)?.split('.')?.map { it.toInt(36).also { id -> require(id in 0..51) } }.orEmpty()
internal fun bluffInts(raw: String) = raw.split(',').filter(String::isNotEmpty).map(String::toInt)
