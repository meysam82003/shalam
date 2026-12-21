package com.meysam.divanemtiaz.klondike

import java.util.UUID
import kotlin.random.Random

internal const val KLONDIKE_RULES = "klondike-unlimited-v1"
internal enum class KlondikeDraw(val cards: Int) { ONE(1), THREE(3) }

internal sealed interface KlondikeSource {
    data object Waste : KlondikeSource
    data class Column(val index: Int, val offset: Int) : KlondikeSource
    data class Foundation(val suit: Int) : KlondikeSource
}

internal sealed interface KlondikeTarget {
    data class Column(val index: Int) : KlondikeTarget
    data class Foundation(val suit: Int) : KlondikeTarget
}

internal sealed interface KlondikeMove {
    data object Draw : KlondikeMove
    data class Transfer(val source: KlondikeSource, val target: KlondikeTarget) : KlondikeMove

    fun encode(): String {
        if (this == Draw) return "d"
        check(this is Transfer)
        val from = when (source) {
            KlondikeSource.Waste -> "w"
            is KlondikeSource.Foundation -> "f${source.suit}"
            is KlondikeSource.Column -> "c${source.index}.${source.offset}"
        }
        val to = when (target) {
            is KlondikeTarget.Column -> "c${target.index}"
            is KlondikeTarget.Foundation -> "f${target.suit}"
        }
        return "$from>$to"
    }

    companion object {
        fun decode(raw: String): KlondikeMove {
            if (raw == "d") return Draw
            val f = raw.split('>')
            require(f.size == 2 && f[0].isNotEmpty() && f[1].length == 2)
            val index = f[1][1].digitToInt()
            val source = when (f[0].first()) {
                'w' -> KlondikeSource.Waste
                'f' -> KlondikeSource.Foundation(f[0].drop(1).toInt())
                'c' -> KlondikeSource.Column(f[0].substringBefore('.').drop(1).toInt(), f[0].substringAfter('.').toInt())
                else -> error("Unknown Solitaire source")
            }
            val target = when (f[1].first()) {
                'c' -> KlondikeTarget.Column(index)
                'f' -> KlondikeTarget.Foundation(index)
                else -> error("Unknown Solitaire target")
            }
            return Transfer(source, target).also { require(it.encode() == raw) }
        }
    }
}

internal data class KlondikeColumn(val hidden: Int, val faceUp: List<Int>)

internal data class KlondikeView(
    val preset: KlondikeDraw, val columns: List<KlondikeColumn>, val foundations: List<Int>,
    val stock: Int, val wasteSize: Int, val wasteTop: Int?, val score: Int, val moves: Int
) {
    val won get() = foundations.all { it == 13 }

    fun sourceCards(source: KlondikeSource): List<Int> = when (source) {
        KlondikeSource.Waste -> listOfNotNull(wasteTop)
        is KlondikeSource.Foundation -> listOfNotNull(foundationTop(source.suit))
        is KlondikeSource.Column -> columns.getOrNull(source.index)?.faceUp?.let { cards ->
            if (source.offset in cards.indices) cards.drop(source.offset) else emptyList()
        }.orEmpty()
    }

    fun foundationTop(suit: Int) = foundations.getOrNull(suit)?.takeIf { it > 0 }?.let { klondikeCard(suit, it) }

    fun permits(move: KlondikeMove): Boolean {
        if (won) return false
        if (move == KlondikeMove.Draw) return stock + wasteSize > 0
        check(move is KlondikeMove.Transfer)
        val moving = sourceCards(move.source)
        if (moving.isEmpty()) return false
        val card = moving.first()
        return when (val target = move.target) {
            is KlondikeTarget.Foundation -> moving.size == 1 && move.source !is KlondikeSource.Foundation &&
                target.suit == card / 13 && klondikeRank(card) == foundations[target.suit] + 1
            is KlondikeTarget.Column -> {
                if ((move.source as? KlondikeSource.Column)?.index == target.index) return false
                val lane = columns.getOrNull(target.index) ?: return false
                val on = lane.faceUp.lastOrNull()
                if (on == null) klondikeRank(card) == 13 else canStack(card, on)
            }
        }
    }

    fun hint(): KlondikeMove? {
        if (won) return null
        val sources = listOf(KlondikeSource.Waste) + columns.flatMapIndexed { index, column ->
            column.faceUp.indices.map { KlondikeSource.Column(index, it) }
        }
        for (source in sources) {
            val card = sourceCards(source).singleOrNull() ?: continue
            val home = KlondikeMove.Transfer(source, KlondikeTarget.Foundation(card / 13))
            if (permits(home)) return home
        }
        for (source in sources) {
            for (index in columns.indices) {
                val shift = KlondikeMove.Transfer(source, KlondikeTarget.Column(index))
                val sameEmptyLayout = source is KlondikeSource.Column && source.offset == 0 &&
                    columns[source.index].hidden == 0 && columns[index].faceUp.isEmpty()
                if (!sameEmptyLayout && permits(shift)) return shift
            }
        }
        return KlondikeMove.Draw.takeIf(::permits)
    }
}

internal class KlondikeGame private constructor(
    private val deal: List<Int>, val preset: KlondikeDraw, private val columns: List<List<Int>>,
    private val hidden: List<Int>, private val foundations: List<Int>, private val stock: List<Int>,
    private val waste: List<Int>, val score: Int, val moves: Int, private val previous: KlondikeGame?,
    private val action: KlondikeMove?
) {
    val won get() = foundations.all { it == 13 }
    val canUndo get() = moves > 0 && !won
    fun view() = KlondikeView(preset, columns.mapIndexed { index, cards -> KlondikeColumn(hidden[index], cards.drop(hidden[index])) },
        foundations, stock.size, waste.size, waste.lastOrNull(), score, moves)

    fun inventory() = columns.flatten() + stock + waste + foundations.flatMapIndexed { suit, height ->
        (1..height).map { klondikeCard(suit, it) }
    }

    fun play(move: KlondikeMove): KlondikeGame {
        val view = view()
        require(view.permits(move))
        if (move == KlondikeMove.Draw) {
            val picked = stock.take(preset.cards)
            return if (picked.isEmpty()) KlondikeGame(deal, preset, columns, hidden, foundations, waste, emptyList(),
                (score - 3).coerceAtLeast(0), moves + 1, this, move)
            else KlondikeGame(deal, preset, columns, hidden, foundations, stock.drop(picked.size), waste + picked, score, moves + 1, this, move)
        }
        check(move is KlondikeMove.Transfer)
        val cards = view.sourceCards(move.source)
        val nextColumns = columns.toMutableList()
        val nextHidden = hidden.toMutableList()
        val nextHomes = foundations.toMutableList()
        var nextWaste = waste
        var points = score
        when (val source = move.source) {
            KlondikeSource.Waste -> nextWaste = waste.dropLast(1)
            is KlondikeSource.Foundation -> { nextHomes[source.suit]--; points -= 10 }
            is KlondikeSource.Column -> {
                val index = source.index
                nextColumns[index] = nextColumns[index].dropLast(cards.size)
                if (nextHidden[index] > 0 && nextColumns[index].size == nextHidden[index]) {
                    nextHidden[index]--
                    points += 5
                }
            }
        }
        when (val target = move.target) {
            is KlondikeTarget.Column -> nextColumns[target.index] = nextColumns[target.index] + cards
            is KlondikeTarget.Foundation -> { nextHomes[target.suit]++; points += 10 }
        }
        return KlondikeGame(deal, preset, nextColumns.toList(), nextHidden.toList(), nextHomes.toList(), stock,
            nextWaste, points.coerceAtLeast(0), moves + 1, this, move)
    }

    fun undo(): KlondikeGame {
        require(canUndo)
        return checkNotNull(previous)
    }

    fun encode(): String {
        val actions = generateSequence(this) { it.previous }.mapNotNull { it.action }.toList().asReversed()
        val start = deal.joinToString(".") { it.toString(36) }
        return "${preset.name}~$start~${actions.joinToString(",", transform = KlondikeMove::encode)}"
    }

    companion object {
        fun new(preset: KlondikeDraw, deck: List<Int>): KlondikeGame {
            require(deck.size == 52 && deck.toSet() == (0..51).toSet())
            val columns = List(7) { mutableListOf<Int>() }
            var index = 0
            for (row in 0..6) for (column in row..6) columns[column].add(deck[index++])
            return KlondikeGame(deck.toList(), preset, columns.map { it.toList() }, (0..6).toList(), List(4) { 0 },
                deck.drop(index), emptyList(), 0, 0, null, null)
        }

        fun decode(raw: String): KlondikeGame {
            val f = raw.split('~', limit = 3)
            require(f.size == 3)
            var game = new(KlondikeDraw.valueOf(f[0]), f[1].split('.').map { it.toInt(36) })
            if (f[2].isNotEmpty()) for (move in f[2].split(',')) game = game.play(KlondikeMove.decode(move))
            require(game.encode() == raw)
            return game
        }
    }
}

internal fun klondikeRank(card: Int) = (card % 13 + 1) % 13 + 1
internal fun klondikeCard(suit: Int, rank: Int) = suit * 13 + (rank + 11) % 13
private fun red(card: Int) = card / 13 in 1..2
private fun canStack(card: Int, onto: Int) = klondikeRank(onto) == klondikeRank(card) + 1 && red(onto) != red(card)

internal data class KlondikeMatch(val id: String, val game: KlondikeGame, val elapsedMs: Long) {
    init { require(UUID.fromString(id).toString() == id && elapsedMs >= 0) }

    fun result() = if (game.won) KlondikeResult(id, game.preset, game.score, game.moves, elapsedMs) else null
    fun encode() = "$KLONDIKE_RULES|$id|$elapsedMs|${game.encode()}"

    companion object {
        fun new(preset: KlondikeDraw, random: Random = Random.Default) =
            KlondikeMatch(UUID.randomUUID().toString(), KlondikeGame.new(preset, (0..51).shuffled(random)), 0L)
        fun decode(raw: String): KlondikeMatch {
            val f = raw.split('|', limit = 4)
            require(f.size == 4 && f[0] == KLONDIKE_RULES)
            return KlondikeMatch(f[1], KlondikeGame.decode(f[3]), f[2].toLong()).also { require(it.encode() == raw) }
        }
    }
}

internal data class KlondikeResult(val id: String, val preset: KlondikeDraw, val score: Int, val moves: Int, val elapsedMs: Long) {
    init { require(UUID.fromString(id).toString() == id && score >= 0 && moves >= 52 && elapsedMs >= 0) }
    fun encode() = "$id:${preset.name}:$score:$moves:$elapsedMs"

    companion object {
        const val GAME_ID = "klondike"
        fun decode(raw: String): KlondikeResult {
            val f = raw.split(':')
            require(f.size == 5)
            return KlondikeResult(f[0], KlondikeDraw.valueOf(f[1]), f[2].toInt(), f[3].toInt(), f[4].toLong())
        }
    }
}

internal fun List<KlondikeResult>.addOnce(result: KlondikeResult): List<KlondikeResult> {
    val previous = firstOrNull { it.id == result.id }
    if (previous == null) return (listOf(result) + this).take(16)
    require(previous == result)
    return this
}

internal fun List<KlondikeResult>.best(preset: KlondikeDraw) = filter { it.preset == preset }
    .minWithOrNull(compareBy<KlondikeResult> { it.elapsedMs }.thenByDescending { it.score }.thenBy { it.moves })
