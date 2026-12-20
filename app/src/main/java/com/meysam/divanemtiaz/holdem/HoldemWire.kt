package com.meysam.divanemtiaz.holdem

internal object HoldemWire {
    fun topic(seat: Int) = "HOLDEM.1.$seat"

    fun state(view: PokerView) = with(view) {
        val shown = reveals.toSortedMap().entries.joinToString("/") { "${it.key}:${pokerCards(it.value)}" }
        val result = payout?.let { it.winners.joinToString(",") + ":" + it.paid.joinToString(",") }.orEmpty()
        "state:holdem:" + listOf(seat, revision, handNumber, limit, dealer, street.name, actor ?: "-", pokerCards(own),
            pokerCards(community), folds.sorted().joinToString(","), contributions.joinToString(","), stakes.joinToString(","),
            increases, shown, result, totals.joinToString(",")).joinToString("|")
    }

    fun read(raw: String, seat: Int): PokerView {
        require(raw.startsWith("state:holdem:") && raw.length <= 640)
        val f = raw.removePrefix("state:holdem:").split('|')
        require(f.size == 16 && f[0].toInt() == seat)
        val community = readPokerCards(f[8])
        val shown = f[13].split('/').filter(String::isNotEmpty).associate { it.substringBefore(':').toInt() to readPokerCards(it.substringAfter(':')) }
        val payout = f[14].takeIf(String::isNotEmpty)?.split(':')?.let {
            require(it.size == 2)
            PokerPayout(ints(it[0]), ints(it[1]), shown.mapValues { (_, cards) -> PokerRank.best(cards + community) })
        }
        val view = PokerView(seat, f[1].toInt(), f[2].toInt(), f[3].toInt(), f[4].toInt(), PokerStreet.valueOf(f[5]), f[6].toIntOrNull(),
            readPokerCards(f[7]), community, ints(f[9]).toSet(), ints(f[10]), ints(f[11]), f[12].toInt(), shown, payout, ints(f[15]))
        val seats = view.contributions.indices
        require(seats.count() in 2..6 && seat in seats && view.dealer in seats && view.folds.all { it in seats })
        require(view.limit in listOf(1, 3) && view.handNumber in 0 until view.limit && view.revision / 128 == view.handNumber)
        require(view.totals.size == seats.count() && view.totals.all { it in -144..720 } && view.totals.sum() == 0)
        require(view.own.size == 2 && community.size == view.street.count && view.stakes.size == seats.count() && view.increases in 0..4)
        require(view.contributions.all { it in 0..48 } && view.stakes.zip(view.contributions).all { (round, total) -> round in 0..total })
        val visible = community + view.own + shown.filterKeys { it != seat }.values.flatten()
        require(visible.toSet().size == visible.size && (shown[seat] == null || shown[seat] == view.own))
        val active = seats.toSet() - view.folds
        if (payout == null) {
            require(view.actor in active && active.size > 1 && shown.isEmpty())
        } else {
            require(view.actor == null && payout.paid.size == seats.count() && payout.paid.sum() == view.pot)
            val winners = if (active.size == 1) {
                require(shown.isEmpty())
                active
            } else {
                require(view.street == PokerStreet.RIVER && shown.keys == active && shown.values.all { it.size == 2 })
                payout.ranks.filterValues { it == payout.ranks.values.max() }.keys
            }
            val order = (1..seats.count()).map { (view.dealer + it) % seats.count() }.filter { it in winners }
            require(order.isNotEmpty() && order == payout.winners)
            require(payout.paid == seats.map { at ->
                val position = order.indexOf(at)
                if (position < 0) 0 else view.pot / order.size + if (position < view.pot % order.size) 1 else 0
            })
        }
        require(state(view) == raw)
        return view
    }

    fun command(revision: Int, move: PokerAction) = "move:holdem:$revision:${move.name}"
    fun apply(match: PokerMatch, seat: Int, raw: String): PokerMatch {
        require(raw.startsWith("move:holdem:") && raw.length <= 32)
        val f = raw.removePrefix("move:holdem:").split(':')
        require(f.size == 2)
        val revision = f[0].toInt()
        val move = PokerAction.valueOf(f[1])
        require(raw == command(revision, move) && revision >= 0)
        if (revision < match.revision) {
            require(revision / 128 == match.past.size && match.hand.moves[revision % 128] == (seat to move))
            return match
        }
        return match.play(revision, seat, move)
    }

    private fun ints(raw: String) = raw.split(',').filter(String::isNotEmpty).map(String::toInt)
}

internal fun pokerBot(view: PokerView, skill: com.meysam.divanemtiaz.Skill, random: kotlin.random.Random = kotlin.random.Random.Default): PokerAction {
    require(view.active)
    val legal = view.legal()
    val rank = if (view.community.isEmpty()) null else PokerRank.best(view.own + view.community)
    if (skill == com.meysam.divanemtiaz.Skill.EASY) {
        return when {
            PokerAction.CHECK in legal -> PokerAction.CHECK
            view.due <= 2 && random.nextInt(4) != 0 -> PokerAction.CALL
            else -> PokerAction.FOLD
        }
    }
    if (skill == com.meysam.divanemtiaz.Skill.NORMAL) {
        val ranks = view.own.map(PokerRank::rank)
        val strength = rank?.category?.ordinal ?: when {
            ranks[0] == ranks[1] -> 3
            ranks.min() >= 10 -> 2
            ranks.max() >= 12 -> 1
            else -> 0
        }
        return when {
            strength >= 3 && PokerAction.RAISE in legal -> PokerAction.RAISE
            PokerAction.CHECK in legal -> PokerAction.CHECK
            strength > 0 || view.due == 1 -> PokerAction.CALL
            else -> PokerAction.FOLD
        }
    }
    val unknown = (0..51).filter { it !in view.own && it !in view.community }
    val opponents = view.contributions.size - view.folds.size - 1
    val missing = 5 - view.community.size
    var expected = 0.0
    repeat(48) {
        val sample = unknown.shuffled(random)
        val board = view.community + sample.take(missing)
        val hero = PokerRank.best(view.own + board)
        val otherRanks = (0 until opponents).map { index ->
            val start = missing + 2 * index
            PokerRank.best(board + sample.subList(start, start + 2))
        }
        if (otherRanks.all { it <= hero }) expected += 1.0 / (1 + otherRanks.count { it == hero })
    }
    val equity = expected / 48
    val price = view.due.toDouble() / (view.pot + view.due)
    return when {
        equity > maxOf(0.52, 1.0 / (opponents + 1) + 0.15) && PokerAction.RAISE in legal -> PokerAction.RAISE
        PokerAction.CHECK in legal -> PokerAction.CHECK
        equity >= price -> PokerAction.CALL
        else -> PokerAction.FOLD
    }
}
