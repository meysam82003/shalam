package com.meysam.divanemtiaz.hearts

/** Encodes only a seat observation. Neither a deal nor pass selections can be serialized here. */
internal object HeartsWire {
    fun topic(seat: Int): String = "HEARTS.1.$seat"
    fun state(view: HeartsSeat): String = with(view) {
        "state:hand:$seat|$round|$revision|${phase.name}|$turn|${cards(hand)}|${cards(legal)}|${passed.sorted().joinToString("")}|" +
            "${exposed.joinToString(",") { "${it.seat}.${it.card.toString(36)}" }}|${handPoints.joinToString(",")}|${totals.joinToString(",")}|$limit"
    }

    fun readState(raw: String, seat: Int): HeartsSeat {
        require(raw.startsWith("state:hand:") && raw.length <= 640)
        val fields = raw.removePrefix("state:hand:").split('|')
        require(fields.size == 12 && fields[0].toInt() == seat && seat in 0..3)
        val round = fields[1].toInt()
        val revision = fields[2].toInt()
        val phase = HeartsPhase.valueOf(fields[3])
        val turn = fields[4].toInt()
        val hand = readCards(fields[5])
        val legal = readCards(fields[6])
        val passed = fields[7].map(Char::digitToInt).toSet()
        val exposed = fields[8].takeIf(String::isNotEmpty)?.split(',')?.map { token ->
            val pair = token.split('.')
            require(pair.size == 2)
            HeartPlay(pair[0].toInt(), pair[1].toInt(36))
        }.orEmpty()
        val points = fields[9].split(',').map(String::toInt)
        val totals = fields[10].split(',').map(String::toInt)
        val limit = fields[11].toInt()
        val view = HeartsSeat(seat, round, revision, phase, HeartsRules.pass(round), turn, hand, legal, passed, exposed, points, totals, limit)
        require(round in 0..16 && revision in round * 64..round * 64 + 56 && limit in HeartsMatch.limits)
        require(turn in -1..3 && ((turn == -1) == (phase == HeartsPhase.PASS)))
        require(hand.size <= 13 && legal.all { it in hand } && passed.all { it in 0..3 })
        require(exposed.size <= 52 && exposed.all { it.seat in 0..3 && it.card in 0..51 && it.card !in hand } &&
            exposed.map { it.card }.toSet().size == exposed.size && exposed.count { it.seat == seat } + hand.size == 13)
        require((phase == HeartsPhase.PASS) == (view.direction != HeartsPass.HOLD && passed.size < 4))
        require((phase == HeartsPhase.SCORE) == (exposed.size == 52))
        require(phase != HeartsPhase.PASS || exposed.isEmpty())
        val allowed = if (phase == HeartsPhase.PLAY && turn == seat)
            HeartsRules.legal(hand, view.trick, exposed.size < 4, view.heartsBroken) else emptyList()
        require(legal == allowed)
        require(points.size == 4 && points.all { it in 0..26 } && totals.size == 4 && totals.all { it in 0..126 })
        require(state(view) == raw)
        return view
    }

    fun move(revision: Int, move: HeartMove) = "move:hand:$revision:${move.encode()}"

    fun apply(match: HeartsMatch, seat: Int, raw: String): HeartsMatch {
        require(raw.startsWith("move:hand:") && raw.length <= 30)
        val body = raw.removePrefix("move:hand:")
        val revision = body.substringBefore(':').toInt()
        val action = HeartMove.decode(body.substringAfter(':'))
        require(revision >= 0 && action.seat == seat && raw == move(revision, action))
        if (action is HeartMove.Pass) {
            require(revision / 64 == match.revision / 64 && revision <= match.revision)
            if (seat in match.hand.passed()) {
                require(action in match.hand.moves)
                return match
            }
            return match.play(match.revision, action)
        }
        if (revision < match.revision) {
            require(revision / 64 == match.revision / 64 && match.hand.moves[revision % 64] == action)
            return match
        }
        return match.play(revision, action)
    }

    private fun cards(list: List<Int>) = list.joinToString(",") { it.toString(36) }
    private fun readCards(raw: String): List<Int> = raw.takeIf(String::isNotEmpty)?.split(',')?.map { it.toInt(36) }?.also { cards ->
        require(cards.all { it in 0..51 } && cards == cards.distinct().sorted())
    }.orEmpty()
}
