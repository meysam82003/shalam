package com.meysam.divanemtiaz.dots

/** One authoritative board on the host. A guest turn may retain the move after a box. */
internal object DotsLan {
    const val TOPIC = "DOTS.BOXES.1"

    fun offer(size: Int) = "state:offer:$size"
    fun board(match: DotsMatch) = "state:board:${match.encode()}"

    fun request(match: DotsMatch, edge: Int): String {
        require(match.turn == 2 && edge in match.legalMoves())
        return "move:edge:${match.revision}:$edge"
    }

    fun applyGuest(match: DotsMatch, raw: String): DotsMatch {
        require(raw.length <= 24)
        val fields = raw.split(':')
        require(fields.size == 4 && fields[0] == "move" && fields[1] == "edge")
        val revision = fields[2].toInt()
        val edge = fields[3].toInt()
        require(raw == "move:edge:$revision:$edge")
        return match.play(2, revision, edge)
    }

    class Guest(private val size: Int) {
        var match: DotsMatch? = null
            private set
        var pending: Int? = null
            private set

        fun propose(edge: Int): String {
            check(pending == null)
            val request = request(checkNotNull(match), edge)
            pending = edge
            return request
        }

        fun receive(raw: String) {
            require(raw.startsWith("state:board:"))
            val next = DotsMatch.decode(raw.removePrefix("state:board:"))
            require(next.board.size == size)
            val before = match
            if (before != null) {
                require(next.revision == before.revision + 1 && next.history.dropLast(1) == before.history)
                if (before.turn == 2) require(pending == next.history.last())
            }
            match = next
            pending = null
        }
    }
}
