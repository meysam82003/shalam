package com.meysam.divanemtiaz.offlinepuzzles

import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.meysam.divanemtiaz.*

internal const val LETTER_GUESS_TITLE = "حدس حرف‌به‌حرف"

internal class LetterGuessSetup(host: MainActivity) : PlayScreen(host) {
    private var theme = GuessTheme.NATURE
    private var attempts = 6
    private var help = true

    override fun build(): View = scaffold(LETTER_GUESS_TITLE, "حروف واژهٔ پنهان را پیدا کنید") {
        addView(kit.section("موضوع تمرین"))
        addView(kit.grid(3, GuessTheme.values().map { choice ->
            kit.button(choice.title, if (theme == choice) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                theme = choice
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.section("تلاش ناموفق مجاز"))
        addView(kit.grid(3, listOf(4, 6, 8).map { count ->
            kit.button(kit.n("$count تلاش"), if (attempts == count) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                attempts = count
                host.refresh()
            }
        }), kit.spaced())
        addView(kit.button(if (help) "راهنمای اختیاری فعال" else "راهنمای اختیاری خاموش", ButtonKind.SECONDARY) {
            help = !help
            host.refresh()
        }, kit.spaced())
        for (custom in listOf(false, true)) {
            val save = GuessSave(host, custom)
            val saved = save.current()
            val label = if (custom) "دو نفر • واژهٔ محرمانهٔ نفر اول" else "تمرین از بانک واژه"
            if (saved != null && saved.match.result == null) addView(kit.button("ادامه • $label", ButtonKind.SUCCESS) {
                host.push(LetterGuessScreen(host, save, saved))
            }, kit.spaced())
            addView(kit.button(label) {
                val start = {
                    if (custom) host.push(GuessSecretScreen(host, save, attempts, if (help) 1 else 0))
                    else {
                        val word = GuessWords.pick(theme, saved?.match?.secret)
                        val game = GuessSave.Session(theme, LetterGuess.new(word.value, attempts, if (help) 2 else 0))
                        if (runCatching { save.write(game) }.isSuccess) host.push(LetterGuessScreen(host, save, game))
                        else kit.toast("بازی تازه ذخیره نشد.")
                    }
                }
                if (save.hasSave && saved?.match?.result == null) kit.confirm("بازی تازه", "ذخیرهٔ واژهٔ قبلی جایگزین شود؟", onConfirm = start)
                else start()
            }, kit.spaced())
            addView(kit.text(kit.n("واژه‌های پیدا‌شده ${save.total(GuessResult.WIN)} • تلاش‌های پایان‌یافته ${save.total(GuessResult.LOSS)}"),
                TextStyle.CAPTION, Royal.muted), kit.spaced())
        }
    }
}

private class GuessSecretScreen(host: MainActivity, private val save: GuessSave, private val attempts: Int, private val hints: Int) : PlayScreen(host) {
    private var securedHere = false
    override fun onShow() {
        if (host.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0) {
            host.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            securedHere = true
        }
    }

    override fun onHide() {
        if (securedHere) host.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        securedHere = false
    }

    override fun onActivityPause() = Unit

    override fun build(): View = scaffold("انتخاب واژهٔ محرمانه", "گوشی در اختیار نفر اول باشد") {
        val secret = kit.field("واژهٔ فارسی ۲ تا ۱۶ حرفی").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            isSaveEnabled = false
        }
        addView(secret, kit.spaced())
        addView(kit.button("ثبت واژه و تحویل گوشی") {
            val word = runCatching { LetterGuess.new(secret.text.toString(), attempts, hints) }.getOrNull()
            if (word == null) kit.toast("واژه باید ۲ تا ۱۶ حرف فارسی داشته باشد.")
            else {
                val session = GuessSave.Session(null, word)
                if (runCatching { save.write(session) }.isFailure) kit.toast("واژه ذخیره نشد.")
                else {
                    secret.text.clear()
                    host.pop()
                    host.push(LetterGuessScreen(host, save, session, requireHandoff = true))
                }
            }
        })
    }
}

private class LetterGuessScreen(host: MainActivity, private val save: GuessSave, private var session: GuessSave.Session,
                                requireHandoff: Boolean = false) : PlayScreen(host) {
    private var handing = requireHandoff
    private var showClue = false

    private fun update(next: LetterGuess) {
        val record = session.copy(match = next)
        if (runCatching { save.write(record, next.result) }.isFailure) kit.toast("حرکت ذخیره نشد.")
        else { session = record; host.refresh() }
    }

    override fun build(): View = scaffold(LETTER_GUESS_TITLE, session.theme?.title ?: "واژهٔ محرمانهٔ دونفره") {
        if (handing) {
            addView(kit.text("گوشی را به نفر دوم بدهید. واژه پنهان است.", TextStyle.BODY_BOLD), kit.spaced())
            addView(kit.button("آماده‌ام • شروع حدس") { handing = false; host.refresh() })
            return@scaffold
        }
        val word = session.match
        val result = word.result
        val mask = if (result == null) word.slots.joinToString("  ") { it?.toString() ?: "□" } else word.secret
        addView(kit.text(mask, TextStyle.HEADING, Royal.goldLight, Gravity.CENTER), kit.spaced())
        if (result != null) {
            addView(kit.text(if (result == GuessResult.WIN) "واژه پیدا شد" else "تلاش‌ها تمام شد", TextStyle.BODY_BOLD), kit.spaced())
            addView(kit.button("بازگشت به حدس حرف‌به‌حرف") { host.pop() })
            return@scaffold
        }
        addView(kit.text(kit.n("${word.remaining} تلاش ناموفق باقی مانده"), TextStyle.LABEL_BOLD), kit.spaced())
        addView(kit.grid(7, PuzzleInput.letters.map { letter ->
            kit.button(letter.toString(), if (letter in word.guessed) ButtonKind.SECONDARY else ButtonKind.PRIMARY, height = 40) {
                if (session.match === word && letter !in word.guessed) update(word.pick(letter))
            }.apply { isEnabled = letter !in word.guessed; if (!isEnabled) alpha = .5f }
        }), kit.spaced())
        if (word.hints > 0) {
            val clue = session.theme?.let { GuessWords.hint(it, word.secret) }
            if (clue != null && !showClue) addView(kit.button("نمایش راهنمای واژه", ButtonKind.SECONDARY) {
                showClue = true
                host.refresh()
            }, kit.spaced())
            if (clue != null && showClue) addView(kit.text(clue), kit.spaced())
            if (word.canHint) addView(kit.button(kit.n("آشکار کردن یک حرف • ${word.hints - word.appliedHints} باقی‌مانده"), ButtonKind.SECONDARY) {
                if (session.match === word) update(word.hint())
            })
        }
    }
}

private class GuessSave(context: Context, custom: Boolean) {
    private val prefs = context.getSharedPreferences("divan_letter_guess_v1", Context.MODE_PRIVATE)
    private val key = if (custom) "custom" else "practice"
    private var loaded = prefs.getString(key, null)
    val hasSave get() = loaded != null

    data class Session(val theme: GuessTheme?, val match: LetterGuess)

    fun current(): Session? = loaded?.let { raw ->
        runCatching { Session(raw.substringBefore('/').takeIf(String::isNotEmpty)?.let(GuessTheme::valueOf),
            LetterGuess.decode(raw.substringAfter('/'))) }.getOrNull()
    }

    fun total(result: GuessResult): Long = prefs.getLong("${key}_${result.name}", 0L)

    fun write(session: Session, result: GuessResult? = null) = synchronized(lock) {
        check(prefs.getString(key, null) == loaded)
        val raw = "${session.theme?.name.orEmpty()}/${session.match.encode()}"
        val editor = prefs.edit().putString(key, raw)
        if (result != null) editor.putLong("${key}_${result.name}", total(result) + 1)
        check(editor.commit())
        loaded = raw
    }

    private companion object { val lock = Any() }
}
