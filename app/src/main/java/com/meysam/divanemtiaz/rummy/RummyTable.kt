package com.meysam.divanemtiaz.rummy

import com.meysam.divanemtiaz.Skill
import java.util.UUID

internal data class RummyTable(val id: String, val bots: List<Boolean>, val skill: Skill, val match: RummyMatch) {
    init { require(UUID.fromString(id).toString() == id && bots.size == match.players) }
    fun encode(): String = "$id/${bots.joinToString("") { if (it) "1" else "0" }}/${skill.name}/${match.encode()}"
    fun result(): RummyResult? = match.view(0).takeIf { it.complete }?.let { RummyResult(id, it.dealLimit, it.totals) }

    companion object {
        fun new(bots: List<Boolean>, skill: Skill, deals: Int) = RummyTable(UUID.randomUUID().toString(), bots, skill, RummyMatch.new(bots.size, deals))
        fun decode(raw: String): RummyTable {
            val fields = raw.split('/', limit = 4)
            require(fields.size == 4 && fields[1].all { it in "01" })
            val next = RummyTable(fields[0], fields[1].map { it == '1' }, Skill.valueOf(fields[2]), RummyMatch.decode(fields[3]))
            require(next.encode() == raw)
            return next
        }
    }
}

internal data class RummyResult(val matchId: String, val deals: Int, val scores: List<Int>) {
    init { require(UUID.fromString(matchId).toString() == matchId && deals in listOf(1, 3) && scores.size in 2..4 && scores.all { it in 0..1080 }) }
    val winners get() = scores.indices.filter { scores[it] == scores.max() }
    fun encode() = "$matchId:$deals:${scores.joinToString(",")}"

    companion object {
        const val GAME_ID = "basic-rummy"
        fun decode(raw: String): RummyResult {
            val f = raw.split(':')
            require(f.size == 3)
            return RummyResult(f[0], f[1].toInt(), f[2].split(',').map(String::toInt)).also { require(it.encode() == raw) }
        }
    }
}

internal fun List<RummyResult>.recordRummyOnce(event: RummyResult): List<RummyResult> {
    val previous = firstOrNull { it.matchId == event.matchId }
    if (previous == null) return (listOf(event) + this).take(16)
    require(previous == event)
    return this
}
