package com.meysam.divanemtiaz.offlinepuzzles

import kotlin.random.Random

internal enum class PicturePack(val title: String) { SKY("تصویرهای آسمان"), EMOJI("معمای ایموجی") }
internal data class PictureClue(val caption: String, val answer: String, val aliases: List<String>, val emoji: String? = null) {
    private val normalized = (listOf(answer) + aliases).map(PuzzleInput::word).toSet()
    fun accepts(input: String) = input.length <= 64 && PuzzleInput.word(input) in normalized
}

internal object PictureClues {
    private val packs = mapOf(
        PicturePack.SKY to listOf(
            PictureClue("دایره‌ای روشن با پرتوهای بلند", "خورشید", listOf("آفتاب")),
            PictureClue("چند تودهٔ گرد که در هم فرو رفته‌اند", "ابر", listOf("تودهٔ ابر")),
            PictureClue("شکل روشن خمیده در پس‌زمینهٔ تاریک", "ماه", listOf("هلال", "هلال ماه")),
            PictureClue("نشان درخشان با دنباله‌ای در یک جهت", "ستارهٔ دنباله‌دار", listOf("ستاره دنباله دار", "دنباله‌دار")),
            PictureClue("گوی آسمانی با حلقه‌ای در دورش", "زحل", listOf("کیوان", "سیارهٔ حلقه‌دار")),
            PictureClue("سه کمان رنگی روی یکدیگر", "رنگین‌کمان", listOf("قوس قزح", "رنگین کمان")),
            PictureClue("جسمی با دو صفحه در دو سویش", "ماهواره", listOf("قمر مصنوعی")),
            PictureClue("لوزی با دنبالهٔ باریک", "بادبادک", listOf("کایت")),
            PictureClue("گوی گرد با دو نوار موازی", "سیاره", listOf("سیارهٔ راه‌راه", "سیاره راه راه")),
            PictureClue("چند نقطهٔ درخشان که با خط به هم وصل‌اند", "صورت فلکی", listOf("پیکر آسمانی", "صور فلکی"))
        ),
        PicturePack.EMOJI to listOf(
            PictureClue("دانه‌های سرخ و یک تکه شیرینی", "کیک توت‌فرنگی", listOf("کیک توت فرنگی", "کیک با توت فرنگی"), "🍓 🍰"),
            PictureClue("میوهٔ زرد ترش و لیوان نوشیدنی", "لیموناد", listOf("شربت لیمو", "آب لیمو شیرین"), "🍋 🥤"),
            PictureClue("فنجان نوشیدنی گرم و یک لیوان سفید", "قهوه با شیر", listOf("شیرقهوه", "کافه لاته", "لاته"), "☕ 🥛"),
            PictureClue("سه سبزی در کنار هم", "سالاد", listOf("سالاد سبزیجات"), "🥬 🥕 🥒"),
            PictureClue("وسیلهٔ نقلیه و مسیر فلزی", "قطار", listOf("ترن", "راه آهن"), "🚂 🛤️"),
            PictureClue("حشرهٔ زرد و سیاه کنار گل", "زنبور", listOf("زنبور عسل"), "🐝 🌼"),
            PictureClue("جانوری در کنار درخت با دم پرپشت", "سنجاب", listOf("سنجاب درختی"), "🌳 🐿️"),
            PictureClue("آب شور و جانوری باله‌دار", "ماهی", listOf("ماهی دریایی"), "🌊 🐟"),
            PictureClue("حیوان چهارپا با یال کنار یک هویج", "اسب", listOf("اسب اهلی"), "🐴 🥕"),
            PictureClue("هوای بارانی و پوشیدنی مخصوص پا", "چکمه", listOf("چکمهٔ بارانی", "چکمه بارانی", "بوت بارانی"), "🌧️ 👢")
        )
    )
    fun get(pack: PicturePack): List<PictureClue> = packs.getValue(pack)
}

internal enum class PictureMark(val code: Char, val points: Int) {
    QUICK('b', 12), CORRECT('c', 10), WRONG('w', 0), SKIP('s', 0), TIMEOUT('t', 0)
}

internal class PictureRun private constructor(
    val pack: PicturePack, val teams: Int, val seconds: Int, private val order: List<Int>,
    val marks: List<PictureMark>, val started: PuzzleTime?
) {
    val finished get() = marks.size == order.size
    val limit get() = order.size
    val team get() = marks.size % teams
    val index get() = order.getOrNull(marks.size)
    val clue get() = index?.let { PictureClues.get(pack)[it] }
    val last get() = if (marks.isEmpty()) null else PictureClues.get(pack)[order[marks.lastIndex]]
    fun score(seat: Int): Int = marks.withIndex().sumOf { (index, mark) -> if (index % teams == seat) mark.points else 0 }
    fun winners(): List<Int> = if (!finished) emptyList() else (0 until teams).let { seats -> seats.filter { score(it) == seats.maxOf(::score) } }
    fun remaining(now: PuzzleTime) = (seconds * 1_000L - (started?.elapsed(now) ?: 0L)).coerceAtLeast(0L)

    fun ready(now: PuzzleTime): PictureRun {
        require(!finished && started == null)
        return PictureRun(pack, teams, seconds, order, marks, now)
    }

    fun guess(raw: String?, now: PuzzleTime): PictureRun {
        require(!finished && started != null)
        val mark = if (remaining(now) <= 0L) PictureMark.TIMEOUT
        else if (raw == null) PictureMark.SKIP
        else if (!checkNotNull(clue).accepts(raw)) PictureMark.WRONG
        else if (remaining(now) * 2 >= seconds * 1_000L) PictureMark.QUICK else PictureMark.CORRECT
        return PictureRun(pack, teams, seconds, order, marks + mark, null)
    }

    fun encode(): String {
        val time = started?.let { "${it.ticks}:${it.epoch}" }.orEmpty()
        return "picture-v1|${pack.name}|$teams|$seconds|${order.joinToString(",")}|${marks.joinToString("") { it.code.toString() }}|$time"
    }

    companion object {
        fun new(pack: PicturePack, teams: Int, seconds: Int, random: Random = Random.Default): PictureRun {
            require(teams in 1..4 && seconds in 10..120)
            val count = if (teams == 1) 6 else teams * 2
            val order = PictureClues.get(pack).indices.shuffled(random).take(count)
            return PictureRun(pack, teams, seconds, order, emptyList(), null)
        }

        fun decode(raw: String): PictureRun {
            require(raw.length <= 130)
            val fields = raw.split('|', limit = 7)
            require(fields.size == 7 && fields[0] == "picture-v1")
            val pack = PicturePack.valueOf(fields[1])
            val teams = fields[2].toInt()
            val seconds = fields[3].toInt()
            require(teams in 1..4 && seconds in 10..120)
            val order = fields[4].split(',').map(String::toInt)
            require(order.size == (if (teams == 1) 6 else teams * 2) && order.size == order.toSet().size && order.all { it in PictureClues.get(pack).indices })
            val marks = fields[5].map { code -> PictureMark.values().firstOrNull { it.code == code } ?: error("Invalid picture result") }
            require(marks.size <= order.size)
            val time = fields[6].takeIf(String::isNotEmpty)?.let { field ->
                val parts = field.split(':')
                require(parts.size == 2 && marks.size < order.size)
                PuzzleTime(parts[0].toLong(), parts[1].toLong())
            }
            return PictureRun(pack, teams, seconds, order, marks, time).also { require(it.encode() == raw) }
        }
    }
}
