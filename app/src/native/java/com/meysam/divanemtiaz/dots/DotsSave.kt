package com.meysam.divanemtiaz.dots

import android.content.Context
import java.util.UUID

internal enum class DotsMode(val title: String) {
    SOLO("بازی با ربات"), LOCAL("دو نفر روی یک گوشی"), SERIES("مسابقهٔ چنددوری"), LAN("دو گوشی"), PHYSICAL("بازی فیزیکی")
}

internal class DotsSave(context: Context, private val mode: DotsMode) {
    private val prefs = context.getSharedPreferences("divan_dots_v1", Context.MODE_PRIVATE)
    private val key = mode.name
    private var original = prefs.getString(key, null)
    val hasSave get() = original != null

    data class Local(val level: DotsLevel, val series: DotsSeries)
    data class Room(val id: String, val match: DotsMatch)

    fun local(): Local? = original?.let { raw ->
        runCatching { Local(DotsLevel.valueOf(raw.substringBefore('/')), DotsSeries.decode(raw.substringAfter('/'))) }.getOrNull()
    }

    fun room(): Room? = original?.let { raw ->
        runCatching {
            val id = raw.substringBefore('/')
            require(UUID.fromString(id).toString() == id)
            Room(id, DotsMatch.decode(raw.substringAfter('/')))
        }.getOrNull()
    }

    fun newRoom(size: Int) = Room(UUID.randomUUID().toString(), DotsMatch.new(size)).also { save(it, false) }

    fun save(local: Local, record: Boolean = false) = write("${local.level.name}/${local.series.encode()}",
        if (record) local.series.result else null)

    fun save(room: Room, record: Boolean) = write("${room.id}/${room.match.encode()}", if (record) room.match.result else null)

    fun recordPhysical(result: Int) {
        require(mode == DotsMode.PHYSICAL && result in 0..2)
        write(null, result)
    }

    fun total(result: Int) = prefs.getLong("${key}_$result", 0L)

    private fun write(raw: String?, result: Int?) = synchronized(writeLock) {
        check(prefs.getString(key, null) == original)
        val editor = prefs.edit()
        if (raw != null) editor.putString(key, raw)
        if (result != null) editor.putLong("${key}_$result", total(result) + 1)
        check(editor.commit())
        original = raw
    }

    private companion object { val writeLock = Any() }
}
