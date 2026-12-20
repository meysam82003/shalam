package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** An explicit local preset, not a claim that every Iranian table uses these rules. */
internal data class SevenRules(val limit:Int=100,val eliminate:Boolean=false,val stack:Boolean=true,
    val twos:Boolean=true,val lastCall:Boolean=true,val doubleJack:Boolean=false,val rounds:Int=0) {
    init { require(limit in 20..2000 && rounds in 0..30 && (!eliminate || rounds==0)) }
    val description get() = "۷: جریمهٔ دو ورق"+(if(stack) "، قابل جمع شدن" else "")+" • ۸: دوباره • ۱۰: تغییر جهت • آس: رد نوبت • سرباز: انتخاب خال" +
        (if(twos) " • ۲: یک ورق به بازیکن انتخابی" else "") +
        (if(lastCall) " • اعلام تک؛ فراموشی = دو ورق" else "") +
        (if(doubleJack) " • پایان با سرباز: جریمهٔ دوبرابر" else "") +
        (if(rounds>0) " • "+rounds+" دور" else " • حد "+limit+" امتیاز"+if(eliminate) "، حذف تدریجی" else "")
    fun encode()=JSONObject().put("limit",limit).put("eliminate",eliminate).put("stack",stack).put("twos",twos)
        .put("lastCall",lastCall).put("doubleJack",doubleJack).put("rounds",rounds)
    companion object {
        fun decode(j:JSONObject)=SevenRules(j.getInt("limit"),j.getBoolean("eliminate"),j.getBoolean("stack"),
            j.getBoolean("twos"),j.getBoolean("lastCall"),j.getBoolean("doubleJack"),j.getInt("rounds"))
    }
}
internal data class SevenRoster(val names:List<String>,val avatars:List<Int>,val bots:List<Boolean>,
    val rules:SevenRules,val mode:String="local",val skill:Skill=Skill.NORMAL) {
    init {
        require(names.size in 2..7 && avatars.size==names.size && bots.size==names.size)
        require(names.all { it.isNotBlank() && it==it.trim() && it.length<=32 && it.none(Char::isISOControl) } && names.toSet().size==names.size)
        require(bots.any { !it } && mode in listOf("local","practice","network","manual"))
        require(mode!="network" || !bots[0] && bots.count { !it }>=2)
        require(mode!="manual" || bots.none { it })
    }
    fun encode()=JSONObject().put("names",JSONArray(names)).put("avatars",JSONArray(avatars)).put("bots",JSONArray(bots))
        .put("rules",rules.encode()).put("mode",mode).put("skill",skill.name)
    companion object {
        fun decode(j:JSONObject):SevenRoster {
            val names=j.getJSONArray("names"); val n=names.length()
            require(n in 2..7 && j.getJSONArray("avatars").length()==n && j.getJSONArray("bots").length()==n)
            return SevenRoster(List(n){names.getString(it)},List(n){j.getJSONArray("avatars").getInt(it)},
                List(n){j.getJSONArray("bots").getBoolean(it)},SevenRules.decode(j.getJSONObject("rules")),
                j.getString("mode"),Skill.valueOf(j.getString("skill")))
        }
    }
}
internal data class SevenMove(val card:Int,val suit:Int=-1,val target:Int=-1,val call:Boolean=false)
/** recent is the exact current face-up discard, oldest to top. Once recycled those cards
 * are unknown again. It contains neither an opponent hand nor stock order. */
internal data class SevenView(val roster:SevenRoster,val seat:Int,val rev:Int,val round:Int,val turn:Int,
    val hand:List<Int>,val legal:List<SevenMove>,val top:Int,val suit:Int,val direction:Int,val debt:Int,
    val stock:Int,val counts:List<Int>,val totals:List<Int>,val out:List<Boolean>,val last:List<Int>,
    val ended:Boolean,val complete:Boolean,val winners:List<Int>,val recent:List<Int>)

internal data class SevenPublicAction(val kind:String,val seat:Int=-1,val card:Int=-1,val suit:Int=-1,
    val target:Int=-1,val call:Boolean=false)
internal data class SevenReviewFrame(val view:SevenView,val action:SevenPublicAction?)

/** Only this authority validates moves and scores. Private shuffled orders and actions
 * are journaled for exact checkpoint replay, never sent to any guest. */
internal class SevenMatch(roster:SevenRoster,val id:String=UUID.randomUUID().toString(),
    initialDeck:List<Int>?=null, private var replayOrders:List<List<Int>>?=null) {
    var roster=roster.copy(names=roster.names.toList(),avatars=roster.avatars.toList(),bots=roster.bots.toList())
        private set
    var rosterLocked=false
        private set
    internal fun configureLobby(names:List<String>,avatars:List<Int>,bots:List<Boolean>) {
        require(roster.mode=="network" && !rosterLocked && rev==0 && names.size==n)
        val edited=roster.copy(names=names.toList(),avatars=avatars.toList(),bots=bots.toList())
        roster=edited
        bots.forEachIndexed { i,b -> covered[i]=b }
    }
    internal fun lockRoster() { require(roster.mode=="network"); rosterLocked=true }
    private val n=roster.names.size
    private val allCards=(0 until if(n>=6) 104 else 52).toList()
    private val hands=List(n){mutableListOf<Int>()}
    private val stock=mutableListOf<Int>()
    private val discard=mutableListOf<Int>()
    private val orders=mutableListOf<List<Int>>()
    private val journal=mutableListOf<String>()
    private val rows=mutableListOf<List<Int>>()
    private val eliminated=MutableList(n){false}
    private val covered=roster.bots.toMutableList()
    val controllers get()=covered.toList()
    val ledger get()=rows.map { it.toList() }
    val totals get()=List(n){i->rows.sumOf { it[i] }}
    val out get()=eliminated.toList()
    val round get()=rows.size+if(ended) 0 else 1
    var rev=0
        private set
    var turn=0
        private set
    var ended=false
        private set
    var complete=false
        private set
    private var direction=1
    private var debt=0
    private var suit=-1
    private var drawn:Int?=null
    private var afterDraw=false
    private var passes=0
    private var starter=0
    val winners get()=if(!complete) emptyList() else {
        val eligible=eliminated.indices.filter { !eliminated[it] }.ifEmpty { eliminated.indices.toList() }
        val low=eligible.minOf { totals[it] }; eligible.filter { totals[it]==low }
    }
    init {
        require(UUID.fromString(id).toString()==id)
        require(roster.mode!="manual" || initialDeck==null)
        begin(initialDeck)
    }
    private fun shuffle(cards:List<Int>,first:List<Int>?=null):List<Int> {
        val order=if(replayOrders!=null) requireNotNull(replayOrders).getOrNull(orders.size) ?: error("missing shuffle")
            else first?.toList() ?: cards.shuffled()
        require(order.size==cards.size && order.toSet()==cards.toSet())
        orders.add(order.toList())
        return order
    }
    private fun begin(first:List<Int>?=null) {
        hands.forEach { it.clear() }; stock.clear(); discard.clear()
        ended=false; direction=1; debt=0; afterDraw=false; drawn=null; passes=0; suit=-1
        turn=starter
        if(roster.mode=="manual") return
        stock.addAll(shuffle(allCards,first))
        repeat(7){for(i in 0 until n) if(!eliminated[i]) hands[i].add(stock.removeAt(stock.lastIndex))}
        val up=stock.removeAt(stock.lastIndex)
        discard.add(up); suit=faceSuit(up)
    }
    private fun advance(from:Int,step:Int=direction):Int {
        var i=from
        do { i=(i+step+n)%n } while(eliminated[i])
        return i
    }
    private fun drawOne(seat:Int):Int? {
        if(stock.isEmpty() && discard.size>1) {
            val top=discard.last()
            stock.addAll(shuffle(discard.dropLast(1)))
            discard.clear(); discard.add(top)
        }
        if(stock.isEmpty()) return null
        return stock.removeAt(stock.lastIndex).also { hands[seat].add(it) }
    }
    private fun legal(seat:Int):List<SevenMove> {
        if(ended || complete || roster.mode=="manual" || seat!=turn || eliminated[seat]) return emptyList()
        val h=hands[seat]; val candidates=h.filter { c ->
            (!afterDraw || c==drawn) && if(debt>0) roster.rules.stack && rank(c)==5
                else rank(c)==9 || rank(c)==rank(discard.last()) || faceSuit(c)==suit
        }
        val actions=mutableListOf<SevenMove>()
        for(c in candidates) {
            val suits=if(rank(c)==9 && h.size>1) (0..3).toList() else listOf(-1)
            val targets=if(rank(c)==0 && roster.rules.twos && h.size>1)
                (0 until n).filter { it!=seat && !eliminated[it] } else listOf(-1)
            val calls=if(h.size==2 && roster.rules.lastCall) listOf(false,true) else listOf(false)
            for(s in suits) for(t in targets) for(call in calls) actions.add(SevenMove(c,s,t,call))
        }
        if(afterDraw) actions.add(SevenMove(-2))
        else if(debt>0 || actions.isEmpty()) {
            actions.add(SevenMove(if(debt>0 || stock.isNotEmpty() || discard.size>1) -1 else -2))
        }
        return actions
    }
    fun view(seat:Int):SevenView {
        require(seat in 0 until n)
        return SevenView(roster,seat,rev,round,turn,hands[seat].toList(),legal(seat),discard.lastOrNull()?:-1,
            suit,direction,debt,stock.size,hands.map { it.size },totals,out,rows.lastOrNull()?:List(n){0},
            ended,complete,winners,discard.toList())
    }
    private fun append(event:JSONObject) {
        require(journal.size<200_000)
        journal.add(event.toString())
        rev++
    }
    @Synchronized fun move(seat:Int,expected:Int,action:SevenMove) {
        require(rev<200_000 && expected==rev && action in legal(seat))
        val h=hands[seat]
        when(action.card) {
            -1 -> {
                if(debt>0) {
                    repeat(debt) { drawOne(seat) }
                    debt=0; turn=advance(seat); afterDraw=false; drawn=null
                } else { drawn=drawOne(seat); afterDraw=true }
                passes=0
            }
            -2 -> {
                val blocked=drawn==null && stock.isEmpty() && discard.size<=1
                passes=if(blocked) passes+1 else 0
                turn=advance(seat); afterDraw=false; drawn=null
                if(passes>=eliminated.count { !it }) finish(hands.map { it.sumOf(::points) })
            }
            else -> {
                check(h.remove(action.card))
                discard.add(action.card)
                afterDraw=false; drawn=null; passes=0
                val r=rank(action.card)
                suit=if(r==9 && action.suit>=0) action.suit else faceSuit(action.card)
                if(h.isEmpty()) {
                    val multiplier=if(r==9 && roster.rules.doubleJack) 2 else 1
                    debt=0
                    finish(hands.map { cards -> cards.sumOf(::points)*multiplier })
                } else {
                    if(h.size==1 && roster.rules.lastCall && !action.call) repeat(2){ drawOne(seat) }
                    turn=when(r) {
                        5 -> { debt+=2; advance(seat) }
                        6 -> seat
                        8 -> { direction=-direction; advance(seat) }
                        12 -> advance(advance(seat))
                        else -> {
                            if(r==0 && roster.rules.twos) drawOne(action.target)
                            advance(seat)
                        }
                    }
                }
            }
        }
        append(JSONObject().put("kind","move").put("seat",seat).put("card",action.card).put("suit",action.suit)
            .put("target",action.target).put("call",action.call))
        check(conservesCards())
    }
    private fun finish(penalties:List<Int>) {
        rows.add(penalties.toList()); ended=true
        val r=roster.rules
        if(r.eliminate) {
            val sum=totals
            val surviving=(0 until n).filter { !eliminated[it] }
            val stay=surviving.filter { sum[it]<r.limit }.ifEmpty {
                surviving.filter { sum[it]==surviving.minOf { seat->sum[seat] } }
            }
            for(i in surviving) if(i !in stay) eliminated[i]=true
            complete=stay.size<=1 || stay.all { sum[it]>=r.limit }
        } else complete=if(r.rounds>0) rows.size>=r.rounds else totals.max()>=r.limit
    }
    @Synchronized fun next(expected:Int) {
        require(rev<200_000 && expected==rev && ended && !complete)
        starter=advance(starter,1)
        begin()
        append(JSONObject().put("kind","next"))
    }
    @Synchronized fun record(expected:Int,penalties:List<Int>) {
        require(rev<200_000 && roster.mode=="manual" && expected==rev && !ended && !complete && penalties.size==n)
        require(penalties.all { it in 0..4160 } && penalties.indices.all { !eliminated[it] || penalties[it]==0 })
        require(penalties.indices.any { !eliminated[it] && penalties[it]==0 } && penalties.indices.any { penalties[it]>0 })
        finish(penalties)
        append(JSONObject().put("kind","record").put("scores",JSONArray(penalties)))
    }
    @Synchronized fun cover(seat:Int) {
        require(rev<200_000 && roster.mode=="network" && seat in 1 until n && !controllers[seat] && !complete)
        covered[seat]=true
        append(JSONObject().put("kind","cover").put("seat",seat))
    }
    fun conservesCards():Boolean = roster.mode=="manual" || (hands.flatten()+stock+discard).let {
        it.size==allCards.size && it.toSet()==allCards.toSet()
    }
    @Synchronized fun encode():String = JSONObject().put("schema",1).put("id",id).put("roster",roster.encode())
        .put("orders",JSONArray(orders.map{JSONArray(it)})).put("journal",JSONArray(journal.map { JSONObject(it) }))
        .put("rev",rev).put("rosterLocked",rosterLocked).toString()
    fun archive():String {
        require(complete)
        return JSONObject().put("schema",1).put("id",id).put("roster",roster.encode()).put("rev",rev)
            .put("round",round).put("totals",JSONArray(totals)).put("out",JSONArray(out)).put("controllers",JSONArray(controllers))
            .put("ledger",JSONArray(ledger.map { JSONArray(it) })).put("complete",true).put("winners",JSONArray(winners)).toString()
    }
    fun isPrefixOf(other:SevenMatch):Boolean=id==other.id && (!rosterLocked || other.rosterLocked) &&
        (roster==other.roster || roster.mode=="network" && other.roster.mode=="network" &&
            !rosterLocked && rev==0 && other.rev==0 && roster.rules==other.roster.rules &&
            roster.skill==other.roster.skill && n==other.n) &&
        journal.size<=other.journal.size && orders.size<=other.orders.size &&
        journal==other.journal.take(journal.size) && orders==other.orders.take(orders.size)
    private fun replayEvent(event:JSONObject) {
        when(event.getString("kind")) {
            "move" -> move(event.getInt("seat"),rev,SevenMove(event.getInt("card"),event.getInt("suit"),event.getInt("target"),event.getBoolean("call")))
            "next" -> next(rev)
            "cover" -> cover(event.getInt("seat"))
            "record" -> record(rev,event.getJSONArray("scores").let { a->List(a.length()){a.getInt(it)} })
            else -> error("unknown action")
        }
    }

    /** Reconstruct public state at a historical boundary without mutating the
     * live game, exposing hidden hands, or showing any future shuffle. */
    @Synchronized fun reviewFrame(index:Int):SevenReviewFrame {
        require(index in 0..rev && roster.mode!="manual")
        val copy=SevenMatch(roster,id,replayOrders=orders.toList())
        for(i in 0 until index) copy.replayEvent(JSONObject(journal[i]))
        val action=if(index==0) null else JSONObject(journal[index-1]).let { e ->
            SevenPublicAction(e.getString("kind"),e.optInt("seat",-1),e.optInt("card",-1),
                e.optInt("suit",-1),e.optInt("target",-1),e.optBoolean("call",false))
        }
        return SevenReviewFrame(copy.view(0).copy(hand=emptyList(),legal=emptyList()),action)
    }

    companion object {
        fun rank(c:Int)=c%13
        fun faceSuit(c:Int)=(c%52)/13
        fun points(c:Int):Int=when(rank(c)) { 9->20; 10->3; 11->4; 12->11; else -> rank(c)+2 }
        fun decode(raw:String):SevenMatch {
            require(raw.length<=8_000_000)
            val j=JSONObject(raw);require(j.getInt("schema")==1)
            val ordered=j.getJSONArray("orders"); val events=j.getJSONArray("journal")
            require(events.length()<=200_000 && ordered.length()<=events.length()+1)
            val orders=List(ordered.length()){i->ordered.getJSONArray(i).let { a ->
                require(a.length() in 1..104); List(a.length()){a.getInt(it)}
            }}
            val m=SevenMatch(SevenRoster.decode(j.getJSONObject("roster")),j.getString("id"),replayOrders=orders)
            repeat(events.length()){ i -> m.replayEvent(events.getJSONObject(i)) }
            require(m.rev==j.getInt("rev") && m.orders==orders && m.conservesCards())
            m.replayOrders=null
            if(j.optBoolean("rosterLocked",false)) m.lockRoster()
            return m
        }
    }
}
