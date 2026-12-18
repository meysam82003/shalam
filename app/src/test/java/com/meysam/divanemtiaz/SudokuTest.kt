package com.meysam.divanemtiaz

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class SudokuTest {
    private fun repo()=GameRepository(object:KeyValueStore {
        private val data=mutableMapOf<String,String?>()
        override fun get(key:String)=data[key]
        override fun write(changes:Map<String,String?>) { data.putAll(changes) }
    })
    @Test fun allLayoutsHaveOneAnswerAndDifficultyRequiresDifferentReasoning() {
        for(tier in PuzzleTier.values()) {
            val seen=mutableSetOf<List<Int>>()
            for(seed in 0 until 36) {
                val g=SudokuGrid(tier,seed)
                seen.add(g.clues)
                assertEquals(g.clues,SudokuGrid(tier,seed).clues)
                assertTrue(g.valid(g.solutions().single()))
                val board=g.clues.toMutableList()
                var level=0
                while(board.contains(0)) {
                    val step=g.deduction(board)
                    if(step==null) { level=2;break }
                    assertEquals(0,board[step.first])
                    board[step.first]=step.second
                    level=maxOf(level,step.third)
                }
                if(tier!=PuzzleTier.MINI) assertEquals("tier=$tier seed=$seed",tier.ordinal-1,level)
                if(level<2) assertTrue(g.valid(board))
            }
            assertTrue(seen.size>25)
        }
    }
    @Test fun notesConflictsUndoAndGivenProtection() {
        val g=SudokuGrid(PuzzleTier.EASY,147)
        val m=SudokuRun(g)
        val fixed=g.clues.indexOfFirst { it!=0 }
        m.select(fixed)
        assertThrows(IllegalArgumentException::class.java) { m.put(0,false) }
        val i=g.clues.indices.first { g.clues[it]==0 && g.peers[it].any { j -> g.clues[j]!=0 } }
        m.select(i)
        val v=g.answer[i]
        m.put(v,true)
        assertEquals(listOf(v),m.marks(i))
        m.put(v,true)
        assertTrue(m.marks(i).isEmpty())
        val duplicate=g.peers[i].map { g.clues[it] }.first { it!=0 }
        assertThrows(IllegalArgumentException::class.java) { m.put(duplicate,true) }
        m.put(duplicate,false)
        assertTrue(m.conflict(i))
        assertEquals(listOf(i),m.check())
        m.hint()
        assertEquals(2,m.checks)
        m.back()
        assertFalse(m.conflict(i))
        assertEquals(0,m.value(i))
    }
    @Test fun hintUntilCompleteOnAllBoardsNoVerificationByBlankCount() {
        for(tier in PuzzleTier.values()) {
            val g=SudokuGrid(tier,-121)
            val m=SudokuRun(g)
            val left=m.empty
            repeat(left) { m.hint() }
            assertTrue(m.done)
            assertEquals(left,m.hints)
            assertThrows(IllegalArgumentException::class.java) { m.put(0,false) }
            val forged=m.encode()
            val blank=g.clues.indexOf(0)
            forged.put("values",JSONArray(g.answer.mapIndexed { i,v -> if(i==blank) v%g.n+1 else v }))
            assertFalse(SudokuRun.read(forged).done)
        }
    }
    @Test fun mergeAndRestoreOngoingBoardNotesAndClock() {
        val m=SudokuRun(SudokuGrid(PuzzleTier.STANDARD,56))
        m.tick(1234L)
        m.put(m.grid.answer[m.selected],true)
        val store=repo()
        SudokuBook(store.store).save(m)
        val other=repo()
        repeat(2) { other.importBackup(store.exportBackup(),false) }
        val book=SudokuBook(other.store)
        assertEquals(listOf(m.id),book.ids)
        val restored=book.read(m.id)
        assertEquals(m.elapsed,restored.elapsed)
        assertEquals(m.marks(m.selected),restored.marks(restored.selected))
        val bad=m.encode().put("values",JSONArray(List(81) { 0 }))
        assertThrows(IllegalArgumentException::class.java) { SudokuRun.read(bad) }
        assertThrows(IllegalArgumentException::class.java) { SudokuRun.read(m.encode().put("time",-1)) }
    }
}
