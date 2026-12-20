package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A fixture uses one whole Hezartayi table: either two individuals or two
 * interleaved teams. Draws remain recorded; replay the same fixture after a referee ruling. */
internal data class HezarLeague(val title:String,val plan:DivanCup,val entrants:List<CupEntry>,
    val rules:HezarLocalRules,val id:String=UUID.randomUUID().toString(),
    val games:Map<String,List<String>> = emptyMap()) {
    init {
        require(UUID.fromString(id).toString()==id && title.isNotBlank() && title.length<=40)
        require(entrants.size==plan.count && entrants.map { it.name.trim() }.distinct().size==plan.count)
        val members=entrants.first().players.size
        require(plan.members==1 && members in 1..6 && rules.team==(members>1) && rules.totalCards>=members*12+1)
        require(entrants.all { it.name.isNotBlank() && it.name.length<=32 && it.players.size==members })
        val persons=entrants.flatMap { it.players }
        require(persons.all { it.isNotBlank() && it.length<=32 } && persons.distinct().size==persons.size)
        val links=games.values.flatten()
        require(games.size<=6000 && games.values.all { it.isNotEmpty() } && links.size<=10000)
        require(links.distinct().size==links.size && links.all { UUID.fromString(it).toString()==it })
    }
    fun names(board:CupBoard)=entrants[board.home].players.zip(entrants[board.away].players).flatMap { (a,b)->listOf(a,b) }
    fun forBoard(board:CupBoard,mode:String)=HezarRoster(names(board),List(names(board).size){10001+it},
        List(names(board).size){false},rules,mode)
    fun encode():JSONObject=JSONObject().put("schema",1).put("id",id).put("title",title)
        .put("entries",JSONArray(entrants.map { JSONObject().put("name",it.name).put("players",JSONArray(it.players)) }))
        .put("members",plan.members).put("format",plan.format.name).put("groups",plan.groups)
        .put("advance",plan.advance).put("return",plan.returning).put("third",plan.third)
        .put("wins",plan.winsFirst).put("rules",rules.encode()).put("games",JSONObject().apply {
            games.forEach { (key,value) -> put(key,JSONArray(value)) }
        })
    companion object {
        fun decode(j:JSONObject):HezarLeague {
            require(j.getInt("schema")==1)
            val rows=j.getJSONArray("entries")
            val plan=DivanCup(rows.length(),j.getInt("members"),CupFormat.valueOf(j.getString("format")),
                j.getInt("groups"),j.getInt("advance"),j.getBoolean("return"),j.getBoolean("third"),j.getBoolean("wins"))
            val participants=List(rows.length()) { i ->
                val x=rows.getJSONObject(i);val players=x.getJSONArray("players")
                CupEntry(x.getString("name"),List(players.length()) { players.getString(it) })
            }
            val links=j.getJSONObject("games")
            return HezarLeague(j.getString("title"),plan,participants,HezarLocalRules.decode(j.getJSONObject("rules")),
                j.getString("id"),links.keys().asSequence().associateWith { key ->
                    val a=links.getJSONArray(key)
                    List(a.length()) { a.getString(it) }
                })
        }
    }
}

internal class HezarLeagues(private val store:KeyValueStore) {
    private val book=HezarBook(store)
    private fun key(id:String)="hezar_league_"+id
    private val index="hezar_league_ids"
    fun ids()=JSONArray(store.get(index)?:"[]").let { a -> List(a.length()) { a.getString(it) } }
    fun read(id:String)=HezarLeague.decode(JSONObject(requireNotNull(store.get(key(id)))))
    fun linked(id:String)=ids().any { id in read(it).games.values.flatten() }
    fun create(c:HezarLeague) {
        require(c.games.isEmpty() && store.get(key(c.id))==null)
        store.write(mapOf(key(c.id) to c.encode().toString(),index to JSONArray(listOf(c.id)+ids()).toString()))
    }

    private fun validate(c:HezarLeague,pending:Map<String,String?>):CupState {
        val scores=linkedMapOf<String,CupScore>()
        val rosters=linkedMapOf<String,List<HezarRoster>>()
        for((k,ids) in c.games) {
            rosters[k]=ids.mapIndexed { i,gid ->
                val result=book.result(gid,pending)
                if(i!=ids.lastIndex) require(result!=null && result.winners.size!=1)
                if(result!=null) {
                    if(result.winners.size==1) scores[k]=if(result.winners.single()==0) CupScore(1,0) else CupScore(0,1)
                    result.roster
                } else requireNotNull(book.read(gid,pending)).roster
            }
        }
        val state=c.plan.project(scores)
        val boards=state.boards.associateBy { it.key }
        for((k,rs) in rosters) {
            val board=requireNotNull(boards[k])
            require(rs.all { it.names==c.names(board) && it.rules==c.rules && it.mode in listOf("local","network") && it.bots.none { b->b } && it.teams==List(it.names.size){i->if(c.rules.team)i%2 else i} })
        }
        return state
    }

    fun state(c:HezarLeague)=validate(c,emptyMap())
    fun start(id:String,k:String,mode:String):HezarMatch {
        require(mode in listOf("local","network"))
        val c=read(id)
        val board=state(c).boards.single { it.key==k }
        val attempts=c.games[k].orEmpty()
        if(attempts.isNotEmpty()) {
            val gid=attempts.last()
            val r=book.result(gid)
            if(r==null) return requireNotNull(book.read(gid))
            require(r.winners.size!=1) { "meeting already decided" }
        }
        val m=HezarMatch(c.forBoard(board,mode))
        val next=c.copy(games=c.games+(k to (attempts+m.id)))
        store.write(book.changes(m)+(key(id) to next.encode().toString()))
        return m
    }

    fun backup()=JSONArray().apply {
        ids().forEach { id ->
            val c=read(id)
            // An unfinished network fixture cannot be restored on a different device.
            // Export preceding public ties but remove that final private checkpoint link.
            val safe=c.games.mapValues { (_,ids) -> ids.filter { gid ->
                book.result(gid)!=null || book.read(gid)?.roster?.mode!="network"
            } }.filterValues { it.isNotEmpty() }
            put(c.copy(games=safe).encode())
        }
    }

    fun restore(data:JSONArray,pending:Map<String,String?>):Map<String,String?> {
        require(data.length()<=1000)
        val known=ids().toMutableSet()
        val used=ids().flatMap { read(it).games.values.flatten() }.toMutableSet()
        val changes=linkedMapOf<String,String?>()
        repeat(data.length()) {
            val c=HezarLeague.decode(data.getJSONObject(it))
            if(known.add(c.id)) {
                require(c.games.values.flatten().all { used.add(it) })
                validate(c,pending)
                changes[key(c.id)]=c.encode().toString()
            } else {
                val old=changes[key(c.id)]?.let { HezarLeague.decode(JSONObject(it)) } ?: read(c.id)
                require(old.copy(games=emptyMap())==c.copy(games=emptyMap())) { "league settings differ" }
                val merged=old.games.toMutableMap()
                for((k,ids) in c.games) {
                    val previous=merged[k].orEmpty()
                    when {
                        ids.take(previous.size)==previous -> {
                            require(ids.drop(previous.size).all { used.add(it) })
                            merged[k]=ids
                        }
                        previous.take(ids.size)==ids -> Unit
                        else -> error("conflicting league fixture")
                    }
                }
                val next=old.copy(games=merged)
                validate(next,pending)
                changes[key(c.id)]=next.encode().toString()
            }
        }
        changes[index]=JSONArray(known.toList()).toString()
        return changes
    }
}
