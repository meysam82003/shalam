package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Dolo tournaments use whole multiplayer tables, never two-player starting fixtures.
 * League repeats the same table; cup winners advance from balanced groups to one final. */
internal enum class DoloFormat { LEAGUE, CUP }
internal data class DoloFixture(val key:String,val title:String,val seats:List<Int>)
internal data class DoloStanding(val seat:Int,val played:Int,val wins:Int,val points:Int,val rank:Int)
internal data class DoloCompetitionState(val fixtures:List<DoloFixture>,val results:Map<String,DoloResult>,
    val standings:List<DoloStanding>,val winners:List<Int>,val complete:Boolean)

internal data class DoloCompetition(val title:String,val names:List<String>,val format:DoloFormat,
    val rounds:Int=1,val rules:DoloRules=DoloRules(),val withBots:Boolean=false,
    val id:String=UUID.randomUUID().toString(),val games:Map<String,String> = emptyMap()){
    init{
        require(UUID.fromString(id).toString()==id&&title.isNotBlank()&&title.length<=40)
        require(names.size in 3..(if(format==DoloFormat.CUP)36 else 12)&&names.distinct().size==names.size)
        require(names.all{it.isNotBlank()&&it==it.trim()&&it.length<=32&&it.none(Char::isISOControl)})
        require(rounds in 1..20&&(format==DoloFormat.LEAGUE||rounds==1))
        require(games.size<=20&&games.values.distinct().size==games.size&&games.values.all{UUID.fromString(it).toString()==it})
        // Check all possible table sizes, including a cup final.
        initial().forEach{roster(it)}
        if(format==DoloFormat.CUP&&names.size>12)roster(DoloFixture("validation","",names.indices.take(initial().size)))
    }
    fun initial():List<DoloFixture>{
        if(format==DoloFormat.LEAGUE)return (1..rounds).map{DoloFixture("r"+it,"دور "+PersianText.digits(it),names.indices.toList())}
        if(names.size<=12)return listOf(DoloFixture("final","فینال",names.indices.toList()))
        val groups=maxOf(3,(names.size+5)/6)
        return (0 until groups).map{g->DoloFixture("g"+g,"گروه "+PersianText.digits(g+1),names.indices.filter{it%groups==g})}
    }
    fun roster(board:DoloFixture)=DoloRoster(board.seats.map{names[it]},board.seats.map{10001+it%12},
        board.seats.indices.map{withBots&&it!=0},rules,"local",Skill.NORMAL)
    fun encode():JSONObject=JSONObject().put("schema",1).put("id",id).put("title",title).put("names",JSONArray(names))
        .put("format",format.name).put("rounds",rounds).put("rules",GameCodec.encodeDolo(rules)).put("bots",withBots)
        .put("games",JSONObject().apply{games.forEach{(k,v)->put(k,v)}})
    companion object{
        fun decode(j:JSONObject):DoloCompetition{
            require(j.getInt("schema")==1);val a=j.getJSONArray("names");require(a.length() in 3..36)
            val g=j.getJSONObject("games");require(g.length()<=20)
            return DoloCompetition(j.getString("title"),List(a.length()){a.getString(it)},DoloFormat.valueOf(j.getString("format")),
                j.getInt("rounds"),GameCodec.decodeDolo(j.getJSONObject("rules")),j.getBoolean("bots"),j.getString("id"),
                g.keys().asSequence().associateWith{g.getString(it)})
        }
    }
}

internal class DoloLeagues(private val store:KeyValueStore){
    private val book=DoloBook(store)
    private val index="dolo_league_ids"
    private fun key(id:String)="dolo_league_"+id
    fun ids()=JSONArray(store.get(index)?:"[]").let{a->List(a.length()){a.getString(it)}}
    fun read(id:String)=DoloCompetition.decode(JSONObject(requireNotNull(store.get(key(id))))).also{require(it.id==id)}
    fun owner(game:String)=ids().map{read(it)}.firstOrNull{game in it.games.values}
    fun create(c:DoloCompetition){
        require(c.games.isEmpty()&&store.get(key(c.id))==null)
        store.write(mapOf(key(c.id) to c.encode().toString(),index to JSONArray(listOf(c.id)+ids()).toString()))
    }
    private fun project(c:DoloCompetition,pending:Map<String,String?>):DoloCompetitionState{
        val boards=c.initial().toMutableList()
        val results=linkedMapOf<String,DoloResult>()
        fun validate(b:DoloFixture){
            val gid=c.games[b.key]?:return
            val result=book.result(gid,pending)
            val roster=result?.roster?:requireNotNull(book.read(gid,pending)).roster
            require(roster==c.roster(b)){"fixture roster mismatch"}
            if(result!=null)results[b.key]=result
        }
        boards.forEach(::validate)
        if(c.format==DoloFormat.CUP&&boards.first().key!="final"&&boards.all{it.key in results}){
            val final=DoloFixture("final","فینال",boards.map{it.seats[results.getValue(it.key).winners.single()]})
            boards.add(final);validate(final)
        }
        require(c.games.keys.all{k->boards.any{it.key==k}}){"unreachable fixture"}
        val played=IntArray(c.names.size);val wins=IntArray(c.names.size);val points=IntArray(c.names.size)
        for(b in boards){val r=results[b.key]?:continue
            for((i,seat) in b.seats.withIndex()){played[seat]++;points[seat]+=r.totals[i];if(i in r.winners)wins[seat]++}
        }
        val ordered=c.names.indices.sortedWith(compareByDescending<Int>{wins[it]}.thenByDescending{points[it]}.thenBy{it})
        val standings=ordered.map{seat->DoloStanding(seat,played[seat],wins[seat],points[seat],
            1+ordered.count{wins[it]>wins[seat]||wins[it]==wins[seat]&&points[it]>points[seat]})}
        val complete=if(c.format==DoloFormat.CUP)"final" in results else boards.all{it.key in results}
        val winners=if(!complete)emptyList() else if(c.format==DoloFormat.CUP)listOf(boards.last().seats[results.getValue("final").winners.single()])
            else standings.filter{it.rank==1}.map{it.seat}
        return DoloCompetitionState(boards,results,standings,winners,complete)
    }
    fun state(c:DoloCompetition)=project(c,emptyMap())
    fun start(id:String,k:String):DoloMatch{
        val c=read(id);val state=state(c);val b=state.fixtures.single{it.key==k}
        require(k !in state.results){"fixture already complete"}
        c.games[k]?.let{return requireNotNull(book.read(it))}
        val m=DoloMatch(c.roster(b))
        val next=c.copy(games=c.games+(k to m.id))
        val changes=book.changes(m);project(next,changes)
        store.write(changes+(key(id) to next.encode().toString()))
        return m
    }
    fun backup()=JSONArray(ids().map{read(it).encode()})
    fun restore(data:JSONArray,pending:Map<String,String?>):Map<String,String?>{
        require(data.length()<=1000)
        val known=ids().toMutableSet();val changes=linkedMapOf<String,String?>()
        val used=ids().flatMap{read(it).games.values}.toMutableSet()
        repeat(data.length()){i->
            val imported=DoloCompetition.decode(data.getJSONObject(i))
            val old=changes[key(imported.id)]?.let{DoloCompetition.decode(JSONObject(it))}?:if(imported.id in known)read(imported.id) else null
            val joined=if(old==null){require(imported.games.values.all{used.add(it)});imported}
            else{
                require(old.copy(games=emptyMap())==imported.copy(games=emptyMap()))
                val links=old.games.toMutableMap()
                for((k,g) in imported.games){val prev=links[k];if(prev!=null)require(prev==g) else {require(used.add(g));links[k]=g}}
                old.copy(games=links)
            }
            project(joined,pending);known.add(joined.id);changes[key(joined.id)]=joined.encode().toString()
        }
        changes[index]=JSONArray(known.toList()).toString()
        return changes
    }
}
