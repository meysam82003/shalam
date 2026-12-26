package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test

class HokmSeatTest {
    private val names=listOf("آوا","رضا","سارا","نیما")
    @Test fun physicalPositionIsIndependentOfTeamIdentity() {
        for(first in 0..3)for(teamMate in listOf(1,-1))for(side in listOf(1,-1)) {
            val seats=List(4){(first+teamMate*it+4)%4}
            val rules=TableRules(TableGame.HOKM,step=side,hokmSeats=seats,hokmTarget=21)
            for(seat in 0..3) {
                val plan=rules.rulerPlan(seat)
                assertEquals(rules,TableRules(TableGame.HOKM,hokmTarget=21).applyPlan(plan))
                val expected=List(4){seats[(seats.indexOf(seat)-it*side+4)%4]}
                assertEquals(expected,rules.rulers(seat))
                var game=TableMatch(rules,names,List(4){false},false,true,first=seat)
                for(leader in expected) {
                    assertEquals(leader,game.table.leader)
                    game.awardHokm(leader%2,false)
                    assertEquals(leader,game.table.leader)
                    game.awardHokm(1-leader%2,false)
                    game=TableMatch.decode(game.encode())
                }
                assertEquals(seat,game.table.leader)
                game.undoResult()
                assertEquals(expected.last(),game.table.leader)
                assertEquals(names,game.names)
            }
        }
        assertThrows(IllegalArgumentException::class.java){
            TableRules(TableGame.HOKM,hokmSeats=listOf(0,2,1,3))
        }
    }
    @Test fun summaryKeepsTheRulerAndRunningScoreAfterUndoAndArchive() {
        val game=TableMatch(TableRules(TableGame.HOKM),names,List(4){false},false,true)
        game.awardHokm(0,true)
        game.awardHokm(1,true)
        game.awardHokm(1,true)
        game.undoResult()
        game.awardHokm(0,false)
        val rows=CourtReview.read(game.review().encode()).hokmReportRows()
        assertEquals(listOf("کوت","پرکوت","برد عادی"),rows.map{it.kind})
        assertEquals(listOf("آوا","آوا","رضا"),rows.map{it.ruler})
        assertEquals(listOf(listOf(2,0),listOf(2,3),listOf(3,3)),rows.map{it.total})
    }
}
