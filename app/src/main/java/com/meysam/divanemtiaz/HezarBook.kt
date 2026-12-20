package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Public, non-playable score archive. No cards, private deck, journal or room tokens. */
internal data class HezarResult(val id:String,val roster:HezarRoster,val rev:Int,val ledger:List<List<Int>>,
    val controllers:List<Boolean>,val winners:List<Int>) {
    val totals get()=List(roster.names.size){i->ledger.sumOf{it[i]}}
    val sideTotals get()=if(roster.rules.team)List(2){t->totals.indices.filter{roster.teams[it]==t}.sumOf{totals[it]}}else totals
    init {
        require(UUID.fromString(id).toString()==id && ledger.size in 1..500 && rev>=ledger.size)
        val n=roster.names.size;val max=roster.rules.decks*400+roster.rules.jokers*40
        require(ledger.all{row->row.size==n && row.all{it==-50 || it in 5..max && it%5==0} && row.filter{it>0}.sum()<=max})
        require(controllers.size==n && roster.bots.indices.all{!roster.bots[it] || controllers[it]})
        require(if(roster.mode=="network")!controllers[0]else controllers==roster.bots)
        val scores=sideTotals
        require(winners==scores.indices.filter{scores[it]==scores.maxOrNull()})
        // One earlier threshold may have tied; referee-authorized extra hands may then lower totals.
        require(ledger.indices.any{j->
            val ts=List(n){i->ledger.take(j+1).sumOf{it[i]}}
            val sides=if(roster.rules.team)List(2){t->ts.indices.filter{roster.teams[it]==t}.sumOf{ts[it]}}else ts
            roster.rules.target>0&&sides.any{it>=roster.rules.target} || roster.rules.roundLimit>0&&j+1>=roster.rules.roundLimit
        })
    }
    fun encode():String=JSONObject().put("schema",1).put("id",id).put("roster",roster.encode())
        .put("rev",rev).put("ledger",JSONArray(ledger.map{JSONArray(it)}))
        .put("winners",JSONArray(winners)).put("controllers",JSONArray(controllers)).toString()
    companion object {
        fun from(m:HezarMatch):HezarResult{require(m.complete);return HezarResult(m.id,m.roster,m.rev,m.ledger,m.controllers,m.winners)}
        fun read(raw:String):HezarResult {
            require(raw.length<=2_000_000);val j=JSONObject(raw);require(j.getInt("schema")==1)
            fun list(a:JSONArray)=List(a.length()){a.getInt(it)}
            val rows=j.getJSONArray("ledger");val controllers=j.getJSONArray("controllers")
            return HezarResult(j.getString("id"),HezarRoster.decode(j.getJSONObject("roster")),j.getInt("rev"),
                List(rows.length()){list(rows.getJSONArray(it))},List(controllers.length()){controllers.getBoolean(it)},list(j.getJSONArray("winners")))
        }
    }
}
/** Atomic checkpoints and public archives. Never overwrite an authoritative match with public scores. */
internal class HezarBook(private val store:KeyValueStore) {
    private val index="hezar_digital_ids"
    private fun key(id:String)="hezar_digital_"+id
    private fun report(id:String)="hezar_result_"+id
    private fun date(id:String)="hezar_at_"+id
    private fun get(k:String,p:Map<String,String?>)=if(p.containsKey(k))p[k]else store.get(k)
    fun ids():List<String> = JSONArray(store.get(index)?:"[]").let{a->List(a.length()){a.getString(it)}}
    fun read(id:String,p:Map<String,String?> = emptyMap()):HezarMatch?=get(key(id),p)?.let{HezarMatch.decode(it).also{m->require(m.id==id)}}
    fun result(id:String,p:Map<String,String?> = emptyMap()):HezarResult?=get(report(id),p)?.let{HezarResult.read(it).also{r->require(r.id==id)}}
    fun time(id:String)=store.get(date(id))?.toLongOrNull()?:0L
    fun save(m:HezarMatch) { val c=changes(m);if(c.isNotEmpty())store.write(c) }
    fun changes(m:HezarMatch):Map<String,String?> {
        val old=read(m.id);val previous=result(m.id)
        if(old!=null)require(old.isPrefixOf(m) && (!old.complete || old.rev==m.rev))
        val finished=if(m.complete)HezarResult.from(m)else null
        if(previous!=null){require(previous==finished);return emptyMap()}
        val encoded=m.encode()
        if(store.get(key(m.id))==encoded)return emptyMap()
        return mapOf(key(m.id) to encoded,report(m.id) to finished?.encode(),date(m.id) to System.currentTimeMillis().toString(),
            index to JSONArray((listOf(m.id)+ids()).distinct()).toString())
    }
    fun delete(id:String){store.write(mapOf(key(id) to null,report(id) to null,date(id) to null,index to JSONArray(ids().filter{it!=id}).toString()))}
    fun backup()=JSONArray().apply{
        ids().forEach{id->
            val r=result(id)
            if(r!=null){if(r.roster.mode!="practice")put(JSONObject().put("at",time(id)).put("result",r.encode()))}
            else {val m=read(id);if(m!=null && m.roster.mode=="local")put(JSONObject().put("at",time(id)).put("match",m.encode()))}
        }
    }
    fun merge(data:JSONArray):Map<String,String?> {
        require(data.length()<=10000)
        val known=ids().toMutableSet();val pending=linkedMapOf<String,String?>()
        repeat(data.length()){i->
            val row=data.getJSONObject(i);val at=row.getLong("at");require(at>=0&&row.has("match")!=row.has("result"))
            if(row.has("result")){
                val r=HezarResult.read(row.getString("result"));require(r.roster.mode!="practice")
                val previous=result(r.id,pending);val old=read(r.id,pending)
                if(previous!=null)require(previous==r)
                else if(old!=null){
                    if(old.complete)require(HezarResult.from(old)==r)
                    else {
                        // A newer public result may conclude an exported local checkpoint,
                        // but a conflicting branch must not silently overwrite it.
                        require(old.roster==r.roster && r.rev>old.rev && r.ledger.take(old.ledger.size)==old.ledger)
                        pending[key(r.id)]=null
                    }
                    known.add(r.id);pending[report(r.id)]=r.encode();pending[date(r.id)]=maxOf(at,time(r.id)).toString()
                }
                else {known.add(r.id);pending[report(r.id)]=r.encode();pending[date(r.id)]=at.toString()}
            }else{
                val m=HezarMatch.decode(row.getString("match"));require(!m.complete&&m.roster.mode=="local")
                if(result(m.id,pending)==null){
                    val old=read(m.id,pending)
                    if(old==null||old.isPrefixOf(m)){known.add(m.id);pending[key(m.id)]=m.encode();pending[date(m.id)]=at.toString()}
                    else require(m.isPrefixOf(old))
                }
            }
        }
        pending[index]=JSONArray(known.toList()).toString();return pending
    }
}
