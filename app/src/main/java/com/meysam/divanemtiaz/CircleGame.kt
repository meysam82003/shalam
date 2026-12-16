package com.meysam.divanemtiaz

import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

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

class CircleRound(val players: List<String>, val friends: Boolean, val scoring: Boolean, private val random: Random = Random.Default,
    val theme:CircleTheme=CircleTheme.ORIGINAL,val seconds:Int=0,
    private val questions:List<String> = emptyList(),private val challenges:List<String> = emptyList()) {
    init {
        require(seconds in 0..180 && players.all { it.length<=32 })
        for(list in listOf(questions,challenges)) require(list.size<=100 && list.all { it.isNotBlank() && it.length<=180 })
    }
    var remaining=seconds*1000L
        private set
    fun keepTime(ms:Long) { remaining=ms.coerceIn(0L,seconds*1000L) }
    fun another()=players.indices.filter { it!=turn }.random(random)
    private val previous=arrayOfNulls<String>(2)
    private fun pool(i:Int)=(theme.pool(i==1,friends)+(if(i==1) challenges else questions)).distinct()
    init { require(players.size in 2..16 && players.all { it.isNotBlank() } && players.distinct().size == players.size) }
    private val decks = listOf(mutableListOf<String>(), mutableListOf<String>())
    private val scores = IntArray(players.size)
    val ranking get() = players.indices.sortedByDescending { scores[it] }.map { players[it] to scores[it] }
    var turn = 0
        private set
    var isDare=false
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
        val index=if(dare) 1 else 0
        val deck=decks[index]
        if(deck.isEmpty()) {
            deck.addAll(pool(index).shuffled(random))
            if(deck.size>1 && deck.last()==previous[index]) deck.add(0,deck.removeAt(deck.lastIndex))
        }
        isDare=dare
        card=deck.removeAt(deck.lastIndex)
        previous[index]=card
        remaining=seconds*1000L
    }
    fun resolve(done: Boolean) {
        require(card != null)
        if (done && scoring) scores[turn]++
        turn = (turn + 1) % players.size
        turns++
        card = null
    }

    fun encode()=JSONObject().put("schema",1).put("players",JSONArray(players))
        .put("friends",friends).put("points",scoring).put("theme",theme.name).put("seconds",seconds)
        .put("questions",JSONArray(questions)).put("challenges",JSONArray(challenges))
        .put("isDare",isDare).put("remaining",remaining).put("turn",turn).put("count",turns).put("card",card?:"")
        .put("last",JSONArray(previous.map { it?:"" })).put("scores",JSONArray(scores.toList()))
        .put("decks",JSONArray(decks.map { JSONArray(it) })).toString()
    companion object {
        fun decode(text:String):CircleRound {
            require(text.length<=200000)
            val obj=JSONObject(text)
            require(obj.getInt("schema")==1)
            fun strings(a:JSONArray):List<String> {
                require(a.length()<=150)
                return List(a.length()) { a.get(it) as String }
            }
            val g=CircleRound(strings(obj.getJSONArray("players")),obj.getBoolean("friends"),obj.getBoolean("points"),
                theme=CircleTheme.valueOf(obj.getString("theme")),seconds=obj.getInt("seconds"),
                questions=strings(obj.getJSONArray("questions")),challenges=strings(obj.getJSONArray("challenges")))
            g.select(obj.getInt("turn"))
            g.turns=obj.getInt("count").also { require(it>=0) }
            g.keepTime(obj.getLong("remaining"))
            for(i in g.scores.indices) g.scores[i]=obj.getJSONArray("scores").getInt(i).also { require(it in 0..g.turns) }
            for(i in 0..1) {
                val known=g.pool(i).toSet()
                val cards=strings(obj.getJSONArray("decks").getJSONArray(i))
                require(cards.distinct().size==cards.size && cards.all { it in known })
                g.decks[i].addAll(cards)
                g.previous[i]=obj.getJSONArray("last").getString(i).takeIf { it.isNotEmpty() }?.also { require(it in known && it !in cards) }
            }
            g.card=obj.getString("card").takeIf { it.isNotEmpty() }?.also { require(it in g.previous) }
            g.isDare=obj.optBoolean("isDare",g.card!=null && g.card==g.previous[1])
            if(g.card!=null) require(g.card==g.previous[if(g.isDare) 1 else 0])
            return g
        }
    }
}
