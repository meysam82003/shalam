package com.meysam.divanemtiaz.blackjack

internal object BlackjackWire {
    fun topic(seat: Int) = "TWENTYONE.1.$seat"

    fun state(view: TwentyOneView) = with(view) {
        "state:21:" + listOf(seat, handNumber, limit, revision, turn ?: "-", pack(hand), pack(dealer), counts.joinToString("."),
            shown.joinToString("/", transform = ::pack), outcomes.joinToString(".") { it.name },
            stats.joinToString("/", transform = TwentyOneStats::encode)).joinToString("|")
    }

    fun read(raw: String, seat: Int): TwentyOneView {
        require(raw.startsWith("state:21:") && raw.length <= 384)
        val f = raw.removePrefix("state:21:").split('|')
        require(f.size == 11 && f[0].toInt() == seat)
        val view = TwentyOneView(seat, f[1].toInt(), f[2].toInt(), f[3].toInt(), f[4].toIntOrNull(), unpack(f[5]), unpack(f[6]),
            f[7].split('.').map(String::toInt), f[8].takeIf(String::isNotEmpty)?.split('/')?.map(::unpack).orEmpty(),
            f[9].takeIf(String::isNotEmpty)?.split('.')?.map(TwentyOneResult::valueOf).orEmpty(), f[10].split('/').map(TwentyOneStats::decode))
        require(view.counts.size in 1..4 && seat in view.counts.indices && view.counts[seat] == view.hand.size)
        require(view.limit in listOf(1, 5) && view.handNumber in 0 until view.limit && view.revision / 64 == view.handNumber)
        require(view.counts.all { it >= 2 } && view.dealer.size + view.counts.sum() <= 52)
        val cards = (if (view.scored) view.shown.flatten() else view.hand) + view.dealer
        require(cards.toSet().size == cards.size && view.stats.size == view.counts.size && view.stats.all { it.total == view.handNumber + (if (view.scored) 1 else 0) })
        if (view.scored) {
            require(view.turn == null && view.dealer.size >= 2 && view.shown.map { it.size } == view.counts && view.shown[seat] == view.hand)
            require(view.outcomes.size == view.counts.size)
        } else {
            require(view.turn in view.counts.indices && view.dealer.size == 1 && view.shown.isEmpty())
        }
        require(state(view) == raw)
        return view
    }

    fun move(revision: Int, command: TwentyOneMove) = "move:21:$revision:${command.name}"
    fun apply(table: BlackjackTable, seat: Int, raw: String): BlackjackTable {
        require(raw.startsWith("move:21:") && raw.length <= 24)
        val fields = raw.removePrefix("move:21:").split(':')
        require(fields.size == 2)
        val revision = fields[0].toInt()
        val command = TwentyOneMove.valueOf(fields[1])
        require(raw == move(revision, command) && revision >= 0)
        if (revision < table.revision) {
            require(revision / 64 == table.past.size && table.hand.moves[revision % 64] == (seat to command))
            return table
        }
        return table.play(revision, seat, command)
    }
}
