package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Public archive: referee-compatible results only, no deck, hand, room credentials or move journal. */
internal data class DoloResult(val id:String,val roster:DoloRoster,val rev:Int,val rounds:List<Round>,val winners:List<Int>,val controllers:List<Boolean>){
    val totals get()=List(roster.names.size){i->rounds.sumOf{it.score(i)}}
    init {
        require(UUID.fromString(id).toString()==id&&rounds.size in 2..4000&&rev>=rounds.size)
        val n=roster.names.size
        require(controllers.size==n&&roster.bots.indices.all{!roster.bots[it]||controllers[it]})
        require(if(roster.mode=="network")!controllers[0]else controllers==roster.bots)
        val session=GameSession(1,GameType.DOLO,roster.names.mapIndexed{i,s->Side(s,roster.avatars[i])},rules=GameRules(dolo=roster.rules))
        for(row in rounds){
            val st=DoloEngine.state(session);require(st.active.size>=2&&row.scores.size==n&&row.raw.size==n)
            if(row.kind==RoundKind.DOLO_HAND){
                require(!st.eliminationDue&&row.note=="دیجیتال"&&row.outcome==-1&&row.contractTeam in st.active&&row.suit in Suit.all&&row.numbers.size==n)
                require(row.dealerName in roster.names&&row.dealerTeam in -1..1)
                val size=DoloDeck.size(st.active.size)
                require(row.bid in 0..size&&row.numbers.indices.all{i->if(i in st.active)row.numbers[i] in row.bid..size&&row.raw[i] in 0..1&&(row.numbers[i]!=0||row.raw[i]==1) else row.numbers[i]==-1&&row.raw[i]==0})
                require(row.scores==DoloEngine.scoreRound(row,n,roster.rules))
                require(st.active.filter{row.raw[it]==1}.sumOf{row.numbers[it]}<=size)
            }else{
                require(row.kind==RoundKind.DOLO_ELIM&&st.eliminationDue&&row.scores.all{it==0}&&row.raw.all{it in 0..1}&&row.numbers.isEmpty())
                val cut=DoloEngine.eliminationCut(st,roster.rules)
                if(row.bid>0)require(row.note=="تساوی در خط حذف"&&row.bid==roster.rules.tieExtraHands&&cut.tied.isNotEmpty()&&row.raw.all{it==0})
                else require(row.note=="حذف"&&row.bid==0&&cut.tied.isEmpty()&&row.raw.indices.filter{row.raw[it]==1}.toSet()==cut.confirmed.toSet())
            }
            session.rounds.add(row)
        }
        require(DoloEngine.isComplete(session)&&winners==DoloEngine.state(session).active)
    }
    fun encode():String=JSONObject().put("schema",1).put("id",id).put("roster",roster.encode()).put("rev",rev)
        .put("rounds",JSONArray(rounds.map(GameCodec::encodeRound))).put("winners",JSONArray(winners)).put("controllers",JSONArray(controllers)).toString()
    companion object {
        fun from(m:DoloMatch):DoloResult{require(m.complete);return DoloResult(m.id,m.roster,m.rev,m.rounds,m.winners,m.controllers)}
        fun read(raw:String):DoloResult{
            require(raw.length<=6_000_000);val j=JSONObject(raw);require(j.getInt("schema")==1)
            val rows=j.getJSONArray("rounds");val w=j.getJSONArray("winners");val c=j.getJSONArray("controllers")
            require(rows.length() in 2..4000&&w.length()==1&&c.length() in 3..12)
            return DoloResult(j.getString("id"),DoloRoster.decode(j.getJSONObject("roster")),j.getInt("rev"),
                List(rows.length()){GameCodec.decodeRound(rows.getJSONObject(it))},List(w.length()){w.getInt(it)},List(c.length()){c.getBoolean(it)})
        }
    }
}

/** A local checkpoint is separate from the public result. Writes are atomic and idempotent. */
internal class DoloBook(private val store:KeyValueStore){
    private val index="dolo_digital_ids"
    private fun key(id:String)="dolo_digital_$id"
    private fun resultKey(id:String)="dolo_result_$id"
    private fun atKey(id:String)="dolo_at_$id"
    private fun deliveryKey(id:String)="dolo_delivery_$id"
    private fun get(k:String,p:Map<String,String?>)=if(p.containsKey(k))p[k]else store.get(k)
    fun ids()=JSONArray(store.get(index)?:"[]").let{a->List(a.length()){a.getString(it)}}
    fun time(id:String)=store.get(atKey(id))?.toLongOrNull()?:0L
    fun read(id:String,p:Map<String,String?> = emptyMap())=get(key(id),p)?.let{DoloMatch.decode(it).also{m->require(m.id==id)}}
    fun result(id:String,p:Map<String,String?> = emptyMap())=get(resultKey(id),p)?.let{DoloResult.read(it).also{r->require(r.id==id)}}
    fun changes(m:DoloMatch):Map<String,String?>{
        val old=read(m.id);val report=result(m.id)
        if(report!=null){require(m.complete&&report==DoloResult.from(m));return emptyMap()}
        require(old==null||old.isPrefixOf(m))
        val encoded=m.encode()
        if(!m.complete&&store.get(key(m.id))==encoded)return emptyMap()
        return mapOf(index to JSONArray((listOf(m.id)+ids()).distinct()).toString(),atKey(m.id) to System.currentTimeMillis().toString(),
            key(m.id) to if(m.complete&&m.roster.mode!="network")null else encoded,resultKey(m.id) to if(m.complete)DoloResult.from(m).encode() else null)
    }
    fun save(m:DoloMatch){val c=changes(m);if(c.isNotEmpty())store.write(c)}
    fun deliveredSeats(m:DoloMatch):Set<Int>{
        require(m.complete&&m.roster.mode=="network")
        val a=JSONArray(store.get(deliveryKey(m.id))?:"[]")
        return List(a.length()){a.getInt(it)}.toSet().also{seats->require(seats.all{it in 1 until m.roster.names.size&&!m.controllers[it]})}
    }
    fun markNetworkDelivered(m:DoloMatch,seat:Int){
        require(m.complete&&m.roster.mode=="network"&&seat in 1 until m.roster.names.size&&!m.controllers[seat]&&result(m.id)==DoloResult.from(m))
        store.write(mapOf(deliveryKey(m.id) to JSONArray((deliveredSeats(m)+seat).sorted()).toString()))
    }
    /** Completed network checkpoint stays private until all invited human seats acknowledge
     * the validated public archive. Reopening after process loss can retransmit from it. */
    fun finishNetworkDelivery(m:DoloMatch){
        require(m.complete&&m.roster.mode=="network"&&result(m.id)==DoloResult.from(m))
        require(deliveredSeats(m).containsAll((1 until m.roster.names.size).filter{!m.controllers[it]}))
        val current=read(m.id)
        if(current!=null){require(current.complete&&current.encode()==m.encode());store.write(mapOf(key(m.id) to null))}
    }
    fun delete(id:String){store.write(mapOf(index to JSONArray(ids().filter{it!=id}).toString(),key(id) to null,resultKey(id) to null,atKey(id) to null,deliveryKey(id) to null))}
    fun backup()=JSONArray().apply{for(id in ids()){
        val report=result(id)
        if(report!=null){if(report.roster.mode!="practice")put(JSONObject().put("at",time(id)).put("result",report.encode()))}
        else read(id)?.takeIf{it.roster.mode=="local"}?.let{put(JSONObject().put("at",time(id)).put("match",it.encode()))}
    }}
    fun merge(data:JSONArray):Map<String,String?>{
        require(data.length()<=10000);val known=ids().toMutableSet();val pending=linkedMapOf<String,String?>()
        repeat(data.length()){i->
            val row=data.getJSONObject(i);val at=row.getLong("at");require(at>=0&&row.has("match")!=row.has("result"))
            if(row.has("result")){
                val r=DoloResult.read(row.getString("result"));require(r.roster.mode!="practice")
                val old=result(r.id,pending);val match=read(r.id,pending)
                if(old!=null)require(old==r)
                else {
                    // A score archive cannot prove an unseen partial-hand branch. Never silently discard it.
                    // The explicit conflict is handled by the future backup UI; a fresh initial checkpoint is safe.
                    if(match!=null)require(match.roster==r.roster&&r.rev>match.rev&&r.rounds.take(match.rounds.size)==match.rounds&&match.rev==0)
                    known.add(r.id);pending[key(r.id)]=null;pending[resultKey(r.id)]=r.encode();pending[atKey(r.id)]=maxOf(at,time(r.id)).toString()
                }
            }else{
                val m=DoloMatch.decode(row.getString("match"));require(m.roster.mode=="local"&&!m.complete)
                val r=result(m.id,pending);val old=read(m.id,pending)
                if(r!=null)require(m.roster==r.roster&&r.rev>m.rev&&r.rounds.take(m.rounds.size)==m.rounds&&m.rev==0)
                else if(old==null||old.isPrefixOf(m)){known.add(m.id);pending[key(m.id)]=m.encode();pending[atKey(m.id)]=maxOf(at,time(m.id)).toString()}
                else require(m.isPrefixOf(old))
            }
        }
        pending[index]=JSONArray(known.toList()).toString();return pending
    }
}
