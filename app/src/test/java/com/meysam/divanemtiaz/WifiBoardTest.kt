package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test

class WifiBoardTest {
    private class Storage : KeyValueStore {
        val entries = mutableMapOf<String, String?>()
        var fail = false
        override fun get(key: String) = entries[key]
        override fun write(changes: Map<String, String?>) {
            check(!fail)
            entries.putAll(changes)
        }
    }

    @Test fun restoreEveryTurnAndResendFinalSnapshotForAllBoards() {
        val disk = Storage()
        for (kind in BoardKind.values()) {
            var owner = BoardCheckpoint(disk, kind)
            assertFalse(owner.hasSave)
            owner.startNew()
            val id = owner.id
            while (owner.board.result == null) {
                val guest = BoardGuest(kind)
                val open = owner.board.revision
                guest.accept(owner.board.snapshot(), open)
                val move = owner.board.pick()
                if (owner.board.turn == 1) owner.place(1, open, move)
                else {
                    val command = guest.propose(move)
                    assertTrue(guest.pending)
                    assertThrows(IllegalArgumentException::class.java) { guest.propose(move) }
                    owner.receiveMove(command)
                    owner.receiveMove(command)
                }
                guest.accept(owner.board.snapshot(), open)
                assertFalse(guest.pending)
                owner = BoardCheckpoint(disk, kind)
                assertEquals(id, owner.id)
                assertEquals(open + 1, owner.board.revision)
                assertEquals(guest.board.snapshot(), owner.board.snapshot())
                assertEquals(guest.board.turn, owner.board.turn)
                assertEquals(guest.board.result, owner.board.result)
            }
            val winner = owner.board.result!!
            repeat(3) {
                val resumed = BoardCheckpoint(disk, kind)
                val guest = BoardGuest(kind)
                guest.accept(resumed.board.snapshot(), resumed.board.revision)
                assertEquals(winner, guest.board.result)
                assertEquals(1L, resumed.wins(winner))
            }
            owner.startNew()
            assertNotEquals(id, owner.id)
            assertEquals(1L, owner.wins(winner))
            assertEquals(0, owner.board.revision)
        }
    }

    @Test fun malformedOrStaleSavesNeverOverwriteTheLiveTable() {
        val disk = Storage()
        val kind = BoardKind.THREE
        val owner = BoardCheckpoint(disk, kind)
        owner.startNew()
        val stale = BoardCheckpoint(disk, kind)
        owner.place(1, 0, 0)
        assertThrows(IllegalStateException::class.java) { stale.startNew() }
        assertThrows(IllegalStateException::class.java) { stale.place(1, 0, 1) }
        disk.fail = true
        assertThrows(IllegalStateException::class.java) { owner.receiveMove("move:1:2") }
        assertEquals("THREE:0", owner.board.snapshot())
        disk.fail = false
        val key = disk.entries.keys.single()
        for (record in listOf("bad", "bad|THREE:0", "${owner.id}|FOUR:35", "${owner.id}|THREE:00", "${owner.id}|THREE:2,2")) {
            disk.entries[key] = record
            val broken = BoardCheckpoint(disk, kind)
            assertFalse(broken.valid)
            assertTrue(broken.hasSave)
            assertEquals(record, disk.entries[key])
        }
    }

    @Test fun rejectForgeryBeforeWritingAndCountGuestVictoryOnce() {
        val owner = BoardCheckpoint(Storage(), BoardKind.THREE)
        owner.startNew()
        assertThrows(IllegalArgumentException::class.java) { owner.receiveMove("move:0:1") }
        owner.place(1, 0, 0)
        for (bad in listOf("move:0:0", "move:3:2", "move:1:0", "move:01:1", "move:1:3:4", "state:1:3")) {
            assertThrows(IllegalArgumentException::class.java) { owner.receiveMove(bad) }
        }
        owner.receiveMove("move:1:3")
        owner.place(1, 2, 1)
        owner.receiveMove("move:3:4")
        owner.place(1, 4, 8)
        repeat(3) { owner.receiveMove("move:5:5") }
        assertEquals(1L, owner.wins(2))
        assertThrows(IllegalArgumentException::class.java) { owner.receiveMove("move:5:6") }
    }

    @Test fun guestRejectsRewritesUnrequestedMovesAndNonCanonicalSnapshots() {
        val guest = BoardGuest(BoardKind.THREE)
        assertThrows(IllegalArgumentException::class.java) { guest.accept("THREE:1", 2) }
        guest.accept("THREE:1", 1)
        assertThrows(IllegalArgumentException::class.java) { guest.accept("THREE:1,0", 1) }
        guest.propose(2)
        guest.accept("THREE:1", 1)
        assertTrue(guest.pending)
        for (bad in listOf("THREE:0,2", "THREE:1,02", "THREE:1,2,3", "THREE:1,4", "THREE:", "FOUR:35")) {
            assertThrows(IllegalArgumentException::class.java) { guest.accept(bad, 1) }
        }
        guest.accept("THREE:1,2", 1)
        assertFalse(guest.pending)
        guest.accept("THREE:1,2,3", 1)
    }
}
