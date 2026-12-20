package com.meysam.divanemtiaz.memory

import android.content.Context
import android.os.SystemClock
import kotlin.math.abs

internal enum class MemoryMode(val title: String) {
    PRACTICE("تمرین آزاد"), COMPETITIVE("رقابت زمان‌دار تک‌نفره"), BOT("بازی با ربات"), GROUP("چندنفره روی یک گوشی")
}

internal data class MemorySession(val match: MemoryMatch, val theme: MemoryTheme, val level: MemoryLevel,
                                 val startedTicks: Long, val startedEpoch: Long, val finalTime: Long? = null) {
    fun elapsed(): Long {
        finalTime?.let { return it }
        val elapsed = SystemClock.elapsedRealtime() - startedTicks
        val wall = System.currentTimeMillis() - startedEpoch
        return (if (elapsed >= 0 && abs(elapsed - wall) < 120_000L) elapsed else wall).coerceIn(0L, 604_800_000L)
    }

    fun update(next: MemoryMatch) = copy(match = next, finalTime = if (next.finished) elapsed() else null)
    fun record() = MemoryResult(elapsed(), match.moves)

    companion object {
        fun new(match: MemoryMatch, theme: MemoryTheme, level: MemoryLevel) =
            MemorySession(match, theme, level, SystemClock.elapsedRealtime(), System.currentTimeMillis())
    }
}

internal class MemorySave(context: Context, private val mode: MemoryMode) {
    private val prefs = context.getSharedPreferences("divan_memory_v1", Context.MODE_PRIVATE)
    private val key = mode.name
    private var loaded = prefs.getString(key, null)
    val hasSave get() = loaded != null

    fun current(): MemorySession? = loaded?.let { raw ->
        runCatching {
            val fields = raw.split('/', limit = 6)
            require(fields.size == 6)
            val match = MemoryMatch.decode(fields[5])
            val time = fields[4].takeIf(String::isNotEmpty)?.toLong()
            require(time == null || time >= 0)
            require((time != null) == match.finished)
            MemorySession(match, MemoryTheme.valueOf(fields[0]), MemoryLevel.valueOf(fields[1]), fields[2].toLong(), fields[3].toLong(), time)
        }.getOrNull()
    }

    fun best(theme: MemoryTheme, size: Int): MemoryResult? = prefs.getString(bestKey(theme, size), null)?.let { raw ->
        runCatching { MemoryResult(raw.substringBefore('/').toLong(), raw.substringAfter('/').toInt()) }.getOrNull()
    }

    fun write(session: MemorySession, finished: Boolean = false) = synchronized(lock) {
        check(prefs.getString(key, null) == loaded)
        val raw = "${session.theme.name}/${session.level.name}/${session.startedTicks}/${session.startedEpoch}/${session.finalTime ?: ""}/${session.match.encode()}"
        val editor = prefs.edit().putString(key, raw)
        if (finished && mode in listOf(MemoryMode.PRACTICE, MemoryMode.COMPETITIVE)) {
            require(session.match.finished)
            val result = session.record()
            val previous = best(session.theme, session.match.size)
            if (previous == null || result < previous) {
                editor.putString(bestKey(session.theme, session.match.size), "${result.elapsedMs}/${result.moves}")
            }
        }
        check(editor.commit())
        loaded = raw
    }

    private fun bestKey(theme: MemoryTheme, size: Int) = "${key}_${theme.name}_${size}_best"
    private companion object { val lock = Any() }
}
