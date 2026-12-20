package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A fixture uses one whole Hezartayi table: either two individuals or two
 * interleaved teams. Draws remain recorded; replay the same fixture after a referee ruling. */
internal data class HezarLeague(val title:String,val plan:DivanCup,val entrants:List<CupEntry>,
    val rules:HezarLocalRules,val id:String=UUID.randomUUID().toString(),
    val games:Map<String,List<String>> = emptyMap(),
    val manual:Map<String,List<HezarManualLedger>> = emptyMap()) {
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
        require(manual.size<=6000 && manual.keys.none{it in games} && manual.values.all{it.isNotEmpty()})
        val manualIds=manual.values.flatten().map{it.id}
        require(manualIds.size<=10000 && (links+manualIds).distinct().size==links.size+manualIds.size)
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
        }).put("manual",JSONObject().apply{manual.forEach{(key,value)->put(key,JSONArray(value.map{it.encode()}))}})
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
            val links=j.getJSONObject("games");val manual=j.optJSONObject("manual")?:JSONObject()
            return HezarLeague(j.getString("title"),plan,participants,HezarLocalRules.decode(j.getJSONObject("rules")),
                j.getString("id"),links.keys().asSequence().associateWith { key ->
                    val a=links.getJSONArray(key)
                    List(a.length()) { a.getString(it) }
                },manual.keys().asSequence().associateWith { key->
                    val a=manual.getJSONArray(key)
                    List(a.length()){HezarManualLedger.decode(a.getJSONObject(it))}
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
        require(c.games.isEmpty() && c.manual.isEmpty() && store.get(key(c.id))==null)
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
        // Group/knockout future boards are unlocked sequentially by completed scores.
        val remaining=c.manual.toMutableMap()
        while(remaining.isNotEmpty()){
            val reachable=c.plan.project(scores).boards.associateBy{it.key}
            val ready=remaining.keys.filter{it in reachable}
            require(ready.isNotEmpty()) { "manual fixture not reachable" }
            for(k in ready){
                val board=reachable.getValue(k);val roster=c.forBoard(board,"local")
                val attempts=remaining.remove(k)!!
                attempts.forEachIndexed{i,entry->
                    val outcome=entry.evaluate(roster)
                    if(i!=attempts.lastIndex)require(outcome.complete&&outcome.winner==null)
                    if(outcome.winner!=null)scores[k]=if(outcome.winner==0)CupScore(1,0)else CupScore(0,1)
                }
            }
        }
        val state=c.plan.project(scores)
        val boards=state.boards.associateBy { it.key }
        require(c.manual.keys.all{it in boards})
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
        require(k !in c.manual) { "physical fixture already started" }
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

    fun manualStart(id:String,k:String):HezarManualLedger {
        val c=read(id);val board=state(c).boards.single{it.key==k}
        require(k !in c.games)
        val attempts=c.manual[k].orEmpty();val last=attempts.lastOrNull()
        if(last!=null){
            val result=last.evaluate(c.forBoard(board,"local"))
            if(!result.complete)return last
            require(result.winner==null)
        }
        val entry=HezarManualLedger()
        val next=c.copy(manual=c.manual+(k to (attempts+entry)))
        validate(next,emptyMap())
        store.write(mapOf(key(id) to next.encode().toString()))
        return entry
    }
    fun manualUpdate(id:String,k:String,before:HezarManualLedger,after:HezarManualLedger) {
        val c=read(id);val board=state(c).boards.single{it.key==k};val attempts=c.manual.getValue(k)
        require(attempts.last()==before && before.isPrefixOf(after) && !before.evaluate(c.forBoard(board,"local")).complete)
        val next=c.copy(manual=c.manual+(k to (attempts.dropLast(1)+after)))
        validate(next,emptyMap());store.write(mapOf(key(id) to next.encode().toString()))
    }

    fun physicalResults():List<HezarPhysicalReport> = ids().flatMap{id->
        val c=read(id);val boards=state(c).boards.associateBy{it.key}
        c.manual.flatMap{(key,attempts)->
            val b=boards.getValue(key);val r=c.forBoard(b,"local")
            attempts.map{m->HezarPhysicalReport(id,key,c.title,r,listOf(c.entrants[b.home].name,c.entrants[b.away].name),m)}
        }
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
        val used=ids().flatMap { val c=read(it);c.games.values.flatten()+c.manual.values.flatten().map{m->m.id} }.toMutableSet()
        val changes=linkedMapOf<String,String?>()
        repeat(data.length()) {
            val c=HezarLeague.decode(data.getJSONObject(it))
            if(known.add(c.id)) {
                require((c.games.values.flatten()+c.manual.values.flatten().map{it.id}).all { used.add(it) })
                validate(c,pending)
                changes[key(c.id)]=c.encode().toString()
            } else {
                val old=changes[key(c.id)]?.let { HezarLeague.decode(JSONObject(it)) } ?: read(c.id)
                require(old.copy(games=emptyMap(),manual=emptyMap())==c.copy(games=emptyMap(),manual=emptyMap())) { "league settings differ" }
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
                val manuals=old.manual.toMutableMap()
                for((k,attempts) in c.manual){
                    val previous=manuals[k].orEmpty()
                    val common=minOf(previous.size,attempts.size)
                    val joined=MutableList(common){i->
                        val a=previous[i];val b=attempts[i]
                        when{a.isPrefixOf(b)->b;b.isPrefixOf(a)->a;else->error("conflicting physical score")}
                    }
                    if(attempts.size>common){
                        require(attempts.drop(common).all{used.add(it.id)});joined.addAll(attempts.drop(common))
                    }else joined.addAll(previous.drop(common))
                    manuals[k]=joined
                }
                val next=old.copy(games=merged,manual=manuals)
                validate(next,pending)
                changes[key(c.id)]=next.encode().toString()
            }
        }
        changes[index]=JSONArray(known.toList()).toString()
        return changes
    }
}

internal data class HezarPhysicalReport(val cupId:String,val fixture:String,val title:String,val roster:HezarRoster,
    val sides:List<String>,val ledger:HezarManualLedger){
    val outcome get()=ledger.evaluate(roster)
    fun club():ClubGame {
        require(outcome.complete)
        val entries=if(roster.rules.team)List(2){t->RosterEntry(0,sides[t],0,true,
            roster.names.indices.filter{roster.teams[it]==t}.map{roster.names[it]})}
        else roster.names.mapIndexed{i,name->RosterEntry(0,name,roster.avatars[i],false)}
        return ClubGame("hezar-paper-"+ledger.id,"هزارتایی",ledger.at,ClubMode.PAPER,entries,
            outcome.sides,outcome.winner?.let{listOf(it)}?:listOf(0,1))
    }
}
