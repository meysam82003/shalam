package com.meysam.divanemtiaz

import kotlin.random.Random

/** Original prompts. Players can decline any card, without a penalty. */
object CircleCards {
    private val truths = listOf(
        "کدام خاطرهٔ کودکی هنوز تو را می‌خنداند؟", "اگر یک مهارت را یک‌شبه یاد بگیری چه باشد؟",
        "کدام غذای خانگی را با هیچ چیز عوض نمی‌کنی؟", "وقتی کوچک بودی دوست داشتی چه کاره شوی؟",
        "آخرین بار چه کسی باعث شد به خودت افتخار کنی؟", "یک بار که راه را اشتباه رفتی چه شد؟",
        "اگر یک روز نامرئی باشی چه جای دیدنی را انتخاب می‌کنی؟", "بهترین هدیه‌ای که خودت ساخته‌ای چه بود؟",
        "اگر نام یک خیابان را انتخاب کنی چه می‌گذاری؟", "با شنیدن کدام آهنگ یاد سفر می‌افتی؟",
        "عجیب‌ترین ترکیب غذایی که دوست داری چیست؟", "کدام عادت را از یکی از بزرگ‌ترها یاد گرفتی؟"
    )
    private val dares = listOf(
        "بدون حرف زدن نشان بده خمیر نان درست می‌کنی.", "مثل گزارشگر فوتبال یک چای ریختن را تعریف کن.",
        "اسم سه میوه را با لحن گویندهٔ خبر بگو.", "برای یک بالش شعر دو خطی بساز.",
        "با سه کلمهٔ چتر، قطار و زردآلو یک داستان بگو.", "تا ده بشمار و به‌جای عددهای زوج صدای گربه دربیاور.",
        "برای یک قاشق معمولی یک تبلیغ خنده‌دار اجرا کن.", "با دست‌هایت شکل سه حیوان را بساز.",
        "با دهان بسته یک آهنگ آشنا زمزمه کن تا جمع حدس بزند.", "مثل یک ربات دستور پخت نیمرو را بگو.",
        "خودت را از زبان کفش‌هایت معرفی کن.", "با سه حرکت بی‌صدا یک ورزش را نشان بده."
    )
    private val friendsTruth = listOf(
        "بامزه‌ترین بهانه‌ای که برای دیر رسیدن آوردی چه بود؟", "چه کاری را همیشه به شنبه موکول می‌کنی؟",
        "اگر جمع ما یک گروه موسیقی بود، ساز تو چه بود؟", "کدام سوتی‌ات را الان با خنده تعریف می‌کنی؟",
        "اگر قرار بود برای خودت لقب انتخاب کنی چه بود؟", "کدام مد قدیمی را هنوز دوست داری؟"
    )
    private val friendsDare = listOf(
        "برای سفر خیالی گروه یک شعار بساز.", "یک پیام صوتی خیالی از صد سال بعد اجرا کن.",
        "دربارهٔ گم شدن یک جوراب سخنرانی انتخاباتی کن.", "مثل یک منتقد جدی یک لیوان آب را نقد کن.",
        "مثل راهنمای گردشگری همین اتاق را معرفی کن.", "برای یک تاکسی پرنده اسم و آهنگ تبلیغاتی بساز."
    )
    fun pack(dare: Boolean, friends: Boolean) = when {
        dare && friends -> dares + friendsDare
        dare -> dares
        friends -> truths + friendsTruth
        else -> truths
    }
}

class CircleRound(val players: List<String>, val friends: Boolean, val scoring: Boolean, private val random: Random = Random.Default) {
    init { require(players.size in 2..16 && players.all { it.isNotBlank() } && players.distinct().size == players.size) }
    private val decks = listOf(mutableListOf<String>(), mutableListOf<String>())
    private val scores = IntArray(players.size)
    val ranking get() = players.indices.sortedByDescending { scores[it] }.map { players[it] to scores[it] }
    var turn = 0
        private set
    var card: String? = null
        private set
    var turns = 0
        private set
    fun select(index: Int) {
        require(card == null && index in players.indices)
        turn = index
    }
    fun draw(dare: Boolean) {
        require(card == null)
        val deck = decks[if (dare) 1 else 0]
        if (deck.isEmpty()) deck.addAll(CircleCards.pack(dare, friends).shuffled(random))
        card = deck.removeAt(deck.lastIndex)
    }
    fun resolve(done: Boolean) {
        require(card != null)
        if (done && scoring) scores[turn]++
        turn = (turn + 1) % players.size
        turns++
        card = null
    }
}
