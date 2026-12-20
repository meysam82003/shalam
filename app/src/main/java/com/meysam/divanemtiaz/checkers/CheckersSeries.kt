package com.meysam.divanemtiaz.checkers

internal enum class CheckersMode { SOLO, SHARED_PHONE, SERIES, LAN, PHYSICAL }

/** Each game uses the same opening side. The two participants swap colors each round. */
internal class CheckersSeries private constructor(
    val target: Int,
    val rounds: List<Int>,
    val match: CheckersMatch
) {
    val firstSeat get() = 1 + rounds.size % 2
    val wins1 get() = rounds.count { it == 1 }
    val wins2 get() = rounds.count { it == 2 }
    val draws get() = rounds.count { it == 0 }
    val done get() = wins1 >= target || wins2 >= target || rounds.size >= target * 2 - 1
    val winner get() = when {
        wins1 > wins2 -> 1
        wins2 > wins1 -> 2
        else -> 0
    }

    fun player(side: Int) = if (side == 1) firstSeat else 3 - firstSeat

    fun play(move: CheckersMove): CheckersSeries {
        check(!done)
        val next = match.play(match.position.turn, match.revision, move)
        val result = next.position.result
        if (result == null) return CheckersSeries(target, rounds, next)
        val winningPlayer = if (result.winner == 0) 0 else player(result.winner)
        return CheckersSeries(target, rounds + winningPlayer, next)
    }

    fun nextRound(): CheckersSeries {
        require(!done && match.position.result != null)
        return CheckersSeries(target, rounds, CheckersMatch.new(match.position.variant))
    }

    fun encode(): String = "$target|${rounds.joinToString("")}|${match.snapshot()}"

    companion object {
        fun new(rounds: Int): CheckersSeries {
            require(rounds in listOf(1, 3, 5))
            return CheckersSeries(rounds / 2 + 1, emptyList(), CheckersMatch.new())
        }

        fun decode(raw: String): CheckersSeries {
            val fields = raw.split('|', limit = 3)
            require(fields.size == 3)
            val target = fields[0].toInt()
            require(target in 1..3 && fields[1].length <= target * 2 - 1)
            val rounds = fields[1].map { digit -> (digit - '0').also { require(it in 0..2) } }
            val match = CheckersMatch.restore(fields[2])
            val series = CheckersSeries(target, rounds, match)
            if (match.position.result != null) {
                val side = match.position.result!!.winner
                val openingPlayer = 1 + (rounds.size - 1) % 2
                val winner = if (side == 0) 0 else if (side == 1) openingPlayer else 3 - openingPlayer
                require(rounds.lastOrNull() == winner)
            } else require(!series.done)
            require(series.encode() == raw)
            return series
        }
    }
}
