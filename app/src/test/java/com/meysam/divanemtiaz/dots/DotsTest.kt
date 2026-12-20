package com.meysam.divanemtiaz.dots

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

class DotsTest {
    @Test fun boardSizesHaveDistinctEdgesAndFourSidesPerBox() {
        for (size in 2..5) {
            val board = DotsBoard(size)
            assertEquals(size * size, board.boxCount)
            assertEquals(2 * size * (size + 1), board.edgeCount)
            assertEquals((0 until board.edgeCount).toSet(), board.sides.flatMap { it.toList() }.toSet())
            assertTrue(board.sides.all { it.toSet().size == 4 })
        }
        assertThrows(IllegalArgumentException::class.java) { DotsMatch.new(1) }
        assertThrows(IllegalArgumentException::class.java) { DotsMatch.new(6) }
    }

    @Test fun sharedEdgeCompletesBothBoxesAndGrantsOneExtraTurn() {
        var match = DotsMatch.new(2)
        val board = match.board
        val shared = board.vertical(0, 1)
        val perimeter = (board.sides[0].toSet() + board.sides[1].toSet()) - shared
        perimeter.forEach { match = match.play(it) }
        val active = match.turn
        val bot = DotsBot.choose(match, DotsLevel.HARD)
        assertEquals(shared, bot)
        match = match.play(shared)
        assertEquals(active, match.turn)
        assertEquals(active, match.ownerOfBox(0))
        assertEquals(active, match.ownerOfBox(1))
        assertEquals(2, match.firstScore + match.secondScore)
    }

    @Test fun rejectsDuplicateOutOfTurnOldRevisionAndNoncanonicalLog() {
        val empty = DotsMatch.new(2)
        val one = empty.play(0)
        assertThrows(IllegalArgumentException::class.java) { one.play(0) }
        assertThrows(IllegalArgumentException::class.java) { one.play(1, 1, 1) }
        assertThrows(IllegalArgumentException::class.java) { one.play(2, 0, 1) }
        assertThrows(IllegalArgumentException::class.java) { DotsMatch.decode("dots-v1:2:00") }
        assertThrows(IllegalArgumentException::class.java) { DotsMatch.decode("dots-v1:2:0,0") }
        assertThrows(IllegalArgumentException::class.java) { DotsMatch.decode("dots-v1:2:c") }
        assertEquals(one.encode(), DotsMatch.decode(one.encode()).encode())
    }

    @Test fun botAndHumanReachAnEndAndEachSquareHasExactlyOneOwner() {
        var match = DotsMatch.new(3)
        val random = Random(82)
        while (match.result == null) {
            val edge = if (match.turn == 1) match.legalMoves().random(random) else DotsBot.choose(match, DotsLevel.STANDARD)
            match = match.play(edge)
        }
        assertEquals(24, match.revision)
        assertEquals(9, match.firstScore + match.secondScore)
        assertEquals(match.firstScore, (0 until 9).count { match.ownerOfBox(it) == 1 })
        assertEquals(match.secondScore, (0 until 9).count { match.ownerOfBox(it) == 2 })
        val expected = if (match.firstScore > match.secondScore) 1 else 2
        assertEquals(expected, match.result)
        println("Dots and boxes: ${match.revision} edges, first=${match.firstScore}, second=${match.secondScore}")
    }

    @Test fun seriesCanResumeAndDeclareAResult() {
        var series = DotsSeries.new(2, 3)
        val random = Random(19)
        while (!series.complete) {
            if (series.match.result == null) series = series.play(series.match.legalMoves().random(random))
            else series = series.advance()
            assertEquals(series.encode(), DotsSeries.decode(series.encode()).encode())
        }
        assertTrue(series.rounds.size in 2..3)
        assertNotNull(series.result)
        assertThrows(IllegalStateException::class.java) { series.advance() }
    }

    @Test fun guestOnlyAcceptsItsRequestedEdgeAndRequiresOneRevision() {
        val guest = DotsLan.Guest(2)
        val match = DotsMatch.new(2).play(0)
        guest.receive(DotsLan.board(match))
        val request = guest.propose(1)
        assertThrows(IllegalArgumentException::class.java) { guest.receive(DotsLan.board(match.play(2))) }
        assertThrows(IllegalArgumentException::class.java) { guest.receive(DotsLan.board(match.play(1).play(2))) }
        guest.receive(DotsLan.board(DotsLan.applyGuest(match, request)))
        assertNull(guest.pending)
        assertEquals(2, guest.match?.revision)
    }

    @Test(timeout = 15_000) fun realLanResumesTurnStateAndFinishesWithIdenticalScores() {
        val random = Random(31)
        var table = DotsMatch.new(3)
        repeat(8) { table = table.play(table.legalMoves().random(random)) }
        table = DotsMatch.decode(table.encode())
        val guest = DotsLan.Guest(3)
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
                    val host = Transport(handshake.get(5, TimeUnit.SECONDS), hostSocket, true)
                    val client = Transport(guestPipe, clientSocket, false)
                    host.send(DotsLan.board(table))
                    guest.receive(client.next())
                    assertEquals(8, guest.match?.revision)
                    var continuousGuestTurn = false
                    while (table.result == null) {
                        val edge = table.legalMoves().random(random)
                        val previousTurn = table.turn
                        if (previousTurn == 2) {
                            client.send(guest.propose(edge))
                            table = DotsLan.applyGuest(table, host.next())
                        } else table = table.play(edge)
                        if (previousTurn == 2 && table.turn == 2 && table.result == null) continuousGuestTurn = true
                        host.send(DotsLan.board(table))
                        guest.receive(client.next())
                    }
                    assertTrue(continuousGuestTurn)
                    assertEquals(24, table.revision)
                    assertEquals(table.encode(), guest.match?.encode())
                    assertEquals(table.result, guest.match?.result)
                    assertEquals(table.firstScore, guest.match?.firstScore)
                    assertEquals(table.secondScore, guest.match?.secondScore)
                }
            }
        }
    }

    private class Transport(pipe: LanPipe, socket: Socket, owner: Boolean) {
        private val outgoing = ArrayBlockingQueue<String>(4)
        private val incoming = ArrayBlockingQueue<String>(4)

        init {
            val wire = ConnectWire(pipe, owner, "8B-NpJ_HKaTgN757JxjjiQ") { socket.close() }
            thread(isDaemon = true) { runCatching { wire.run(outgoing) { incoming.add(it) } } }
        }

        fun send(data: String) { outgoing.add(data) }
        fun next(): String = checkNotNull(incoming.poll(5, TimeUnit.SECONDS)) { "Missing dots frame" }
    }
}
