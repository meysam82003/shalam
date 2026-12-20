package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal fun hezarTopic(seat:Int):String {
    require(seat in 1..11);return "HEZAR1.$seat"
}
internal data class HezarOffer(val roster:HezarRoster,val seat:Int,val matchId:String,val token:String=UUID.randomUUID().toString()){
    init{
        require(roster.mode=="network"&&seat in 1 until roster.names.size&&!roster.bots[seat])
        require(UUID.fromString(token).toString()==token&&UUID.fromString(matchId).toString()==matchId)
    }
    fun message()=HezarPacket.size("state:offer:"+JSONObject().put("r",roster.encode()).put("s",seat).put("id",matchId).put("k",token))
    fun ready()="move:ready:$token"
    fun verify(seat:Int,raw:String){require(this.seat==seat&&raw==ready())}
    companion object{
        fun read(raw:String,seat:Int):HezarOffer{
            require(raw.startsWith("state:offer:"));val j=JSONObject(HezarPacket.size(raw).removePrefix("state:offer:"))
            require(j.keys().asSequence().toSet()==setOf("r","s","id","k")&&j.getInt("s")==seat)
            return HezarOffer(HezarRoster.decode(j.getJSONObject("r")),seat,j.getString("id"),j.getString("k"))
        }
    }
}
internal data class HezarSeatState(val view:HezarView,val controllers:List<Boolean>)
/** Application protocol over the authenticated, encrypted seat-specific LocalLink.
 * No authority checkpoint, hidden deck, covered series or other hand is serialized. */
internal object HezarPacket{
    internal fun size(raw:String)=raw.also{require(it.toByteArray().size<=2048)}
    private fun cards(ids:List<Int>):String{
        require(ids.all{it in 0..231});return B64.encode(ids.map{it.toByte()}.toByteArray(),true)
    }
    private fun cards(raw:String,max:Int):List<Int>{
        require(raw.length<=312&&raw.all{it in 'A'..'Z'||it in 'a'..'z'||it in '0'..'9'||it=='-'||it=='_'})
        val bytes=B64.decode(raw);require(B64.encode(bytes,true)==raw&&bytes.size<=max)
        return bytes.map{it.toInt() and 255}.also{require(it.all{c->c in 0 until max}&&it.distinct().size==it.size)}
    }
    fun state(m:HezarMatch,seat:Int):String{
        require(m.roster.mode=="network"&&seat in 1 until m.roster.names.size&&!m.controllers[seat])
        val v=m.view(seat)
        val j=JSONObject().put("s",seat).put("v",v.rev).put("r",v.round).put("t",v.turn).put("start",v.starter)
            .put("h",cards(v.hand)).put("counts",JSONArray(v.counts)).put("stock",v.stockCount).put("mid",v.middleCount)
            .put("mt",v.middleTop?:-1).put("mr",cards(v.middleRun)).put("ex",JSONArray(v.exposed.map(::cards)))
            .put("cap",JSONArray(v.capturedCounts)).put("short",v.shortage?.ordinal?:-1).put("ss",v.shortageSeat)
            .put("totals",JSONArray(v.totals)).put("last",JSONArray(v.ledger.lastOrNull()?:emptyList<Int>()))
            .put("end",v.ended).put("done",v.complete).put("tie",v.tieRuling).put("win",JSONArray(v.winners))
            .put("p",v.packetSize).put("bots",JSONArray(m.controllers))
        return size("state:view:$j")
    }
    fun read(raw:String,offer:HezarOffer,previous:HezarSeatState?=null):HezarSeatState {
        require(raw.startsWith("state:view:"));val j=JSONObject(size(raw).removePrefix("state:view:"))
        require(j.keys().asSequence().toSet()==setOf("s","v","r","t","start","h","counts","stock","mid","mt","mr","ex","cap","short","ss","totals","last","end","done","tie","win","p","bots"))
        val r=offer.roster;val n=r.names.size;val max=r.rules.totalCards
        fun num(key:String):Int{require(j.get(key) is Int);return j.getInt(key)}
        fun flag(key:String):Boolean{require(j.get(key) is Boolean);return j.getBoolean(key)}
        fun list(key:String,min:Int,maxLen:Int):List<Int>{val a=j.getJSONArray(key);require(a.length() in min..maxLen)
            return List(a.length()){require(a.get(it)is Int);a.getInt(it)}}
        val seat=num("s");val rev=num("v");val round=num("r");val turn=num("t");val starter=num("start")
        val end=flag("end");val done=flag("done");val tie=flag("tie")
        require(seat==offer.seat&&rev>=0&&round in 1..500&&turn in 0 until n&&starter==(r.dealer+round)%n&&(!done||end)&&(!tie||end&&!done))
        val h=cards(j.getString("h"),max)
        val count=list("counts",n,n);val stock=num("stock");val mid=num("mid");val top=num("mt");val middle=cards(j.getString("mr"),max)
        val exposedRaw=j.getJSONArray("ex");require(exposedRaw.length()==n)
        val exposed=List(n){cards(exposedRaw.getString(it),max)}
        val cap=list("cap",n,n)
        fun rank(c:Int)=if(c>=r.rules.decks*52)13 else c%13
        require(count.all{it in 0..max}&&cap.all{it in 0..max}&&stock in 0..max&&mid in 0..max)
        require(count.sum()+cap.sum()+stock+mid==max&&count[seat]==h.size)
        require((top==-1)==(mid==0)&&middle.size<=mid&&middle.firstOrNull()==top.takeIf{it>=0})
        require(middle.all{rank(it)==rank(top)})
        require(exposed.indices.all{i->exposed[i].size<=cap[i]&&
            ((cap[i]==0&&exposed[i].isEmpty())||exposed[i].size>=2&&exposed[i].all{rank(it)==rank(exposed[i][0])})})
        val known=h+middle+exposed.flatten();require(known.distinct().size==known.size)
        val sh=num("short");val ss=num("ss");require(sh in -1..1&&((sh==-1&&ss==-1)||(sh>=0&&ss in 0 until n&&!end&&count.all{it==0})))
        val totals=list("totals",n,n);val last=list("last",0,n);val winners=list("win",0,n)
        require(last.isEmpty()||last.size==n);require(last.all{it==-50||it in 5..(400*r.rules.decks+40*r.rules.jokers)&&it%5==0})
        val side=if(r.rules.team)List(2){t->totals.indices.filter{r.teams[it]==t}.sumOf{totals[it]}}else totals
        require(if(done)winners==side.indices.filter{side[it]==side.maxOrNull()}else winners.isEmpty())
        val p=num("p");require(p in listOf(2,4,6))
        val ba=j.getJSONArray("bots");require(ba.length()==n);val bots=List(n){require(ba.get(it)is Boolean);ba.getBoolean(it)}
        require(!bots[0]&&!bots[seat]&&r.bots.indices.all{!r.bots[it]||bots[it]})
        val legal=if(end||sh>=0||turn!=seat)emptyList()else h.flatMap{c->
            val matches=exposed.indices.filter{exposed[it].firstOrNull()?.let{a->rank(a)==rank(c)}==true}
            listOf(HezarMove(c,HezarAction.DROP))+
                if(top>=0&&rank(c)==rank(top))listOf(HezarMove(c,HezarAction.MIDDLE))
                else if(matches.isNotEmpty())listOf(HezarMove(c,HezarAction.RAID,matches.first()))else emptyList()
        }
        val view=HezarView(r,seat,rev,round,turn,starter,h,count,stock,mid,top.takeIf{it>=0},middle,exposed,cap,legal,
            HezarShortage.values().getOrNull(sh),ss,totals,if(last.isEmpty())emptyList()else listOf(last),end,done,winners,tie,p)
        val state=HezarSeatState(view,bots)
        previous?.let{old->require(view.rev>=old.view.rev&&view.round>=old.view.round&&old.controllers.indices.all{!old.controllers[it]||bots[it]})
            if(view.rev==old.view.rev)require(state==old)}
        return state
    }
    fun command(v:HezarView,m:HezarMove):String{
        require(v.turn==v.seat&&!v.ended&&m in v.legal);return "move:${v.round}:${v.rev}:${m.card}:${m.action.ordinal}:${m.target}"
    }
    fun accept(m:HezarMatch,seat:Int,raw:String):Boolean{
        require(m.roster.mode=="network"&&m.rosterLocked&&seat in 1 until m.roster.names.size&&!m.controllers[seat]&&raw.length<=64)
        val p=raw.split(':');require(p.size==6&&p[0]=="move")
        val round=p[1].toInt();val rev=p[2].toInt()
        val action=HezarAction.values().getOrNull(p[4].toInt())?:throw IllegalArgumentException("action")
        val move=HezarMove(p[3].toInt(),action,p[5].toInt())
        if(round!=m.round||rev!=m.rev)return false
        require(m.turn==seat&&move in m.view(seat).legal);m.move(seat,rev,move);return true
    }
}
internal class HezarCoverVote(val missing:Int,eligible:Set<Int>,val token:String=UUID.randomUUID().toString()){
    private val voters=eligible.toSet();private val pending=voters.toMutableSet();var rejected=false;private set
    val agreed get()=!rejected&&pending.isEmpty()
    init{require(missing in 1..11&&voters.all{it in 1..11&&it!=missing}&&UUID.fromString(token).toString()==token)}
    fun query()="state:vote:$missing:$token"
    fun reply(accept:Boolean)="move:vote:$token:"+if(accept)"yes"else "no"
    fun receive(seat:Int,raw:String){require(!rejected&&seat in pending&&(raw==reply(true)||raw==reply(false)));pending.remove(seat);if(raw==reply(false))rejected=true}
    fun apply(m:HezarMatch,connected:Set<Int>){
        require(m.roster.mode=="network"&&agreed&&connected==voters&&missing in m.controllers.indices&&!m.controllers[missing])
        require(connected==(1 until m.controllers.size).filter{!m.controllers[it]&&it!=missing}.toSet())
        m.coverSeat(missing)
    }
    companion object{
        fun read(raw:String,seat:Int,n:Int):HezarCoverVote{
            val p=raw.split(':');require(p.size==4&&seat in 1 until n);val m=p[2].toInt()
            require(m in 1 until n&&m!=seat);return HezarCoverVote(m,setOf(seat),p[3]).also{require(it.query()==raw)}
        }
    }
}
