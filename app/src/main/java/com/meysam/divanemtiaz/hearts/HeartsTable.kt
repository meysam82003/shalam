package com.meysam.divanemtiaz.hearts

import com.meysam.divanemtiaz.Skill
import java.util.UUID

internal data class HeartsTable(val id: String, val bots: List<Boolean>, val skill: Skill, val match: HeartsMatch) {
    init { require(UUID.fromString(id).toString() == id && bots.size == 4) }
    fun encode(): String = "$id/${bots.joinToString("") { if (it) "1" else "0" }}/${skill.name}/${match.encode()}"
    fun result(): HeartsResult? = match.view(0).takeIf { it.winners.isNotEmpty() }?.let { HeartsResult(id, it.round + 1, it.totals) }

    companion object {
        fun new(bots: List<Boolean>, skill: Skill, limit: Int) = HeartsTable(UUID.randomUUID().toString(), bots, skill, HeartsMatch.new(limit))
        fun decode(raw: String): HeartsTable {
            val fields = raw.split('/', limit = 4)
            require(fields.size == 4 && fields[1].length == 4 && fields[1].all { it in "01" })
            val table = HeartsTable(fields[0], fields[1].map { it == '1' }, Skill.valueOf(fields[2]), HeartsMatch.decode(fields[3]))
            require(table.encode() == raw)
            return table
        }
    }
}

/** League/history payload. [points] are penalties, ranked ascending, with shared first place allowed. */
internal data class HeartsResult(val matchId: String, val hands: Int, val points: List<Int>) {
    init { require(UUID.fromString(matchId).toString() == matchId && hands in 1..17 && points.size == 4 && points.all { it in 0..126 }) }
    val winners get() = points.indices.filter { points[it] == points.min() }
    fun encode() = "$matchId:$hands:${points.joinToString(",")}"

    companion object {
        const val GAME_ID = "hearts"
        const val LOWER_IS_BETTER = true
        fun decode(raw: String): HeartsResult {
            val fields = raw.split(':')
            require(fields.size == 3)
            return HeartsResult(fields[0], fields[1].toInt(), fields[2].split(',').map(String::toInt)).also { require(it.encode() == raw) }
        }
    }
}

internal fun List<HeartsResult>.recordHeartsOnce(event: HeartsResult): List<HeartsResult> {
    val previous = firstOrNull { it.matchId == event.matchId }
    if (previous == null) return (listOf(event) + this).take(16)
    require(previous == event)
    return this
}
