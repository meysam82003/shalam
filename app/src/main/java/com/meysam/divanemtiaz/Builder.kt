package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

enum class TemplateKind(val title:String, val guide:String, val examples:List<String> = emptyList()) {
    SCORE("امتیازشمار","هر نوبت یک عدد مثبت یا منفی وارد کنید. عدد در ضریب ضرب می‌شود."),
    QUIZ("پرسش و پاسخ","پاسخ را بگویید، سپس پاسخ کارت را با داور مقایسه کنید.",
        listOf("بلندترین قلهٔ ایران؟|دماوند","نویسندهٔ شاهنامه؟|فردوسی","ریشهٔ دوم ۱۴۴؟|۱۲","کدام سیاره حلقه‌های درخشان دارد؟|زحل")),
    WORD("بازی کلمه","کلمه را فقط به اجراکننده نشان بدهید. او باید بدون گفتن خود کلمه آن را توضیح بدهد.",
        listOf("باغچه","باران","قطار","نردبان","ساعت شنی","بستنی","هواپیما","بادبادک")),
    WHEEL("گردونه و چالش","گردونه برای هر نفر یک چالش از کیسهٔ بدون تکرار انتخاب می‌کند.",
        listOf("سه شهر ساحلی نام ببر","یک خاطرهٔ خنده‌دار تعریف کن","صدای باران را تقلید کن","برای گروه یک معما بگو")),
    TEAMS("رقابت تیمی","گروه‌ها به نوبت مأموریت می‌گیرند. داور نتیجهٔ هر مأموریت را ثبت می‌کند.",
        listOf("پنج میوهٔ زرد","سه رود ایران","چهار واژه با «م»","پنج جانور پرنده")),
    GRID("بازی خانه‌ها","به نوبت یک خانهٔ خالی را انتخاب کنید. اولین خط کامل برنده است."),
    CARDS("رقابت ورق‌ها","هر نفر یک ورق از دستهٔ بُرخورده می‌کشد. بالاترین رتبه با آس بالا برندهٔ دور است. در برابری امتیازی ثبت نمی‌شود.")
}

private fun cleanLabel(s:String,max:Int)=s.isNotBlank() && s.length<=max && s.none {
    it<' ' || it=='<' || it=='>' || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069'
}

/** One flat data record. There is no expression evaluator, path or network field. */
data class Blueprint(val kind:TemplateKind, val name:String=kind.title, val players:Int=2, val rounds:Int=3,
    val gain:Int=2, val penalty:Int=-1, val multiplier:Int=1, val target:Int=0, val seconds:Int=0,
    val items:List<String> = kind.examples, val size:Int=3, val version:Int=1, val extraRound:Boolean=false,
    val tint:Int=0) {
    init {
        require(cleanLabel(name,48) && players in 2..8 && rounds in 1..30 && version in 1..100000)
        require(gain in 1..100 && penalty in -100..0 && multiplier in 1..10 && target in 0..10000)
        require(size in 3..5 && seconds in 0..600 && tint in 0..3)
        require(kind!=TemplateKind.GRID || players==2)
        require(items.size<=128 && items.distinct().size==items.size && items.all { cleanLabel(it,180) })
        require(if(kind.examples.isEmpty()) items.isEmpty() else items.isNotEmpty())
        if (kind==TemplateKind.QUIZ) require(items.all { line ->
            val pair=line.split('|')
            pair.size==2 && pair.all { it.isNotBlank() }
        })
    }
    fun json():JSONObject=JSONObject().put("format","divan-template").put("schema",1).put("kind",kind.name)
        .put("name",name).put("players",players).put("rounds",rounds).put("gain",gain).put("penalty",penalty)
        .put("multiplier",multiplier).put("target",target).put("seconds",seconds).put("items",JSONArray(items))
        .put("size",size).put("version",version).put("extraRound",extraRound).put("tint",tint)
    companion object {
        private val fields=setOf("format","schema","kind","name","players","rounds","gain","penalty","multiplier",
            "target","seconds","items","size","version","extraRound","tint")
        fun parse(text:String):Blueprint {
            require(text.length in 2..65536 && text.trim().startsWith("{") && text.trim().endsWith("}"))
            var roots=0
            // Enforce a flat object with one array of strings before invoking the platform JSON parser.
            var quoted=false
            var escaped=false
            var depth=0
            for(c in text) {
                if(escaped) { escaped=false; continue }
                if(quoted && c=='\\') { escaped=true; continue }
                if(c=='"') quoted=!quoted
                if(quoted) continue
                when(c) {
                    '{' -> require(depth++==0 && ++roots==1)
                    '[' -> require(depth++==1)
                    ']' -> require(--depth==1)
                    '}' -> require(--depth==0)
                    '/', '\'', '#' -> throw IllegalArgumentException()
                }
            }
            require(depth==0 && !quoted)
            return read(JSONObject(text))
        }
        fun read(j:JSONObject):Blueprint {
            require(j.keys().asSequence().toSet()==fields)
            require(j.get("format")=="divan-template" && j.get("schema")==1)
            fun num(k:String)=j.get(k) as Int
            val items=j.getJSONArray("items")
            require(items.length()<=128)
            return Blueprint(TemplateKind.valueOf(j.get("kind") as String),j.get("name") as String,
                num("players"),num("rounds"),num("gain"),num("penalty"),num("multiplier"),num("target"),num("seconds"),
                List(items.length()) { items.get(it) as String },num("size"),num("version"),j.get("extraRound") as Boolean,num("tint"))
        }
    }
}

/** A match snapshots the template, player labels and draw order. Undo is an auditable event. */
class BuiltMatch(spec:Blueprint, names:List<String>, val seed:Int=Random.nextInt(),
    val id:String=java.util.UUID.randomUUID().toString(),val avatars:List<Int> = emptyList()) {
    val rule=spec.copy(items=spec.items.toList())
    val names=names.toList()
    private val log=mutableListOf<Int>()
    private val active=mutableListOf<Int>()
    private val draws=mutableListOf<Int>()
    private val squares=IntArray(rule.size*rule.size)
    private val score=IntArray(rule.players)
    var finished=false
        private set
    var revision=0
        private set
    val turn get()=active.size%rule.players
    val round get()=if(rule.kind==TemplateKind.GRID) 1 else
        1+(if(finished) (active.size-1).coerceAtLeast(0) else active.size)/rule.players
    val totals get()=score.toList()
    val leaders get()=score.indices.filter { score[it]==score.max() }
    val canUndo get()=active.isNotEmpty() && log.size<1500
    val cardIds get()=active.mapIndexedNotNull { i,_ -> draws.getOrNull(i) }
    val item get()=rule.items[draws[active.size]]
    fun cell(i:Int)=squares[i]
    fun playedMoves()=active.toList()
    init {
        require(avatars.isEmpty() || avatars.size==rule.players)
        require(names.size==rule.players && names.distinct().size==names.size && names.all { cleanLabel(it,36) })
        require(id.length==36 && id.all { it in "0123456789abcdef-" })
        val rng=Random(seed)
        if(rule.kind==TemplateKind.CARDS) {
            while(draws.size<rule.players*(rule.rounds+3)) {
                val pack=(0..51).shuffled(rng)
                draws.addAll(pack.take(52-52%rule.players))
            }
        } else if(rule.items.isNotEmpty()) {
            while(draws.size<rule.players*(rule.rounds+3)) {
                val bag=rule.items.indices.shuffled(rng).toMutableList()
                if(bag.size>1 && bag.first()==draws.lastOrNull()) bag.add(bag.removeAt(0))
                draws.addAll(bag)
            }
        }
    }
    private fun line(player:Int):Boolean {
        val w=rule.size
        fun matches(start:Int,step:Int)=(0 until w).all { squares[start+it*step]==player }
        return matches(0,w+1) || matches(w-1,w-1) || (0 until w).any { matches(it*w,1) || matches(it,w) }
    }
    private fun internalMove(value:Int) {
        require(!finished)
        val player=turn
        val k=rule.kind
        when(k) {
            TemplateKind.SCORE -> {
                require(value in -9999..9999)
                score[player]+=value*rule.multiplier
            }
            TemplateKind.GRID -> {
                require(value in squares.indices && squares[value]==0)
                squares[value]=player+1
                if(line(player+1)) { score[player]=rule.gain*rule.multiplier; finished=true }
                if(squares.none { it==0 }) finished=true
            }
            TemplateKind.CARDS -> {
                require(value==0)
                if(player==rule.players-1) {
                    val ranks=(0..player).map { draws[active.size-player+it]%13 }
                    val winners=ranks.indices.filter { ranks[it]==ranks.max() }
                    if(winners.size==1) score[winners.first()]+=rule.gain*rule.multiplier
                }
            }
            else -> {
                require(value in 0..1)
                score[player]+=(if(value==1) rule.gain else rule.penalty)*rule.multiplier
            }
        }
        active.add(value)
        if(k!=TemplateKind.GRID && turn==0) {
            val played=active.size/rule.players
            val enough=played>=rule.rounds || rule.target>0 && score.max()>=rule.target
            finished=enough && (!rule.extraRound || leaders.size==1 || played>=rule.rounds+3)
        }
    }
    fun play(expected:Int,value:Int) {
        require(expected==revision && log.size<2048 && value!=UNDO)
        internalMove(value)
        log.add(value)
        revision++
    }
    fun undo(expected:Int) {
        require(expected==revision && canUndo && log.size<1500)
        val previous=active.dropLast(1)
        active.clear(); squares.fill(0); score.fill(0); finished=false
        previous.forEach { internalMove(it) }
        log.add(UNDO); revision++
    }
    fun json():JSONObject=JSONObject().put("rule",rule.json()).put("names",JSONArray(names))
        .put("id",id).put("seed",seed).put("log",JSONArray(log)).apply{if(avatars.isNotEmpty())put("portraits",JSONArray(avatars))}
    companion object {
        private const val UNDO=Int.MIN_VALUE
        fun decode(j:JSONObject):BuiltMatch {
            val r=Blueprint.read(j.getJSONObject("rule"))
            val players=j.getJSONArray("names")
            require(players.length()==r.players)
            val m=BuiltMatch(r,List(r.players) { players.get(it) as String },j.get("seed") as Int,j.get("id") as String,j.optJSONArray("portraits")?.points().orEmpty())
            val actions=j.getJSONArray("log")
            require(actions.length()<=2048)
            repeat(actions.length()) { i ->
                val move=actions.get(i) as Int
                if(move==UNDO) m.undo(i) else m.play(i,move)
            }
            return m
        }
    }
}

class BuilderBook(private val store:KeyValueStore) {
    private fun list(key:String):List<String> {
        val a=JSONArray(store.get(key)?:"[]")
        return List(a.length()) { a.getString(it) }
    }
    val ids get()=list("builder_ids")
    val matches get()=list("built_ids")
    fun slot(id:String?):Int {
        val all=ids+StudioBook(store).ids
        return if(id==null)all.size else all.indexOf(id)
    }
    fun template(id:String)=Blueprint.parse(requireNotNull(store.get("template_"+id)))
    fun save(rule:Blueprint, id:String?=null, unlimited:Boolean=false):String {
        val index=ids
        require(id==null || id in index)
        require(unlimited || slot(id)<3)
        val key=id?:java.util.UUID.randomUUID().toString()
        val updated=rule.copy(version=if(id==null) 1 else template(key).version+1)
        store.write(mapOf("builder_ids" to JSONArray((index+key).distinct()).toString(),"template_"+key to updated.json().toString()))
        return key
    }
    fun erase(id:String) {
        require(id in ids)
        store.write(mapOf("builder_ids" to JSONArray(ids-id).toString(),"template_"+id to null))
    }
    fun match(id:String)=BuiltMatch.decode(JSONObject(requireNotNull(store.get("built_"+id))))
    fun time(id:String)=store.get("built_time_"+id)?.toLongOrNull()?:0L
    fun removeMatch(id:String){
        require(id in matches)
        store.write(mapOf("built_ids" to JSONArray(matches-id).toString(),"built_"+id to null,"built_time_"+id to null))
    }
    fun storeMatch(m:BuiltMatch) {
        store.write(mapOf("built_ids" to JSONArray((listOf(m.id)+matches).distinct()).toString(),
            "built_"+m.id to m.json().toString(),"built_time_"+m.id to System.currentTimeMillis().toString()))
    }

    fun backup()=JSONObject().put("studio",StudioBook(store).backup())
        .put("templates",JSONArray().apply {
            ids.forEach { put(JSONObject().put("id",it).put("rule",template(it).json())) }
        })
        .put("plays",JSONArray().apply {
            matches.forEach { put(match(it).json().put("at",time(it))) }
        })

    /** Additive by ID even during legacy replace. Never let an import overwrite an existing game. */
    fun restore(data:JSONObject):Map<String,String?> {
        val pending=linkedMapOf<String,String?>()
        val keys=ids.toMutableSet()
        val results=matches.toMutableSet()
        val rules=data.getJSONArray("templates")
        repeat(rules.length()) { i ->
            val r=rules.getJSONObject(i)
            val id=r.get("id") as String
            require(id.length==36 && id.all { it in "0123456789abcdef-" })
            val spec=Blueprint.read(r.getJSONObject("rule"))
            if(keys.add(id)) pending["template_"+id]=spec.json().toString()
        }
        val games=data.getJSONArray("plays")
        repeat(games.length()) { i ->
            val raw=games.getJSONObject(i)
            val match=BuiltMatch.decode(raw)
            if(results.add(match.id)) {
                pending["built_"+match.id]=match.json().toString()
                pending["built_time_"+match.id]=raw.getLong("at").toString()
            }
        }
        pending["builder_ids"]=JSONArray(keys.toList()).toString()
        pending["built_ids"]=JSONArray(results.toList()).toString()
        data.optJSONObject("studio")?.let{pending.putAll(StudioBook(store).restore(it))}
        return pending
    }
}
