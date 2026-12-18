package com.meysam.divanemtiaz

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class ClubTest {
    private val names=listOf("آوا","بهار","آرش","شایان")
    private val roster=names.mapIndexed { i,n -> RosterEntry(i.toLong(),n,10001+i,false) }
    private fun repo()=GameRepository(object:KeyValueStore {
        val db=mutableMapOf<String,String?>()
        override fun get(key:String)=db[key]
        override fun write(changes:Map<String,String?>) { db.putAll(changes) }
    })
    private fun family(teams:Boolean=true)=FamilyMatch(FamilyRules(listOf("اسم"),names,rounds=1,teams=teams),"شبکه")
    private fun score(i:Long,win:Int=0)=ClubGame("score-"+i,"شلم",i,ClubMode.PAPER,roster.take(2),listOf(10,20),if(win<0) emptyList() else listOf(win))
    @Test fun membershipDoesNotMutateRosterOrOtherSeason() {
        val repo=repo()
        repo.saveRoster(roster)
        val a=FriendsClub("دوستان").join(repo.roster())
        val b=FriendsClub("خانه").join(repo.roster())
        val next=a.register(score(1)).next("بهار")
        assertTrue(next.seasons.last().games.isEmpty())
        assertEquals(1,next.seasons.first().games.size)
        assertThrows(IllegalArgumentException::class.java) { next.register(score(1),true) }
        assertThrows(IllegalArgumentException::class.java) { next.next("بهار") }
        assertThrows(IllegalArgumentException::class.java) { next.leave(roster.first()) }
        assertEquals(3,b.leave(roster.first()).members.size)
        assertEquals(roster,repo.roster())
        assertEquals(4,next.members.size)
    }
    @Test fun teamResultsCountOpponentsAndNeverPartners() {
        val m=family()
        assertThrows(IllegalArgumentException::class.java) { ClubGame.family(m,1L) }
        m.record(1,'ب',listOf(10,5,20,10))
        val g=ClubGame.family(m,2L)
        val c=FriendsClub("خانه").register(g)
        assertEquals(listOf(30,15),g.scores)
        assertEquals(6,c.members.size)
        val s=c.seasons.single()
        val byTeam=s.ranking(c.members.filter { it.isTeam },g.title,g.mode,true)
        assertEquals(1,byTeam.first().wins)
        val byPlayer=s.ranking(c.members.filterNot { it.isTeam },g.title,g.mode,true)
        val a=byPlayer.first { it.member.name==names[0] }
        assertEquals(1,a.against(TeamIdentity.key(roster[1])).wins)
        assertTrue(a.against(TeamIdentity.key(roster[2])).games.isEmpty())
        assertEquals(1,byPlayer.first { it.member.name==names[3] }.losses)
        assertTrue(s.ranking(c.members,g.title,g.mode,false).isEmpty())
    }
    @Test fun rankingNeverAddsPointsAcrossGamesModesOrSeasons() {
        var c=FriendsClub("جام")
        for(i in listOf(4L,1L,3L,2L)) c=c.register(score(i,if(i==1L) -1 else 0))
        c=c.register(score(5,1)).register(score(6,1),true)
            .register(score(7).copy(title="منفی")).register(score(8).copy(mode=ClubMode.ROBOT))
        val record=c.seasons.first().ranking(c.members,"شلم",ClubMode.PAPER,false).first()
        assertEquals(10L,record.points)
        assertEquals(3,record.bestRun)
        assertEquals(1,record.draws)
        assertEquals(listOf(0,1,1,1,-1),record.trend)
        assertTrue(record.honors.contains("سه برد پیاپی"))
        assertEquals(c,FriendsClub.read(c.encode()))
    }
    @Test fun legacyReviewStaysUnknownAndLowScoreCanWin() {
        val m=CourtReview("round",TableGame.MENFI,names,listOf(listOf(4,6)),emptyList(),false,8,ClubMode.ROBOT)
        assertEquals(listOf(0),ClubGame.court(m).winners)
        val table=TableMatch(TableRules(TableGame.HOKM),names,listOf(false,true,true,true),false)
        assertEquals(ClubMode.ROBOT,table.review().mode)
        val paper=TableMatch(TableRules(TableGame.HOKM),names,List(4) { false },false,manual=true)
        paper.referee(1,true)
        val raw=paper.review().encode()
        raw.remove("mode")
        assertEquals(ClubMode.LEGACY,CourtReview.read(raw).mode)
    }
    @Test fun oneFreeClubAndBackupMergeWithoutOverwrite() {
        val repo=repo()
        val book=ClubBook(repo.store)
        val one=FriendsClub("اول").join(roster).register(score(1))
        val two=FriendsClub("دوم").register(score(2))
        book.save(one,false)
        assertThrows(IllegalArgumentException::class.java) { book.save(two,false) }
        book.save(two,true)
        val backup=repo.exportBackup()
        val copy=repo()
        copy.importBackup(backup,false)
        val dest=ClubBook(copy.store)
        val modified=one.next("تازه")
        dest.save(modified,false)
        copy.importBackup(backup,false)
        assertEquals(listOf(one.id,two.id),dest.ids)
        assertEquals(modified,dest.read(one.id))
        assertEquals(two,dest.read(two.id))
        val corrupt=one.encode().put("seasons",JSONArray())
        assertThrows(IllegalArgumentException::class.java) { dest.merge(JSONArray().put(corrupt)) }
        assertEquals(modified,dest.read(one.id))
    }
    @Test fun completedScoreSheetsOnlyAndNormalizedNames() {
        val session=GameSession(111L,GameType.HEZARTAII,names.take(2).map { Side(it,0) },listOf(Round(RoundKind.FIXED,listOf(20,99))),AppSettings().rulesFor(GameType.HEZARTAII))
        assertThrows(IllegalArgumentException::class.java) { ClubGame.session(session) }
        session.finished=true
        assertEquals(listOf(1),ClubGame.session(session).winners)
        val bad=roster.take(2).mapIndexed { i,e -> e.copy(name=if(i==1) "کیان" else "كيان") }
        assertThrows(IllegalArgumentException::class.java) { score(1).copy(sides=bad) }
    }
}
