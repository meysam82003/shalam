package com.meysam.divanemtiaz

/** IDs 0..51 are suit * 13 + rank, from two to ace. The deck never enters a SeatView. */
enum class TableGame(val title: String) { HOKM("حکم"), MENFI("منفی"), SHALAM("شلم") }
enum class Phase { AUCTION, PICKUP, DISCARD, TRUMP, ESTIMATE, AGREE, PLAY, END }
enum class BidMode(val title: String) { BOTH("توافق دوطرفه"), CAPTAIN("کاپیتان چرخشی"), AUTO("خودکار") }

enum class HalfRule(val title: String) { FLOOR("رو به پایین"), CEIL("رو به بالا") }

data class ShalamTable(
    val joker:Boolean=false, val positiveOnly:Boolean=false, val packet:Int=1,
    val target:Int=if(joker) 1200 else 1165, val minimum:Int=if(joker) 100 else 80,
    val doubles:Int=DoubleType.NEGATIVE, val contractOnly:Boolean=false, val blackTwos:Boolean=true,
    val limitEnabled:Boolean=false, val limit:Int=1000, val allowFailed:Boolean=true
) {
    val maximum get()=if(joker) 200 else 165
    val deck get()=if (!joker) (0..51).toList() else (0..51).filterNot {
        it in (if(blackTwos) listOf(0,39) else listOf(13,26))
    } + listOf(52,53)
    init {
        require(packet in listOf(1,4,6,12) && target in 400..2800)
        require(minimum in 50..maximum && minimum%5==0)
        require(doubles in listOf(DoubleType.POSITIVE,DoubleType.NEGATIVE,DoubleType.DISABLED))
    }
    fun scoreRules() = ShalamRules(joker= joker,endPoint=target,
        mode=if(joker) ShalamModeRules.JOKER else ShalamModeRules.NO_JOKER,
        doubleType=doubles,contractOnly=contractOnly,highLimitEnabled=limitEnabled,highLimit=limit,loserPointsAboveLimit=allowFailed,
        dealType=if(positiveOnly) DealType.TWELVE_POSITIVE_ONLY else DealType.TWELVE)
    fun save() = org.json.JSONObject().put("joker",joker).put("positive",positiveOnly)
        .put("packet",packet).put("target",target).put("floor",minimum).put("doubles",doubles)
        .put("capEnabled",limitEnabled).put("cap",limit).put("failed",allowFailed)
        .put("caller",contractOnly).put("black",blackTwos)
    companion object {
        fun load(j:org.json.JSONObject?) = if(j==null) ShalamTable() else ShalamTable(j.getBoolean("joker"),
            j.getBoolean("positive"),j.getInt("packet"),j.getInt("target"),j.getInt("floor"),
            j.getInt("doubles"),j.getBoolean("caller"),j.getBoolean("black"),
            j.optBoolean("capEnabled",false),j.optInt("cap",1000),j.optBoolean("failed",true))
    }
}

data class TableRules(
    val game: TableGame, val fixedSpades: Boolean = false, val step: Int = 1,
    val mode: BidMode = BidMode.BOTH, val maybeHalf: Int = 1, val timeout: Int = 20,
    val hokmTarget: Int = 7, val sweep: Int = 2, val reverseSweep: Int = 3,
    val halfRule: HalfRule = HalfRule.FLOOR, val maxProposals: Int = 4, val shalam:ShalamTable=ShalamTable(),
    val menfi:MenfiRules=MenfiRules(), val exactHokm:Boolean=false,
    val hokmSeats:List<Int> = listOf(3,2,1,0) // physical left, top, right, bottom
) {
    fun nextHokmRuler(seat:Int)=hokmSeats[(hokmSeats.indexOf(seat)-step+4)%4]
    val deck get()=if(game==TableGame.SHALAM) shalam.deck else (0..51).toList()
    init {
        require(hokmSeats.size==4 && hokmSeats.toSet()==setOf(0,1,2,3) && hokmSeats[0]%2==hokmSeats[2]%2)
        require(maxProposals in 1..8)
        require(menfi.hands in 1..40 && menfi.tieExtraHands in 1..40)
        require(step == 1 || step == -1)
        require(maybeHalf in 0..2 && timeout in 5..120)
        require(hokmTarget in 1..21 && sweep in 1..7 && reverseSweep in 1..7)
    }
}

const val TAKE_KITTY = -3

/** The UI uses a single half-step entry. Keep legacy numeric estimates readable. */
fun estimateChoices(max:Int,maybe:Int=1):List<Int> {
    require(max in 0..26 && maybe in 0..2)
    return listOf(0) + (if(maybe<=max) listOf(-1) else emptyList()) +
        (1..max).filterNot { it==1 && maybe==1 }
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
data class WonTrick(val cards:List<Played>,val winner:Int) {
    companion object {
        fun read(cards:List<Played>,trump:Int):WonTrick {
            require(cards.size==4 && cards.map { it.seat }.toSet()==setOf(0,1,2,3))
            val lead=Tricks.suit(cards.first().card,trump)
            return WonTrick(cards,cards.maxBy { Tricks.power(it.card,lead,trump) }.seat)
        }
    }
}

data class SeatView(
    val revision: Int, val turn: Int, val phase: Phase, val hand: List<Int>,
    val legal: List<Int>, val trick: List<Played>, val last: List<Played>,
    val counts: List<Int>, val wins: List<Int>, val trump: Int, val contract: Int,
    val bid: Negotiation?, val commitments: List<Int?>, val caller: Int,
    val points: List<Int>, val scores: List<Int>?,
    val exposed: List<Played> = emptyList(), val step:Int=1, val deckIds:List<Int> = (0..51).toList(),
    val archive:List<WonTrick> = emptyList()
) {
    val bySeat get()=List(4) { seat -> archive.count { it.winner==seat } }
    fun needed(team:Int)=commitments[team]?.let { maxOf(0,it-wins[team]) }
    fun unreachable(team:Int)=(needed(team)?:0)>13-wins.sum()
}

object Tricks {
    val suits = listOf("♠", "♥", "♦", "♣")
    val ranks = (2..10).map { it.toString() } + listOf("J", "Q", "K", "A")
    fun face(card:Int) = if(card>=52) TableDesign.spoken(card) else ranks[card%13] + suits[card/13]
    fun suit(card:Int,trump:Int) = if(card>=52) trump else card/13
    fun power(card: Int, lead: Int, trump: Int) = if(card>=52) card else (when (card / 13) {
        trump -> 26
        lead -> 13
        else -> 0
    }) + card % 13
    fun points(card: Int) = if(card==52) 15 else if(card==53) 20 else when (card % 13) { 3 -> 5; 8, 12 -> 10; else -> 0 }
    fun hokmScore(team: Int, winner: Int, shutout: Boolean, rules: TableRules): List<Int> {
        require(team in 0..1 && winner in 0..1)
        val n = if (!shutout) 1 else if (team == winner) rules.sweep else rules.reverseSweep
        return List(2) { if (it == winner) n else 0 }
    }
}

/** A single deal. Only the host owns this object. Caller supplies a fresh, shuffled permutation. */
class CardTable(val rules: TableRules, deck: List<Int>, val leader: Int, val deal: Int = 0,
    private val totalsBefore:List<Int> = listOf(0,0)) {
    private val universe=rules.deck
    private val hands = List(4) { mutableListOf<Int>() }
    private val exposed=mutableListOf<Played>()
    private val kitty = mutableListOf<Int>()
    private val captured = List(2) { mutableListOf<Int>() }
    // Replayed by TableMatch.decode together with the original moves.
    private val calls=mutableListOf<Pair<Int,Int>>()
    internal val auctionCalls get() = calls.toList()
    internal fun localEstimates(viewer:Int,public:List<Boolean>):List<Estimate?> = List(4) { seat ->
        val pair=agreement
        when {
            seat%2!=viewer%2 && !(public[seat] && public[mate(seat)]) -> null
            pair!=null && pair.firstSeat%2==seat%2 -> pair.mine(seat)
            else -> declared[seat]
        }
    }
    private val passed = mutableSetOf<Int>()
    private val trick = mutableListOf<Played>()
    private val declared=MutableList<Estimate?>(4){null}
    /** A public announcement is separate from negotiation. Do not expose a partner by inference. */
    internal fun announcements(optedIn:List<Boolean>):List<Estimate?> {
        if(bids.any { it==null }) return List(4){null}
        return declared.mapIndexed { seat,e -> e.takeIf { optedIn[seat] && optedIn[mate(seat)] } }
    }
    private val archive=mutableListOf<WonTrick>()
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
        require(leader in 0..3 && deck.sorted() == universe)
        val shalam = rules.game == TableGame.SHALAM
        deck.forEachIndexed { index, card ->
            if (shalam && index >= 48) kitty.add(card)
            else {
                val seat = if(shalam) (index/rules.shalam.packet)%4 else index%4
                hands[(leader + seat * rules.step + 4) % 4].add(card)
            }
        }
        if (rules.game == TableGame.MENFI || rules.game == TableGame.HOKM && rules.fixedSpades) {
            trump = 0
            if (rules.game == TableGame.HOKM) phase = Phase.PLAY
        }
    }

    private fun legal(): List<Int> = when (phase) {
        Phase.AUCTION -> listOf(0) + (maxOf(contract + 5, rules.shalam.minimum)..rules.shalam.maximum+10 step 5)
        Phase.PICKUP -> listOf(TAKE_KITTY)
        Phase.DISCARD -> hands[turn].sorted()
        Phase.TRUMP -> (0..3).toList()
        Phase.ESTIMATE -> {
            val max = 26 - (agreement?.first?.halves ?: 0)
            estimateChoices(max,rules.maybeHalf)
        }
        Phase.AGREE -> (3..13).toList()
        Phase.PLAY -> {
            val lead = trick.firstOrNull()?.let { Tricks.suit(it.card,trump) }
            hands[turn].filter { Tricks.suit(it,trump) == lead }.ifEmpty { hands[turn] }.sorted()
        }
        Phase.END -> emptyList()
    }

    fun view(seat: Int): SeatView {
        require(seat in 0..3)
        val choosing = rules.game == TableGame.HOKM && phase == Phase.TRUMP
        val privateCards = if (choosing) hands[seat].take(5) else hands[seat]
        return SeatView(revision, turn, phase, privateCards.sorted(), if (seat == turn) legal() else emptyList(),
            trick.toList(), last, hands.map { if (choosing) 5 else it.size }, wins.toList(), trump, contract,
            agreement.takeIf { seat % 2 == turn % 2 }, bids.toList(), caller, points.toList(), scores, exposed.toList(), rules.step, universe.toList(),archive.toList())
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

    /** Only for replaying a historical numeric half. Changing that number to "maybe"
     * was a valid edit which also revoked the outstanding offer and consumed an edit. */
    @Synchronized internal fun replayNumericHalf() {
        require(phase==Phase.ESTIMATE && rules.maybeHalf==1 && -1 in legal())
        estimate(Estimate(1))
        revision++
    }

    @Synchronized fun move(seat: Int, expected: Int, value: Int) {
        require(expected == revision && seat == turn && value in legal())
        when (phase) {
            Phase.AUCTION -> auction(value)
            Phase.PICKUP -> {
                check(turn==caller && kitty.size==4 && hands[turn].size==12)
                hands[turn].addAll(kitty)
                kitty.clear()
                phase=Phase.DISCARD
            }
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
        val final=requireNotNull(agreement)
        declared[final.firstSeat]=final.first
        declared[mate(final.firstSeat)]=requireNotNull(final.second)
        bids[turn % 2] = number
        agreement = null
        if (bids.contains(null)) { turn = next(leader); phase = Phase.ESTIMATE }
        else { turn = leader; phase = Phase.PLAY }
    }

    private fun auction(value: Int) {
        calls.add(turn to value)
        if (value == 0) passed.add(turn) else { contract = value; caller = turn }
        if (passed.size == 4) { scores = listOf(0, 0); phase = Phase.END; return }
        if (contract == rules.shalam.maximum+10 || contract > 0 && passed.size == 3) {
            turn = caller
            phase = Phase.PICKUP
        } else do { turn = next(turn) } while (turn in passed)
    }

    private fun play(card: Int) {
        hands[turn].remove(card)
        trick.add(Played(turn, card))
        exposed.add(trick.last())
        if (trick.size < 4) { turn = next(turn); return }
        val result=WonTrick.read(trick.toList(),trump)
        archive.add(result)
        turn=result.winner
        val team = turn % 2
        wins[team]++
        captured[team].addAll(trick.map { it.card })
        last = result.cards
        trick.clear()
        if (rules.game == TableGame.HOKM && wins[team] == 7) {
            scores = Tricks.hokmScore(caller % 2, team, wins[1 - team] == 0, rules)
        } else if (rules.game == TableGame.MENFI && wins.sum() == 13) {
            scores = List(2) { i ->
                val bid = requireNotNull(bids[i])
                if (wins[i] >= bid) MenfiEngine.successScore(bid,rules.menfi) else MenfiEngine.failureScore(bid,rules.menfi)
            }
        } else if (rules.game == TableGame.SHALAM && wins.sum() == 12) {
            // The four discards count as one five-point packet for the contractor.
            for (i in 0..1) points[i] = captured[i].size / 4 * 5 + captured[i].sumOf(Tricks::points)
            val limit=rules.shalam.maximum
            check(points.sum() == limit)
            val kind = when (contract) {
                limit+10 -> RoundKind.SHALAM_DOUBLE_SHELEM
                limit+5 -> RoundKind.SHALAM_SHELEM
                else -> RoundKind.SHALAM_HAND
            }
            val round = Round(kind, emptyList(), contractTeam = caller % 2, bid = minOf(contract, limit),
                taken = points[1 - caller % 2])
            scores = ShalamEngine.scoreRound(round, rules.shalam.scoreRules(), totalsBefore)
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
    /** Bid against a hand-dependent ceiling. No knowledge of the kitty or other hands. */
    internal fun bid(v:SeatView,advanced:Boolean=false):Int {
        val lengths=List(4) { suit -> v.hand.count { it/13==suit } }
        val high=v.hand.sumOf { c ->
            when {
                c>=52 -> 13
                c%13==12 -> 8
                c%13==11 -> if(lengths[c/13]>1) 5 else 2
                c%13==10 -> 2
                else -> 0
            }.toInt()
        }
        val longest=lengths.max()
        val shape=(longest-3)*5 + lengths.count { it<=1 }*3
        val controls=if(advanced) lengths.indices.maxOf { s ->
            v.hand.count { it/13==s && it%13>=10 } * 3
        } else 0
        val ceiling=(if(53 in v.deckIds) 89 else 79)+high+shape+controls
        val next=v.legal.firstOrNull { it>0 } ?: return 0
        if(next>ceiling || v.contract>0 && v.caller%2==v.turn%2) return 0
        // Open a strong hand above the minimum, then raise in legal increments.
        val aim=if(v.contract==0) maxOf(next,ceiling-10) else next
        return v.legal.last { it in 1..aim }
    }

    fun choose(v: SeatView): Int {
        val strong = v.hand.count { it>=52 || it % 13 >= 10 }
        return when (v.phase) {
            Phase.TRUMP -> v.legal.maxBy { suit -> v.hand.filter { it / 13 == suit }.sumOf { 13 + it % 13 } }
            Phase.PICKUP -> TAKE_KITTY
            Phase.DISCARD -> v.legal.minBy { if(it>=52) 100 else it%13 }
            Phase.AUCTION -> bid(v)
            Phase.ESTIMATE -> {
                val target=strong + v.hand.count { it / 13 == v.trump }
                if(target==1 && -1 in v.legal) -1 else v.legal.last { it in 0..target }
            }
            Phase.AGREE -> requireNotNull(v.bid).let { it.proposal ?: it.fallback }
            Phase.PLAY -> {
                val cheap = v.legal.minBy { it % 13 + if (it / 13 == v.trump) 13 else 0 }
                if (v.trick.isEmpty()) return v.legal.firstOrNull { it % 13 == 12 } ?: cheap
                fun power(c: Int) = Tricks.power(c, Tricks.suit(v.trick.first().card,v.trump), v.trump)
                val best = v.trick.maxBy { power(it.card) }
                if (best.seat % 2 == v.turn % 2) cheap
                else v.legal.filter { power(it) > power(best.card) }.minByOrNull(::power) ?: cheap
            }
            Phase.END -> error("finished")
        }
    }
}
