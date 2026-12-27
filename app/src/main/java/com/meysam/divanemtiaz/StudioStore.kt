package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject

private fun validStudioId(id:String)=id.matches(Regex("[a-f0-9-]{36}"))

// An edit appends a correction. The original, its correction and any undo are all auditable.
internal class MatchSession(val rule:GameDefinition,val initial:List<Contestant>,val template:String="",
    val start:Long=System.currentTimeMillis(),val id:String=studioId(),events:List<GameEvent> = emptyList()){
    private val audit=events.toMutableList()
    val revision get()=audit.size
    val time get()=audit.lastOrNull()?.at?:start
    val history get()=audit.toList()
    var state=replay(audit);private set
    init {require(validStudioId(id) && (template.isEmpty() || validStudioId(template)))}
    private fun replay(records:List<GameEvent>):StudioState{
        val s=StudioState(rule,initial,start)
        val active=linkedMapOf<String,GameEvent>()
        val seen=hashSetOf<String>()
        var time=start
        for(e in records){
            require(validStudioId(e.id) && seen.add(e.id) && e.at>=time && e.at<1L.shl(50))
            time=e.at
            when(e.kind){
                Move.UNDO->require(active.remove(e.ref)!=null)
                Move.EDIT->{
                    val old=active.getValue(e.ref)
                    require(old.kind==Move.SCORE)
                    active[e.ref]=old.copy(raw=e.raw)
                }
                else->active[e.id]=e
            }
        }
        for(e in active.values){
            if(s.finished)break
            s.apply(e)
        }
        return s
    }
    fun record(e:GameEvent,expected:Int=revision){
        require(revision==expected && revision<12000 && e.at>=time && audit.none{it.id==e.id})
        val correction=e.kind==Move.UNDO || e.kind==Move.EDIT
        require(correction || !state.finished)
        require(validStudioId(e.id) && e.at<1L.shl(50))
        if(correction)state=try{replay(audit+e)}catch(t:RuntimeException){
            throw IllegalArgumentException("Invalid correction",t)
        }
        else {
            // Normal scoring costs one projection step. Corrections replay the source events.
            try {state.apply(e)} catch(t:RuntimeException){
                state=replay(audit)
                throw IllegalArgumentException("Invalid event",t)
            }
        }
        audit.add(e)
    }
    fun undo()=record(GameEvent(Move.UNDO,ref=state.log.last().event.id,at=maxOf(time,System.currentTimeMillis())))
    fun edit(event:GameEvent,raw:Double)=record(GameEvent(Move.EDIT,event.player,event.metric,raw,ref=event.id,at=maxOf(time,System.currentTimeMillis())))
    fun json()=JSONObject().put("schema",2).put("rule",rule.json()).put("players",JSONArray(initial.map{it.json()}))
        .put("template",template).put("start",start).put("id",id).put("events",JSONArray(audit.map{it.json()}))
    companion object{
        fun read(o:JSONObject):MatchSession{
            require(o.getInt("schema")==2)
            return MatchSession(GameDefinition.read(o.getJSONObject("rule")),o.getJSONArray("players").items(80){Contestant.read(it)},
                o.getString("template"),o.getLong("start"),o.getString("id"),o.getJSONArray("events").items(12000){GameEvent.read(it)})
        }
    }
}

internal class StudioBook(private val store:KeyValueStore){
    val ids get()=JSONArray(store.get("studio_ids")?:"[]").words()
    val games get()=JSONArray(store.get("studio_games")?:"[]").words()
    fun hasLive()=games.any{store.get("studio_live_$it")=="1"}
    fun load(id:String)=MatchSession.read(JSONObject(requireNotNull(store.get("studio_game_$id"))))
    fun template(id:String)=GameDefinition.read(JSONObject(requireNotNull(store.get("studio_spec_$id"))))
    fun save(d:GameDefinition,id:String?=null,unlimited:Boolean=false):String{
        d.validate()
        require(id==null || id in ids)
        val key=id?:studioId()
        require(unlimited || BuilderBook(store).slot(id)<3)
        val v=if(id==null)1 else template(id).version+1
        store.write(mapOf("studio_ids" to JSONArray((ids+key).distinct()).toString(),"studio_spec_$key" to d.copy(version=v).json().toString()))
        return key
    }
    fun erase(id:String){require(id in ids);store.write(mapOf("studio_ids" to JSONArray(ids-id).toString(),"studio_spec_$id" to null))}
    fun delete(id:String){require(id in games);store.write(mapOf("studio_games" to JSONArray(games-id).toString(),"studio_game_$id" to null,"studio_live_$id" to null))}
    fun store(m:MatchSession){
        store.write(mapOf("studio_games" to JSONArray((listOf(m.id)+games).distinct()).toString(),
            "studio_game_"+m.id to m.json().toString(),"studio_live_"+m.id to if(m.state.finished)"0" else "1"))
    }
    fun backup()=JSONObject().put("templates",JSONArray(ids.map{JSONObject().put("id",it).put("d",template(it).json())}))
        .put("games",JSONArray(games.map{load(it).json()}))
    fun restore(data:JSONObject):Map<String,String?>{
        val a=ids.toMutableSet();val b=games.toMutableSet()
        val result=linkedMapOf<String,String?>()
        val t=data.getJSONArray("templates")
        repeat(t.length()){
            val entry=t.getJSONObject(it);val id=entry.getString("id");require(validStudioId(id))
            val d=GameDefinition.read(entry.getJSONObject("d"))
            if(a.add(id))result["studio_spec_$id"]=d.json().toString()
        }
        val g=data.getJSONArray("games")
        repeat(g.length()){
            val m=MatchSession.read(g.getJSONObject(it))
            if(b.add(m.id)){
                result["studio_game_"+m.id]=m.json().toString()
                result["studio_live_"+m.id]=if(m.state.finished)"0" else "1"
            }
        }
        result["studio_ids"]=JSONArray(a.toList()).toString()
        result["studio_games"]=JSONArray(b.toList()).toString()
        return result
    }
}
