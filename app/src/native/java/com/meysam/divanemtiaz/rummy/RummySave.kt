package com.meysam.divanemtiaz.rummy

import android.content.Context

internal class RummySave(context: Context, private val key: String) {
    private val prefs = context.getSharedPreferences("divan_card_pack_b_rummy_v1", Context.MODE_PRIVATE)
    private var loaded = prefs.getString(key, null)
    val exists get() = loaded != null

    fun read(): RummyTable? = loaded?.let { runCatching { RummyTable.decode(it) }.getOrNull() }
    fun results(): List<RummyResult> = prefs.getString("history_$key", "").orEmpty().lineSequence().filter(String::isNotEmpty)
        .take(16).mapNotNull { runCatching { RummyResult.decode(it) }.getOrNull() }.toList()

    fun write(next: RummyTable) = synchronized(lock) {
        check(prefs.getString(key, null) == loaded)
        val raw = next.encode()
        val edit = prefs.edit().putString(key, raw)
        next.result()?.let { put(edit, it) }
        check(edit.commit())
        loaded = raw
    }

    fun record(event: RummyResult) = synchronized(lock) {
        val edit = prefs.edit()
        put(edit, event)
        check(edit.commit())
    }

    private fun put(edit: android.content.SharedPreferences.Editor, event: RummyResult) {
        val before = results()
        val updated = before.recordRummyOnce(event)
        if (updated !== before) edit.putString("history_$key", updated.joinToString("\n") { it.encode() })
    }

    private companion object { val lock = Any() }
}
