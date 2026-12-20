package com.meysam.divanemtiaz.rps

import kotlin.random.Random

internal enum class RpsGesture(val title: String, val code: Char) {
    ROCK("سنگ", 'r'), PAPER("کاغذ", 'p'), SCISSORS("قیچی", 's');

    companion object {
        fun read(code: Char): RpsGesture = values().firstOrNull { it.code == code } ?: error("Unknown gesture")
    }
}

internal data class RpsRound(val first: RpsGesture, val second: RpsGesture) {
    val winner: Int get() = when {
        first == second -> 0
        (first.ordinal + 2) % 3 == second.ordinal -> 1
        else -> 2
    }

    fun encode(): String = "${first.code}${second.code}"

    companion object {
        fun decode(raw: String): RpsRound {
            require(raw.length == 2)
            return RpsRound(RpsGesture.read(raw[0]), RpsGesture.read(raw[1]))
        }
    }
}

internal class RpsMatch private constructor(val limit: Int, val rounds: List<RpsRound>) {
    val firstScore get() = rounds.count { it.winner == 1 }
    val secondScore get() = rounds.count { it.winner == 2 }
    val ties get() = rounds.count { it.winner == 0 }
    val result: Int? get() = when {
        firstScore > limit / 2 -> 1
        secondScore > limit / 2 -> 2
        rounds.size < limit -> null
        firstScore == secondScore -> 0
        firstScore > secondScore -> 1
        else -> 2
    }

    fun play(round: RpsRound): RpsMatch {
        require(result == null)
        return RpsMatch(limit, rounds + round)
    }

    fun encode() = "$limit:${rounds.joinToString(",") { it.encode() }}"

    companion object {
        fun new(limit: Int): RpsMatch {
            require(limit in listOf(1, 3, 5, 7))
            return RpsMatch(limit, emptyList())
        }

        fun decode(raw: String): RpsMatch {
            require(raw.length <= 23)
            var match = new(raw.substringBefore(':').toInt())
            val rounds = raw.substringAfter(':')
            if (rounds.isNotEmpty()) for (round in rounds.split(',')) match = match.play(RpsRound.decode(round))
            require(raw == match.encode())
            return match
        }
    }
}

/** A bot draw is prepared before the player sees their choice buttons. */
internal fun rpsBot(random: Random = Random.Default): RpsGesture = RpsGesture.values().random(random)
