package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal fun sevenTopic(seat:Int):String {
    require(seat in 1..7)
    return "SEVENS1.$seat"
}

/** Private invitation and authentication belong to LocalLink. These application frames
 * disclose only a public roster and the observation for the authenticated seat. */
internal data class SevenOffer(val roster:SevenRoster,val seat:Int,val matchId:String,val token:String=UUID.randomUUID().toString()) {
    init {
        require(roster.mode=="network" && seat in 1 until roster.names.size && !roster.bots[seat])
        require(UUID.fromString(token).toString()==token && UUID.fromString(matchId).toString()==matchId)
    }
    fun message():String = SevenPacket.size("state:offer:"+JSONObject().put("r",roster.encode()).put("s",seat).put("id",matchId).put("k",token))
    fun ready():String = "move:ready:$token"
    fun verify(seat:Int,raw:String) { require(this.seat==seat && raw==ready()) }
    companion object {
        fun read(raw:String,seat:Int):SevenOffer {
            require(raw.startsWith("state:offer:"))
            val o=JSONObject(SevenPacket.size(raw).removePrefix("state:offer:"))
            require(o.keys().asSequence().toSet()==setOf("r","s","id","k") && o.getInt("s")==seat)
            return SevenOffer(SevenRoster.decode(o.getJSONObject("r")),seat,o.getString("id"),o.getString("k"))
        }
    }
}

internal data class SevenSeatState(val view:SevenView,val controllers:List<Boolean>)

internal object SevenPacket {
    internal fun size(raw:String):String=raw.also { require(it.toByteArray().size<=2048) }
    private fun cards(ids:List<Int>):String {
        require(ids.all { it in -2..103 })
        return B64.encode(ids.map { (it+2).toByte() }.toByteArray(),true)
    }
    private fun cards(raw:String):List<Int> {
        require(raw.length<=144 && raw.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it=='-' || it=='_' })
        val bytes=B64.decode(raw)
        require(B64.encode(bytes,true)==raw && bytes.size<=106)
        return bytes.map { (it.toInt() and 255)-2 }
    }
    // A group of cards has identical suit, target and call choices. This avoids
    // exceeding the encrypted link's 2048-byte budget in a seven-player room.
    private fun choices(moves:List<SevenMove>):JSONArray=JSONArray().apply {
        moves.groupBy { Triple(it.suit,it.target,it.call) }.forEach { (key,entries) ->
            put(JSONArray().put(key.first).put(key.second).put(key.third).put(cards(entries.map { it.card })))
        }
    }
    private fun choices(j:JSONArray,n:Int,hand:List<Int>):List<SevenMove> {
        require(j.length()<=80)
        val moves=(0 until j.length()).flatMap { i ->
            val g=j.getJSONArray(i)
            require(g.length()==4)
            val suit=g.getInt(0)
            val target=g.getInt(1)
            require(suit in -1..3 && target in -1 until n && g.get(2) is Boolean)
            val call=g.getBoolean(2)
            cards(g.getString(3)).map { id ->
                require(id in hand || id==-1 || id==-2)
                if(id<0) require(suit==-1 && target==-1 && !call)
                SevenMove(id,suit,target,call)
            }
        }
        require(moves.distinct().size==moves.size)
        return moves
    }

    /** No serialization of SevenMatch, its shuffled deck, other hands, future stock or hidden actions. */
    fun state(m:SevenMatch,seat:Int):String {
        require(m.roster.mode=="network" && seat in 1 until m.roster.names.size && !m.controllers[seat])
        val v=m.view(seat)
        require(v.seat==seat)
        val o=JSONObject().put("s",seat).put("r",v.round).put("v",v.rev).put("t",v.turn)
            .put("h",cards(v.hand)).put("l",choices(v.legal)).put("top",v.top)
            .put("suit",v.suit).put("dir",v.direction).put("debt",v.debt).put("stock",v.stock)
            .put("counts",JSONArray(v.counts)).put("totals",JSONArray(v.totals))
            .put("out",JSONArray(v.out)).put("last",JSONArray(v.last)).put("end",v.ended).put("done",v.complete)
            .put("win",JSONArray(v.winners)).put("recent",cards(v.recent.takeLast(104)))
            .put("bots",JSONArray(m.controllers))
        return size("state:view:$o")
    }
    fun read(raw:String,offer:SevenOffer,previous:SevenSeatState?=null):SevenSeatState {
        require(raw.startsWith("state:view:"))
        val j=JSONObject(size(raw).removePrefix("state:view:"))
        require(j.keys().asSequence().toSet()==setOf("s","r","v","t","h","l","top","suit","dir","debt",
            "stock","counts","totals","out","last","end","done","win","recent","bots"))
        val roster=offer.roster
        val n=roster.names.size
        val max=if(n<=5) 52 else 104
        val seat=j.getInt("s")
        require(seat==offer.seat)
        val rev=j.getInt("v")
        val round=j.getInt("r")
        val turn=j.getInt("t")
        val ended=j.getBoolean("end")
        val complete=j.getBoolean("done")
        require(rev>=0 && round>=1 && (turn in 0 until n || ended && turn==-1) && (!complete || ended))
        previous?.view?.let { old ->
            require(round>=old.round && rev>=old.rev)
            require(round!=old.round || rev!=old.rev || ended==old.ended && complete==old.complete)
        }
        fun numbers(key:String,min:Int,maxLen:Int):List<Int> {
            val a=j.getJSONArray(key)
            require(a.length() in min..maxLen)
            return List(a.length()) { i -> require(a.get(i) is Int); a.getInt(i) }
        }
        fun flags(key:String):List<Boolean> {
            val a=j.getJSONArray(key)
            require(a.length()==n)
            return List(n) { i -> require(a.get(i) is Boolean); a.getBoolean(i) }
        }
        val hand=cards(j.getString("h"))
        val top=j.getInt("top")
        val suit=j.getInt("suit")
        val direction=j.getInt("dir")
        val debt=j.getInt("debt")
        val stock=j.getInt("stock")
        val counts=numbers("counts",n,n)
        val totals=numbers("totals",n,n)
        val out=flags("out")
        val last=numbers("last",0,n)
        val winners=numbers("win",0,n)
        val recent=cards(j.getString("recent"))
        val bots=flags("bots")
        val legal=choices(j.getJSONArray("l"),n,hand)
        require(hand.size==hand.distinct().size && hand.all { it in 0 until max })
        require(top in 0 until max || ended && top==-1)
        require(top !in hand && suit in -1..3 && direction in listOf(-1,1))
        require(debt in 0..max*2 && stock in 0..max && counts.all { it in 0..max })
        require(counts[seat]==hand.size && counts.sum()+stock<=max)
        require(totals.all { it>=0 } && (last.isEmpty() || last.size==n) && last.all { it>=0 })
        require(winners.distinct().size==winners.size && winners.all { it in 0 until n })
        require(recent.distinct().size==recent.size && recent.all { it in 0 until max && it !in hand })
        require(recent.lastOrNull()==top && counts.sum()+stock+recent.size==max)
        require(!bots[0] && !bots[seat] && roster.bots.indices.all { !roster.bots[it] || bots[it] })
        previous?.controllers?.let { old -> require(old.indices.all { !old[it] || bots[it] }) }
        require(legal.isEmpty() || !ended && turn==seat && !out[seat])
        return SevenSeatState(SevenView(roster,seat,rev,round,turn,hand,legal,top,suit,direction,debt,stock,
            counts,totals,out,last,ended,complete,winners,recent),bots)
    }
    fun command(v:SevenView,m:SevenMove):String {
        require(v.turn==v.seat && !v.ended && m in v.legal)
        return "move:${v.round}:${v.rev}:${m.card}:${m.suit}:${m.target}:${if(m.call) 1 else 0}"
    }

    /** Trust the authenticated socket's seat, never an identity in peer-controlled data.
     * Return false for an in-flight replay. Invalid moves on the current turn fail closed. */
    fun accept(m:SevenMatch,seat:Int,raw:String):Boolean {
        require(m.roster.mode=="network" && seat in 1 until m.roster.names.size && !m.controllers[seat] && raw.length<=70)
        val fields=raw.split(':')
        require(fields.size==7 && fields[0]=="move")
        val round=fields[1].toInt()
        val rev=fields[2].toInt()
        val move=SevenMove(fields[3].toInt(),fields[4].toInt(),fields[5].toInt(),
            fields[6].also { require(it=="0" || it=="1") }=="1")
        if(round!=m.round || rev!=m.rev) return false
        require(m.turn==seat && !m.ended && move in m.view(seat).legal)
        m.move(seat,rev,move)
        return true
    }
}

/** Replacing a disconnected human requires explicit agreement from every other
 * currently connected human, and votes are scoped to a single proposal. */
internal class SevenCoverVote(val missing:Int,eligible:Set<Int>,val token:String=UUID.randomUUID().toString()) {
    private val voters=eligible.toSet()
    private val pending=voters.toMutableSet()
    var rejected=false
        private set
    val agreed get()=!rejected && pending.isEmpty()
    init {
        require(missing in 1..7 && voters.all { it in 1..7 && it!=missing })
        require(UUID.fromString(token).toString()==token)
    }
    fun query()="state:vote:$missing:$token"
    fun reply(accept:Boolean)="move:vote:$token:"+if(accept) "yes" else "no"
    fun receive(seat:Int,raw:String) {
        require(!rejected && seat in pending && (raw==reply(true) || raw==reply(false)))
        pending.remove(seat)
        if(raw==reply(false)) rejected=true
    }
    fun apply(m:SevenMatch,connected:Set<Int>) {
        require(m.roster.mode=="network" && agreed && connected==voters)
        require(missing in m.controllers.indices && !m.controllers[missing])
        require(connected==(1 until m.controllers.size).filter { !m.controllers[it] && it!=missing }.toSet())
        m.cover(missing)
    }
    companion object {
        fun read(raw:String,seat:Int,n:Int):SevenCoverVote {
            val p=raw.split(':')
            require(p.size==4 && seat in 1 until n)
            val missing=p[2].toInt()
            require(missing in 1 until n && missing!=seat)
            return SevenCoverVote(missing,setOf(seat),p[3]).also { require(it.query()==raw) }
        }
    }
}
