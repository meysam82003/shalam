package com.meysam.divanemtiaz.seabattle

import com.meysam.divanemtiaz.ConnectWire
import com.meysam.divanemtiaz.LanPipe
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.random.Random

class SeaBattleTest {
    private fun fixedFleet(): SeaFleet = SeaFleet.empty().place(0, false).place(8, false).place(16, false).place(24, false)

    @Test fun placementEnforcesLengthBoundaryAndOverlapWhileAllowingTouchingShips() {
        val first = SeaFleet.empty().place(0, false)
        assertEquals(listOf(0, 1, 2, 3), first.ships.single())
        assertThrows(IllegalArgumentException::class.java) { first.place(7, false) }
        assertThrows(IllegalArgumentException::class.java) { first.place(56, true) }
        assertThrows(IllegalArgumentException::class.java) { first.place(2, true) }
        val complete = fixedFleet()
        assertTrue(complete.ready)
        assertEquals(12, complete.occupied.size)
        assertEquals(complete.encode(), SeaFleet.decode(complete.encode()).encode())
        for (i in 0..15) assertTrue(SeaFleet.random(Random(i)).ready)
    }

    @Test fun shotResultsAndSinkingRevealOnlyAlreadyHitCells() {
        val fleet = fixedFleet()
        val miss = fleet.fire(63, emptyList())
        assertFalse(miss.hit)
        val hit = fleet.fire(0, listOf(miss))
        assertTrue(hit.hit)
        assertTrue(hit.sunk.isEmpty())
        val firstThree = listOf(hit, fleet.fire(1, emptyList()), fleet.fire(2, emptyList()))
        val sunk = fleet.fire(3, firstThree)
        assertEquals(listOf(0, 1, 2, 3), sunk.sunk)
        assertEquals(sunk, SeaShot.decode(sunk.encode()))
        assertThrows(IllegalArgumentException::class.java) { fleet.fire(0, listOf(hit)) }
        assertThrows(IllegalArgumentException::class.java) { SeaHistory.empty().append(0, sunk) }
    }

    @Test fun hardBotContinuesAVisibleLineAndDoesNotRepeatShots() {
        val shots = listOf(SeaShot(27, true), SeaShot(28, true), SeaShot(19, false), SeaShot(20, false), SeaShot(35, false), SeaShot(36, false))
        val edge = SeaBot.choose(shots, SeaLevel.HARD, Random(0))
        assertTrue(edge in listOf(26, 29))
        assertFalse(shots.any { it.cell == edge })
    }

    @Test fun completeLocalBattleSurvivesReopeningAndRecordsOnlyOneWinner() {
        val random = Random(21)
        var battle = SeaLocal.new().withFleet(1, SeaFleet.random(random)).withFleet(2, SeaFleet.random(random))
        val initial = battle.encode()
        val firstTarget = SeaBot.choose(emptyList(), SeaLevel.HARD, random)
        assertEquals(initial, SeaLocal.decode(initial).encode())
        battle = battle.fire(firstTarget)
        while (battle.history.winner == null) {
            val next = SeaBot.choose(battle.history.shots(battle.history.turn), SeaLevel.HARD, random)
            battle = battle.fire(next)
            if (battle.history.revision == 20) battle = SeaLocal.decode(battle.encode())
        }
        val winner = checkNotNull(battle.history.winner)
        assertEquals(4, battle.history.sunk(winner))
        assertTrue(battle.history.sunk(3 - winner) < 4)
        assertTrue(battle.history.revision in 24..127)
        assertEquals(battle.encode(), SeaLocal.decode(battle.encode()).encode())
        assertThrows(IllegalArgumentException::class.java) { battle.fire(0) }
        println("Sea battle: ${battle.history.revision} shots, winner $winner, sunk ${battle.history.sunk(1)}-${battle.history.sunk(2)}")
    }

    @Test fun peersResumeWhenTheDefenderSavedTheAnswerAndAttackerLostIt() {
        val host = SeaPeer.new(1).deploy(fixedFleet()).prepare(0)
        val guest = SeaPeer.new(2).deploy(fixedFleet())
        assertEquals("fire:0:0", SeaWire.fire(host))
        val (ahead, answer) = guest.defend(0, 0)
        val restored = SeaPeer.decode(host.encode()).sync(SeaPeer.decode(ahead.encode()).history)
        assertNull(restored.pending)
        assertEquals(ahead.history.encode(), restored.history.encode())
        assertEquals(answer, ahead.defend(0, 0).second)
        assertThrows(IllegalArgumentException::class.java) { host.sync(guest.defend(0, 63).first.history) }
        assertEquals("sync:0=h", SeaWire.sync(restored))
        assertFalse(SeaWire.sync(restored).contains(host.fleet.encode()))
    }

    @Test(timeout = 15_000) fun realLanCompletesWithOnlyPublicFireMessagesAndIdenticalHistory() {
        var host = SeaPeer.new(1).deploy(fixedFleet())
        var guest = SeaPeer.new(2).deploy(SeaFleet.random(Random(912)))
        val random = Random(241)
        val ip = InetAddress.getLoopbackAddress()
        val code = ByteArray(32) { it.toByte() }
        ServerSocket(0, 1, ip).use { server ->
            Socket(ip, server.localPort).use { clientSocket ->
                server.accept().use { hostSocket ->
                    for (socket in listOf(hostSocket, clientSocket)) {
                        socket.soTimeout = 5_000
                        socket.tcpNoDelay = true
                    }
                    val handshake = FutureTask { LanPipe(hostSocket, code, true) }
                    thread(isDaemon = true) { handshake.run() }
                    val guestPipe = LanPipe(clientSocket, code, false)
                    val red = Transport(handshake.get(5, TimeUnit.SECONDS), hostSocket, true)
                    val blue = Transport(guestPipe, clientSocket, false)
                    while (host.history.winner == null) {
                        val hostShoots = host.history.turn == 1
                        val shooter = if (hostShoots) red else blue
                        val defender = if (hostShoots) blue else red
                        val active = if (hostShoots) host else guest
                        val other = if (hostShoots) guest else host
                        val ready = active.prepare(SeaBot.choose(active.history.shots(active.side), SeaLevel.HARD, random))
                        shooter.send(SeaWire.fire(ready))
                        val (revision, cell) = SeaWire.readFire(defender.next())
                        val (updated, answer) = other.defend(revision, cell)
                        defender.send(SeaWire.answer(revision, answer))
                        val (checkedRevision, checkedAnswer) = SeaWire.readAnswer(shooter.next())
                        val accepted = ready.accept(checkedRevision, checkedAnswer)
                        host = if (hostShoots) accepted else updated
                        guest = if (hostShoots) updated else accepted
                        assertEquals(host.history.encode(), guest.history.encode())
                    }
                    assertEquals(host.history.winner, guest.history.winner)
                    assertEquals(host.history.encode(), SeaPeer.decode(guest.encode()).history.encode())
                    assertNotEquals(host.fleet.encode(), guest.fleet.encode())
                }
            }
        }
    }

    private class Transport(pipe: LanPipe, socket: Socket, owner: Boolean) {
        private val outgoing = ArrayBlockingQueue<String>(4)
        private val incoming = ArrayBlockingQueue<String>(4)
        private val role = if (owner) "state:" else "move:"
        private val remote = if (owner) "move:" else "state:"

        init {
            val wire = ConnectWire(pipe, owner, "8B-NpJ_HKaTgN757JxjjiQ") { socket.close() }
            thread(isDaemon = true) { runCatching { wire.run(outgoing) { incoming.add(it) } } }
        }

        fun send(data: String) { outgoing.add(role + data) }
        fun next(): String = checkNotNull(incoming.poll(5, TimeUnit.SECONDS)).removePrefix(remote)
    }
}
