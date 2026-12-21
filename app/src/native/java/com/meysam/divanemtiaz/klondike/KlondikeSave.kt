package com.meysam.divanemtiaz.klondike

import android.content.Context

internal class KlondikeSave(context: Context, private val preset: KlondikeDraw) {
    private val prefs = context.getSharedPreferences("divan_card_pack_b_klondike_v1", Context.MODE_PRIVATE)
    private val key = "session_${preset.name}"
    private val historyKey = "history_${preset.name}"
    private val bestKey = "record_${preset.name}"
    private var loaded = prefs.getString(key, null)
    val exists get() = loaded != null

    fun read() = loaded?.let { runCatching { KlondikeMatch.decode(it) }.getOrNull()?.takeIf { match -> match.game.preset == preset } }
    fun best() = prefs.getString(bestKey, null)?.let { runCatching { KlondikeResult.decode(it) }.getOrNull() }
    fun history() = prefs.getString(historyKey, "").orEmpty().lineSequence().filter(String::isNotEmpty).take(16)
        .mapNotNull { runCatching { KlondikeResult.decode(it) }.getOrNull() }.toList()

    fun write(match: KlondikeMatch) = synchronized(lock) {
        require(match.game.preset == preset)
        check(prefs.getString(key, null) == loaded)
        val raw = match.encode()
        val editor = prefs.edit().putString(key, raw)
        match.result()?.let {
            val before = history()
            val after = before.addOnce(it)
            if (after !== before) editor.putString(historyKey, after.joinToString("\n", transform = KlondikeResult::encode))
            val current = best()
            val fastest = checkNotNull(listOfNotNull(it, current).best(preset))
            if (fastest != current) editor.putString(bestKey, fastest.encode())
        }
        check(editor.commit())
        loaded = raw
    }

    private companion object { val lock = Any() }
}
