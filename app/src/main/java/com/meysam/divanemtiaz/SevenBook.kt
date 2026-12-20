package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A public score sheet is a separate format, never a playable private checkpoint. */
internal data class SevenResult(val id:String,val roster:SevenRoster,val round:Int,val rev:Int,
    val totals:List<Int>,val out:List<Boolean>,val ledger:List<List<Int>>,val winners:List<Int>,val controllers:List<Boolean>) {
    init {
        require(UUID.fromString(id).toString()==id && round in 1..10000 && rev>=round)
        val n=roster.names.size
        require(ledger.size==round && totals.size==n && out.size==n)
        require(ledger.all { row -> row.size==n && row.all { it in 0..10000 } })
        require(totals==List(n) { i -> ledger.sumOf { it[i] } })
        require(controllers.size==n && roster.bots.indices.all { !roster.bots[it] || controllers[it] })
        if(roster.mode=="network") require(!controllers[0]) else require(controllers==roster.bots)
        val eliminated=MutableList(n) { false }
        val sum=MutableList(n) { 0 }
        val rules=roster.rules
        var done=false
        ledger.forEachIndexed { index,row ->
            require(!done && row.indices.all { !eliminated[it] || row[it]==0 })
            row.forEachIndexed { i,v -> sum[i]+=v }
            if(rules.eliminate) {
                val surviving=(0 until n).filter { !eliminated[it] }
                val stay=surviving.filter { sum[it]<rules.limit }.ifEmpty {
                    surviving.filter { sum[it]==surviving.minOf { i->sum[i] } }
                }
                for(i in surviving) if(i !in stay) eliminated[i]=true
                done=stay.size<=1 || stay.all { sum[it]>=rules.limit }
            } else done=if(rules.rounds>0) index+1>=rules.rounds else sum.max()>=rules.limit
        }
        require(done && out==eliminated)
        val eligible=out.indices.filter { !out[it] }.ifEmpty { out.indices.toList() }
        require(winners==eligible.filter { totals[it]==eligible.minOf { i->totals[i] } })
    }
    val last get()=ledger.last()
    fun encode():String=JSONObject().put("schema",1).put("id",id).put("roster",roster.encode())
        .put("round",round).put("rev",rev).put("totals",JSONArray(totals)).put("out",JSONArray(out))
        .put("ledger",JSONArray(ledger.map { JSONArray(it) })).put("winners",JSONArray(winners)).put("controllers",JSONArray(controllers))
        .put("complete",true).toString()
    companion object {
        fun read(raw:String):SevenResult {
            require(raw.length<=2_000_000)
            val j=JSONObject(raw)
            require(j.getInt("schema")==1 && j.getBoolean("complete"))
            val roster=SevenRoster.decode(j.getJSONObject("roster"))
            fun numbers(a:JSONArray)=List(a.length()) { a.getInt(it) }
            val ledger=j.getJSONArray("ledger")
            val out=j.getJSONArray("out")
            val controls=j.getJSONArray("controllers")
            return SevenResult(j.getString("id"),roster,j.getInt("round"),j.getInt("rev"),
                numbers(j.getJSONArray("totals")),List(out.length()) { out.getBoolean(it) },
                List(ledger.length()) { numbers(ledger.getJSONArray(it)) },numbers(j.getJSONArray("winners")),
                List(controls.length()) { controls.getBoolean(it) })
        }
    }
}

/** Live network hand/deck data remains on the host. A backup can contain only
 * local checkpoints or completed public score sheets, not authentication tokens.
 * Never overwrite a completed result or a divergent active match with a newer timestamp. */
internal class SevenBook(private val store:KeyValueStore) {
    private val index="sevens_ids"
    private fun game(id:String)="sevens_game_"+id
    private fun report(id:String)="sevens_result_"+id
    private fun date(id:String)="sevens_at_"+id
    private fun get(key:String,pending:Map<String,String?>)=if(pending.containsKey(key)) pending[key] else store.get(key)
    private fun index(pending:Map<String,String?>):List<String> =
        JSONArray(get(index,pending)?:"[]").let { a -> List(a.length()) { a.getString(it) } }
    fun ids()=index(emptyMap())
    fun read(id:String,pending:Map<String,String?> = emptyMap()):SevenMatch?=
        get(game(id),pending)?.let { SevenMatch.decode(it).also { m -> require(m.id==id) } }
    fun result(id:String,pending:Map<String,String?> = emptyMap()):SevenResult?=
        get(report(id),pending)?.let { SevenResult.read(it).also { r -> require(r.id==id) } }
    fun time(id:String)=store.get(date(id))?.toLongOrNull()?:0L

    fun changes(m:SevenMatch):Map<String,String?> {
        val old=read(m.id)
        val previous=result(m.id)
        if(old!=null) require(old.isPrefixOf(m)) { "conflicting or older checkpoint" }
        val finished=if(m.complete) SevenResult.read(m.archive()) else null
        if(previous!=null) {
            require(previous==finished) { "a finished match cannot be changed" }
            return emptyMap()
        }
        return linkedMapOf(game(m.id) to m.encode(),report(m.id) to finished?.encode(),
            date(m.id) to System.currentTimeMillis().toString(),
            index to JSONArray((listOf(m.id)+ids()).distinct()).toString())
    }
    fun save(m:SevenMatch) { store.write(changes(m)) }
    fun delete(id:String) {
        require(!SevenLeagues(store).linked(id)) { "league fixture is retained" }
        store.write(mapOf(game(id) to null,report(id) to null,date(id) to null,
            index to JSONArray(ids().filterNot { it==id }).toString()))
    }

    fun backup()=JSONArray().apply {
        ids().forEach { id ->
            val r=result(id)
            if(r!=null) {
                if(r.roster.mode!="practice") put(JSONObject().put("at",time(id)).put("result",r.encode()))
            } else {
                val m=read(id)
                if(m!=null && m.roster.mode !in listOf("network","practice"))
                    put(JSONObject().put("at",time(id)).put("match",m.encode()))
            }
        }
    }

    /** Validate the entire incoming set before returning atomic storage changes. */
    fun merge(data:JSONArray):Map<String,String?> {
        require(data.length()<=10000)
        val known=ids().toMutableSet()
        val pending=linkedMapOf<String,String?>()
        repeat(data.length()) { i ->
            val row=data.getJSONObject(i)
            val at=row.getLong("at").also { require(it>=0) }
            require(row.has("match")!=row.has("result"))
            if(row.has("result")) {
                val r=SevenResult.read(row.getString("result"))
                require(r.roster.mode!="practice")
                val previous=result(r.id,pending)
                if(previous!=null) require(previous==r)
                else {
                    val old=read(r.id,pending)
                    if(old!=null) {
                        // A public archive is not replay evidence for an active private game.
                        // Keep the host checkpoint intact, even if the import claims it ended.
                        if(old.complete) require(SevenResult.read(old.archive())==r)
                    } else {
                        known.add(r.id)
                        pending[report(r.id)]=r.encode()
                        pending[date(r.id)]=at.toString()
                    }
                }
            } else {
                val m=SevenMatch.decode(row.getString("match"))
                require(!m.complete && m.roster.mode !in listOf("network","practice"))
                val r=result(m.id,pending)
                if(r==null) {
                    val old=read(m.id,pending)
                    if(old==null || old.isPrefixOf(m)) {
                        known.add(m.id)
                        pending[game(m.id)]=m.encode()
                        pending[date(m.id)]=at.toString()
                    } else require(m.isPrefixOf(old)) { "conflicting checkpoint" }
                }
            }
        }
        pending[index]=JSONArray(known.toList()).toString()
        return pending
    }
}
