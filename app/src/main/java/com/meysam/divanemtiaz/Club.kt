package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject

/** Club records are opt-in snapshots. Never link by a mutable display position in the main roster. */
internal enum class ClubMode(val title:String) {
    HUMAN("رویارویی دوستان"), ROBOT("با ربات"), PAPER("ثبت دستی"), PRACTICE("تمرین"), LEGACY("منبع نامشخص")
}

private fun validEntry(e:RosterEntry)=e.name.isNotBlank() && e.name.length<=180 &&
    (e.isTeam || e.members.isEmpty()) && e.members.size<=64 && e.members.all { it.isNotBlank() && it.length<=80 }

internal data class ClubGame(
    val key:String,val title:String,val at:Long,val mode:ClubMode,
    val sides:List<RosterEntry>,val scores:List<Int>,val winners:List<Int>
) {
    val teams=sides.first().isTeam
    val entries=sides.flatMap { side -> listOf(side)+side.members.map { RosterEntry(0,it,0,false) } }
    init {
        require(key.length in 1..96 && title.isNotBlank() && title.length<=48 && at>=0)
        require(sides.size in 2..64 && sides.size==scores.size && sides.all { validEntry(it) && it.isTeam==teams })
        require(winners.distinct()==winners && winners.all { it in sides.indices })
        require(entries.map(TeamIdentity::key).distinct().size==entries.size)
    }
    fun sideOf(who:String)=sides.indexOfFirst { s ->
        TeamIdentity.key(s)==who || s.members.any { "person:"+TeamIdentity.person(it)==who }
    }
    fun outcome(side:Int):Int {
        require(side in sides.indices)
        return when {
            winners.isEmpty() -> 0
            side !in winners -> -1
            winners.size>1 -> 0
            else -> 1
        }
    }
    fun encode()=JSONObject().put("key",key).put("game",title).put("at",at).put("mode",mode.name)
        .put("sides",GameCodec.encodeRoster(sides)).put("scores",JSONArray(scores)).put("winners",JSONArray(winners))
    companion object {
        fun read(o:JSONObject)=ClubGame(o.getString("key"),o.getString("game"),o.getLong("at"),
            ClubMode.valueOf(o.getString("mode")),GameCodec.decodeRoster(o.getJSONArray("sides")),
            o.getJSONArray("scores").points(),o.getJSONArray("winners").points())
        private fun best(points:List<Int>,high:Boolean)=points.indices.filter {
            points[it]==(if(high) points.max() else points.min())
        }
        fun session(s:GameSession):ClubGame {
            require(s.finished && s.rounds.isNotEmpty())
            return ClubGame("score-"+s.id,s.game.title,StatsEngine.time(s),ClubMode.PAPER,
                s.sides.map { RosterEntry(0,it.name,it.avatar,s.game.isTeamGame,if(s.game.isTeamGame) PersonStats.people(s,it) else emptyList()) },
                GameEngine.totals(s).toList(),GameEngine.winners(s))
        }
        private fun pairs(names:List<String>)=List(2) { n ->
            val namesOfTeam=names.filterIndexed { i,_ -> i%2==n }
            RosterEntry(0,namesOfTeam.joinToString(" و "),0,true,namesOfTeam)
        }
        fun court(m:CourtReview):ClubGame {
            val score=m.total(m.scores.size)
            return ClubGame("court-"+m.id,m.game.title,m.at,m.mode,pairs(m.names),score,best(score,m.highWins))
        }
        fun sevens(r:SevenResult,at:Long):ClubGame {
            require(r.roster.mode!="practice")
            val mode=when {
                r.roster.mode=="manual" -> ClubMode.PAPER
                r.controllers.any { it } -> ClubMode.ROBOT
                else -> ClubMode.HUMAN
            }
            return ClubGame("sevens-"+r.id,"هفت‌خبیث",at,mode,
                r.roster.names.mapIndexed { i,name -> RosterEntry(0,name,r.roster.avatars[i],false) },
                r.totals,r.winners)
        }
        fun hezar(r:HezarResult,at:Long):ClubGame {
            require(r.roster.mode!="practice")
            val mode=if(r.controllers.any{it})ClubMode.ROBOT else ClubMode.HUMAN
            val seats=if(r.roster.rules.team)List(2){t->
                val names=r.roster.names.indices.filter{r.roster.teams[it]==t}.map{r.roster.names[it]}
                RosterEntry(0,names.joinToString(" و "),0,true,names)
            }else r.roster.names.mapIndexed{i,name->RosterEntry(0,name,r.roster.avatars[i],false)}
            return ClubGame("hezar-"+r.id,"هزارتایی",at,mode,seats,r.sideTotals,r.winners)
        }
        fun family(m:FamilyMatch,at:Long):ClubGame {
            require(m.complete && m.rules.names.size>=2)
            val points=if(m.rules.teams) m.teamScores else m.totals
            return ClubGame("family-"+m.id,"اسم فامیل",at,if(m.mode=="کاغذی") ClubMode.PAPER else ClubMode.HUMAN,
                if(m.rules.teams) pairs(m.rules.names) else m.rules.names.mapIndexed { i,n -> RosterEntry(0,n,m.rules.avatars[i],false) },
                points,best(points,true))
        }
    }
}

internal data class ClubRecord(val member:RosterEntry,val games:List<ClubGame>) {
    val id=TeamIdentity.key(member)
    val trend=games.sortedBy { it.at }.map { it.outcome(it.sideOf(id)) }
    val wins=trend.count { it>0 }
    val losses=trend.count { it<0 }
    val draws=trend.size-wins-losses
    val points=3L*wins+draws
    val bestRun:Int get() {
        var record=0
        var n=0
        for(result in trend) { n=if(result>0) n+1 else 0; record=maxOf(record,n) }
        return record
    }
    val honors get()=listOfNotNull(if(wins>0) "نخستین برد" else null,
        if(bestRun>=3) "سه برد پیاپی" else null,if(trend.size>=10) "ده مسابقه" else null,
        if(wins>=10) "ده پیروزی" else null)
    fun against(key:String)=ClubRecord(member,games.filter { g -> g.sideOf(key)>=0 && g.sideOf(key)!=g.sideOf(id) })
}

internal data class ClubSeason(val name:String,val games:List<ClubGame> = emptyList()) {
    init { require(name.trim().length in 1..32 && name==name.trim()) }
    fun ranking(members:List<RosterEntry>,title:String,mode:ClubMode,teams:Boolean):List<ClubRecord> {
        val group=games.filter { it.title==title && it.mode==mode && it.teams==teams }
        return members.map { e -> ClubRecord(e,group.filter { it.sideOf(TeamIdentity.key(e))>=0 }) }
            .filter { it.games.isNotEmpty() }.sortedWith(compareByDescending<ClubRecord> { it.points }
                .thenByDescending { it.wins }.thenBy { it.losses }.thenBy { it.member.name })
    }
}

internal data class FriendsClub(val name:String,val logo:Int=10001,val color:Int=0,
    val id:String=java.util.UUID.randomUUID().toString(),val members:List<RosterEntry> = emptyList(),
    val seasons:List<ClubSeason> = listOf(ClubSeason("فصل اول")),val honors:Boolean=true) {
    val games=seasons.flatMap { it.games }
    init {
        require(id.length==36 && id.all { it in "0123456789abcdef-" } && color in 0..3)
        require(name.trim().length in 1..32 && name==name.trim() && seasons.isNotEmpty())
        require(seasons.map { TeamIdentity.person(it.name) }.distinct().size==seasons.size)
        require(members.all(::validEntry) && members.distinctBy(TeamIdentity::key).size==members.size)
        require(games.distinctBy { it.key }.size==games.size)
        val known=members.map(TeamIdentity::key).toSet()
        require(games.all { g -> g.entries.all { TeamIdentity.key(it) in known } })
    }
    fun join(add:List<RosterEntry>):FriendsClub {
        val people=add.flatMap { it.members }.map { RosterEntry(0,it,0,false) }
        return copy(members=(members+add+people).distinctBy(TeamIdentity::key))
    }
    fun leave(e:RosterEntry):FriendsClub {
        val key=TeamIdentity.key(e)
        require(games.none { it.sideOf(key)>=0 } && members.none { m -> m.members.any { "person:"+TeamIdentity.person(it)==key } })
        return copy(members=members.filterNot { TeamIdentity.key(it)==key })
    }
    fun next(label:String)=copy(seasons=seasons+ClubSeason(label.trim()))
    fun register(g:ClubGame,practice:Boolean=false):FriendsClub {
        require(games.none { it.key==g.key })
        val current=seasons.last()
        val entry=if(practice) g.copy(mode=ClubMode.PRACTICE) else g
        return join(g.entries).copy(seasons=seasons.dropLast(1)+current.copy(games=current.games+entry))
    }
    fun encode()=JSONObject().put("v",1).put("id",id).put("name",name).put("logo",logo).put("color",color)
        .put("honors",honors).put("members",GameCodec.encodeRoster(members)).put("seasons",JSONArray(seasons.map { s ->
            JSONObject().put("name",s.name).put("games",JSONArray(s.games.map { it.encode() }))
        }))
    companion object {
        fun read(o:JSONObject):FriendsClub {
            require(o.getInt("v")==1)
            val a=o.getJSONArray("seasons")
            return FriendsClub(o.getString("name"),o.getInt("logo"),o.getInt("color"),o.getString("id"),
                GameCodec.decodeRoster(o.getJSONArray("members")),List(a.length()) { i ->
                    val s=a.getJSONObject(i)
                    val b=s.getJSONArray("games")
                    ClubSeason(s.getString("name"),List(b.length()) { ClubGame.read(b.getJSONObject(it)) })
                },o.getBoolean("honors"))
        }
    }
}

internal class ClubBook(private val store:KeyValueStore) {
    val ids get()=JSONArray(store.get("clubs_index")?:"[]").words()
    fun read(id:String)=FriendsClub.read(JSONObject(requireNotNull(store.get("friends_"+id))))
    fun save(c:FriendsClub,extra:Boolean) {
        val existing=ids
        require(c.id in existing || existing.isEmpty() || extra)
        store.write(mapOf("friends_"+c.id to c.encode().toString(),
            "clubs_index" to JSONArray((existing+c.id).distinct()).toString()))
    }
    fun backup()=JSONArray(ids.map { read(it).encode() })
    fun merge(data:JSONArray):Map<String,String?> {
        val known=ids.toMutableSet()
        val changes=mutableMapOf<String,String?>()
        repeat(data.length()) { i ->
            val c=FriendsClub.read(data.getJSONObject(i))
            // A backup never replaces the local ledger, even when it is newer.
            if(known.add(c.id)) changes["friends_"+c.id]=c.encode().toString()
        }
        changes["clubs_index"]=JSONArray(known.toList()).toString()
        return changes
    }
    fun candidates(repo:GameRepository):List<ClubGame> {
        val f=FamilyBook(store)
        val cards=CourtBook(store)
        val seven=SevenBook(store)
        val hezar=HezarBook(store)
        return (repo.sessions().filter { it.finished }.mapNotNull { runCatching { ClubGame.session(it) }.getOrNull() } +
            cards.ids.mapNotNull { runCatching { ClubGame.court(cards.read(it)) }.getOrNull() } +
            f.ids.mapNotNull { runCatching { ClubGame.family(f.read(it),f.time(it)) }.getOrNull() } +
            seven.ids().mapNotNull { id -> runCatching { seven.result(id)?.let { ClubGame.sevens(it,seven.time(id)) } }.getOrNull() } +
            hezar.ids().mapNotNull{id->runCatching{hezar.result(id)?.let{ClubGame.hezar(it,hezar.time(id))}}.getOrNull()} +
            runCatching{HezarLeagues(store).physicalResults().filter{it.outcome.complete}.mapNotNull{runCatching{it.club()}.getOrNull()}}.getOrDefault(emptyList()))
            .sortedByDescending { it.at }
    }
}
