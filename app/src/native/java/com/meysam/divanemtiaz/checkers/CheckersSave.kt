package com.meysam.divanemtiaz.checkers

import android.content.Context
import java.util.UUID

internal class CheckersSave(context: Context, private val mode: CheckersMode) {
    private val prefs = context.getSharedPreferences("divan_checkers_v1", Context.MODE_PRIVATE)
    private val key = mode.name
    private var loaded = prefs.getString(key, null)
    val hasSave get() = loaded != null

    data class Local(val level: CheckersLevel, val series: CheckersSeries)
    data class Room(val id: String, val match: CheckersMatch)

    fun local(): Local? = loaded?.let { raw ->
        runCatching {
            val level = CheckersLevel.valueOf(raw.substringBefore('|'))
            val series = CheckersSeries.decode(raw.substringAfter('|'))
            require(mode == CheckersMode.SERIES || series.target == 1)
            Local(level, series)
        }.getOrNull()
    }

    fun room(): Room? = loaded?.let { raw ->
        runCatching {
            val id = raw.substringBefore('|')
            require(UUID.fromString(id).toString() == id)
            Room(id, CheckersMatch.restore(raw.substringAfter('|')))
        }.getOrNull()
    }

    fun startRoom(): Room = Room(UUID.randomUUID().toString(), CheckersMatch.new()).also { save(it) }

    fun save(room: Room, finished: Boolean = false) =
        write("${room.id}|${room.match.snapshot()}", if (finished) room.match.position.result?.winner else null)

    fun save(local: Local, finished: Boolean = false) =
        write("${local.level.name}|${local.series.encode()}", if (finished) local.series.rounds.last() else null)

    fun recordPhysical(winner: Int) {
        require(mode == CheckersMode.PHYSICAL && winner in 0..2)
        write(null, winner)
    }

    fun total(winner: Int) = prefs.getLong("${key}_$winner", 0L)

    private fun write(raw: String?, winner: Int?) {
        val editor = prefs.edit()
        check(prefs.getString(key, null) == loaded) { "Checkers save was replaced" }
        if (raw != null) editor.putString(key, raw)
        if (winner != null) editor.putLong("${key}_$winner", total(winner) + 1L)
        check(editor.commit()) { "Could not save checkers game" }
        loaded = raw
    }
}
