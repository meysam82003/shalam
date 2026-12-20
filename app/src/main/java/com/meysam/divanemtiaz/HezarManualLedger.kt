package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Physical table score audit, intentionally not a playable or simulated digital match.
 * A referee records each player's verified final card points (-50 for no series). */
internal data class HezarManualLedger(val id:String=UUID.randomUUID().toString(),
    val at:Long=System.currentTimeMillis(),val rows:List<List<Int>> = emptyList(),val continued:List<Int> = emptyList(),val shared:Boolean=false) {
    init { require(UUID.fromString(id).toString()==id && at>=0 && rows.size<=500 && continued==continued.distinct().sorted()) }
    data class Outcome(val sides:List<Int>,val winner:Int?,val tie:Boolean,val complete:Boolean)
    fun evaluate(r:HezarRoster):Outcome {
        val n=r.names.size; val max=r.rules.decks*400+r.rules.jokers*40
        val totals=MutableList(n){0};var ended=false;var tie=false
        var sides=listOf(0,0); var extra=false
        require(r.teams.toSet()==setOf(0,1))
        require(continued.all{it in 1..rows.size})
        rows.forEachIndexed{i,row->
            require(!ended && !tie && row.size==n && row.all{it==-50 || it in 5..max && it%5==0} && row.filter{it>0}.sum()<=max)
            row.forEachIndexed{j,p->totals[j]+=p}
            sides=List(2){t->totals.indices.filter{r.teams[it]==t}.sumOf{totals[it]}}
            val threshold=extra || r.rules.target>0&&sides.any{it>=r.rules.target} || r.rules.roundLimit>0&&i+1>=r.rules.roundLimit
            ended=threshold && sides[0]!=sides[1]
            tie=threshold && sides[0]==sides[1]
            if(i+1 in continued){require(tie);tie=false;extra=true}
        }
        require(!shared || tie)
        return Outcome(sides,if(ended)if(sides[0]>sides[1])0 else 1 else null,tie&&!shared,ended||shared)
    }
    fun append(r:HezarRoster,row:List<Int>):HezarManualLedger{
        val state=evaluate(r);require(!state.complete&&!state.tie)
        return copy(rows=rows+listOf(row.toList())).also{it.evaluate(r)}
    }
    fun rule(r:HezarRoster,extra:Boolean):HezarManualLedger{
        require(evaluate(r).tie)
        return (if(extra)copy(continued=continued+rows.size)else copy(shared=true)).also{it.evaluate(r)}
    }
    fun isPrefixOf(other:HezarManualLedger)=id==other.id && at==other.at && rows.size<=other.rows.size &&
        rows==other.rows.take(rows.size) && continued==other.continued.take(continued.size) && (!shared||this==other)
    fun encode()=JSONObject().put("id",id).put("at",at).put("rows",JSONArray(rows.map{JSONArray(it)}))
        .put("continued",JSONArray(continued)).put("shared",shared)
    companion object {
        fun decode(j:JSONObject):HezarManualLedger {
            val rows=j.getJSONArray("rows"); val c=j.getJSONArray("continued")
            return HezarManualLedger(j.getString("id"),j.getLong("at"),List(rows.length()){i->
                val a=rows.getJSONArray(i);List(a.length()){a.getInt(it)}},List(c.length()){c.getInt(it)},j.getBoolean("shared"))
        }
    }
}
