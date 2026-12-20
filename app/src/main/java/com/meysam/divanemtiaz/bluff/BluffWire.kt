package com.meysam.divanemtiaz.bluff

internal data class BluffFrame(val view: BluffView, val remaining: Long)

internal object BluffWire {
    fun topic(seat: Int) = "BLUFF.1.$seat"

    fun state(view: BluffView, remaining: Long): String = with(view.table) {
        val announced = claim?.let { "${it.seat},${it.rank},${it.count}" }.orEmpty()
        val shown = reveal?.let { "${it.challenger}:${it.pickup}:${bluffCards(it.cards)}" }.orEmpty()
        "state:bluff:" + listOf(view.seat, view.revision, bluffCards(view.hand), plays, turn, phase.name,
            counts.joinToString(","), pileSize, announced, shown, winners.joinToString(","), remaining).joinToString("|")
    }

    fun read(raw: String, seat: Int): BluffFrame {
        require(raw.startsWith("state:bluff:") && raw.length <= 480)
        val f = raw.removePrefix("state:bluff:").split('|')
        require(f.size == 12 && f[0].toInt() == seat)
        val hand = readBluffCards(f[2])
        val claim = f[8].takeIf(String::isNotEmpty)?.let {
            val fields = bluffInts(it)
            require(fields.size == 3)
            BluffClaim(fields[0], fields[1], fields[2])
        }
        val revealed = f[9].takeIf(String::isNotEmpty)?.split(':')?.let {
            require(it.size == 3)
            BluffReveal(it[0].toInt(), it[1].toInt(), readBluffCards(it[2]))
        }
        val table = BluffPublic(f[3].toInt(), f[4].toInt(), BluffPhase.valueOf(f[5]), bluffInts(f[6]), f[7].toInt(), claim, revealed, bluffInts(f[10]))
        val revision = f[1].toInt()
        val left = f[11].toLong()
        require(table.counts.size in 2..6 && table.turn in table.counts.indices && seat in table.counts.indices && left in 0..table.phase.duration)
        require(table.plays in 0..BLUFF_LIMIT && revision in 0..BLUFF_LIMIT * 3 && table.counts[seat] == hand.size && hand == hand.distinct().sorted())
        require(table.counts.all { it in 0..52 } && table.pileSize in 0..52 && table.counts.sum() + table.pileSize == 52)
        when (table.phase) {
            BluffPhase.PLACE -> require(claim == null && revealed == null && table.winners.isEmpty() && table.counts[table.turn] > 0)
            BluffPhase.OBJECT -> require(claim != null && revealed == null && claim.count <= table.pileSize && table.winners.isEmpty())
            BluffPhase.SHOW -> {
                require(claim != null && revealed != null && table.pileSize == 0 && table.winners.isEmpty())
                require(revealed.cards.size == claim.count && revealed.cards == revealed.cards.distinct().sorted())
                require(revealed.challenger in table.counts.indices && revealed.challenger != claim.seat)
                val honest = revealed.cards.all { bluffRank(it) == claim.rank }
                require(revealed.pickup == if (honest) revealed.challenger else claim.seat)
                require(revealed.cards.all { (it in hand) == (revealed.pickup == seat) })
            }
            BluffPhase.END -> require(claim == null && revealed == null && table.winners.isNotEmpty() &&
                table.winners == table.counts.indices.filter { table.counts[it] == table.counts.min() } &&
                (table.counts.min() == 0 || table.plays == BLUFF_LIMIT))
        }
        if (claim != null) require(claim.seat == table.turn && claim.rank == table.rank && claim.count in 1..4)
        val view = BluffView(seat, revision, hand, table)
        require(state(view, left) == raw)
        return BluffFrame(view, left)
    }

    fun command(revision: Int, move: BluffAction) = "move:bluff:$revision:${move.encode()}"
    fun apply(match: BluffMatch, seat: Int, raw: String, remaining: Long): BluffMatch {
        require(raw.startsWith("move:bluff:") && raw.length <= 38)
        val f = raw.removePrefix("move:bluff:").split(':')
        require(f.size == 2)
        val revision = f[0].toInt()
        val move = BluffAction.decode(f[1])
        require(raw == command(revision, move) && revision >= 0)
        require((move is BluffAction.Place && move.seat == seat) || (move is BluffAction.Object && move.seat == seat))
        if (revision < match.game.revision) {
            require(match.game.moves[revision] == move)
            return match
        }
        return match.apply(revision, move, remaining)
    }
}
