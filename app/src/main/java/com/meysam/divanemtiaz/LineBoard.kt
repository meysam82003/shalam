package com.meysam.divanemtiaz

enum class BoardKind(val title: String, val width: Int, val height: Int, val guide: String) {
    THREE("دوز", 3, 3, "سه مهره در یک ردیف، ستون یا قطر بچینید."),
    FOUR("چهار در خط", 7, 6, "ستون را لمس کنید. مهره پایین می‌افتد. چهار مهره در یک خط برنده می‌شود."),
    FLIP("اتللو", 8, 8, "با گذاشتن مهره، یک یا چند مهرهٔ حریف را در یک خط محاصره کنید. اگر حرکتی ندارید نوبت خودکار رد می‌شود.")
}

/** Values 1 and 2 denote the sides, 0 an empty cell. A null result means play continues. */
class LineBoard(val kind: BoardKind) {
    private val w = kind.width
    private val h = kind.height
    private val cells = IntArray(w * h)
    private val history = mutableListOf<Int>()
    var turn = 1
        private set
    var result: Int? = null
        private set
    val revision get() = history.size
    val moves get() = history.toList()
    init {
        if (kind == BoardKind.FLIP) {
            cells[27] = 2; cells[36] = 2; cells[28] = 1; cells[35] = 1
        }
    }
    fun cell(at: Int) = cells[at]
    fun count(side: Int) = cells.count { it == side }
    private fun ray(start: Int, dx: Int, dy: Int, side: Int): List<Int> {
        val line = mutableListOf<Int>()
        var x = start % w + dx
        var y = start / w + dy
        while (x in 0 until w && y in 0 until h) {
            val p = x + w * y
            if (cells[p] == side) return line
            if (cells[p] == 0) break
            line.add(p)
            x += dx; y += dy
        }
        return emptyList()
    }
    private fun flips(p: Int, side: Int): List<Int> {
        val list = mutableListOf<Int>()
        for (x in -1..1) for (y in -1..1) if (x != 0 || y != 0) list.addAll(ray(p, x, y, side))
        return list
    }
    private fun run(p: Int, dx: Int, dy: Int, side: Int): Int {
        var n = 0
        var x = p % w + dx
        var y = p / w + dy
        while (x in 0 until w && y in 0 until h && cells[x + y * w] == side) {
            n++; x += dx; y += dy
        }
        return n
    }
    private fun line(p: Int, side: Int): Int {
        fun length(dx: Int, dy: Int) = 1 + run(p,dx,dy,side) + run(p,-dx,-dy,side)
        return maxOf(length(1,0), length(0,1), length(1,1), length(1,-1))
    }
    fun legal(): List<Int> = if (result != null) emptyList() else cells.indices.filter { p ->
        cells[p] == 0 && when (kind) {
            BoardKind.THREE -> true
            BoardKind.FOUR -> p + w >= cells.size || cells[p + w] != 0
            BoardKind.FLIP -> flips(p, turn).isNotEmpty()
        }
    }
    @Synchronized fun place(side: Int, seq: Int, p: Int) {
        require(seq == revision && side == turn && p in legal())
        if (kind == BoardKind.FLIP) for (i in flips(p, side)) cells[i] = side
        cells[p] = side
        history += p
        turn = 3 - side
        if (kind == BoardKind.FLIP) {
            if (legal().isEmpty()) {
                turn = side
                if (legal().isEmpty()) result = when {
                    count(1) > count(2) -> 1
                    count(1) < count(2) -> 2
                    else -> 0
                }
            }
        } else if (line(p, side) >= if (kind == BoardKind.THREE) 3 else 4) result = side
        else if (history.size == cells.size) result = 0
    }

    /** Bounded tactical evaluation. Never searches outside the public board. */
    fun pick(): Int {
        val choices = legal()
        require(choices.isNotEmpty())
        if (kind == BoardKind.FLIP) return choices.maxBy { p ->
            val corner = (p % w == 0 || p % w == w - 1) && (p / w == 0 || p / w == h - 1)
            flips(p, turn).size + if (corner) 100 else 0
        }
        val goal = if (kind == BoardKind.THREE) 3 else 4
        choices.firstOrNull { line(it, turn) >= goal }?.let { return it }
        choices.firstOrNull { line(it, 3 - turn) >= goal }?.let { return it }
        return choices.maxBy { p ->
            val center = kotlin.math.abs(p % w - w / 2) + kotlin.math.abs(p / w - h / 2)
            3 * line(p, turn) + line(p, 3 - turn) - center
        }
    }

    internal fun copyPosition() = LineBoard(kind).also { other ->
        cells.copyInto(other.cells)
        other.turn=turn
        other.result=result
        other.history.addAll(history)
    }

    fun snapshot() = kind.name + ":" + history.joinToString(",")
    companion object {
        fun restore(raw: String): LineBoard {
            require(raw.length in 1..256 && ':' in raw)
            val board = LineBoard(BoardKind.valueOf(raw.substringBefore(':')))
            val moves = raw.substringAfter(':')
            if (moves.isNotEmpty()) for (p in moves.split(',')) board.place(board.turn, board.revision, p.toInt())
            return board
        }
    }
}
