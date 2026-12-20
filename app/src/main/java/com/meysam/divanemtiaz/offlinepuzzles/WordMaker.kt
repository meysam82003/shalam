package com.meysam.divanemtiaz.offlinepuzzles

import kotlin.random.Random

internal enum class MakerCheck { VALID, REVIEW, BAD_WORD, MISSING_LETTERS, REPEATED }

internal object MakerTiles {
    val fixed = listOf("کتابخانه", "انارستان", "گلخانه", "جنگلزار")

    fun random(random: Random = Random.Default): String {
        val word = ChainWords.all().filter { it.length in 4..7 }.random(random)
        val fillers = List(8 - word.length) { PuzzleInput.letters.random(random) }
        return (word.toList() + fillers).shuffled(random).joinToString("")
    }

    fun allows(tileSet: String, word: String): Boolean {
        val available = tileSet.groupingBy { it }.eachCount()
        return word.groupingBy { it }.eachCount().all { (letter, count) -> count <= (available[letter] ?: 0) }
    }

    fun score(word: String): Int = word.length + word.count { it in "ثذژضظغ" }
}

internal class WordMaker private constructor(
    val tiles: String, val players: Int, val seconds: Int?, val turn: Int, val started: PuzzleTime?,
    val words: List<List<String>>, val finished: Boolean
) {
    val ready get() = started != null
    fun scores() = words.map { list -> list.sumOf(MakerTiles::score) }
    fun winners(): List<Int> = if (!finished) emptyList() else scores().let { scores -> scores.indices.filter { scores[it] == scores.max() } }
    fun remaining(now: PuzzleTime): Long? = seconds?.let { limit ->
        (limit * 1_000L - (started?.elapsed(now) ?: 0L)).coerceAtLeast(0L)
    }

    fun start(now: PuzzleTime): WordMaker {
        require(!finished && !ready)
        return WordMaker(tiles, players, seconds, turn, now, words, false)
    }

    fun check(raw: String): MakerCheck {
        if (raw.length > 40) return MakerCheck.BAD_WORD
        val word = PuzzleInput.word(raw)
        return when {
            !ChainWords.validFormat(word) -> MakerCheck.BAD_WORD
            !MakerTiles.allows(tiles, word) -> MakerCheck.MISSING_LETTERS
            word in words[turn] -> MakerCheck.REPEATED
            !ChainWords.known(word) -> MakerCheck.REVIEW
            else -> MakerCheck.VALID
        }
    }

    fun submit(raw: String, now: PuzzleTime, approved: Boolean = false): WordMaker {
        require(ready && !finished && remaining(now) != 0L)
        require(words[turn].size < 100)
        val result = check(raw)
        require(result == MakerCheck.VALID || (result == MakerCheck.REVIEW && approved))
        val word = PuzzleInput.word(raw)
        val next = words.mapIndexed { seat, list -> if (seat == turn) list + word else list }
        return WordMaker(tiles, players, seconds, turn, started, next, false)
    }

    fun endTurn(): WordMaker {
        require(ready && !finished)
        return if (turn + 1 == players) WordMaker(tiles, players, seconds, turn, null, words, true)
        else WordMaker(tiles, players, seconds, turn + 1, null, words, false)
    }

    fun encode(): String {
        val whenStarted = started?.let { "${it.ticks}:${it.epoch}" }.orEmpty()
        return "maker-v1|$tiles|$players|${seconds ?: ""}|$turn|$whenStarted|${if (finished) 1 else 0}|${words.joinToString("/") { it.joinToString(",") }}"
    }

    companion object {
        fun new(raw: String, players: Int, seconds: Int?): WordMaker {
            val tiles = PuzzleInput.word(raw)
            require(tiles.length in 5..10 && tiles.all { it in PuzzleInput.letters })
            require(players in 1..4 && (seconds == null || seconds in 20..180))
            return WordMaker(tiles, players, seconds, 0, null, List(players) { emptyList() }, false)
        }

        fun decode(raw: String): WordMaker {
            require(raw.length <= 11_000)
            val fields = raw.split('|', limit = 8)
            require(fields.size == 8 && fields[0] == "maker-v1")
            val base = new(fields[1], fields[2].toInt(), fields[3].takeIf(String::isNotEmpty)?.toInt())
            val turn = fields[4].toInt()
            require(turn in 0 until base.players && fields[6] in listOf("0", "1"))
            val finished = fields[6] == "1"
            val start = fields[5].takeIf(String::isNotEmpty)?.let {
                val time = it.split(':')
                require(time.size == 2)
                PuzzleTime(time[0].toLong(), time[1].toLong())
            }
            require(!finished || (turn == base.players - 1 && start == null))
            val words = fields[7].split('/').map { slot -> if (slot.isBlank()) emptyList() else slot.split(',') }
            require(words.size == base.players)
            for ((seat, list) in words.withIndex()) {
                if (seat > turn || (seat == turn && !finished && start == null)) require(list.isEmpty())
                require(list.size <= 100 && list.size == list.toSet().size && list.all {
                    PuzzleInput.word(it) == it && ChainWords.validFormat(it) && MakerTiles.allows(base.tiles, it)
                })
            }
            val run = WordMaker(base.tiles, base.players, base.seconds, turn, start, words, finished)
            require(run.encode() == raw)
            return run
        }
    }
}
