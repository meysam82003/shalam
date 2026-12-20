package com.meysam.divanemtiaz.dots

/** The size is measured in boxes. A size-three board has four rows of dots. */
internal class DotsBoard(val size: Int) {
    init { require(size in 2..5) }
    private val horizontalCount = size * (size + 1)
    val edgeCount = 2 * horizontalCount
    val boxCount = size * size

    fun horizontal(row: Int, column: Int): Int {
        require(row in 0..size && column in 0 until size)
        return row * size + column
    }

    fun vertical(row: Int, column: Int): Int {
        require(row in 0 until size && column in 0..size)
        return horizontalCount + row * (size + 1) + column
    }

    fun horizontal(edge: Int) = edge < horizontalCount
    fun row(edge: Int) = if (horizontal(edge)) edge / size else (edge - horizontalCount) / (size + 1)
    fun column(edge: Int) = if (horizontal(edge)) edge % size else (edge - horizontalCount) % (size + 1)

    val sides: List<IntArray> = List(boxCount) { box ->
        val row = box / size
        val column = box % size
        intArrayOf(horizontal(row, column), horizontal(row + 1, column), vertical(row, column), vertical(row, column + 1))
    }
    val neighbors = List(edgeCount) { edge -> sides.indices.filter { edge in sides[it] }.toIntArray() }
}

internal class DotsMatch private constructor(
    val board: DotsBoard,
    val turn: Int,
    private val lines: ByteArray,
    private val boxes: ByteArray,
    val firstScore: Int,
    val secondScore: Int,
    val history: List<Int>
) {
    val revision get() = history.size
    val result: Int? get() = if (revision < board.edgeCount) null else when {
        firstScore > secondScore -> 1
        secondScore > firstScore -> 2
        else -> 0
    }

    fun ownerOfEdge(edge: Int) = lines[edge].toInt()
    fun ownerOfBox(box: Int) = boxes[box].toInt()
    fun legalMoves(): List<Int> = lines.indices.filter { lines[it] == 0.toByte() }
    fun boxSides(box: Int): Int = board.sides[box].count { lines[it] != 0.toByte() }

    fun play(player: Int, revision: Int, edge: Int): DotsMatch {
        require(revision == this.revision && player == turn && edge in lines.indices && lines[edge] == 0.toByte())
        val nextLines = lines.copyOf().apply { this[edge] = player.toByte() }
        val nextBoxes = boxes.copyOf()
        var claimed = 0
        for (box in board.neighbors[edge]) {
            if (board.sides[box].all { nextLines[it] != 0.toByte() }) {
                check(nextBoxes[box] == 0.toByte())
                nextBoxes[box] = player.toByte()
                claimed++
            }
        }
        return DotsMatch(board, if (claimed == 0) 3 - turn else turn, nextLines, nextBoxes,
            firstScore + if (player == 1) claimed else 0,
            secondScore + if (player == 2) claimed else 0, history + edge)
    }

    fun play(edge: Int) = play(turn, revision, edge)
    fun encode(): String = "dots-v1:${board.size}:${history.joinToString(",") { it.toString(36) }}"

    companion object {
        fun new(size: Int): DotsMatch {
            val board = DotsBoard(size)
            return DotsMatch(board, 1, ByteArray(board.edgeCount), ByteArray(board.boxCount), 0, 0, emptyList())
        }

        fun decode(raw: String): DotsMatch {
            require(raw.length <= 192)
            val fields = raw.split(':', limit = 3)
            require(fields.size == 3 && fields[0] == "dots-v1")
            var match = new(fields[1].toInt())
            if (fields[2].isNotEmpty()) {
                for (line in fields[2].split(',')) match = match.play(line.toInt(36))
            }
            require(match.encode() == raw)
            return match
        }
    }
}

internal class DotsSeries private constructor(val limit: Int, val rounds: List<Int>, val match: DotsMatch) {
    val complete: Boolean get() = rounds.size == limit || rounds.count { it == 1 } > limit / 2 || rounds.count { it == 2 } > limit / 2
    val result: Int? get() = if (!complete) null else when {
        rounds.count { it == 1 } > rounds.count { it == 2 } -> 1
        rounds.count { it == 2 } > rounds.count { it == 1 } -> 2
        else -> 0
    }

    fun play(edge: Int): DotsSeries {
        check(!complete)
        val next = match.play(edge)
        return DotsSeries(limit, next.result?.let { rounds + it } ?: rounds, next)
    }

    fun advance(): DotsSeries {
        check(!complete && match.result != null)
        return DotsSeries(limit, rounds, DotsMatch.new(match.board.size))
    }

    fun encode() = "$limit|${rounds.joinToString("")}|${match.encode()}"

    companion object {
        fun new(size: Int, limit: Int): DotsSeries {
            require(limit in listOf(1, 3, 5))
            return DotsSeries(limit, emptyList(), DotsMatch.new(size))
        }

        fun decode(raw: String): DotsSeries {
            require(raw.length <= 204)
            val fields = raw.split('|', limit = 3)
            require(fields.size == 3)
            val limit = fields[0].toInt()
            require(limit in listOf(1, 3, 5) && fields[1].length <= limit && fields[1].all { it in '0'..'2' })
            val results = fields[1].map(Char::digitToInt)
            val match = DotsMatch.decode(fields[2])
            val series = DotsSeries(limit, results, match)
            if (match.result != null) require(results.lastOrNull() == match.result)
            else require(!series.complete)
            require(series.encode() == raw)
            return series
        }
    }
}
