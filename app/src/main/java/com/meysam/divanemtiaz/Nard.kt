package com.meysam.divanemtiaz

import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

/** 1..24 are physical points. White (+1) moves down. BAR and OFF have no owner until a turn is supplied. */
data class NardMove(val from:Int,val to:Int,val die:Int)

class NardPosition private constructor(private val checkers:IntArray,private val bars:IntArray,
    private val holdHomeHits:Boolean=false, private val held:Int=0,private val strictOff:Boolean=false) {
    companion object {
        const val BAR=25
        const val OFF=0
        fun opening(holdHomeHits:Boolean=false,strictOff:Boolean=false)=position(mapOf(24 to 2,13 to 5,8 to 3,6 to 5,1 to -2,12 to -5,17 to -3,19 to -5),holdHomeHits=holdHomeHits,strictOff=strictOff)
        internal fun position(stacks:Map<Int,Int>,whiteBar:Int=0,blackBar:Int=0,holdHomeHits:Boolean=false,strictOff:Boolean=false):NardPosition {
            require(stacks.keys.all { it in 1..24 } && stacks.values.all { it in -15..15 })
            require(whiteBar in 0..15 && blackBar in 0..15)
            val state=NardPosition(IntArray(25) { stacks[it]?:0 }, intArrayOf(whiteBar,blackBar),holdHomeHits,strictOff=strictOff)
            require(state.off(1)>=0 && state.off(-1)>=0)
            return state
        }
        fun distance(player:Int,p:Int)=if(player==1) p else 25-p
    }
    fun stack(p:Int)=checkers[p]
    fun bar(s:Int)=bars[if(s==1) 0 else 1]
    fun off(s:Int)=15-bar(s)-(1..24).sumOf { (checkers[it]*s).coerceAtLeast(0) }
    fun pip(s:Int)=25*bar(s)+(1..24).sumOf { (checkers[it]*s).coerceAtLeast(0)*distance(s,it) }
    fun multiplier(winner:Int):Int=when {
        off(-winner)>0 -> 1
        bar(-winner)>0 || (1..6).any { stack(distance(winner,it))*winner<0 } -> 3
        else -> 2
    }

    internal fun single(s:Int,d:Int):List<NardMove> {
        val moves=ArrayList<NardMove>()
        if(bar(s)>0) {
            val enter=distance(s,25-d)
            if(checkers[enter]*s>=-1) moves.add(NardMove(BAR,enter,d))
            return moves
        }
        var far=0
        for(i in 24 downTo 1) {
            val p=distance(s,i)
            if(checkers[p]*s<=0) continue
            if(far==0) far=i
            // A covered hit may move its extra checker, never the one held until turn end.
            if(held and (1 shl p)!=0 && checkers[p]*s==1) continue
            if(i>d) {
                val dest=p-s*d
                if(checkers[dest]*s>=-1) moves.add(NardMove(p,dest,d))
            } else if(far<=6 && (i==d || i==far)) moves.add(NardMove(p,OFF,d))
        }
        return moves
    }
    internal fun after(s:Int,m:NardMove):NardPosition {
        val a=checkers.copyOf()
        val b=bars.copyOf()
        val index=if(s==1) 0 else 1
        if(m.from==BAR) b[index]-- else a[m.from]-=s
        var locks=held
        if(m.to!=OFF) {
            if(a[m.to]==-s) {
                if(holdHomeHits && distance(s,m.to)<=6) locks=locks or (1 shl m.to)
                a[m.to]=0
                b[1-index]++
            }
            a[m.to]+=s
        }
        return NardPosition(a,b,holdHomeHits,locks,strictOff)
    }

    internal fun endTurn()=if(held==0) this else NardPosition(checkers,bars,holdHomeHits,strictOff=strictOff)

    // Traditional Takhteh: do not advance the last checker on a point with
    // a small die when the other die can take that checker off directly.
    // Apply this before the lookahead so a forbidden continuation cannot win.
    private fun candidates(s:Int,d:Int,dice:List<Int>):List<NardMove> {
        val options=single(s,d)
        if(!strictOff || dice.size!=2 || dice[0]==dice[1] || d==dice.max() || bar(s)>0) return options
        val exits=single(s,dice.max()).filter { it.to==OFF }
        if(exits.isEmpty()) return options
        return options.filterNot { m ->
            m.to!=OFF && stack(m.from)==s && exits.any { it.from==m.from }
        }
    }

    private fun maximum(s:Int,dice:List<Int>):Int {
        var best=0
        for(d in dice.distinct()) for(m in candidates(s,d,dice)) {
            if(dice.size==1) return 1
            best=maxOf(best,1+after(s,m).maximum(s,dice-d))
            if(best==dice.size) return best
        }
        return best
    }
    fun legal(s:Int,dice:List<Int>):List<NardMove> {
        require((s==1 || s== -1) && dice.size<=4 && dice.all { it in 1..6 })
        var count=0
        val moves=mutableListOf<NardMove>()
        for(d in dice.distinct().sortedDescending()) {
            for(m in candidates(s,d,dice)) {
                val n=1+after(s,m).maximum(s,dice-d)
                if(n>count) { moves.clear(); count=n }
                if(n==count && (count>1 || moves.isEmpty() || moves.first().die==d)) moves.add(m)
            }
        }
        return moves
    }
}

enum class NardMode { PAIR, BOT, REFEREE }

data class NardRules(val target:Int=3,val doubling:Boolean=false,val crawford:Boolean=true,
    val mode:NardMode=NardMode.PAIR,val level:Skill=Skill.NORMAL,val practice:Boolean=false,
    val holdHomeHits:Boolean=false,val triple:Boolean=true,
    val first:String="سفید",val second:String="سیاه",val avatar1:Int=10001,val avatar2:Int=10002,val traditional:Boolean=false) {
    init { require(!traditional || holdHomeHits); require(first.length in 1..22 && second.length in 1..22); require(target in 1..99 && (!practice || mode!=NardMode.REFEREE)) }
}

class NardGame(val rules:NardRules,val id:String=java.util.UUID.randomUUID().toString()) {
    private val events=mutableListOf<Int>()
    private val totals=IntArray(2)
    private var usedCrawford=false
    var board=NardPosition.opening(rules.holdHomeHits,rules.traditional)
        private set
    var openingDecided=false
        private set
    var turn=0
        private set
    var dice=listOf<Int>()
        private set
    var lastRoll=listOf<Int>()
        private set
    var winner=0
        private set
    var points=0
        private set
    var cube=1
        private set
    var owner=0
        private set
    var offered=false
        private set
    var protectedGame=false
        private set
    var passed=false
        private set
    var round=1
        private set
    val revision get()=events.size
    val actor get()=if(offered) -turn else turn
    val manual get()=rules.mode==NardMode.REFEREE
    val complete get()=totals.max()>=rules.target
    val canOffer get()=!openingDecided && !manual && rules.doubling && !protectedGame && winner==0 && turn!=0 && !offered &&
        dice.isEmpty() && (owner==0 || owner==turn) && cube<64
    val canRoll get()=!manual && winner==0 && !offered && dice.isEmpty()
    val moves get()=if(dice.isEmpty()) emptyList() else board.legal(turn,dice)
    fun score(side:Int)=totals[if(side==1) 0 else 1]

    private fun finish(s:Int,value:Int) {
        winner=s
        points=value
        totals[if(s==1) 0 else 1]+=points
        dice=emptyList()
    }
    private fun endTurnIfBlocked() {
        if(board.off(turn)==15) finish(turn,cube*board.multiplier(turn).coerceAtMost(if(rules.triple) 3 else 2))
        else if(dice.isEmpty() || moves.isEmpty()) {
            passed=dice.isNotEmpty()
            dice=emptyList()
            board=board.endTurn()
            turn= -turn
        }
    }
    fun roll(expected:Int,source:Random=Random.Default) {
        require(revision==expected && canRoll)
        val a=source.nextInt(1,7)
        var b=source.nextInt(1,7)
        while(turn==0 && b==a) b=source.nextInt(1,7)
        act(expected,a*10+b)
    }
    fun play(expected:Int,m:NardMove) {
        require(m in moves)
        act(expected,1000+m.from*10+m.die)
    }
    fun offer(expected:Int)=act(expected,OFFER)
    fun reply(expected:Int,accept:Boolean)=act(expected,if(accept) ACCEPT else DROP)
    fun next(expected:Int)=act(expected,NEXT)
    fun referee(expected:Int,s:Int,multiplier:Int,stake:Int=1) {
        require(manual && (s==1 || s== -1) && multiplier in 1..3 && stake in cubes)
        act(expected,s*(2000+stake*10+multiplier))
    }
    private fun act(expected:Int,event:Int) {
        require(revision==expected && !complete)
        when {
            event==NEXT -> {
                require(winner!=0)
                round++
                protectedGame=rules.doubling && rules.crawford && !usedCrawford && totals.max()==rules.target-1
                if(protectedGame) usedCrawford=true
                board=NardPosition.opening(rules.holdHomeHits,rules.traditional)
                lastRoll=emptyList()
                openingDecided=false
                owner=0; cube=1; turn=0; winner=0; points=0; passed=false
            }
            winner!=0 -> error("round over")
            manual -> {
                require(event in 2011..2643 || event in -2643..-2011)
                val raw=kotlin.math.abs(event)-2000
                require(rules.triple || raw%10<=2)
                require(raw/10 in cubes && raw%10 in 1..3)
                require(raw/10==1 || rules.doubling && !protectedGame)
                cube=raw/10
                finish(if(event>0) 1 else -1,cube*(raw%10))
            }
            event==OFFER -> { require(canOffer); offered=true }
            event==ACCEPT || event==DROP -> {
                require(offered)
                offered=false
                if(event==DROP) finish(turn,cube)
                else { cube*=2; owner= -turn }
            }
            event in 11..66 -> {
                val a=event/10
                val b=event%10
                require(canRoll && a in 1..6 && b in 1..6 && (turn!=0 || a!=b))
                openingDecided=turn==0 && rules.traditional
                if(turn==0) turn=if(a>b) 1 else -1
                lastRoll=listOf(a,b)
                passed=false
                if(!openingDecided) {
                    dice=if(a==b) List(4){a} else lastRoll
                    endTurnIfBlocked()
                }
            }
            else -> {
                val m=moves.single { 1000+it.from*10+it.die==event }
                board=board.after(turn,m)
                dice=dice-m.die
                endTurnIfBlocked()
            }
        }
        events.add(event)
    }

    internal fun segment(from:Int):List<Int> {
        require(from in 0..revision)
        return events.subList(from,minOf(revision,from+180)).toList()
    }
    internal fun applyHostEvent(expected:Int,event:Int)=act(expected,event)

    fun replay(until:Int):NardGame {
        require(until in 0..revision)
        return NardGame(rules,id).also { copy -> repeat(until) { copy.act(it,events[it]) } }
    }
    fun encode()=JSONObject().put("v",if(rules.traditional) 3 else if(rules.holdHomeHits || !rules.triple) 2 else 1)
        .put("hold",rules.holdHomeHits).put("triple",rules.triple)
        .put("first",rules.first).put("second",rules.second).put("a1",rules.avatar1).put("a2",rules.avatar2).put("id",id).put("target",rules.target).put("cube",rules.doubling)
        .put("crawford",rules.crawford).put("mode",rules.mode.name).put("skill",rules.level.name)
        .put("practice",rules.practice).put("events",JSONArray(events)).toString()
    companion object {
        val cubes=listOf(1,2,4,8,16,32,64)
        private const val NEXT=100
        private const val OFFER=101
        private const val ACCEPT=102
        private const val DROP=103
        fun decode(text:String):NardGame {
            require(text.length<=1000000)
            val j=JSONObject(text)
            val v=j.getInt("v")
            require(v in 1..3)
            val id=j.getString("id")
            require(id.length==36 && id.all { it in "0123456789abcdef-" })
            val game=NardGame(NardRules(j.getInt("target"),j.getBoolean("cube"),j.getBoolean("crawford"),
                NardMode.valueOf(j.getString("mode")),Skill.valueOf(j.getString("skill")),j.getBoolean("practice"),
                v>=2 && j.getBoolean("hold"),v==1 || j.getBoolean("triple"),
                j.optString("first","سفید"),j.optString("second","سیاه"),j.optInt("a1",10001),j.optInt("a2",10002),v==3),id)
            val moves=j.getJSONArray("events")
            repeat(moves.length()) { game.act(it,moves.get(it) as Int) }
            return game
        }
    }
}

class NardBook(private val store:KeyValueStore) {
    val ids get()=JSONArray(store.get("nard_ids")?:"[]").let { a -> List(a.length()) { a.getString(it) } }
    fun read(id:String)=NardGame.decode(requireNotNull(store.get("nard_"+id)))
    fun time(id:String)=store.get("nard_at_"+id)?.toLongOrNull()?:0L
    fun save(game:NardGame)=store.write(changes(game))
    internal fun changes(game:NardGame)=mapOf("nard_"+game.id to game.encode(),"nard_at_"+game.id to System.currentTimeMillis().toString(),
            "nard_ids" to JSONArray((listOf(game.id)+ids).distinct()).toString())
    fun backup()=JSONArray().apply {
        ids.forEach { put(JSONObject().put("at",time(it)).put("game",store.get("nard_"+it))) }
    }
    fun merge(data:JSONArray):Map<String,String?> {
        val all=ids.toMutableSet()
        val changes=linkedMapOf<String,String?>()
        repeat(data.length()) {
            val entry=data.getJSONObject(it)
            val game=NardGame.decode(entry.getString("game"))
            if(all.add(game.id)) {
                changes["nard_"+game.id]=game.encode()
                changes["nard_at_"+game.id]=entry.getLong("at").toString()
            }
        }
        changes["nard_ids"]=JSONArray(all.toList()).toString()
        return changes
    }
}
