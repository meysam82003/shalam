package com.meysam.divanemtiaz

/** IDs 0..51 are suit * 13 + rank, from two to ace. The deck never enters a SeatView. */
enum class TableGame(val title: String) { HOKM("حکم"), MENFI("منفی"), SHALAM("شلم") }
enum class Phase { AUCTION, DISCARD, TRUMP, ESTIMATE, AGREE, PLAY, END }
enum class BidMode(val title: String) { BOTH("توافق دوطرفه"), CAPTAIN("کاپیتان چرخشی"), AUTO("خودکار") }

enum class HalfRule(val title: String) { FLOOR("رو به پایین"), CEIL("رو به بالا") }

data class TableRules(
    val game: TableGame, val fixedSpades: Boolean = false, val step: Int = 1,
    val mode: BidMode = BidMode.BOTH, val maybeHalf: Int = 1, val timeout: Int = 20,
    val hokmTarget: Int = 7, val sweep: Int = 2, val reverseSweep: Int = 3,
    val halfRule: HalfRule = HalfRule.FLOOR, val maxProposals: Int = 4
) {
    init {
        require(maxProposals in 1..8)
        require(step == 1 || step == -1)
        require(maybeHalf in 0..2 && timeout in 5..120)
        require(hokmTarget in 1..21 && sweep in 1..7 && reverseSweep in 1..7)
    }
}

data class Estimate(val halves: Int, val uncertain: Boolean = false) {
    init { require(halves in 0..26) }
    fun label() = if (uncertain) "شاید ۱" else "${halves / 2}" + if (halves % 2 == 1) "٫۵" else ""
}
data class Negotiation(val first: Estimate, val second: Estimate?, val proposal: Int?,
    val halfRule: HalfRule = HalfRule.FLOOR, val firstSeat: Int = 0, val edits: Int = 0, val proposals: Int = 0) {
    val total get() = first.halves + (second?.halves ?: 0)
    val fallback get() = ((total + if (halfRule == HalfRule.CEIL) 1 else 0) / 2).coerceIn(3, 13)
    fun mine(seat: Int): Estimate? = if (seat == firstSeat) first else second
    fun teammate(seat: Int): Estimate? = if (seat == firstSeat) second else first
}

data class Played(val seat: Int, val card: Int)
data class SeatView(
    val revision: Int, val turn: Int, val phase: Phase, val hand: List<Int>,
    val legal: List<Int>, val trick: List<Played>, val last: List<Played>,
    val counts: List<Int>, val wins: List<Int>, val trump: Int, val contract: Int,
    val bid: Negotiation?, val commitments: List<Int?>, val caller: Int,
    val points: List<Int>, val scores: List<Int>?
)

object Tricks {
    val suits = listOf("♠", "♥", "♦", "♣")
    val ranks = (2..10).map { it.toString() } + listOf("J", "Q", "K", "A")
    fun face(card: Int) = ranks[card % 13] + suits[card / 13]
    fun power(card: Int, lead: Int, trump: Int) = (when (card / 13) {
        trump -> 26
        lead -> 13
        else -> 0
    }) + card % 13
    fun points(card: Int) = when (card % 13) { 3 -> 5; 8, 12 -> 10; else -> 0 }
    fun hokmScore(team: Int, winner: Int, shutout: Boolean, rules: TableRules): List<Int> {
        require(team in 0..1 && winner in 0..1)
        val n = if (!shutout) 1 else if (team == winner) rules.sweep else rules.reverseSweep
        return List(2) { if (it == winner) n else 0 }
    }
}

/** A single deal. Only the host owns this object. Caller supplies a fresh, shuffled permutation. */
class CardTable(val rules: TableRules, deck: List<Int>, val leader: Int, val deal: Int = 0) {
    private val hands = List(4) { mutableListOf<Int>() }
    private val kitty = mutableListOf<Int>()
    private val captured = List(2) { mutableListOf<Int>() }
    private val passed = mutableSetOf<Int>()
    private val trick = mutableListOf<Played>()
    private var last = emptyList<Played>()
    private val wins = mutableListOf(0, 0)
    private var caller = leader
    private var trump = -1
    private var contract = 0
    private var phase = when (rules.game) {
        TableGame.SHALAM -> Phase.AUCTION
        TableGame.MENFI -> Phase.ESTIMATE
        TableGame.HOKM -> Phase.TRUMP
    }
    private var agreement: Negotiation? = null
    private val bids = MutableList<Int?>(2) { null }
    private var points = mutableListOf(0, 0)
    private var scores: List<Int>? = null
    var revision = 0
        private set
    var turn = leader
        private set
    private fun next(s: Int) = (s + rules.step + 4) % 4
    private fun mate(s: Int) = (s + 2) % 4

    init {
        require(leader in 0..3 && deck.sorted() == (0..51).toList())
        val shalam = rules.game == TableGame.SHALAM
        deck.forEachIndexed { index, card ->
            if (shalam && index >= 48) kitty.add(card)
            else hands[(leader + (index % 4) * rules.step + 4) % 4].add(card)
        }
        if (rules.game == TableGame.MENFI || rules.game == TableGame.HOKM && rules.fixedSpades) {
            trump = 0
            if (rules.game == TableGame.HOKM) phase = Phase.PLAY
        }
    }

    private fun legal(): List<Int> = when (phase) {
        Phase.AUCTION -> listOf(0) + (maxOf(contract + 5, 80)..175 step 5)
        Phase.DISCARD -> hands[turn].sorted()
        Phase.TRUMP -> (0..3).toList()
        Phase.ESTIMATE -> {
            val max = 26 - (agreement?.first?.halves ?: 0)
            (if (rules.maybeHalf <= max) listOf(-1) else emptyList()) + (0..max)
        }
        Phase.AGREE -> (3..13).toList()
        Phase.PLAY -> {
            val lead = trick.firstOrNull()?.card?.div(13)
            hands[turn].filter { it / 13 == lead }.ifEmpty { hands[turn] }.sorted()
        }
        Phase.END -> emptyList()
    }

    fun view(seat: Int): SeatView {
        require(seat in 0..3)
        val choosing = rules.game == TableGame.HOKM && phase == Phase.TRUMP
        val privateCards = if (choosing) hands[seat].take(5) else hands[seat]
        return SeatView(revision, turn, phase, privateCards.sorted(), if (seat == turn) legal() else emptyList(),
            trick.toList(), last, hands.map { if (choosing) 5 else it.size }, wins.toList(), trump, contract,
            agreement.takeIf { seat % 2 == turn % 2 }, bids.toList(), caller, points.toList(), scores)
    }

    /** Reject stale and out-of-turn input before mutation. Timeout is a host event, never a player value. */
    @Synchronized internal fun revise(seat: Int, expected: Int, halves: Int) {
        require(phase == Phase.AGREE && seat == turn && expected == revision)
        val a = requireNotNull(agreement)
        require(halves in -1..26 && a.edits < 4)
        val updated = if (halves == -1) Estimate(rules.maybeHalf,true) else Estimate(halves)
        require(updated.halves + requireNotNull(a.teammate(seat)).halves <= 26)
        require(updated != a.mine(seat))
        // An edit never accepts an outstanding suggestion or restarts the agreement clock.
        val next = if (seat == a.firstSeat) a.copy(first=updated) else a.copy(second=updated)
        agreement = next.copy(proposal=null, edits=a.edits+1)
        revision++
    }

    @Synchronized fun move(seat: Int, expected: Int, value: Int) {
        require(expected == revision && seat == turn && value in legal())
        when (phase) {
            Phase.AUCTION -> auction(value)
            Phase.DISCARD -> {
                hands[turn].remove(value)
                captured[turn % 2].add(value)
                if (hands[turn].size == 12) phase = Phase.TRUMP
            }
            Phase.TRUMP -> { trump = value; phase = Phase.PLAY }
            Phase.ESTIMATE -> estimate(if (value == -1) Estimate(rules.maybeHalf, true) else Estimate(value))
            Phase.AGREE -> {
                val a = requireNotNull(agreement)
                when {
                    rules.mode == BidMode.CAPTAIN || value == a.proposal -> commit(value)
                    a.proposals >= rules.maxProposals -> commit(a.fallback)
                    else -> { agreement = a.copy(proposal=value,proposals=a.proposals+1); turn = mate(turn) }
                }
            }
            Phase.PLAY -> play(value)
            Phase.END -> error("finished")
        }
        revision++
    }

    @Synchronized internal fun expire(expected: Int) {
        require(revision == expected && phase == Phase.AGREE)
        commit(requireNotNull(agreement).fallback)
        revision++
    }

    private fun estimate(e: Estimate) {
        val a = agreement
        if (a == null) { agreement = Negotiation(e,null,null,rules.halfRule,turn); turn = mate(turn); return }
        agreement = a.copy(second = e)
        when (rules.mode) {
            BidMode.AUTO -> commit(agreement!!.fallback)
            BidMode.CAPTAIN -> { if (deal % 2 == 0) turn = mate(turn); phase = Phase.AGREE }
            BidMode.BOTH -> phase = Phase.AGREE
        }
    }

    private fun commit(number: Int) {
        bids[turn % 2] = number
        agreement = null
        if (bids.contains(null)) { turn = next(leader); phase = Phase.ESTIMATE }
        else { turn = leader; phase = Phase.PLAY }
    }

    private fun auction(value: Int) {
        if (value == 0) passed.add(turn) else { contract = value; caller = turn }
        if (passed.size == 4) { scores = listOf(0, 0); phase = Phase.END; return }
        if (contract == 175 || contract > 0 && passed.size == 3) {
            turn = caller
            hands[caller].addAll(kitty)
            kitty.clear()
            phase = Phase.DISCARD
        } else do { turn = next(turn) } while (turn in passed)
    }

    private fun play(card: Int) {
        hands[turn].remove(card)
        trick.add(Played(turn, card))
        if (trick.size < 4) { turn = next(turn); return }
        val lead = trick.first().card / 13
        turn = trick.maxBy { Tricks.power(it.card, lead, trump) }.seat
        val team = turn % 2
        wins[team]++
        captured[team].addAll(trick.map { it.card })
        last = trick.toList()
        trick.clear()
        if (rules.game == TableGame.HOKM && wins[team] == 7) {
            scores = Tricks.hokmScore(caller % 2, team, wins[1 - team] == 0, rules)
        } else if (rules.game == TableGame.MENFI && wins.sum() == 13) {
            scores = List(2) { i ->
                val bid = requireNotNull(bids[i])
                if (wins[i] >= bid) MenfiEngine.successScore(bid) else MenfiEngine.failureScore(bid)
            }
        } else if (rules.game == TableGame.SHALAM && wins.sum() == 12) {
            // The four discards count as one five-point packet for the contractor.
            for (i in 0..1) points[i] = captured[i].size / 4 * 5 + captured[i].sumOf(Tricks::points)
            check(points.sum() == 165)
            val kind = when (contract) {
                175 -> RoundKind.SHALAM_DOUBLE_SHELEM
                170 -> RoundKind.SHALAM_SHELEM
                else -> RoundKind.SHALAM_HAND
            }
            val round = Round(kind, emptyList(), contractTeam = caller % 2, bid = minOf(contract, 165),
                taken = points[1 - caller % 2])
            scores = ShalamEngine.scoreRound(round, ShalamRules(), listOf(0, 0))
        }
        if (scores != null) phase = Phase.END
    }

    internal fun referee(winner: Int, shutout: Boolean) {
        require(revision == 0 && rules.game == TableGame.HOKM)
        scores = Tricks.hokmScore(leader % 2, winner, shutout, rules)
        phase = Phase.END
        revision++
    }

    internal fun inventory() = hands.flatten() + kitty + captured.flatten() + trick.map { it.card }
}

/** Decisions take a seat observation only. No deck, seed or hidden hands are available here. */
object TableBot {
    fun choose(v: SeatView): Int {
        val strong = v.hand.count { it % 13 >= 10 }
        return when (v.phase) {
            Phase.TRUMP -> v.legal.maxBy { suit -> v.hand.filter { it / 13 == suit }.sumOf { 13 + it % 13 } }
            Phase.DISCARD -> v.legal.minBy { it % 13 }
            Phase.AUCTION -> v.legal.firstOrNull { it > 0 && it <= 75 + strong * 5 } ?: 0
            Phase.ESTIMATE -> v.legal.last { it in 0..(strong + v.hand.count { it / 13 == v.trump }) }
            Phase.AGREE -> requireNotNull(v.bid).let { it.proposal ?: it.fallback }
            Phase.PLAY -> {
                val cheap = v.legal.minBy { it % 13 + if (it / 13 == v.trump) 13 else 0 }
                if (v.trick.isEmpty()) return v.legal.firstOrNull { it % 13 == 12 } ?: cheap
                fun power(c: Int) = Tricks.power(c, v.trick.first().card / 13, v.trump)
                val best = v.trick.maxBy { power(it.card) }
                if (best.seat % 2 == v.turn % 2) cheap
                else v.legal.filter { power(it) > power(best.card) }.minByOrNull(::power) ?: cheap
            }
            Phase.END -> error("finished")
        }
    }
}
