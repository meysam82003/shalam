package com.meysam.divanemtiaz.hearts

import android.content.Context

internal class HeartsSave(context: Context, private val key: String) {
    private val prefs = context.getSharedPreferences("divan_card_pack_b_hearts_v1", Context.MODE_PRIVATE)
    private var loaded = prefs.getString(key, null)
    val exists get() = loaded != null

    fun read(): HeartsTable? = loaded?.let { runCatching { HeartsTable.decode(it) }.getOrNull() }
    fun results(): List<HeartsResult> = prefs.getString("history_$key", "").orEmpty().lineSequence().filter(String::isNotEmpty)
        .take(16).mapNotNull { runCatching { HeartsResult.decode(it) }.getOrNull() }.toList()

    fun write(next: HeartsTable) = synchronized(lock) {
        check(prefs.getString(key, null) == loaded)
        val raw = next.encode()
        val edit = prefs.edit().putString(key, raw)
        next.result()?.let { event -> putResult(edit, event) }
        check(edit.commit())
        loaded = raw
    }

    fun record(event: HeartsResult) = synchronized(lock) {
        val edit = prefs.edit()
        putResult(edit, event)
        check(edit.commit())
    }

    private fun putResult(edit: android.content.SharedPreferences.Editor, event: HeartsResult) {
        val past = results()
        val next = past.recordHeartsOnce(event)
        if (next !== past) edit.putString("history_$key", next.joinToString("\n") { it.encode() })
    }

    private companion object { val lock = Any() }
}
