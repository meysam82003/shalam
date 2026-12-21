package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Application payload for a future authenticated/encrypted seat-specific Divan Connect link.
 * This is not transport, discovery, proof of identity, or a full host checkpoint. */
internal object DoloPacket {
    private const val LIMIT=2048
    private fun size(s:String)=s.also{require(it.toByteArray().size<=LIMIT)}
    private fun plays(cards:List<Played>)=JSONArray(cards.flatMap{listOf(it.seat,it.card)})
    fun state(m:DoloMatch,seat:Int):String{
        require(m.roster.mode=="network"&&m.rosterLocked&&seat in 1 until m.roster.names.size&&!m.controllers[seat])
        val v=m.view(seat)
        val j=JSONObject().put("id",m.id).put("s",seat).put("r",v.rev).put("p",v.phase.ordinal).put("n",v.handNumber)
            .put("d",v.dealer).put("h",v.holder).put("t",v.turn).put("a",JSONArray(v.active)).put("z",v.handSize)
            .put("x",JSONArray(v.removed)).put("m",v.minimum).put("u",v.trump).put("b",JSONArray(v.bids))
            .put("own",JSONArray(v.hand)).put("c",JSONArray(v.counts)).put("tr",plays(v.trick))
            .put("past",JSONArray(v.played.map{row->JSONArray(listOf(row.winner)+row.cards.flatMap{listOf(it.seat,it.card)})}))
            .put("w",JSONArray(v.wins)).put("tot",JSONArray(v.totals)).put("st",JSONArray(v.stageTotals))
            .put("i",v.stageHands).put("due",v.handsDue).put("win",JSONArray(v.winners)).put("bots",JSONArray(v.controllers))
        return size("state:dolo:$j")
    }
    fun read(raw:String,matchId:String,roster:DoloRoster,expectedSeat:Int,previous:DoloView?=null):DoloView{
        require(UUID.fromString(matchId).toString()==matchId&&roster.mode=="network"&&expectedSeat in 1 until roster.names.size&&!roster.bots[expectedSeat])
        require(raw.startsWith("state:dolo:"));val j=JSONObject(size(raw).removePrefix("state:dolo:"));val n=roster.names.size
        val keys=setOf("id","s","r","p","n","d","h","t","a","z","x","m","u","b","own","c","tr","past","w","tot","st","i","due","win","bots")
        require(j.keys().asSequence().toSet()==keys&&j.getString("id")==matchId)
        fun num(k:String):Int{require(j.get(k)is Int);return j.getInt(k)}
        fun list(a:JSONArray,min:Int,max:Int):List<Int>{require(a.length() in min..max);return List(a.length()){require(a.get(it)is Int);a.getInt(it)}}
        fun ints(k:String,min:Int,max:Int)=list(j.getJSONArray(k),min,max)
        fun parse(row:List<Int>):List<Played>{require(row.size%2==0);return row.chunked(2).map{require(it[0] in 0 until n&&it[1] in 0..51);Played(it[0],it[1])}}
        val seat=num("s");val rev=num("r");val handNumber=num("n");val phase=DoloPhase.values().getOrNull(num("p"))?:error("phase")
        require(seat==expectedSeat&&rev>=0&&handNumber in 1..2000)
        val active=ints("a",1,n);require(active==active.distinct().sorted()&&active.all{it in 0 until n})
        require(if(phase==DoloPhase.COMPLETE)active.size==1 else active.size>=2)
        val dealer=num("d");val holder=num("h");val turn=num("t");val trump=num("u");val minimum=num("m");val handSize=num("z")
        val removed=ints("x",0,11);val bids=ints("b",n,n);val hand=ints("own",0,26);val counts=ints("c",n,n)
        val trick=parse(ints("tr",0,2*n));val past=j.getJSONArray("past");require(past.length()<=26)
        val played=List(past.length()){val r=list(past.getJSONArray(it),5,1+2*n);DoloDigitalTrick(parse(r.drop(1)),r.first())}
        val dealtSeats=if(phase==DoloPhase.COMPLETE)played.firstOrNull()?.cards?.map{it.seat}?.sorted()?:error("missing final hand")else active
        require(dealtSeats.size in 2..n&&dealtSeats.toSet().size==dealtSeats.size&&active.all{it in dealtSeats}&&dealer in dealtSeats&&holder in dealtSeats)
        require(handSize==DoloDeck.size(dealtSeats.size)&&removed==DoloDeck.removed(dealtSeats.size)&&minimum in -1..handSize)
        require(minimum>=0||dealtSeats.size==2&&roster.finalTwoMinimum==null&&phase in listOf(DoloPhase.TRUMP,DoloPhase.DECLARE))
        require(if(phase==DoloPhase.TRUMP)trump==-1 else trump in 0..3)
        val cards=DoloDeck.cards(dealtSeats.size).toSet();val known=hand+trick.map{it.card}+played.flatMap{r->r.cards.map{it.card}}
        require(known.all{it in cards}&&known.size==known.toSet().size&&counts.all{it in 0..handSize}&&counts[seat]==hand.size)
        require(counts.sum()+trick.size+played.sumOf{it.cards.size}==cards.size)
        fun next(s:Int)=(1..n).map{(s+it)%n}.first{it in dealtSeats}
        var leader=holder;val taken=MutableList(n){0};val drawn=MutableList(n){0}
        for(row in played){
            require(trump in 0..3&&row.cards.size==dealtSeats.size&&row.cards.first().seat==leader)
            var p=leader
            for(c in row.cards){require(c.seat==p);drawn[p]++;p=next(p)}
            val winner=row.cards.maxBy{Tricks.power(it.card,row.cards.first().card/13,trump)}.seat
            require(row.winner==winner);taken[winner]++;leader=winner
        }
        require(trick.size<dealtSeats.size);var p=leader
        for(c in trick){require(c.seat==p);drawn[p]++;p=next(p)}
        require(counts.indices.all{i->counts[i]==if(i in dealtSeats)handSize-drawn[i]else 0})
        val wins=ints("w",n,n);require(wins==taken)
        require(bids.indices.all{i->if(i !in dealtSeats)bids[i]==-1 else bids[i]==-1||minimum>=0&&bids[i] in minimum..handSize})
        when(phase){
            DoloPhase.TRUMP -> require(turn==holder&&bids.all{it==-1}&&played.isEmpty()&&trick.isEmpty())
            DoloPhase.DECLARE -> require(played.isEmpty()&&trick.isEmpty()&&turn==(0 until n).map{(holder+it)%n}.firstOrNull{it in active&&bids[it]<0})
            DoloPhase.PLAY -> require(dealtSeats.all{bids[it]>=0}&&turn==p&&counts[turn]>0)
            else -> require(turn==-1&&counts.all{it==0}&&trick.isEmpty()&&played.size==handSize&&dealtSeats.all{bids[it]>=0})
        }
        val stage=ints("st",n,n);val totals=ints("tot",n,n);val handsInStage=num("i");val handsDue=num("due")
        require(handsInStage>=0&&handsDue in 1..500&&handsInStage<=handsDue)
        val cut=if(phase==DoloPhase.CUT){require(handsInStage==handsDue);DoloEngine.eliminationCut(DoloState(active,emptyMap(),handsInStage,handsDue,stage,false),roster.rules)}else null
        val winners=ints("win",0,1);require(winners==if(phase==DoloPhase.COMPLETE)active else emptyList<Int>())
        val ba=j.getJSONArray("bots");require(ba.length()==n);val controllers=List(n){require(ba.get(it)is Boolean);ba.getBoolean(it)}
        require(!controllers[0]&&!controllers[seat]&&roster.bots.indices.all{!roster.bots[it]||controllers[it]})
        val legal=if(phase!=DoloPhase.PLAY||seat!=turn)emptyList()else trick.firstOrNull()?.let{lead->hand.filter{it/13==lead.card/13}.ifEmpty{hand}}?:hand
        val v=DoloView(roster,seat,rev,phase,handNumber,dealer,holder,turn,active,handSize,removed,minimum,trump,bids,hand,counts,legal,trick,played.lastOrNull(),wins,played,totals,stage,handsInStage,handsDue,cut,winners,controllers)
        previous?.let{old->require(old.roster==roster&&old.seat==seat&&rev>=old.rev&&handNumber>=old.handNumber&&old.active.containsAll(active)&&old.controllers.indices.all{!old.controllers[it]||controllers[it]});if(rev==old.rev)require(v==old)}
        return v
    }
    fun command(v:DoloView,matchId:String,kind:String,value:Int):String{
        require(UUID.fromString(matchId).toString()==matchId&&v.roster.mode=="network"&&v.seat>0&&!v.controllers[v.seat])
        require(when(kind){"trump"->v.phase==DoloPhase.TRUMP&&v.holder==v.seat&&value in 0..3;"declare"->v.mayDeclare&&value in v.minimum..v.handSize;"play"->value in v.legal;else->false})
        return "move:dolo:$matchId:${v.handNumber}:${v.rev}:$kind:$value"
    }
    /** Caller must supply the already authenticated seat, never one claimed by a message. */
    fun accept(m:DoloMatch,authenticatedSeat:Int,raw:String):Boolean{
        require(m.roster.mode=="network"&&m.rosterLocked&&authenticatedSeat in 1 until m.roster.names.size&&!m.controllers[authenticatedSeat]&&raw.length<=128)
        val p=raw.split(':');require(p.size==7&&p[0]=="move"&&p[1]=="dolo"&&p[2]==m.id)
        val hand=p[3].toInt();val rev=p[4].toInt();val value=p[6].toInt()
        if(hand!=m.handNumber||rev!=m.rev)return false
        when(p[5]){"trump"->m.chooseTrump(authenticatedSeat,rev,value);"declare"->m.declare(authenticatedSeat,rev,value);"play"->m.play(authenticatedSeat,rev,value);else->throw IllegalArgumentException("host-only or unknown action")}
        return true
    }
}
