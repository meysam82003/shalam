package com.meysam.divanemtiaz.offlinepuzzles

import kotlin.random.Random

internal enum class GuessTheme(val title: String) { NATURE("طبیعت"), HOME("خانه و ابزار"), FOOD("خوراکی") }
internal data class GuessWord(val value: String, val hint: String)

internal object GuessWords {
    val packs = mapOf(
        GuessTheme.NATURE to listOf(
            GuessWord("پروانه", "بال‌های رنگی دارد"), GuessWord("باران", "از ابر به زمین می‌ریزد"),
            GuessWord("جنگل", "درختان زیادی در آن روییده‌اند"), GuessWord("رودخانه", "آب در بسترش جریان دارد"),
            GuessWord("چشمه", "آب از زمین بیرون می‌آید"), GuessWord("کوهستان", "جایی با چند قله و دره"),
            GuessWord("زنبور", "برخی گونه‌هایش عسل تولید می‌کنند"), GuessWord("سنجاب", "گردو و دانه جمع می‌کند"),
            GuessWord("آفتابگردان", "گل درشت با گلبرگ زرد"), GuessWord("رنگین‌کمان", "نور و قطره‌های آب آن را می‌سازند"),
            GuessWord("ستاره", "در آسمان شب می‌درخشد"), GuessWord("برف", "بلورهای سفید و سرد")
        ),
        GuessTheme.HOME to listOf(
            GuessWord("پنجره", "نور از آن به اتاق می‌تابد"), GuessWord("چراغ", "اتاق را روشن می‌کند"),
            GuessWord("گلدان", "ظرف نگهداری گل"), GuessWord("فنجان", "برای نوشیدن چای هم به کار می‌رود"),
            GuessWord("دفتر", "چندین برگ برای نوشتن دارد"), GuessWord("مداد", "نوشته‌اش با پاک‌کن پاک می‌شود"),
            GuessWord("ترازو", "وزن را اندازه می‌گیرد"), GuessWord("صندلی", "روی آن می‌نشینیم"),
            GuessWord("قابلمه", "در آشپزخانه برای پخت به کار می‌رود"), GuessWord("پرده", "روی پنجره آویزان می‌شود"),
            GuessWord("قاشق", "برای خوردن سوپ مناسب است"), GuessWord("کتابخانه", "جای مرتب‌کردن و نگهداری کتاب‌ها")
        ),
        GuessTheme.FOOD to listOf(
            GuessWord("انار", "میوه‌ای با دانه‌های آبدار"), GuessWord("نارگیل", "پوستهٔ سخت و بخش سفید دارد"),
            GuessWord("بادام", "از خشکبارهای رایج"), GuessWord("کلوچه", "شیرینی گردی که با آرد پخته می‌شود"),
            GuessWord("آش", "خوراک غلیظ که گاهی رشته دارد"), GuessWord("عسل", "شیرینی طبیعی تولیدشده توسط زنبور"),
            GuessWord("خیار", "در سالاد شیرازی به کار می‌رود"), GuessWord("ماست", "فراوردهٔ لبنی که با قاشق می‌خوریم"),
            GuessWord("گلپر", "ادویه‌ای که گاهی روی انار می‌ریزند"), GuessWord("هندوانه", "میوه‌ای بزرگ با گوشت اغلب قرمز"),
            GuessWord("کنجد", "دانه‌ای که روی بعضی نان‌ها می‌ریزند"), GuessWord("پنیر", "یکی از خوراک‌های رایج صبحانه")
        )
    )

    fun pick(theme: GuessTheme, exclude: String?, random: Random = Random.Default): GuessWord =
        packs.getValue(theme).filterNot { PuzzleInput.word(it.value) == exclude }.random(random)

    fun hint(theme: GuessTheme, secret: String): String? =
        packs.getValue(theme).firstOrNull { PuzzleInput.word(it.value) == secret }?.hint
}

internal enum class GuessResult { WIN, LOSS }

internal class LetterGuess private constructor(
    internal val secret: String, val attempts: Int, val hints: Int, val appliedHints: Int, val guessed: Set<Char>
) {
    val remaining get() = attempts - guessed.count { it !in secret }
    val slots get() = secret.map { letter -> letter.takeIf { it in guessed } }
    val result: GuessResult? get() = when {
        slots.all { it != null } -> GuessResult.WIN
        remaining <= 0 -> GuessResult.LOSS
        else -> null
    }
    val canHint get() = result == null && appliedHints < hints

    fun pick(raw: Char): LetterGuess {
        val letter = PuzzleInput.word(raw.toString()).singleOrNull() ?: error("Invalid letter")
        require(result == null && letter in PuzzleInput.letters && letter !in guessed)
        return LetterGuess(secret, attempts, hints, appliedHints, guessed + letter)
    }

    fun hint(): LetterGuess {
        require(canHint)
        val letter = secret.first { it !in guessed }
        return LetterGuess(secret, attempts, hints, appliedHints + 1, guessed + letter)
    }

    fun encode(): String = "guess-v1|$secret|$attempts|$hints|$appliedHints|${guessed.joinToString("")}"

    companion object {
        fun new(raw: String, attempts: Int, hints: Int): LetterGuess {
            require(raw.length <= 48)
            val secret = PuzzleInput.word(raw)
            require(secret.length in 2..16 && secret.all { it in PuzzleInput.letters })
            require(attempts in 4..8 && hints in 0..2)
            return LetterGuess(secret, attempts, hints, 0, emptySet())
        }

        fun decode(raw: String): LetterGuess {
            require(raw.length <= 85)
            val fields = raw.split('|', limit = 6)
            require(fields.size == 6 && fields[0] == "guess-v1")
            val base = new(fields[1], fields[2].toInt(), fields[3].toInt())
            val used = fields[4].toInt()
            val guessed = fields[5].toSet()
            require(guessed.all { it in PuzzleInput.letters } && used in 0..base.hints && used <= guessed.count { it in base.secret })
            val run = LetterGuess(base.secret, base.attempts, base.hints, used, guessed)
            require(run.remaining >= 0 && run.encode() == raw)
            return run
        }
    }
}
