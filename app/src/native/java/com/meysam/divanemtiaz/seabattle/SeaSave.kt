package com.meysam.divanemtiaz.seabattle

import android.content.Context
import java.util.UUID

internal enum class SeaMode(val title: String) {
    SOLO("بازی با ربات"), LOCAL("دو نفر روی یک گوشی"), SERIES("مسابقهٔ سه‌دوری"), HOST("میزبان"), GUEST("مهمان"), PHYSICAL("بازی فیزیکی")
}

internal data class SeaSeries(val results: List<Int>, val battle: SeaLocal) {
    val winner: Int?
        get() {
            val red = results.count { it == 1 }
            val blue = results.count { it == 2 }
            return when { red >= 2 -> 1; blue >= 2 -> 2; else -> null }
        }
}

internal class SeaSave(context: Context, private val mode: SeaMode) {
    private val prefs = context.getSharedPreferences("divan_sea_v1", Context.MODE_PRIVATE)
    private val key = mode.name
    private var loaded = prefs.getString(key, null)
    val hasSave get() = loaded != null

    data class Local(val level: SeaLevel, val series: SeaSeries)
    data class Room(val id: String, val peer: SeaPeer)

    fun local(): Local? = loaded?.let { raw ->
        runCatching {
            val fields = raw.split('/', limit = 3)
            require(fields.size == 3 && fields[1].length <= 3 && fields[1].all { it in '1'..'2' })
            Local(SeaLevel.valueOf(fields[0]), SeaSeries(fields[1].map(Char::digitToInt), SeaLocal.decode(fields[2])))
        }.getOrNull()
    }

    fun room(): Room? = loaded?.let { raw ->
        runCatching {
            val id = raw.substringBefore('/')
            require(UUID.fromString(id).toString() == id)
            Room(id, SeaPeer.decode(raw.substringAfter('/')))
        }.getOrNull()
    }

    fun newRoom(): Room = Room(UUID.randomUUID().toString(), SeaPeer.new(1)).also { save(it) }

    fun save(room: Room, winner: Int? = null) = write("${room.id}/${room.peer.encode()}", winner)
    fun save(local: Local, winner: Int? = null) = write("${local.level.name}/${local.series.results.joinToString("")}/${local.series.battle.encode()}", winner)
    fun recordPhysical(side: Int) = write(null, side)
    fun total(side: Int): Long = prefs.getLong("${key}_$side", 0L)

    private fun write(raw: String?, winner: Int?) = synchronized(writeLock) {
        check(prefs.getString(key, null) == loaded)
        val editor = prefs.edit()
        if (raw != null) editor.putString(key, raw)
        if (winner != null) editor.putLong("${key}_$winner", total(winner) + 1)
        check(editor.commit())
        loaded = raw
    }

    private companion object { val writeLock = Any() }
}
