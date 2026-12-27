package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject

/** Each pairing is one two-against-two match. The existing book owns final results. */
internal data class HokmLeague(val title:String,val teams:List<CupEntry>,val rules:TableRules,
    val id:String=java.util.UUID.randomUUID().toString(),val knockout:Boolean=false,val wins:Int=1,
    val returning:Boolean=false,val playFinal:Boolean=false,val modern:Boolean=false) {
    init {
        require(id.matches(Regex("[a-zA-Z0-9-]{1,40}")) && title.isNotBlank() && title.length<=40)
        require(teams.size in 2..32 && wins in 1..5 && teams.map { it.name }.distinct().size==teams.size)
        require(teams.all { it.name.isNotBlank() && it.name.length<=64 && it.players.size==2 })
        val names=teams.flatMap { it.players }
        require(names.all { it.isNotBlank() && it.length<=40 } && names.distinct().size==names.size)
        require(rules.game==TableGame.HOKM)
    }
    fun key(b:CupBoard)="hk_"+id+"_"+b.home+"_"+b.away+if(modern)"_"+b.key else ""
    fun players(b:CupBoard)=teams[b.home].players.zip(teams[b.away].players).flatMap { listOf(it.first,it.second) }
    fun encode()=JSONObject().put("schema",2).put("ko",knockout).put("wins",wins).put("return",returning).put("final",playFinal).put("modern",modern).put("id",id).put("title",title)
        .put("teams",JSONArray(teams.map { JSONObject().put("name",it.name).put("players",JSONArray(it.players)) }))
        .put("target",rules.hokmTarget).put("sweep",rules.sweep).put("reverse",rules.reverseSweep)
        .put("exact",rules.exactHokm).put("step",rules.step)
    companion object {
        fun read(data:JSONObject):HokmLeague {
            require(data.getInt("schema") in 1..2)
            val teams=data.getJSONArray("teams")
            return HokmLeague(data.getString("title"),List(teams.length()) { i ->
                val t=teams.getJSONObject(i)
                CupEntry(t.getString("name"),t.getJSONArray("players").words())
            },TableRules(TableGame.HOKM,step=data.getInt("step"),hokmTarget=data.getInt("target"),
                sweep=data.getInt("sweep"),reverseSweep=data.getInt("reverse"),exactHokm=data.getBoolean("exact")),data.getString("id"),
                data.optBoolean("ko"),data.optInt("wins",1),data.optBoolean("return"),data.optBoolean("final"),data.optBoolean("modern"))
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
        return c.project { b ->
            result(c,b,pending)?.let { review ->
                val score=review.total(review.scores.size)
                if((score[0]>score[1])==review.highWins)b.home else b.away
            }
        }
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

// Rebuild only reachable fixtures. A series never creates a game after a clinching win.
internal fun HokmLeague.project(winner:(CupBoard)->Int?):CupState {
    val ties=mutableListOf<CupTie>()
    val tables=mutableListOf<List<CupStanding>>()
    fun state(a:Int?=null,b:Int?=null)=CupState(ties,tables,a,b,null)
    fun tie(a:Int,b:Int,stage:String,code:String,needed:Int):CupTie {
        val boards=mutableListOf<CupBoard>()
        var x=0;var y=0
        while(maxOf(x,y)<needed){
            val leg=x+y
            val board=CupBoard(code+"_"+leg,a,b,0,leg)
            boards+=board
            when(winner(board)){null->break;a->x++;b->y++;else->error("invalid winner")}
        }
        return CupTie(stage,a,b,boards,x,y,maxOf(x,y)==needed).also {ties+=it}
    }
    var field=teams.indices.toList()
    if(!knockout){
        val rows=field.map {CupStanding(it)}
        repeat(if(returning)2 else 1){leg->
            for(i in field)for(j in i+1 until field.size){
                val t=tie(if(leg==0)i else j,if(leg==0)j else i,if(leg==0)"دوره‌ای" else "برگشت","r$leg",1)
                if(!t.finished)continue
                rows[i].played++;rows[j].played++
                rows[t.winner!!].apply{won++;points+=3;forBoards++}
                rows[t.loser!!].againstBoards++
            }
        }
        val table=rows.sortedByDescending {it.points}
        tables.add(table)
        if(ties.any{!it.finished})return state()
        field=table.take(2).map{it.index}
        if(!playFinal && (!modern || table[0].points!=table[1].points))return state(field[0],field[1])
    }
    var size=2
    while(size<field.size)size*=2
    while(size>=2){
        val pairs=field.size-size/2
        val round=List(pairs){i->tie(field[2*i],field[2*i+1],when(size){
            2->"فینال";4->"نیمه‌نهایی";else->"مرحلهٔ $size تیم"
        },"k$size",wins)}
        if(round.any{!it.finished})return state()
        if(size==2)return state(round.single().winner,round.single().loser)
        field=round.map{it.winner!!}+field.drop(2*pairs)
        size/=2
    }
    return state()
}
