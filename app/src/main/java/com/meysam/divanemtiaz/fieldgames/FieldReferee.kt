package com.meysam.divanemtiaz.fieldgames

import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.math.abs

internal enum class FieldRole { FIRST, SECOND, NEITHER }
internal data class FieldDecision(val id: String, val label: String, val role: FieldRole, val points: Int, val endsRound: Boolean)
internal data class FieldPreset(val id: String, val title: String, val firstRole: String, val secondRole: String,
                                val description: String, val decisions: List<FieldDecision>)

internal val sevenStonesPreset = FieldPreset(
    "seven-stones-v1", "هفت‌سنگ", "بازچین", "مدافع",
    "داور برای بازچینی کامل یک امتیاز به تیم بازچین می‌دهد. اگر تیم مدافع دور را متوقف کند، یک امتیاز می‌گیرد. تیم‌ها هر دور نقش عوض می‌کنند. پایان زمان را داور اعلام می‌کند.",
    listOf(
        FieldDecision("stack", "بازچینی کامل سنگ‌ها", FieldRole.FIRST, 1, true),
        FieldDecision("stop", "پایان دور به سود مدافع", FieldRole.SECOND, 1, true),
        FieldDecision("timeout", "پایان بدون امتیاز", FieldRole.NEITHER, 0, true)
    )
)

internal data class FieldTime(val ticks: Long, val epoch: Long)

internal data class FieldClock(val storedMs: Long, val started: FieldTime? = null) {
    fun remaining(now: FieldTime): Long {
        val start = started ?: return storedMs
        val ticks = now.ticks - start.ticks
        val wall = now.epoch - start.epoch
        val elapsed = if (ticks >= 0 && abs(ticks - wall) < 120_000L) ticks else wall
        return (storedMs - elapsed.coerceAtLeast(0L)).coerceAtLeast(0L)
    }

    fun start(now: FieldTime): FieldClock {
        require(started == null && storedMs > 0)
        return copy(started = now)
    }

    fun pause(now: FieldTime) = FieldClock(remaining(now))
}

internal data class FieldMark(val id: String, val elapsedMs: Long)
internal data class FieldRound(val clock: FieldClock, val marks: List<FieldMark> = emptyList(), val ended: Boolean = false)

internal class FieldMatch private constructor(
    val preset: FieldPreset, val first: String, val second: String, val durationMs: Long,
    val limit: Int, val rounds: List<FieldRound>
) {
    val current get() = rounds.last()
    val complete get() = current.ended && rounds.size == limit
    val result: Int? get() = if (!complete) null else when {
        score(1) > score(2) -> 1
        score(2) > score(1) -> 2
        else -> 0
    }

    fun team(side: Int) = if (side == 1) first else second
    fun firstRole(round: Int = rounds.lastIndex) = 1 + round % 2
    fun side(decision: FieldDecision, round: Int): Int = when (decision.role) {
        FieldRole.FIRST -> firstRole(round)
        FieldRole.SECOND -> 3 - firstRole(round)
        FieldRole.NEITHER -> 0
    }
    fun decision(id: String): FieldDecision = preset.decisions.firstOrNull { it.id == id } ?: error("Unknown referee decision")
    fun score(side: Int): Int = rounds.withIndex().sumOf { (index, round) -> roundScore(index, side, round) }
    fun roundScore(index: Int, side: Int, round: FieldRound = rounds[index]): Int = round.marks.sumOf { mark ->
        val event = decision(mark.id)
        if (side(event, index) == side) event.points else 0
    }

    fun clock(running: Boolean, now: FieldTime): FieldMatch {
        require(!current.ended)
        val next = if (running) current.clock.start(now) else current.clock.pause(now)
        return replace(current.copy(clock = next))
    }

    fun canRecord(event: FieldDecision): Boolean = !current.ended &&
        current.marks.size < if (event.endsRound) 100 else 99

    fun record(id: String, now: FieldTime): FieldMatch {
        val event = decision(id)
        require(canRecord(event))
        val elapsed = durationMs - current.clock.remaining(now)
        val updatedClock = if (event.endsRound) current.clock.pause(now) else current.clock
        return replace(current.copy(clock = updatedClock, marks = current.marks + FieldMark(id, elapsed), ended = event.endsRound))
    }

    fun undo(): FieldMatch {
        require(current.marks.isNotEmpty())
        return replace(current.copy(marks = current.marks.dropLast(1), ended = false))
    }

    fun advance(): FieldMatch {
        require(current.ended && !complete)
        return FieldMatch(preset, first, second, durationMs, limit, rounds + FieldRound(FieldClock(durationMs)))
    }

    private fun replace(round: FieldRound) = FieldMatch(preset, first, second, durationMs, limit, rounds.dropLast(1) + round)

    fun encode(): String {
        val log = rounds.joinToString("/") { round ->
            val clock = round.clock
            val marks = round.marks.joinToString(",") { "${it.id}=${it.elapsedMs}" }
            "${clock.storedMs}:${clock.started?.ticks ?: ""}:${clock.started?.epoch ?: ""}:${if (round.ended) 1 else 0}:$marks"
        }
        return "${preset.id}|${escape(first)}|${escape(second)}|$durationMs|$limit|$log"
    }

    companion object {
        fun new(preset: FieldPreset, first: String, second: String, durationMs: Long, limit: Int): FieldMatch {
            require(first.isNotBlank() && second.isNotBlank() && first.length <= 32 && second.length <= 32 && first != second)
            require(durationMs in 30_000L..600_000L && limit in 1..8)
            return FieldMatch(preset, first, second, durationMs, limit, listOf(FieldRound(FieldClock(durationMs))))
        }

        fun decode(preset: FieldPreset, value: String): FieldMatch {
            require(value.length <= 24_000)
            val fields = value.split('|', limit = 6)
            require(fields.size == 6 && fields[0] == preset.id)
            val first = URLDecoder.decode(fields[1], "UTF-8")
            val second = URLDecoder.decode(fields[2], "UTF-8")
            val core = new(preset, first, second, fields[3].toLong(), fields[4].toInt())
            val rounds = fields[5].split('/').map { raw ->
                val parts = raw.split(':', limit = 5)
                require(parts.size == 5 && parts[0].toLong() in 0..core.durationMs && parts[3] in listOf("0", "1"))
                require(parts[1].isEmpty() == parts[2].isEmpty())
                val start = if (parts[1].isEmpty()) null else FieldTime(parts[1].toLong(), parts[2].toLong())
                val ended = parts[3] == "1"
                if (ended) require(start == null)
                val marks = if (parts[4].isEmpty()) emptyList() else parts[4].split(',').map { encoded ->
                    val id = encoded.substringBefore('=')
                    core.decision(id)
                    val elapsed = encoded.substringAfter('=').toLong()
                    require(elapsed in 0..core.durationMs)
                    FieldMark(id, elapsed)
                }
                require(marks.size <= 100 && marks.dropLast(1).none { core.decision(it.id).endsRound })
                require(ended == (marks.lastOrNull()?.let { core.decision(it.id).endsRound } == true))
                FieldRound(FieldClock(parts[0].toLong(), start), marks, ended)
            }
            require(rounds.size in 1..core.limit && rounds.dropLast(1).all { it.ended })
            val match = FieldMatch(preset, first, second, core.durationMs, core.limit, rounds)
            require(match.encode() == value)
            return match
        }

        private fun escape(value: String) = URLEncoder.encode(value, "UTF-8")
    }
}
