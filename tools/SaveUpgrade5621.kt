package com.meysam.divanemtiaz

import java.io.File
import org.json.JSONObject

private class UpgradeStore:KeyValueStore {
    val data=linkedMapOf<String,String>()
    override fun get(key:String)=data[key]
    override fun write(changes:Map<String,String?>) {
        changes.forEach { (k,v) -> if(v==null) data.remove(k) else data[k]=v }
    }
}

/** Run once with the 5.6.20 GameRepository first on the classpath, then against 5.6.21. */
fun main(args:Array<String>) {
    val file=File(args[1])
    val store=UpgradeStore()
    val repo=GameRepository(store)
    val config=AppSettings(general=GeneralSettings(largeText=true,theme="cobalt",haptic=false),
        menfi=MenfiSettings(highWins=false),shalam=ShalamSettings(doubleType=DoubleType.ASK))
    val people=listOf("لیلا","سارا","فرید","آرمان")
    val teams=listOf(Side("بهار",10010,people.take(2),11L),Side("باران",10011,people.drop(2),12L))
    val roster=people.mapIndexed { i,s -> RosterEntry(100L+i,s,10001+i,false) }+
        teams.map { RosterEntry(it.rosterId!!,it.name,it.avatar,true,it.members) }
    val presets=RulePresetBook(store)
    val league=League(80L,"دوستان",GameType.SHALAM,teams,config.rulesFor(GameType.SHALAM),
        LeagueFormat.KNOCKOUT,config.league,listOf(LeagueMatch(0,0,0,1,games=listOf(1000L),isFinal=true)),avatar=10012)
    if(args[0]=="write") {
        repo.migrateIfNeeded()
        repo.saveRoster(roster)
        repo.saveSettings(config)
        repo.saveLeague(league)
        for(g in GameType.values()) {
            val rules=config.rulesFor(g)
            val sides=if(g.isTeamGame) teams else people.mapIndexed { i,name -> Side(name,10001+i,rosterId=100L+i) }
            repeat(4) { slot -> presets.save(g.key,slot,"قانون $slot",GameCodec.encodeRules(rules)) }
            repeat(5) { i ->
                val id=1000L+10*g.ordinal+i
                val rounds=List(10) { n -> Round(RoundKind.FIXED,List(sides.size){j -> 19*n-7*j-i},"دور $n") }
                repo.save(GameSession(id,g,sides,rounds,rules,finished=i%2==0,elapsedMs=id*30,
                    label="جام $i",leagueId=if(id==1000L) 80L else 0L))
            }
        }
        val backup=repo.exportBackup()
        check(!backup.has("builder") && !backup.has("nard"))
        file.writeText(JSONObject().put("preferences",JSONObject(store.data)).put("backup",backup).toString())
        return
    }
    val fixture=JSONObject(file.readText())
    val raw=fixture.getJSONObject("preferences")
    val before=raw.keys().asSequence().associateWith { raw.getString(it) }
    store.write(before)
    fun verify(r:GameRepository) {
        r.migrateIfNeeded()
        check(r.settings()==config && r.roster()==roster)
        check(r.sessions().size==20 && r.leagues().size==1)
        check(GameCodec.encodeLeague(r.leagues().single()).similar(GameCodec.encodeLeague(league)))
        for(g in GameType.values()) {
            val profiles=RulePresetBook(r.store).entries(g.key)
            check(profiles.map { it.slot }==listOf(0,1,2,3))
            check(profiles.all { it.rules.similar(GameCodec.encodeRules(config.rulesFor(g))) })
        }
        for(session in r.sessions()) {
            val old=JSONObject(before.getValue(GameRepository.gameKey(session.id)))
            check(GameCodec.encodeSession(session).similar(old)) { "Changed game "+session.id }
        }
    }
    verify(repo)
    check(store.data==before) { "Reading existing preferences changed them" }
    val backup=fixture.getJSONObject("backup")
    val fresh=GameRepository(UpgradeStore())
    fresh.importBackup(backup,true)
    verify(fresh)
    repeat(2) {
        val result=fresh.importBackup(backup,false)
        check(result.sessionsAdded==0 && result.leaguesAdded==0 && result.rosterAdded==0)
        verify(fresh)
    }
    println("Verified 20 existing sessions, 200 rounds, 1 league, 6 roster entries and 16 profiles, then restore and two merges")
}
