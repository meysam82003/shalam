package com.meysam.divanemtiaz.rps

import android.content.Context
import java.util.UUID

internal enum class RpsMode(val title: String) { SOLO("بازی با ربات"), PHONE("دو نفر روی یک گوشی"), HOST("میزبان"), GUEST("مهمان") }

internal class RpsSave(context: Context, private val mode: RpsMode) {
    private val prefs = context.getSharedPreferences("divan_rps_v1", Context.MODE_PRIVATE)
    private val key = mode.name
    private var loaded = prefs.getString(key, null)
    val hasSave get() = loaded != null

    data class Local(val match: RpsMatch, val prepared: RpsGesture?)

    fun local(): Local? = loaded?.let { raw ->
        runCatching {
            val match = RpsMatch.decode(raw.substringBefore('|'))
            val prepared = raw.substringAfter('|').takeIf { it.isNotEmpty() }?.single()?.let(RpsGesture::read)
            if (mode == RpsMode.SOLO && match.result == null) require(prepared != null)
            Local(match, prepared)
        }.getOrNull()
    }

    fun peer(): RpsPeer? = loaded?.let { raw -> runCatching { RpsPeer.decode(raw) }.getOrNull() }

    fun newHost(limit: Int) = RpsPeer.new(UUID.randomUUID().toString(), 1, limit).also { save(it) }

    fun save(local: Local, result: Int? = null) = write("${local.match.encode()}|${local.prepared?.code ?: ""}", result)
    fun save(peer: RpsPeer, result: Int? = null) = write(peer.encode(), result)
    fun total(result: Int) = prefs.getLong("${key}_$result", 0L)

    private fun write(raw: String, result: Int?) = synchronized(writeLock) {
        check(prefs.getString(key, null) == loaded)
        val editor = prefs.edit().putString(key, raw)
        if (result != null) editor.putLong("${key}_$result", total(result) + 1L)
        check(editor.commit())
        loaded = raw
    }

    private companion object { val writeLock = Any() }
}
