package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject

/** A private local save. Prior deals retain only public results and played cards. */
class TableMatch(
    val rules: TableRules, names: List<String>, bots: List<Boolean>,
    val practice: Boolean, val manual: Boolean = false,
    val id: String = java.util.UUID.randomUUID().toString(),
    initialDeck: List<Int> = rules.deck.shuffled(), first: Int = 0, avatars: List<Int> = List(4) { 10001+it },
    val skill: Skill = Skill.NORMAL, val network:Boolean=false, val opening:List<Int> = emptyList()
) {
    var names = names.toList()
        private set
    var bots = bots.toList()
        private set
    var avatars = avatars.toList()
        private set
    internal var rosterLocked = false
        private set

    /** Change only the public roster of an untouched local room. The shuffled
     * cards and match identity stay unchanged. Callers must revoke all invitations. */
    internal fun changePortrait(seat:Int,picture:Int) {
        require(!network && seat in avatars.indices)
        avatars=avatars.toMutableList().apply { set(seat,picture) }
    }

    internal fun configureLobby(names: List<String>, avatars: List<Int>, bots: List<Boolean>) {
        require(network && !rosterLocked && round == 1 && events.isEmpty() && table.revision == 0 && controllers == this.bots)
        require(names.size == 4 && names.all { it.isNotBlank() && it.length <= 40 } && names.toSet().size == 4)
        require(avatars.size == 4 && bots.size == 4 && !bots[0] && bots.count { !it } >= 2)
        this.names = names.toList()
        this.avatars = avatars.toList()
        this.bots = bots.toList()
        bots.forEachIndexed { i,b -> publicSeats[i] = b }
    }
    internal fun lockRoster() { require(network); rosterLocked = true }

    private var deck = initialDeck.toList()
    private val events = mutableListOf<Int>()
    // A replacement takes control from this event boundary onwards. Keep the original
    // roster for consent: taking over a seat never makes a human estimate public.
    private val coveredAt = MutableList(4) { -1 }
    internal val controllers: List<Boolean> get() = List(4) { bots[it] || coveredAt[it] >= 0 }

    /** Called by the host after the disconnected guest's replacement has been agreed. */
    @Synchronized internal fun cover(seat: Int) {
        require(network && seat in 1..3 && !controllers[seat] && !complete)
        coveredAt[seat] = events.size
    }

    private val publicSeats=bots.toMutableList()
    internal fun estimatesFor(viewer:Int):List<Estimate?> {
        require(!network && viewer in 0..3)
        return table.localEstimates(viewer,publicSeats)
    }

    /** Validate the whole selection before writing any event. Old partial saves
     * only need the remaining cards. Reuse the existing single-card replay format. */
    @Synchronized internal fun discard(seat:Int,expected:Int,cards:List<Int>) {
        val v=table.view(seat)
        require(!network && v.phase==Phase.DISCARD && seat==v.turn && expected==v.revision)
        require(cards.size==v.hand.size-12 && cards.distinct().size==cards.size && cards.all { it in v.legal })
        cards.forEach { move(seat,table.revision,it) }
    }
    internal fun announcements() = table.announcements(publicSeats)
    private val played = mutableListOf<PublicDeal>()
    internal fun review(at:Long=System.currentTimeMillis()):CourtReview {
        val finished=if(table.view(0).phase==Phase.END) listOf(PublicDeal.from(this)) else emptyList()
        return CourtReview(id,rules.game,names,ledger(),played+finished,highWins,at,when {
            practice -> ClubMode.PRACTICE
            manual -> ClubMode.PAPER
            controllers.any { it } -> ClubMode.ROBOT
            else -> ClubMode.HUMAN
        },avatars.toList())
    }
    private fun previous()=List(2) { team -> history.sumOf { it[team] } }
    private val history = mutableListOf<List<Int>>()
    var table = CardTable(rules, deck, first)
        private set
    var remaining = rules.timeout
        private set
    private var extensions=0
    val target get()=rules.menfi.totalHands+extensions
    internal val overshot get()=manual && rules.exactHokm && totals.max()>rules.hokmTarget
    val highWins get()=when(rules.game) {
        TableGame.MENFI -> rules.menfi.highWins
        TableGame.HOKM -> !overshot
        else -> true
    }
    val round get() = history.size + 1
    internal val concealed get()=rules.game==TableGame.MENFI && rules.menfi.hidden && !complete
    val totals get() = List(2) { i -> history.sumOf { it[i] } + (table.view(0).scores?.get(i) ?: 0) }
    val complete: Boolean get() = table.view(0).scores != null && when (rules.game) {
        TableGame.HOKM -> totals.max() >= rules.hokmTarget
        TableGame.SHALAM -> ShalamEngine.isComplete(totals, rules.shalam.scoreRules())
        TableGame.MENFI -> MenfiEngine.isComplete(round,totals,rules.menfi.copy(extraHands=target-rules.menfi.hands))
    }
    fun ledger(): List<List<Int>> = history.toList() + listOfNotNull(table.view(0).scores)
    fun team(i: Int) = "${names[i]} و ${names[i + 2]}"
    init {
        require(opening.isEmpty() || (!manual && rules.game==TableGame.HOKM && FirstAce.owner(opening,rules.step)==first))
        require(avatars.size==4)
        require(!network || !manual && !practice && !bots.first() && bots.count { !it }>=2)
        require(names.size == 4 && names.all { it.isNotBlank() && it.length <= 40 })
        require(bots.size == 4 && !bots.all { it })
        require(!manual || rules.game == TableGame.HOKM && bots.none { it })
    }
    fun move(seat: Int, expected: Int, value: Int, announce:Boolean=false) {
        require(!manual)
        val before = table.view(seat).phase
        require(!announce || before==Phase.ESTIMATE && !controllers[seat])
        table.move(seat, expected, value)
        if(before==Phase.ESTIMATE) publicSeats[seat]=bots[seat] || announce
        if (before != Phase.AGREE) remaining = rules.timeout
        events.add(if(announce) ANNOUNCE_BASE+value else value)
    }
    fun revise(seat: Int, expected: Int, halves: Int) {
        require(!manual && seat in 0..3 && coveredAt[seat] < 0)
        table.revise(seat,expected,halves)
        // An amended private estimate is never made public by the earlier consent.
        publicSeats[seat]=bots[seat]
        events.add(EDIT_BASE + halves)
    }
    fun second() {
        if (table.view(0).phase == Phase.AGREE && --remaining <= 0) {
            table.expire(table.revision)
            events.add(TIMEOUT)
            remaining = rules.timeout
        }
    }
    // Only the two winning sides are recorded, never a fictional seat or card.
    internal var tally = HokmTally()
        private set
    internal val canUndoTrick get() = manual && (tally.order.isNotEmpty() ||
        table.revision==0 && played.lastOrNull()?.tally!=null)

    internal fun recordTrick(team:Int) {
        require(manual && table.revision==0)
        val next=tally.add(team)
        next.winner?.let { commitReferee(it,next.shutout) }
        tally=next
    }

    internal fun undoTrick() {
        require(canUndoTrick)
        var leader=table.leader
        if(tally.order.isEmpty()) {
            // Recover the actual ruler even if the previous sweep changed the lead.
            val last=played.removeAt(played.lastIndex)
            history.removeAt(history.lastIndex)
            leader=last.first
            tally=requireNotNull(last.tally)
        }
        if(tally.winner!=null) {
            events.clear()
            table=CardTable(rules,deck,leader,history.size,previous())
        }
        tally=HokmTally(tally.order.dropLast(1))
    }

    // A referee records one real result, not a series of invented card tricks.
    internal val manualSweep:Boolean? get()=if(manual) events.singleOrNull()?.let { it>=2 } else null
    internal val canUndoResult get()=manual && (events.isNotEmpty() || played.isNotEmpty() || tally.order.isNotEmpty())
    internal val lastManualSweep get()=manualSweep ?: played.lastOrNull()?.manualSweep
    internal val lastRuler get()=if(events.isNotEmpty()) table.leader else played.lastOrNull()?.first

    internal fun awardHokm(team:Int,sweep:Boolean) {
        require(manual && team in 0..1 && table.revision==0)
        referee(team,sweep)
        if(!complete) nextDeal()
    }

    internal fun undoResult() {
        require(canUndoResult)
        if(tally.order.isNotEmpty() && tally.winner==null) {
            undoTrick()
            return
        }
        var ruler=table.leader
        if(events.isEmpty()) {
            ruler=played.removeAt(played.lastIndex).first
            history.removeAt(history.lastIndex)
        }
        events.clear()
        tally=HokmTally()
        table=CardTable(rules,deck,ruler,history.size,previous())
    }

    fun referee(winner: Int, shutout: Boolean) {
        require(tally.order.isEmpty())
        commitReferee(winner,shutout)
    }

    private fun commitReferee(winner:Int, shutout:Boolean) {
        require(manual && table.revision == 0)
        table.referee(winner, shutout)
        events.add(winner + if (shutout) 2 else 0)
    }
    fun nextDeal() {
        val v = table.view(0)
        require(v.phase == Phase.END && !complete)
        if(rules.game==TableGame.MENFI && round>=target) extensions+=rules.menfi.tieExtraHands
        played.add(PublicDeal.from(this))
        if(manual) tally=HokmTally()
        history.add(requireNotNull(v.scores))
        val keep = rules.game == TableGame.HOKM && v.scores[table.leader % 2] > 0
        val leader = when {
            keep -> table.leader
            rules.game==TableGame.HOKM -> rules.nextHokmRuler(table.leader)
            else -> (table.leader + rules.step + 4) % 4
        }
        deck = rules.deck.shuffled()
        table = CardTable(rules, deck, leader, history.size, previous())
        events.clear()
        for(i in bots.indices) {
            publicSeats[i]=bots[i]
            if (coveredAt[i] >= 0) coveredAt[i] = 0
        }
        remaining = rules.timeout
    }
    fun encode(): String = JSONObject().put("schema", 1).put("explicitKitty",true).put("id", id)
        .put("menfiRules",GameCodec.encodeRules(GameRules(menfi=rules.menfi)).getJSONObject("menfi"))
        .put("extensions",extensions)
        .put("shalamRules",rules.shalam.save()).put("game", rules.game.name).put("fixed", rules.fixedSpades).put("step", rules.step)
        .put("mode", rules.mode.name).put("maybe", rules.maybeHalf).put("timeout", rules.timeout)
        .put("halfRule",rules.halfRule.name).put("maxProposals",rules.maxProposals)
        .apply { if(manual) {
            put("hokmSeats",JSONArray(rules.hokmSeats))
            if(rules.exactHokm) put("exactHokm",true)
        } }
        .put("target", rules.hokmTarget).put("sweep", rules.sweep).put("reverse", rules.reverseSweep)
        .put("network",network).put("rosterLocked",rosterLocked).put("skill",skill.name).put("avatars",JSONArray(avatars)).put("players", JSONArray(names)).put("bots", JSONArray(bots)).put("practice", practice)
        .put("manual", manual).put("deck", JSONArray(deck)).put("leader", table.leader)
        .apply{if(opening.isNotEmpty() && round==1)put("opening",JSONArray(opening))}
        .put("played",JSONArray(played.map { it.encode() }))
        .put("history", JSONArray(history.map { JSONArray(it) })).put("events", JSONArray(events))
        .apply { if (coveredAt.any { it >= 0 }) put("coveredAt", JSONArray(coveredAt)) }
        .apply { if(manual && tally.order.isNotEmpty()) put("hokmTricks",tally.order) }
        .put("remaining", remaining).toString()

    companion object {
        private const val TIMEOUT = -2
        private const val EDIT_BASE = 300
        private const val ANNOUNCE_BASE = 400
        fun decode(raw: String): TableMatch {
            require(raw.length <= 512_000)
            val j = JSONObject(raw)
            require(j.getInt("schema") == 1)
            val rules = TableRules(TableGame.valueOf(j.getString("game")), j.getBoolean("fixed"), j.getInt("step"),
                BidMode.valueOf(j.getString("mode")), j.getInt("maybe"), j.getInt("timeout"),
                j.getInt("target"), j.getInt("sweep"), j.getInt("reverse"),
                HalfRule.valueOf(j.optString("halfRule",HalfRule.FLOOR.name)), j.optInt("maxProposals",4),ShalamTable.load(j.optJSONObject("shalamRules")),
                j.optJSONObject("menfiRules")?.let { GameCodec.decodeRules(JSONObject().put("menfi",it)).menfi }
                    ?: MenfiRules(tieExtraHands=1),exactHokm=j.optBoolean("exactHokm",false),
                hokmSeats=j.optJSONArray("hokmSeats")?.points() ?: listOf(3,2,1,0))
            val deck = j.getJSONArray("deck")
            val leader = j.getInt("leader")
            val m = TableMatch(rules, List(4) { j.getJSONArray("players").getString(it) },
                List(4) { j.getJSONArray("bots").getBoolean(it) }, j.getBoolean("practice"),
                j.getBoolean("manual"), j.getString("id"), List(52) { deck.getInt(it) }, leader,
                List(4) { j.optJSONArray("avatars")?.getInt(it) ?: (10001+it) },
                Skill.valueOf(j.optString("skill", Skill.NORMAL.name)),j.optBoolean("network",false),j.optJSONArray("opening")?.points().orEmpty())
            val rows = j.getJSONArray("history")
            repeat(rows.length()) { i -> m.history.add(List(2) { rows.getJSONArray(i).getInt(it) }) }
            j.optJSONArray("played")?.let { deals ->
                require(deals.length()<=rows.length())
                repeat(deals.length()) { i ->
                    val deal=PublicDeal.read(deals.getJSONObject(i),rules.game)
                    require(deal.number==rows.length()-deals.length()+i+1)
                    deal.tally?.let {
                        require(m.manual)
                        val score=Tricks.hokmScore(deal.first%2,requireNotNull(it.winner),it.shutout,rules)
                        require(score==m.history[deal.number-1])
                    }
                    deal.manualSweep?.let { sweep ->
                        require(m.manual)
                        val score=m.history[deal.number-1]
                        require(score==Tricks.hokmScore(deal.first%2,score.indexOfFirst { it>0 },sweep,rules))
                    }
                    m.played.add(deal)
                }
            }
            m.extensions=j.optInt("extensions",maxOf(0,m.round-rules.menfi.totalHands))
            require(m.extensions in 0..(m.round*40))
            m.table = CardTable(rules, m.deck, leader, m.history.size,m.previous())
            val moves = j.getJSONArray("events")
            require(moves.length() <= 150)
            // Older saves put the four cards into the caller's hand as part of the closing bid.
            val legacyKitty=!j.optBoolean("explicitKitty",false)
            val cover = if (!j.has("coveredAt")) null else {
                val a = requireNotNull(j.optJSONArray("coveredAt"))
                require(!legacyKitty && m.network && a.length() == 4)
                List(4) { seat ->
                    val index = a.get(seat)
                    require(index is Int && index in -1..moves.length())
                    index
                }
            }
            fun applyCover(index: Int) {
                cover?.forEachIndexed { seat, at -> if (at == index) m.cover(seat) }
            }
            repeat(moves.length()) {
                applyCover(it)
                val value = moves.getInt(it)
                when {
                    m.manual -> { require(value in 0..3); m.referee(value % 2, value >= 2) }
                    value in (ANNOUNCE_BASE-1)..(ANNOUNCE_BASE+26) -> m.move(m.table.turn,m.table.revision,value-ANNOUNCE_BASE,true)
                    value in (EDIT_BASE-1)..(EDIT_BASE+26) -> m.revise(m.table.turn,m.table.revision,value-EDIT_BASE)
                    value == TIMEOUT -> { m.table.expire(m.table.revision); m.events.add(value) }
                    else -> {
                        val phase=m.table.view(0).phase
                        if(phase==Phase.ESTIMATE && value==1 && rules.maybeHalf==1) {
                            m.table.replayNumericHalf()
                            m.events.add(value)
                        } else m.move(m.table.turn,m.table.revision,value)
                        if(legacyKitty && phase==Phase.AUCTION && m.table.view(0).phase==Phase.PICKUP)
                            m.move(m.table.turn,m.table.revision,TAKE_KITTY)
                    }
                }
            }
            // A disconnect can leave the host checkpointed before the bot's first action.
            applyCover(moves.length())
            if(j.has("hokmTricks")) {
                require(m.manual)
                val tally=HokmTally(j.getString("hokmTricks"))
                val event=tally.winner?.let { it+if(tally.shutout)2 else 0 }
                require(m.events==listOfNotNull(event))
                m.tally=tally
            }
            m.remaining = j.getInt("remaining").also { require(it in 1..rules.timeout) }
            if(j.optBoolean("rosterLocked",false)) m.lockRoster()
            return m
        }
    }
}
