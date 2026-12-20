package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Owner's capture preset. Physical card identifiers, not face identifiers. */
internal data class HezarLocalRules(
    val decks:Int=1, val jokers:Int=0, val packet:Int=4, val team:Boolean=false,
    val target:Int=1000, val roundLimit:Int=0
) {
    init {
        // Resource bounds for the digital implementation, not a rule of the physical game.
        require(decks in 1..4 && jokers in 0..24 && packet in listOf(2,4,6))
        require(target in 0..100000 && roundLimit in 0..100 && (target>0 || roundLimit>0))
    }
    val totalCards get()=decks*52+jokers
    fun encode()=JSONObject().put("decks",decks).put("jokers",jokers).put("packet",packet)
        .put("team",team).put("target",target).put("roundLimit",roundLimit)
    companion object {
        fun decode(j:JSONObject)=HezarLocalRules(j.getInt("decks"),j.getInt("jokers"),
            j.getInt("packet"),j.getBoolean("team"),j.getInt("target"),j.getInt("roundLimit"))
    }
}
internal data class HezarRoster(
    val names:List<String>, val avatars:List<Int>, val bots:List<Boolean>,
    val rules:HezarLocalRules=HezarLocalRules(), val mode:String="local",
    val skill:Skill=Skill.NORMAL, val dealer:Int=0, val teams:List<Int> =
        List(names.size) { if(rules.team) it%2 else it }
) {
    init {
        require(names.size in 2..12 && avatars.size==names.size && bots.size==names.size)
        require(names.all { it.isNotBlank() && it==it.trim() && it.length<=32 && it.none(Char::isISOControl) } && names.toSet().size==names.size)
        require(dealer in names.indices && rules.totalCards>=names.size*6+1 && bots.any{!it})
        require(mode in listOf("local","practice","network"))
        require(mode!="network" || !bots[0] && bots.count{!it}>=2)
        require(teams.size==names.size)
        if(rules.team) require(names.size%2==0 && teams.all{it in 0..1} && teams.count{it==0}==names.size/2)
        else require(teams==names.indices.toList())
    }
    fun encode()=JSONObject().put("names",JSONArray(names)).put("avatars",JSONArray(avatars))
        .put("bots",JSONArray(bots)).put("rules",rules.encode()).put("mode",mode)
        .put("skill",skill.name).put("dealer",dealer).put("teams",JSONArray(teams))
    companion object {
        fun decode(j:JSONObject):HezarRoster {
            val names=j.getJSONArray("names"); val n=names.length()
            require(n in 2..12 && j.getJSONArray("avatars").length()==n &&
                j.getJSONArray("bots").length()==n && j.getJSONArray("teams").length()==n)
            return HezarRoster(List(n){names.getString(it)},List(n){j.getJSONArray("avatars").getInt(it)},
                List(n){j.getJSONArray("bots").getBoolean(it)},HezarLocalRules.decode(j.getJSONObject("rules")),
                j.getString("mode"),Skill.valueOf(j.getString("skill")),j.getInt("dealer"),
                List(n){j.getJSONArray("teams").getInt(it)})
        }
    }
}
internal enum class HezarAction { DROP, MIDDLE, RAID }
internal data class HezarMove(val card:Int, val action:HezarAction, val target:Int=-1)
internal enum class HezarShortage { PARTIAL_STOCK, SHORT_MIDDLE }
internal data class HezarDealPlan(val shares:List<List<Int>>,val stock:List<Int>,val middle:List<Int>,
    val shortage:HezarShortage?=null,val shortageSeat:Int=-1)

/** All or nothing. Top of each source is its last element. Never join sources within a share. */
internal object HezarDealPlanner {
    fun plan(stock:List<Int>, middle:List<Int>,order:List<Int>,packet:Int):HezarDealPlan {
        require(packet in listOf(2,4,6) && order.isNotEmpty() && order.toSet().size==order.size)
        val s=stock.toMutableList(); val m=middle.toMutableList(); val shares=mutableListOf<List<Int>>()
        for(seat in order) {
            val source=if(s.isNotEmpty()) s else m
            if(source.size<packet) return HezarDealPlan(emptyList(),stock.toList(),middle.toList(),
                if(s.isNotEmpty()) HezarShortage.PARTIAL_STOCK else HezarShortage.SHORT_MIDDLE,seat)
            shares.add(List(packet){source.removeAt(source.lastIndex)})
        }
        return HezarDealPlan(shares,s,m)
    }
}
internal data class HezarView(
    val roster:HezarRoster,val seat:Int,val rev:Int,val round:Int,val turn:Int,val starter:Int,
    val hand:List<Int>,val counts:List<Int>,val stockCount:Int,val middleCount:Int,val middleTop:Int?,
    val middleRun:List<Int>,val exposed:List<List<Int>>,val capturedCounts:List<Int>,
    val legal:List<HezarMove>,val shortage:HezarShortage?,val shortageSeat:Int,
    val totals:List<Int>,val ledger:List<List<Int>>,val ended:Boolean,val complete:Boolean,
    val winners:List<Int>,val tieRuling:Boolean,val packetSize:Int
)
internal data class HezarPublicAction(val seat:Int,val card:Int,val action:HezarAction,
    val captured:List<Int>)
internal data class HezarReviewFrame(val view:HezarView,val action:HezarPublicAction?)

/** Only the authority has the shuffled orders, private hands or covered series. */
internal class HezarMatch(roster:HezarRoster,val id:String=UUID.randomUUID().toString(),
    initialDeck:List<Int>?=null,private var replayOrders:List<List<Int>>?=null) {
    var roster=roster.copy(names=roster.names.toList(),avatars=roster.avatars.toList(),
        bots=roster.bots.toList(),teams=roster.teams.toList())
        private set
    private val n=roster.names.size
    private val rules=roster.rules
    private val allCards=(0 until rules.totalCards).toList()
    private val hands=List(n){mutableListOf<Int>()}
    private val stock=mutableListOf<Int>()
    private val middle=mutableListOf<Int>()
    private val series=List(n){mutableListOf<List<Int>>()}
    private val orders=mutableListOf<List<Int>>()
    private val journal=mutableListOf<String>()
    private val rows=mutableListOf<List<Int>>()
    private var lastAction:HezarPublicAction?=null
    private var tieDecision=false
    private var continueTie=false
    var rev=0; private set
    var starter=(roster.dealer+1)%n; private set
    var turn=starter; private set
    var packetSize=rules.packet; private set
    var ended=false; private set
    var complete=false; private set
    var shortage:HezarShortage?=null; private set
    var shortageSeat=-1; private set
    var rosterLocked=false; private set
    private val cover=roster.bots.toMutableList()
    val controllers get()=cover.toList()
    val ledger get()=rows.map{it.toList()}
    val totals get()=List(n){i->rows.sumOf{it[i]}}
    val sideTotals get()=if(rules.team) List(2){t->totals.indices.filter{roster.teams[it]==t}.sumOf{totals[it]}} else totals
    val round get()=rows.size+if(ended) 0 else 1
    val winners get()=if(complete) leaders() else emptyList()
    val needsTieRuling get()=tieDecision
    init {
        require(UUID.fromString(id).toString()==id)
        begin(initialDeck)
    }
    private fun begin(first:List<Int>?=null) {
        hands.forEach{it.clear()};stock.clear();middle.clear();series.forEach{it.clear()}
        val order=if(replayOrders!=null) requireNotNull(replayOrders).getOrNull(orders.size) ?: error("missing shuffle")
          else first?.toList() ?: allCards.shuffled()
        require(order.size==allCards.size && order.toSet()==allCards.toSet())
        orders.add(order.toList());stock.addAll(order)
        for(seat in dealOrder()) repeat(6){hands[seat].add(stock.removeAt(stock.lastIndex))}
        middle.add(stock.removeAt(stock.lastIndex))
        ended=false;complete=false;shortage=null;shortageSeat=-1;turn=starter;packetSize=rules.packet
        tieDecision=false;lastAction=null
    }
    private fun dealOrder()=List(n){(roster.dealer+1+it)%n}
    private fun rank(card:Int)=if(card>=rules.decks*52) 13 else card%13
    fun points(card:Int):Int=when(rank(card)){13->40;12->20;in 8..11->10;else->5}
    private fun same(a:Int,b:Int)=rank(a)==rank(b)
    private fun run(card:Int)=middle.asReversed().takeWhile{same(it,card)}
    private fun matchingSeats(card:Int)=series.indices.filter{series[it].lastOrNull()?.firstOrNull()?.let{c->same(card,c)}==true}
    private fun legal(seat:Int):List<HezarMove> {
        if(ended || complete || shortage!=null || turn!=seat || seat !in 0 until n) return emptyList()
        return hands[seat].flatMap{c->
            val take=run(c).isNotEmpty()
            val targets=matchingSeats(c)
            // Canonical single capture: every initially exposed matching top series and middle run.
            listOf(HezarMove(c,HezarAction.DROP))+
                if(take) listOf(HezarMove(c,HezarAction.MIDDLE))
                else if(targets.isNotEmpty()) listOf(HezarMove(c,HezarAction.RAID,targets.first()))
                else emptyList()
        }
    }
    @Synchronized fun view(seat:Int):HezarView {
        require(seat in -1 until n)
        val top=middle.lastOrNull()
        return HezarView(roster,seat,rev,round,turn,starter,if(seat<0) emptyList() else hands[seat].toList(),
            hands.map{it.size},stock.size,middle.size,top,top?.let{run(it)}?:emptyList(),
            series.map{it.lastOrNull()?.toList()?:emptyList()},series.map{p->p.sumOf{it.size}},
            legal(seat),shortage,shortageSeat,totals,ledger,ended,complete,winners,needsTieRuling,packetSize)
    }
    private fun append(event:JSONObject){journal.add(event.toString());rev++}
    @Synchronized fun configureLobby(names:List<String>,avatars:List<Int>,bots:List<Boolean>,teams:List<Int>) {
        require(roster.mode=="network" && !rosterLocked && rev==0)
        val edit=roster.copy(names=names.toList(),avatars=avatars.toList(),bots=bots.toList(),teams=teams.toList())
        require(edit.names.size==n);roster=edit;bots.forEachIndexed{i,b->cover[i]=b}
    }
    @Synchronized fun lockRoster(){require(roster.mode=="network");rosterLocked=true}
    @Synchronized fun coverSeat(seat:Int){require(roster.mode=="network" && rosterLocked && seat in 1 until n && !complete && !cover[seat])
        cover[seat]=true;append(JSONObject().put("kind","cover").put("seat",seat))}
    @Synchronized fun move(seat:Int,expected:Int,move:HezarMove) {
        require(expected==rev && move in legal(seat) && (roster.mode!="network" || rosterLocked))
        val captured=mutableListOf<Int>()
        if(move.action!=HezarAction.DROP) {
            val targets=matchingSeats(move.card)
            val matching=run(move.card)
            repeat(matching.size){captured.add(middle.removeAt(middle.lastIndex))}
            // Determine all targets before removal: do not cascade into newly exposed covered rows.
            targets.forEach { t->captured.addAll(series[t].removeAt(series[t].lastIndex)) }
            series[seat].add(listOf(move.card)+captured)
        } else middle.add(move.card)
        hands[seat].remove(move.card)
        lastAction=HezarPublicAction(seat,move.card,move.action,captured.toList())
        append(JSONObject().put("kind","move").put("seat",seat).put("card",move.card)
            .put("action",move.action.name).put("target",move.target))
        turn=(seat+1)%n
        if(hands.all{it.isEmpty()}) {
            if(stock.isEmpty()) finish()
            else applyDeal(packetSize)
        }
        check(conservesCards())
    }
    private fun applyDeal(p:Int):Boolean {
        val ordering=dealOrder();val plan=HezarDealPlanner.plan(stock,middle,ordering,p)
        shortage=plan.shortage;shortageSeat=plan.shortageSeat
        if(plan.shortage!=null)return false
        stock.clear();stock.addAll(plan.stock);middle.clear();middle.addAll(plan.middle)
        ordering.forEachIndexed{i,seat->hands[seat].addAll(plan.shares[i])}
        packetSize=p
        return true
    }
    /** Referee can authorize another full packet size. Failure cannot mutate cards or revision. */
    @Synchronized fun resumeWithPacket(expected:Int,p:Int) {
        require(expected==rev && shortage!=null && p in listOf(2,4,6))
        require(HezarDealPlanner.plan(stock,middle,dealOrder(),p).shortage==null)
        check(applyDeal(p));append(JSONObject().put("kind","deal").put("packet",p));check(conservesCards())
    }
    private fun leaders():List<Int> { val scores=sideTotals;val high=scores.maxOrNull()!!;return scores.indices.filter{scores[it]==high} }
    private fun finish() {
        rows.add(series.map{p->val raw=p.flatten().sumOf{points(it)};HezarEngine.roundScore(raw,HezarRules(zeroPenalty=-50))})
        ended=true
        val met=rules.target>0 && sideTotals.any{it>=rules.target} || rules.roundLimit>0 && rows.size>=rules.roundLimit || continueTie
        complete=met && leaders().size==1
        tieDecision=met && !complete
    }
    /** Unresolved ties are referee decisions rather than silently declaring a winner. */
    @Synchronized fun resolveTie(expected:Int,extraRound:Boolean) {
        require(expected==rev && ended && tieDecision)
        tieDecision=false
        if(extraRound)continueTie=true else complete=true
        append(JSONObject().put("kind","tie").put("extra",extraRound))
    }
    @Synchronized fun next(expected:Int) {
        require(expected==rev && ended && !complete && !tieDecision)
        starter=(starter+1)%n
        begin();append(JSONObject().put("kind","next"))
    }
    fun conservesCards():Boolean=(hands.flatten()+stock+middle+series.flatten().flatten()).let{it.size==allCards.size && it.toSet()==allCards.toSet()}
    @Synchronized fun encode():String=JSONObject().put("schema",1).put("id",id).put("roster",roster.encode())
        .put("locked",rosterLocked).put("orders",JSONArray(orders.map{JSONArray(it)}))
        .put("journal",JSONArray(journal)).toString()
    fun isPrefixOf(other:HezarMatch):Boolean=id==other.id && (roster==other.roster ||
        roster.mode=="network" && other.roster.mode=="network" && !rosterLocked && rev==0 && other.rev==0 &&
        roster.rules==other.roster.rules && roster.skill==other.roster.skill && n==other.n && roster.dealer==other.roster.dealer) &&
        (!rosterLocked || other.rosterLocked) && journal.size<=other.journal.size &&
        journal.indices.all{journal[it]==other.journal[it]} && orders.size<=other.orders.size &&
        orders.indices.all{orders[it]==other.orders[it]}
    private fun replayEvent(j:JSONObject) {
        when(j.getString("kind")){
            "move"->move(j.getInt("seat"),rev,HezarMove(j.getInt("card"),HezarAction.valueOf(j.getString("action")),j.getInt("target")))
            "deal"->resumeWithPacket(rev,j.getInt("packet"))
            "next"->next(rev)
            "tie"->resolveTie(rev,j.getBoolean("extra"))
            "cover"->coverSeat(j.getInt("seat"))
            else->error("invalid journal event")
        }
    }
    @Synchronized fun reviewFrame(index:Int):HezarReviewFrame {
        require(index in 0..journal.size)
        val m=HezarMatch(roster,id,replayOrders=orders.toList());if(rosterLocked)m.lockRoster()
        journal.take(index).forEach{m.replayEvent(JSONObject(it))}
        // A replay of public information only: no hand contents or concealed cards.
        return HezarReviewFrame(m.view(-1),m.lastAction)
    }
    companion object {
        fun decode(raw:String):HezarMatch {
            require(raw.length<=4_000_000)
            val j=JSONObject(raw);require(j.getInt("schema")==1)
            val roster=HezarRoster.decode(j.getJSONObject("roster"))
            val orders=j.getJSONArray("orders");val events=j.getJSONArray("journal")
            require(orders.length() in 1..500 && events.length()<=100000)
            val saved=List(orders.length()){i->val a=orders.getJSONArray(i);require(a.length()==roster.rules.totalCards);List(a.length()){a.getInt(it)}}
            val m=HezarMatch(roster,j.getString("id"),replayOrders=saved)
            if(j.getBoolean("locked"))m.lockRoster()
            repeat(events.length()){m.replayEvent(JSONObject(events.getString(it)))}
            require(m.orders==saved && m.conservesCards())
            m.replayOrders=null
            return m
        }
    }
}
