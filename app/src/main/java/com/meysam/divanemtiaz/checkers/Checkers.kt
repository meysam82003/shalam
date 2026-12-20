package com.meysam.divanemtiaz.checkers

/** Positive pieces belong to side 1 (black); negative pieces belong to side 2 (white). */
internal enum class CheckersVariant(val id: String, val size: Int, val homeRows: Int, val quietLimit: Int) {
    ENGLISH("english-8x8-v1", 8, 3, 80)
}

/** The starting square followed by every landing square in order. One path is one turn. */
internal data class CheckersMove(val path: List<Int>) {
    val from get() = path.first()
    val to get() = path.last()

    fun encode(): String = path.joinToString(".") { SQUARE_CODES[it] }

    companion object {
        private val SQUARE_CODES = List(64) { it.toString(36) }

        fun decode(raw: String): CheckersMove {
            require(raw.length in 3..38)
            val path = raw.split('.').map { SQUARE_CODES.indexOf(it).also { square -> require(square >= 0) } }
            require(path.size in 2..13)
            return CheckersMove(path)
        }
    }
}

internal enum class CheckersEnd { NO_MOVES, REPETITION, QUIET_LIMIT }

internal data class CheckersResult(val winner: Int, val reason: CheckersEnd)

internal class CheckersPosition private constructor(
    val variant: CheckersVariant,
    private val cells: IntArray,
    val turn: Int,
    private val quietPlies: Int,
    private val repetitions: Map<String, Int>
) {
    val size get() = variant.size
    fun cell(at: Int): Int = cells[at]
    fun count(side: Int): Int = cells.count { belongsTo(it, side) }

    private val moves: List<CheckersMove> by lazy(LazyThreadSafetyMode.PUBLICATION) { generateMoves() }
    val result: CheckersResult? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        when {
            moves.isEmpty() -> CheckersResult(3 - turn, CheckersEnd.NO_MOVES)
            repetitions.getValue(key(cells, turn)) >= 3 -> CheckersResult(0, CheckersEnd.REPETITION)
            quietPlies >= variant.quietLimit -> CheckersResult(0, CheckersEnd.QUIET_LIMIT)
            else -> null
        }
    }

    fun legalMoves(): List<CheckersMove> = if (result == null) moves else emptyList()
    fun mustCapture(): Boolean = legalMoves().firstOrNull()?.let { isCapture(it.path[0], it.path[1]) } ?: false

    fun play(move: CheckersMove): CheckersPosition {
        require(move in legalMoves()) { "Illegal checkers turn" }
        val next = cells.copyOf()
        val piece = next[move.from]
        next[move.from] = 0
        for ((from, to) in move.path.zipWithNext()) if (isCapture(from, to)) next[(from + to) / 2] = 0
        next[move.to] = if (crowns(piece, move.to)) piece * 2 else piece
        val other = 3 - turn
        val nextKey = key(next, other)
        // Every man move or capture is irreversible. Only king slides can repeat a position.
        if (kotlin.math.abs(piece) == 1 || isCapture(move.path[0], move.path[1])) {
            return CheckersPosition(variant, next, other, 0, mapOf(nextKey to 1))
        }
        return CheckersPosition(variant, next, other, quietPlies + 1,
            repetitions + (nextKey to ((repetitions[nextKey] ?: 0) + 1)))
    }

    private fun isCapture(from: Int, to: Int): Boolean = kotlin.math.abs(from / size - to / size) == 2

    private fun crowns(piece: Int, at: Int): Boolean =
        (piece == 1 && at / size == size - 1) || (piece == -1 && at / size == 0)

    private fun jumpPaths(board: IntArray, path: MutableList<Int>, piece: Int, output: MutableList<CheckersMove>) {
        val from = path.last()
        var extended = false
        for (dy in rowDirections(piece)) for (dx in COLUMNS) {
            val middle = square(from, dy, dx) ?: continue
            val to = square(from, 2 * dy, 2 * dx) ?: continue
            val captured = board[middle]
            if (!belongsTo(captured, 3 - turn) || board[to] != 0) continue
            extended = true
            board[from] = 0
            board[middle] = 0
            board[to] = piece
            path.add(to)
            if (crowns(piece, to)) output.add(CheckersMove(path.toList()))
            else jumpPaths(board, path, piece, output)
            path.removeAt(path.lastIndex)
            board[to] = 0
            board[middle] = captured
            board[from] = piece
        }
        if (!extended && path.size > 1) output.add(CheckersMove(path.toList()))
    }

    private fun generateMoves(): List<CheckersMove> {
        val own = cells.indices.filter { belongsTo(cells[it], turn) }
        val work = cells.copyOf()
        val captures = mutableListOf<CheckersMove>()
        for (from in own) jumpPaths(work, mutableListOf(from), cells[from], captures)
        if (captures.isNotEmpty()) return captures

        val quiet = mutableListOf<CheckersMove>()
        for (from in own) for (dy in rowDirections(cells[from])) for (dx in COLUMNS) {
            val to = square(from, dy, dx) ?: continue
            if (cells[to] == 0) quiet.add(CheckersMove(listOf(from, to)))
        }
        return quiet
    }

    private fun square(from: Int, dy: Int, dx: Int): Int? {
        val row = from / size + dy
        val col = from % size + dx
        return if (row in 0 until size && col in 0 until size) row * size + col else null
    }

    companion object {
        private val COLUMNS = intArrayOf(-1, 1)
        private val FORWARD = intArrayOf(1)
        private val BACKWARD = intArrayOf(-1)
        private fun rowDirections(piece: Int) = when (piece) {
            1 -> FORWARD
            -1 -> BACKWARD
            else -> COLUMNS
        }
        private fun belongsTo(piece: Int, side: Int) = if (side == 1) piece > 0 else piece < 0
        private fun key(board: IntArray, turn: Int) = buildString(board.size + 1) {
            append(turn)
            for (piece in board) append('2' + piece)
        }

        fun initial(variant: CheckersVariant = CheckersVariant.ENGLISH): CheckersPosition {
            val size = variant.size
            val cells = IntArray(size * size) { square ->
                val row = square / size
                when {
                    (row + square % size) % 2 == 0 -> 0
                    row < variant.homeRows -> 1
                    row >= size - variant.homeRows -> -1
                    else -> 0
                }
            }
            return from(variant, cells, 1)
        }

        internal fun from(variant: CheckersVariant, cells: IntArray, turn: Int): CheckersPosition {
            val size = variant.size
            require(turn in 1..2 && cells.size == size * size)
            require(cells.indices.all { at -> cells[at] in -2..2 &&
                (cells[at] == 0 || (at / size + at % size) % 2 == 1) })
            return CheckersPosition(variant, cells.copyOf(), turn, 0, mapOf(key(cells, turn) to 1))
        }
    }
}

/** The same canonical log is used by local saves and initial LAN synchronization. */
internal class CheckersMatch private constructor(val position: CheckersPosition, val history: List<CheckersMove>) {
    val revision get() = history.size

    fun play(side: Int, revision: Int, move: CheckersMove): CheckersMatch {
        require(side == position.turn && revision == this.revision)
        val accepted = position.legalMoves().firstOrNull { it == move } ?: error("Illegal checkers turn")
        return CheckersMatch(position.play(accepted), history + accepted)
    }

    fun snapshot() = position.variant.id + ":" + history.joinToString(",") { it.encode() }

    companion object {
        // At most 24 men advance/capture before a quiet stretch of 80 plies can end the match.
        // 24 men can each advance at most seven rows, so 16,384 plies is above the legal maximum.
        private const val MAX_PLIES = 16_384
        const val MAX_SNAPSHOT = 110_000

        fun new(variant: CheckersVariant = CheckersVariant.ENGLISH) = CheckersMatch(CheckersPosition.initial(variant), emptyList())

        fun restore(raw: String): CheckersMatch {
            require(raw.length <= MAX_SNAPSHOT)
            val variant = CheckersVariant.values().firstOrNull { it.id == raw.substringBefore(':') }
                ?: error("Unsupported checkers variant")
            require(':' in raw)
            val history = raw.substringAfter(':')
            if (history.isEmpty()) return new(variant)
            val fields = history.split(',')
            require(fields.size <= MAX_PLIES)
            var position = CheckersPosition.initial(variant)
            val moves = fields.map { token ->
                val move = CheckersMove.decode(token)
                position = position.play(move)
                move
            }
            return CheckersMatch(position, moves)
        }
    }
}
