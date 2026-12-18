package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject

/** A private local save. Prior deals retain only public results and played cards. */
class TableMatch(
    val rules: TableRules, val names: List<String>, val bots: List<Boolean>,
    val practice: Boolean, val manual: Boolean = false,
    val id: String = java.util.UUID.randomUUID().toString(),
    initialDeck: List<Int> = rules.deck.shuffled(), first: Int = 0, val avatars: List<Int> = List(4) { 10001+it },
    val skill: Skill = Skill.NORMAL, val network:Boolean=false
) {
    private var deck = initialDeck.toList()
    private val events = mutableListOf<Int>()
    private val publicSeats=bots.toMutableList()
    internal fun announcements() = table.announcements(publicSeats)
    private val played = mutableListOf<PublicDeal>()
    internal fun review(at:Long=System.currentTimeMillis()):CourtReview {
        val finished=if(table.view(0).phase==Phase.END) listOf(PublicDeal.from(this)) else emptyList()
        return CourtReview(id,rules.game,names,ledger(),played+finished,highWins,at,when {
            practice -> ClubMode.PRACTICE
            manual -> ClubMode.PAPER
            bots.any { it } -> ClubMode.ROBOT
            else -> ClubMode.HUMAN
        })
    }
    private fun previous()=List(2) { team -> history.sumOf { it[team] } }
    private val history = mutableListOf<List<Int>>()
    var table = CardTable(rules, deck, first)
        private set
    var remaining = rules.timeout
        private set
    private var extensions=0
    val target get()=rules.menfi.totalHands+extensions
    val highWins get()=rules.game!=TableGame.MENFI || rules.menfi.highWins
    val round get() = history.size + 1
    val totals get() = List(2) { i -> history.sumOf { it[i] } + (table.view(0).scores?.get(i) ?: 0) }
    val complete: Boolean get() = table.view(0).scores != null && when (rules.game) {
        TableGame.HOKM -> totals.max() >= rules.hokmTarget
        TableGame.SHALAM -> ShalamEngine.isComplete(totals, rules.shalam.scoreRules())
        TableGame.MENFI -> MenfiEngine.isComplete(round,totals,rules.menfi.copy(extraHands=target-rules.menfi.hands))
    }
    fun ledger(): List<List<Int>> = history.toList() + listOfNotNull(table.view(0).scores)
    fun team(i: Int) = "${names[i]} و ${names[i + 2]}"
    init {
        require(avatars.size==4)
        require(!network || !manual && !practice && !bots.first() && bots.count { !it }>=2)
        require(names.size == 4 && names.all { it.isNotBlank() && it.length <= 40 })
        require(bots.size == 4 && !bots.all { it })
        require(!manual || rules.game == TableGame.HOKM && bots.none { it })
    }
    fun move(seat: Int, expected: Int, value: Int, announce:Boolean=false) {
        require(!manual)
        val before = table.view(seat).phase
        require(!announce || before==Phase.ESTIMATE && !bots[seat])
        table.move(seat, expected, value)
        if(before==Phase.ESTIMATE) publicSeats[seat]=bots[seat] || announce
        if (before != Phase.AGREE) remaining = rules.timeout
        events.add(if(announce) ANNOUNCE_BASE+value else value)
    }
    fun revise(seat: Int, expected: Int, halves: Int) {
        require(!manual)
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
    fun referee(winner: Int, shutout: Boolean) {
        require(manual && table.revision == 0)
        table.referee(winner, shutout)
        events.add(winner + if (shutout) 2 else 0)
    }
    fun nextDeal() {
        val v = table.view(0)
        require(v.phase == Phase.END && !complete)
        if(rules.game==TableGame.MENFI && round>=target) extensions+=rules.menfi.tieExtraHands
        played.add(PublicDeal.from(this))
        history.add(requireNotNull(v.scores))
        val keep = rules.game == TableGame.HOKM && v.scores[table.leader % 2] > 0
        val leader = if (keep) table.leader else (table.leader + rules.step + 4) % 4
        deck = rules.deck.shuffled()
        table = CardTable(rules, deck, leader, history.size, previous())
        events.clear()
        for(i in bots.indices) publicSeats[i]=bots[i]
        remaining = rules.timeout
    }
    fun encode(): String = JSONObject().put("schema", 1).put("explicitKitty",true).put("id", id)
        .put("menfiRules",GameCodec.encodeRules(GameRules(menfi=rules.menfi)).getJSONObject("menfi"))
        .put("extensions",extensions)
        .put("shalamRules",rules.shalam.save()).put("game", rules.game.name).put("fixed", rules.fixedSpades).put("step", rules.step)
        .put("mode", rules.mode.name).put("maybe", rules.maybeHalf).put("timeout", rules.timeout)
        .put("halfRule",rules.halfRule.name).put("maxProposals",rules.maxProposals)
        .put("target", rules.hokmTarget).put("sweep", rules.sweep).put("reverse", rules.reverseSweep)
        .put("network",network).put("skill",skill.name).put("avatars",JSONArray(avatars)).put("players", JSONArray(names)).put("bots", JSONArray(bots)).put("practice", practice)
        .put("manual", manual).put("deck", JSONArray(deck)).put("leader", table.leader)
        .put("played",JSONArray(played.map { it.encode() }))
        .put("history", JSONArray(history.map { JSONArray(it) })).put("events", JSONArray(events))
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
                    ?: MenfiRules(tieExtraHands=1))
            val deck = j.getJSONArray("deck")
            val leader = j.getInt("leader")
            val m = TableMatch(rules, List(4) { j.getJSONArray("players").getString(it) },
                List(4) { j.getJSONArray("bots").getBoolean(it) }, j.getBoolean("practice"),
                j.getBoolean("manual"), j.getString("id"), List(52) { deck.getInt(it) }, leader,
                List(4) { j.optJSONArray("avatars")?.getInt(it) ?: (10001+it) },
                Skill.valueOf(j.optString("skill", Skill.NORMAL.name)),j.optBoolean("network",false))
            val rows = j.getJSONArray("history")
            repeat(rows.length()) { i -> m.history.add(List(2) { rows.getJSONArray(i).getInt(it) }) }
            j.optJSONArray("played")?.let { deals ->
                require(deals.length()<=rows.length())
                repeat(deals.length()) { i ->
                    val deal=PublicDeal.read(deals.getJSONObject(i),rules.game)
                    require(deal.number==rows.length()-deals.length()+i+1)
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
            repeat(moves.length()) {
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
            m.remaining = j.getInt("remaining").also { require(it in 1..rules.timeout) }
            return m
        }
    }
}
