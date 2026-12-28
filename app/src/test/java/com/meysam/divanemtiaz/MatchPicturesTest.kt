package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test

class MatchPicturesTest {
    @Test fun portraitsSurviveReloadWithoutChangingRosterOrLeague() {
        val a=Side("آبی",12,listOf("الف","ب"),123L)
        val b=Side("طلایی",13,listOf("الف","ج"),124L)
        val s=GameSession(57L,GameType.MENFI,listOf(a,b),rules=GameRules(),leagueId=77L)
        val old=GameCodec.encodeSession(s)
        assertEquals(s.sides,GameCodec.decodeSession(old).sides)
        s.sides[0]=a.copy(localAvatar=22,memberPictures=mapOf(0 to 99,1 to 93))
        val recovered=GameCodec.decodeSession(GameCodec.encodeSession(s))
        assertEquals(s.sides,recovered.sides)
        assertEquals(77L,recovered.leagueId)
        assertEquals(123L,recovered.sides[0].rosterId)
        assertEquals(a,GameCodec.decodeSession(old).sides[0])
    }
}
