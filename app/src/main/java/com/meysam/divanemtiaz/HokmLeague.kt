package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject

/** Each pairing is one two-against-two match. The existing book owns final results. */
internal data class HokmLeague(val title:String,val teams:List<CupEntry>,val rules:TableRules,
    val id:String=java.util.UUID.randomUUID().toString()) {
    init {
        require(id.matches(Regex("[a-zA-Z0-9-]{1,40}")) && title.isNotBlank() && title.length<=40)
        require(teams.size in 2..16 && teams.map { it.name }.distinct().size==teams.size)
        require(teams.all { it.name.isNotBlank() && it.name.length<=40 && it.players.size==2 })
        val names=teams.flatMap { it.players }
        require(names.all { it.isNotBlank() && it.length<=40 } && names.distinct().size==names.size)
        require(rules.game==TableGame.HOKM)
    }
    val plan=DivanCup(teams.size,1,CupFormat.LEAGUE)
    fun key(b:CupBoard)="hk_"+id+"_"+b.home+"_"+b.away
    fun players(b:CupBoard)=teams[b.home].players.zip(teams[b.away].players).flatMap { listOf(it.first,it.second) }
    fun encode()=JSONObject().put("schema",1).put("id",id).put("title",title)
        .put("teams",JSONArray(teams.map { JSONObject().put("name",it.name).put("players",JSONArray(it.players)) }))
        .put("target",rules.hokmTarget).put("sweep",rules.sweep).put("reverse",rules.reverseSweep)
        .put("exact",rules.exactHokm).put("step",rules.step)
    companion object {
        fun read(data:JSONObject):HokmLeague {
            require(data.getInt("schema")==1)
            val teams=data.getJSONArray("teams")
            return HokmLeague(data.getString("title"),List(teams.length()) { i ->
                val t=teams.getJSONObject(i)
                CupEntry(t.getString("name"),t.getJSONArray("players").words())
            },TableRules(TableGame.HOKM,step=data.getInt("step"),hokmTarget=data.getInt("target"),
                sweep=data.getInt("sweep"),reverseSweep=data.getInt("reverse"),exactHokm=data.getBoolean("exact")),data.getString("id"))
        }
    }
}

internal class HokmLeagues(private val store:KeyValueStore) {
    private val index="hokm_leagues"
    private fun key(id:String)="hokm_league_"+id
    fun ids()=JSONArray(store.get(index)?:"[]").words()
    fun read(id:String)=HokmLeague.read(JSONObject(requireNotNull(store.get(key(id))))).also { require(it.id==id) }
    fun create(c:HokmLeague) {
        require(store.get(key(c.id))==null)
        store.write(mapOf(key(c.id) to c.encode().toString(),index to JSONArray(listOf(c.id)+ids()).toString()))
    }
    fun result(c:HokmLeague,b:CupBoard,pending:Map<String,String?> = emptyMap()):CourtReview? {
        val k="court_game_"+c.key(b)
        val raw=pending[k] ?: store.get(k) ?: return null
        val review=CourtReview.read(JSONObject(raw))
        require(review.game==TableGame.HOKM && review.mode==ClubMode.PAPER && review.id==c.key(b) && review.names==c.players(b))
        val score=review.total(review.scores.size)
        require(score.min()<c.rules.hokmTarget && score.max()>=c.rules.hokmTarget)
        require(review.highWins==(!c.rules.exactHokm || score.max()==c.rules.hokmTarget))
        return review
    }
    fun state(c:HokmLeague,pending:Map<String,String?> = emptyMap()):CupState {
        val wins=mutableMapOf<String,CupScore>()
        for(b in c.plan.project(emptyMap()).boards) {
            val review=result(c,b,pending) ?: continue
            val score=review.total(review.scores.size)
            // CupScore represents boards won. Keep raw points in CourtReview even on a bust.
            wins[b.key]=if((score[0]>score[1])==review.highWins)CupScore(1,0) else CupScore(0,1)
        }
        return c.plan.project(wins)
    }
    fun backup()=JSONArray(ids().map { read(it).encode() })
    fun restore(data:JSONArray,pending:Map<String,String?>):Map<String,String?> {
        val changes=mutableMapOf<String,String?>()
        val known=ids().toMutableSet()
        repeat(data.length()) { i->
            val c=HokmLeague.read(data.getJSONObject(i))
            state(c,pending)
            if(known.add(c.id))changes[key(c.id)]=c.encode().toString()
            else require(read(c.id)==c)
        }
        changes[index]=JSONArray(known.toList()).toString()
        return changes
    }
}
