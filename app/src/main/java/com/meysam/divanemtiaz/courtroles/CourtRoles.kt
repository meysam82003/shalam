package com.meysam.divanemtiaz.courtroles

import kotlin.random.Random

internal enum class CourtRole(val title: String, val code: Char) {
    KING("شاه", 'k'), THIEF("دزد", 't'), MINISTER("وزیر", 'm'), GUARD("نگهبان", 'g');

    companion object {
        fun read(code: Char): CourtRole = values().firstOrNull { it.code == code } ?: error("Unknown court role")
    }
}

internal class CourtRound private constructor(private val roles: List<CourtRole>, val delivered: Int, val picked: Int?) {
    val ready get() = delivered == roles.size
    val king get() = roles.indexOf(CourtRole.KING).also { require(ready) }
    val minister get() = roles.indexOf(CourtRole.MINISTER).also { require(ready) }
    val candidates get() = roles.indices.filter { it != king && it != minister }
    val found get() = picked != null && roles[picked] == CourtRole.THIEF

    fun peek(seat: Int): CourtRole {
        require(delivered == seat && !ready)
        return roles[seat]
    }

    fun seal(seat: Int): CourtRound {
        require(delivered == seat && !ready)
        return CourtRound(roles, delivered + 1, null)
    }

    fun accuse(by: Int, chosen: Int): CourtRound {
        require(ready && picked == null && by == minister && chosen in candidates)
        return CourtRound(roles, delivered, chosen)
    }

    fun revealed(): List<CourtRole> {
        require(picked != null)
        return roles
    }

    fun points(seat: Int): Int {
        if (picked == null) return 0
        return when (roles[seat]) {
            CourtRole.KING -> 1
            CourtRole.MINISTER -> if (found) 2 else 0
            CourtRole.GUARD -> if (found) 1 else 0
            CourtRole.THIEF -> if (found) 0 else 2
        }
    }

    fun encode(): String = "${roles.joinToString("") { it.code.toString() }}:$delivered:${picked ?: ""}"

    companion object {
        fun new(random: Random = Random.Default): CourtRound = CourtRound(CourtRole.values().toList().shuffled(random), 0, null)

        fun decode(raw: String): CourtRound {
            val fields = raw.split(':', limit = 3)
            require(fields.size == 3 && fields[0].length == 4)
            val roles = fields[0].map(CourtRole::read)
            require(roles.distinct().size == 4)
            var round = CourtRound(roles, 0, null)
            val delivered = fields[1].toInt()
            require(delivered in 0..4)
            repeat(delivered) { round = round.seal(it) }
            if (fields[2].isNotEmpty()) round = round.accuse(round.minister, fields[2].toInt())
            require(round.encode() == raw)
            return round
        }
    }
}

internal class CourtMatch private constructor(val limit: Int, val rounds: List<CourtRound>) {
    val current get() = rounds.last()
    val done get() = rounds.size == limit && current.picked != null
    fun points(seat: Int) = rounds.sumOf { it.points(seat) }
    fun winners(): List<Int> = if (!done) emptyList() else (0..3).filter { points(it) == (0..3).maxOf(::points) }

    fun seal(seat: Int) = update(current.seal(seat))
    fun accuse(by: Int, chosen: Int) = update(current.accuse(by, chosen))

    fun next(random: Random = Random.Default): CourtMatch {
        require(!done && current.picked != null)
        return CourtMatch(limit, rounds + CourtRound.new(random))
    }

    private fun update(next: CourtRound) = CourtMatch(limit, rounds.dropLast(1) + next)
    fun encode(): String = "royal-roles-v1|$limit|${rounds.joinToString("/") { it.encode() }}"

    companion object {
        fun new(limit: Int, random: Random = Random.Default): CourtMatch {
            require(limit in listOf(1, 3, 5))
            return CourtMatch(limit, listOf(CourtRound.new(random)))
        }

        fun decode(raw: String): CourtMatch {
            require(raw.length <= 64)
            val fields = raw.split('|', limit = 3)
            require(fields.size == 3 && fields[0] == "royal-roles-v1")
            val limit = fields[1].toInt()
            require(limit in listOf(1, 3, 5))
            val rounds = fields[2].split('/').map(CourtRound::decode)
            require(rounds.size in 1..limit && rounds.dropLast(1).all { it.picked != null })
            return CourtMatch(limit, rounds).also { require(it.encode() == raw) }
        }
    }
}
