package com.meysam.divanemtiaz.rummy

internal object RummyWire {
    fun topic(seat: Int): String = "RUMMY.1.$seat"
    fun state(view: RummySeat): String = with(view) {
        val groups = melds.joinToString("/") { "${it.owner}:${cards(it.cards)}" }
        val score = result?.let { "${it.winners.joinToString("")}:${it.deadwood.joinToString(",")}:${it.scores.joinToString(",")}:${it.reason.name}" }.orEmpty()
        "state:rummy:$seat|$players|$handNumber|$dealLimit|$revision|$turn|${phase.name}|${cards(hand)}|${counts.joinToString(",")}|$stockCount|" +
            "${top ?: ""}|${if (canStock) 1 else 0}|$groups|${barred ?: ""}|${if (canMeld) 1 else 0}|$turns|${totals.joinToString(",")}|$score"
    }

    fun readState(raw: String, seat: Int): RummySeat {
        require(raw.startsWith("state:rummy:") && raw.length <= 640)
        val f = raw.removePrefix("state:rummy:").split('|')
        require(f.size == 18 && f[0].toInt() == seat)
        val players = f[1].toInt()
        val hand = f[2].toInt()
        val limit = f[3].toInt()
        val revision = f[4].toInt()
        val turn = f[5].toInt()
        val phase = RummyPhase.valueOf(f[6])
        val owned = readCards(f[7])
        val counts = ints(f[8])
        val stock = f[9].toInt()
        val top = f[10].takeIf(String::isNotEmpty)?.toInt()
        val groups = f[12].takeIf(String::isNotEmpty)?.split('/')?.map { token ->
            val pair = token.split(':')
            require(pair.size == 2)
            RummyMeld(pair[0].toInt(), readCards(pair[1])).also { require(it.owner in 0 until players && RummyRules.valid(it.cards)) }
        }.orEmpty()
        val barred = f[13].takeIf(String::isNotEmpty)?.toInt()
        val turns = f[15].toInt()
        val totals = ints(f[16])
        val result = f[17].takeIf(String::isNotEmpty)?.split(':')?.let { row ->
            require(row.size == 4)
            val winners = row[0].map(Char::digitToInt)
            val deadwood = ints(row[1])
            val scores = ints(row[2])
            require(deadwood.size == players && deadwood.all { it in 0..110 } && scores.size == players)
            require(winners == deadwood.indices.filter { deadwood[it] == deadwood.min() })
            require(scores == List(players) { seat -> if (winners.singleOrNull() == seat) deadwood.sum() - deadwood[seat] else 0 })
            RummyHandResult(winners, deadwood, scores, RummyEnd.valueOf(row[3]))
        }
        require(players in 2..4 && seat in 0 until players && turn in 0 until players && limit in listOf(1, 3) && hand in 0 until limit)
        require(revision in hand * 512 until (hand + 1) * 512 && turns in 0..RummyRules.TURN_CAP)
        require(counts.size == players && counts.all { it in 0..11 } && counts[seat] == owned.size && totals.size == players && totals.all { it in 0..1080 })
        val visible = owned + groups.flatMap { it.cards } + listOfNotNull(top)
        require(visible.toSet().size == visible.size && visible.all { it in 0..51 } && stock in 0..52)
        require(stock + counts.sum() + groups.sumOf { it.cards.size } + (if (top != null) 1 else 0) <= 52)
        require((result != null) == (phase == RummyPhase.SCORED))
        require(barred == null || (seat == turn && phase != RummyPhase.DRAW && barred in 0..51))
        val view = RummySeat(seat, players, hand, limit, revision, turn, phase, owned, counts, stock, top, f[11] == "1", groups,
            barred, f[14] == "1", turns, totals, result)
        require(state(view) == raw)
        return view
    }

    fun move(revision: Int, command: RummyMove) = "move:rummy:$revision:${command.encode()}"
    fun apply(match: RummyMatch, seat: Int, raw: String): RummyMatch {
        require(raw.startsWith("move:rummy:") && raw.length <= 60)
        val payload = raw.removePrefix("move:rummy:")
        val revision = payload.substringBefore(':').toInt()
        val command = RummyMove.decode(payload.substringAfter(':'))
        require(revision >= 0 && command.seat == seat && raw == move(revision, command))
        if (revision < match.revision) {
            require(revision / 512 == match.revision / 512 && match.hand.moves[revision % 512] == command)
            return match
        }
        return match.play(revision, command)
    }

    private fun cards(list: List<Int>) = list.joinToString(",") { it.toString(36) }
    private fun readCards(raw: String): List<Int> = raw.takeIf(String::isNotEmpty)?.split(',')?.map { it.toInt(36) }?.also { deck ->
        require(deck == deck.distinct().sorted() && deck.all { it in 0..51 })
    }.orEmpty()
    private fun ints(raw: String) = raw.split(',').map(String::toInt)
}
