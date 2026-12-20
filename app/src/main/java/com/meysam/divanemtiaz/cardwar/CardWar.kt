package com.meysam.divanemtiaz.cardwar

import java.util.UUID
import kotlin.random.Random

internal enum class WarEnd { ALL_CARDS, SHORT_TIE, LIMIT }
internal data class WarResult(val winner: Int, val reason: WarEnd)
internal data class WarReveal(val first: Int, val second: Int) {
    val tied get() = first % 13 == second % 13
}
internal data class WarTurn(val revealed: List<WarReveal>, val collected: Int, val awarded: Int)

/** A public view contains only holdings counts and cards already turned face up. */
internal data class WarView(val limit: Int, val revision: Int, val firstCount: Int, val secondCount: Int,
                            val poolCount: Int, val last: WarTurn?, val result: WarResult?)

internal class CardWar private constructor(
    private val deal: List<Int>, private val limit: Int, private val first: List<Int>, private val second: List<Int>,
    private val revision: Int, private val last: WarTurn?, private val result: WarResult?,
    private val unclaimed: List<Int> = emptyList()
) {
    fun view() = WarView(limit, revision, first.size, second.size, unclaimed.size, last, result)
    internal fun allCards(): Set<Int> = (first + second + unclaimed).toSet()

    /** Reveals both top cards, then resolves the entire tie before the next turn. */
    fun reveal(): CardWar {
        check(result == null && first.isNotEmpty() && second.isNotEmpty())
        val pool = mutableListOf<Int>()
        val reveals = mutableListOf<WarReveal>()
        var taken = 0
        var winner: Int
        while (true) {
            val row = WarReveal(first[taken], second[taken])
            reveals.add(row)
            pool.add(row.first)
            pool.add(row.second)
            taken++
            winner = higher(row.first % 13, row.second % 13)
            if (winner != 0) break
            val firstCanTie = first.size - taken >= 2
            val secondCanTie = second.size - taken >= 2
            if (!firstCanTie || !secondCanTie) {
                val firstRest = first.drop(taken)
                val secondRest = second.drop(taken)
                if (!firstCanTie && !secondCanTie) return CardWar(deal, limit, firstRest, secondRest, revision + 1,
                    WarTurn(reveals, 0, 0), WarResult(0, WarEnd.SHORT_TIE), pool.toList())
                val awarded = if (firstCanTie) 1 else 2
                val award = pool + if (awarded == 1) secondRest else firstRest
                return CardWar(deal, limit, if (awarded == 1) firstRest + award else emptyList(),
                    if (awarded == 2) secondRest + award else emptyList(), revision + 1,
                    WarTurn(reveals, award.size, awarded), WarResult(awarded, WarEnd.ALL_CARDS))
            }
            pool.add(first[taken])
            pool.add(second[taken])
            taken++
        }
        val nextFirst = first.drop(taken) + if (winner == 1) pool else emptyList()
        val nextSecond = second.drop(taken) + if (winner == 2) pool else emptyList()
        val nextRevision = revision + 1
        val ending = when {
            nextFirst.isEmpty() -> WarResult(2, WarEnd.ALL_CARDS)
            nextSecond.isEmpty() -> WarResult(1, WarEnd.ALL_CARDS)
            nextRevision == limit -> WarResult(higher(nextFirst.size, nextSecond.size), WarEnd.LIMIT)
            else -> null
        }
        return CardWar(deal, limit, nextFirst, nextSecond, nextRevision, WarTurn(reveals, pool.size, winner), ending)
    }

    /** Private checkpoint. Deck order is never included in the public view or result history. */
    fun encode(): String = "$PRESET|$limit|$revision|${deal.joinToString(",") { it.toString(36) }}"

    companion object {
        const val PRESET = "war-one-down-v1"
        val limits = listOf(60, 150, 300)
        private fun higher(a: Int, b: Int) = when { a > b -> 1; b > a -> 2; else -> 0 }

        fun new(limit: Int, random: Random = Random.Default): CardWar {
            require(limit in limits)
            return dealt((0..51).shuffled(random), limit)
        }

        private fun dealt(deal: List<Int>, limit: Int) = CardWar(deal, limit,
            deal.filterIndexed { index, _ -> index % 2 == 0 }, deal.filterIndexed { index, _ -> index % 2 == 1 }, 0, null, null)

        internal fun fromStacks(first: List<Int>, second: List<Int>, limit: Int): CardWar {
            require(first.isNotEmpty() && second.isNotEmpty() && limit > 0)
            val cards = first + second
            require(cards.all { it in 0..51 } && cards.size == cards.toSet().size)
            return CardWar(cards, limit, first, second, 0, null, null)
        }

        fun decode(raw: String): CardWar {
            require(raw.length <= 190)
            val fields = raw.split('|', limit = 4)
            require(fields.size == 4 && fields[0] == PRESET)
            val limit = fields[1].toInt()
            val revision = fields[2].toInt()
            require(limit in limits && revision in 0..limit)
            val cards = fields[3].split(',').map { it.toInt(36) }
            require(cards.size == 52 && cards.toSet() == (0..51).toSet())
            var game = dealt(cards, limit)
            repeat(revision) { game = game.reveal() }
            require(game.encode() == raw)
            return game
        }
    }
}

internal class WarMatch(val id: String, val game: CardWar) {
    init { require(UUID.fromString(id).toString() == id) }
    fun reveal() = WarMatch(id, game.reveal())
    fun encode() = "$id/${game.encode()}"
    fun event(): WarResultEvent? = game.view().let { view ->
        view.result?.let { WarResultEvent(id, view.revision, view.firstCount, view.secondCount, it) }
    }

    companion object {
        fun new(limit: Int) = WarMatch(UUID.randomUUID().toString(), CardWar.new(limit))
        fun decode(raw: String): WarMatch {
            val match = WarMatch(raw.substringBefore('/'), CardWar.decode(raw.substringAfter('/')))
            require(match.encode() == raw)
            return match
        }
    }
}

/** Result adapter for the catalog/history owner. Deduplicate using [matchId]. */
internal data class WarResultEvent(val matchId: String, val rounds: Int, val firstCards: Int,
                                   val secondCards: Int, val result: WarResult) {
    fun encode() = "$matchId:$rounds:$firstCards:$secondCards:${result.winner}:${result.reason.name}"

    companion object {
        const val GAME_ID = "card-war"
        fun decode(raw: String): WarResultEvent {
            val fields = raw.split(':')
            require(fields.size == 6 && UUID.fromString(fields[0]).toString() == fields[0])
            val event = WarResultEvent(fields[0], fields[1].toInt(), fields[2].toInt(), fields[3].toInt(),
                WarResult(fields[4].toInt(), WarEnd.valueOf(fields[5])))
            require(event.rounds in 1..300 && event.firstCards in 0..52 && event.secondCards in 0..52 && event.result.winner in 0..2)
            require(event.encode() == raw)
            return event
        }
    }
}

internal fun List<WarResultEvent>.recordWarOnce(next: WarResultEvent): List<WarResultEvent> {
    val existing = firstOrNull { it.matchId == next.matchId }
    if (existing == null) return (listOf(next) + this).take(16)
    require(existing == next)
    return this
}
