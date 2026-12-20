package com.meysam.divanemtiaz.checkers

/** Payloads for the existing LAN transport. Only the host can commit a move. */
internal object CheckersLan {
    const val TOPIC = "CHECKERS.ENGLISH.1"
    private const val CHUNK_SIZE = 900
    private const val MAX_CHUNKS = (CheckersMatch.MAX_SNAPSHOT + CHUNK_SIZE - 1) / CHUNK_SIZE

    fun chunks(match: CheckersMatch): List<String> {
        val chunks = match.snapshot().chunked(CHUNK_SIZE)
        return chunks.mapIndexed { index, chunk -> "state:log:$index:${chunks.size}:$chunk" }
    }

    fun command(prefix: String, revision: Int, move: CheckersMove): String = "$prefix:$revision:${move.encode()}"

    fun readMove(raw: String, prefix: String): Pair<Int, CheckersMove> {
        require(raw.startsWith("$prefix:") && raw.length <= 64)
        val body = raw.removePrefix("$prefix:")
        val revision = body.substringBefore(':').toInt()
        require(revision >= 0)
        val move = CheckersMove.decode(body.substringAfter(':'))
        require(raw == command(prefix, revision, move))
        return revision to move
    }

    class Guest {
        var match: CheckersMatch? = null
            private set
        var pending: CheckersMove? = null
            private set
        private val log = StringBuilder()
        private var chunkIndex = 0
        private var chunkCount = 0

        fun receiveLog(message: String): Int {
            require(match == null && message.length <= CHUNK_SIZE + 32)
            val fields = message.split(':', limit = 5)
            require(fields.size == 5 && fields[0] == "state" && fields[1] == "log")
            val index = fields[2].toInt()
            val count = fields[3].toInt()
            val content = fields[4]
            require(count in 1..MAX_CHUNKS && index == chunkIndex && index < count)
            require(content.length in 1..CHUNK_SIZE && (index == count - 1 || content.length == CHUNK_SIZE))
            if (index == 0) chunkCount = count
            require(chunkCount == count && log.length + content.length <= CheckersMatch.MAX_SNAPSHOT)
            log.append(content)
            chunkIndex++
            if (chunkIndex == count) {
                val snapshot = log.toString()
                match = CheckersMatch.restore(snapshot).also { require(it.snapshot() == snapshot) }
                log.setLength(0)
            }
            return index
        }

        fun propose(move: CheckersMove): String {
            val current = checkNotNull(match)
            require(pending == null && current.position.turn == 2 && move in current.position.legalMoves())
            pending = move
            return command("move:turn", current.revision, move)
        }

        fun receiveTurn(message: String) {
            val current = checkNotNull(match)
            val (revision, move) = readMove(message, "state:turn")
            if (revision < current.revision) {
                require(current.history[revision] == move)
                return
            }
            if (current.position.turn == 2) require(pending == move)
            match = current.play(current.position.turn, revision, move)
            pending = null
        }
    }
}
