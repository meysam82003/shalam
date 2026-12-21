package com.meysam.divanemtiaz.holdem

import android.content.Context
import android.content.SharedPreferences

internal class PokerSave(context: Context, private val key: String) {
    private val prefs = context.getSharedPreferences("divan_card_pack_b_holdem_v1", Context.MODE_PRIVATE)
    private var loaded = prefs.getString(key, null)
    val exists get() = loaded != null

    fun read() = loaded?.let { runCatching { PokerMatch.decode(it) }.getOrNull() }
    fun history() = prefs.getString("history_$key", "").orEmpty().lineSequence().filter(String::isNotEmpty).take(16)
        .mapNotNull { runCatching { PokerResult.decode(it) }.getOrNull() }.toList()

    fun write(table: PokerMatch) = synchronized(lock) {
        check(prefs.getString(key, null) == loaded)
        val raw = table.encode()
        val editor = prefs.edit().putString(key, raw)
        table.result()?.let { put(editor, it) }
        check(editor.commit())
        loaded = raw
    }

    fun record(event: PokerResult) = synchronized(lock) {
        val editor = prefs.edit()
        put(editor, event)
        check(editor.commit())
    }

    private fun put(editor: SharedPreferences.Editor, event: PokerResult) {
        val before = history()
        val after = before.addPokerOnce(event)
        if (after !== before) editor.putString("history_$key", after.joinToString("\n", transform = PokerResult::encode))
    }

    private companion object { val lock = Any() }
}
