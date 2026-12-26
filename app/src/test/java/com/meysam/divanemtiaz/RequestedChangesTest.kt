package com.meysam.divanemtiaz

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class RequestedChangesTest {
    @Test fun panelApiMigrationAcceptsOnlyCleanHttpsEndpoints() {
        assertTrue(StoreInfo.validApi("https://divan-emtiaz.ir/divan/api/index.php"))
        assertFalse(StoreInfo.validApi("https://user:password@example.org/api/index.php"))
        assertFalse(StoreInfo.validApi("http://example.org/api/index.php"))
        assertFalse(StoreInfo.validApi("https://example.org/api/index.php?redirect=evil"))
    }

    @Test fun extendingOrConvertingLeagueKeepsSavedGamesAndCodec() {
        val teams = listOf(Side("الف", 0), Side("ب", 1))
        val league = League(1, "تست", GameType.MENFI, teams, GameRules(), LeagueFormat.KNOCKOUT, LeagueSettings())
        LeagueEngine.start(league, listOf(0, 1), Random(1))
        league.matches[0] = league.matches[0].copy(games = listOf(100L))
        LeagueEngine.reconfigure(league, teams + listOf(Side("ج", 2), Side("د", 3)), LeagueSettings(format = LeagueFormat.ROUND_ROBIN))
        assertEquals(4, league.teams.size)
        assertEquals(LeagueFormat.ROUND_ROBIN, league.format)
        assertTrue(100L in league.pastGames)
        val pair = league.matches.first()
        league.matches[0] = pair.copy(games = listOf(101L))
        LeagueEngine.reconfigure(league, league.teams + Side("ه", 4), league.config)
        assertEquals(listOf(101L), league.matches.first { it.teamA == pair.teamA && it.teamB == pair.teamB }.games)
        val saved = GameCodec.decodeLeague(JSONObject(GameCodec.encodeLeague(league).toString()))
        assertEquals(league.pastGames, saved.pastGames)
        assertEquals(league.matches, saved.matches)
    }
}
