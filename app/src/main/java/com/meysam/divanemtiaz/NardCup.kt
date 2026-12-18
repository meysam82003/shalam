package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class CupEntry(val name:String,val players:List<String>)

internal data class NardCup(val title:String,val plan:DivanCup,val entrants:List<CupEntry>,
    val rules:NardRules,val id:String=UUID.randomUUID().toString(),val games:Map<String,String> = emptyMap()) {
    init {
        require(id.length==36 && id.all { it in "0123456789abcdef-" } && title.isNotBlank() && title.length<=40)
        require(entrants.size==plan.count && entrants.map { it.name.trim() }.distinct().size==plan.count)
        require(entrants.all { e -> e.name.isNotBlank() && e.name.length<=22 && e.players.size==plan.members &&
            e.players.distinct().size==plan.members && e.players.all { it.isNotBlank() && it.length<=22 } })
        require(!rules.practice && games.values.distinct().size==games.size)
    }
    fun forBoard(board:CupBoard,mode:NardMode)=rules.copy(mode=mode,first=entrants[board.home].players[board.player],
        second=entrants[board.away].players[board.player])
    fun encode():JSONObject {
        val people=JSONArray()
        entrants.forEach { people.put(JSONObject().put("name",it.name).put("players",JSONArray(it.players))) }
        val links=JSONArray()
        games.forEach { (k,v) -> links.put(JSONArray().put(k).put(v)) }
        return JSONObject().put("v",1).put("id",id).put("name",title).put("entries",people)
            .put("members",plan.members).put("format",plan.format.name).put("groups",plan.groups)
            .put("advance",plan.advance).put("return",plan.returning).put("third",plan.third)
            .put("wins",plan.winsFirst).put("games",links).put("rules",NardGame(rules,id).encode())
    }
    companion object {
        fun decode(j:JSONObject):NardCup {
            require(j.getInt("v")==1)
            val people=j.getJSONArray("entries")
            val plan=DivanCup(people.length(),j.getInt("members"),CupFormat.valueOf(j.getString("format")),
                j.getInt("groups"),j.getInt("advance"),j.getBoolean("return"),j.getBoolean("third"),j.getBoolean("wins"))
            val entrants=List(plan.count) { i ->
                val item=people.getJSONObject(i)
                val p=item.getJSONArray("players")
                require(p.length()==plan.members)
                CupEntry(item.getString("name"),List(p.length()) { p.getString(it) })
            }
            val links=j.getJSONArray("games")
            require(links.length()<=6000)
            val games=linkedMapOf<String,String>()
            repeat(links.length()) { i ->
                val link=links.getJSONArray(i)
                val gid=link.getString(1)
                require(gid.length==36 && gid.all { it in "0123456789abcdef-" })
                require(games.put(link.getString(0),gid)==null)
            }
            val template=NardGame.decode(j.getString("rules"))
            require(template.revision==0 && template.id==j.getString("id"))
            return NardCup(j.getString("name"),plan,entrants,template.rules,template.id,games)
        }
    }
}

/** A fixture owns one ordinary Nard game. The history, room and cup all refer to that same game. */
internal class NardCups(private val store:KeyValueStore) {
    private val book=NardBook(store)
    private fun key(id:String)="cup_nard_"+id
    val ids get()=JSONArray(store.get("cup_nard_ids")?:"[]").let { a -> List(a.length()) { a.getString(it) } }
    fun read(id:String)=NardCup.decode(JSONObject(requireNotNull(store.get(key(id)))))
    fun create(c:NardCup) {
        require(c.games.isEmpty() && store.get(key(c.id))==null)
        store.write(mapOf(key(c.id) to c.encode().toString(),"cup_nard_ids" to JSONArray(listOf(c.id)+ids).toString()))
    }
    private val cache=mutableMapOf<String,Pair<String,NardGame>>()
    private fun load(id:String):NardGame {
        val raw=requireNotNull(store.get("nard_"+id))
        cache[id]?.let { if(it.first==raw) return it.second }
        return NardGame.decode(raw).also { cache[id]=raw to it }
    }
    fun state(c:NardCup):CupState=validate(c) { load(it) }
    private fun validate(c:NardCup,lookup:(String)->NardGame):CupState {
        val games=c.games.mapValues { lookup(it.value) }
        val results=games.filterValues { it.complete }.mapValues { CupScore(it.value.score(1),it.value.score(-1)) }
        val state=c.plan.project(results)
        val boards=state.boards.associateBy { it.key }
        games.forEach { (k,g) ->
            require(g.id==c.games[k] && g.rules==c.forBoard(requireNotNull(boards[k]),g.rules.mode))
        }
        return state
    }
    fun start(id:String,k:String,mode:NardMode):NardGame {
        val c=read(id)
        val b=state(c).boards.single { it.key==k }
        c.games[k]?.let { return book.read(it) }
        val game=NardGame(c.forBoard(b,mode))
        val next=c.copy(games=c.games+(k to game.id))
        store.write(book.changes(game)+(key(id) to next.encode().toString()))
        return game
    }
    fun backup()=JSONArray().apply { ids.forEach { put(read(it).encode()) } }
    fun restore(data:JSONArray,pending:Map<String,String?>):Map<String,String?> {
        val changes=linkedMapOf<String,String?>()
        val known=ids.toMutableSet()
        val used=ids.flatMap { read(it).games.values }.toMutableSet()
        repeat(data.length()) { i ->
            val c=NardCup.decode(data.getJSONObject(i))
            if(known.add(c.id)) {
                require(c.games.values.all { used.add(it) })
                validate(c) { gid -> pending["nard_"+gid]?.let { NardGame.decode(it) } ?: book.read(gid) }
                changes[key(c.id)]=c.encode().toString()
            }
        }
        changes["cup_nard_ids"]=JSONArray(known.toList()).toString()
        return changes
    }
}
