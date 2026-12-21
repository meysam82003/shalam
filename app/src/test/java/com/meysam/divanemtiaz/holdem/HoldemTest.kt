package com.meysam.divanemtiaz.holdem

import com.meysam.divanemtiaz.ConnectWire
import com.meysam.divanemtiaz.LanPipe
import com.meysam.divanemtiaz.Skill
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

class HoldemTest {
    private fun boardDeck(players: Int): List<Int> {
        val board = listOf(8, 9, 10, 11, 12)
        val slots = listOf(1, 2, 3, 5, 7).map { players * 2 + it }.zip(board).toMap()
        val remaining = (0..51).filter { it !in board }.iterator()
        return (0..51).map { slots[it] ?: remaining.next() }
    }

    private fun passive(view: PokerView) = if (view.due == 0) PokerAction.CHECK else PokerAction.CALL

    @Test fun bestFiveWheelFullHouseAndKickOrder() {
        val wheel = PokerRank.best(listOf(12, 13, 27, 41, 3, 22, 36))
        val sixHigh = PokerRank.best(listOf(4, 13, 27, 41, 3))
        assertEquals(PokerCategory.STRAIGHT, wheel.category)
        assertTrue(sixHigh > wheel)
        val doubleTrips = PokerRank.best(listOf(12, 25, 38, 11, 24, 37, 2))
        assertEquals(PokerCategory.FULL_HOUSE, doubleTrips.category)
        assertTrue(doubleTrips > PokerRank.best(listOf(11, 24, 37, 12, 25)))
        val board = listOf(11, 24, 0, 29, 43)
        val ace = PokerRank.best(board + listOf(12, 22))
        val queen = PokerRank.best(board + listOf(10, 21))
        assertEquals(PokerCategory.PAIR, ace.category)
        assertTrue(ace > queen)
        assertEquals(PokerCategory.STRAIGHT_FLUSH, PokerRank.best(listOf(8, 9, 10, 11, 12, 17, 29)).category)
    }

    @Test fun headsUpOrderAndLastOpponentsFold() {
        val hand = PokerHand.new(2, 0, boardDeck(2))
        val start = hand.view(0, 0, 1, listOf(0, 0))
        assertEquals(0, start.actor)
        assertEquals(1, start.due)
        assertThrows(IllegalArgumentException::class.java) { hand.play(0, PokerAction.CHECK) }
        assertThrows(IllegalArgumentException::class.java) { hand.play(1, PokerAction.RAISE) }
        val call = hand.play(0, PokerAction.CALL)
        assertEquals(1, call.actor)
        val flop = call.play(1, PokerAction.CHECK)
        assertEquals(PokerStreet.FLOP, flop.street)
        assertEquals(1, flop.actor)
        val end = flop.play(1, PokerAction.FOLD)
        assertNull(end.actor)
        assertEquals(listOf(0), end.payout?.winners)
        assertEquals(listOf(4, 0), end.payout?.paid)
        assertTrue(end.view(0, 0, 1, end.net()).reveals.isEmpty())
    }

    @Test fun identicalBestFiveSplitOddPointByButtonAndHideFoldedSeat() {
        var hand = PokerHand.new(3, 0, boardDeck(3))
        hand = hand.play(0, PokerAction.RAISE).play(1, PokerAction.FOLD).play(2, PokerAction.CALL)
        while (hand.actor != null) {
            val seat = checkNotNull(hand.actor)
            hand = hand.play(seat, passive(hand.view(seat, 0, 1, listOf(0, 0, 0))))
        }
        val view = hand.view(1, 0, 1, hand.net())
        assertEquals(listOf(2, 0), view.payout?.winners)
        assertEquals(listOf(4, 0, 5), view.payout?.paid)
        assertEquals(setOf(0, 2), view.reveals.keys)
        assertEquals(listOf(0, -1, 1), hand.net())
        assertEquals(view, HoldemWire.read(HoldemWire.state(view), 1))
    }

    @Test fun cappedIncreasesPreventAllInEvenAtSixSeats() {
        var hand = PokerHand.new(6, 0, boardDeck(6))
        val max = List(6) { 0 }
        while (hand.actor != null) {
            val at = checkNotNull(hand.actor)
            val view = hand.view(at, 0, 1, max)
            val move = if (PokerAction.RAISE in view.legal()) PokerAction.RAISE else passive(view)
            hand = hand.play(at, move)
            assertEquals(52, hand.inventory().size)
            assertEquals((0..51).toSet(), hand.inventory().toSet())
        }
        val end = hand.view(0, 0, 1, hand.net())
        assertEquals(List(6) { 48 }, end.contributions)
        assertEquals(List(6) { 48 }, end.payout?.paid)
        assertEquals(end, HoldemWire.read(HoldemWire.state(end), 0))
    }

    @Test fun savedSeriesAndReconnectRetainOnlyAuthorizedCards() {
        val random = Random(765)
        var match = PokerMatch.new(List(3) { true }, Skill.NORMAL, 3, Random(45))
        var restored = PokerMatch.decode(match.encode())
        var actions = 0
        while (!match.complete) {
            val seat = match.hand.actor
            if (seat == null) {
                val seed = 120 + match.past.size
                match = match.next(Random(seed))
                restored = restored.next(Random(seed))
            } else {
                val view = match.view(seat)
                val raw = HoldemWire.state(view)
                assertEquals(view, HoldemWire.read(raw, seat))
                assertTrue(view.reveals.isEmpty())
                assertThrows(IllegalArgumentException::class.java) { HoldemWire.read(raw, (seat + 1) % 3) }
                val move = pokerBot(view, Skill.STRONG, random)
                val command = HoldemWire.command(view.revision, move)
                val next = HoldemWire.apply(match, seat, command)
                assertSame(next, HoldemWire.apply(next, seat, command))
                restored = restored.play(restored.revision, seat, move)
                match = next
                if (++actions == 5) restored = PokerMatch.decode(restored.encode())
            }
            assertEquals(match.encode(), restored.encode())
        }
        val result = checkNotNull(restored.result())
        assertEquals(result, PokerResult.decode(result.encode()))
        assertEquals(result, match.result())
        val history = emptyList<PokerResult>().addPokerOnce(result)
        assertSame(history, history.addPokerOnce(result))
        println("Hold'em: three hands, $actions moves, net points ${result.points}")
    }

    @Test(timeout = 15_000) fun localSocketRunsFromBlindsToShowdown() {
        var match = PokerMatch.new(listOf(false, false), Skill.NORMAL, 1).copy(hand = PokerHand.new(2, 0, boardDeck(2)))
        val ip = InetAddress.getLoopbackAddress()
        val key = ByteArray(32) { it.toByte() }
        ServerSocket(0, 1, ip).use { server ->
            Socket(ip, server.localPort).use { client ->
                server.accept().use { host ->
                    for (socket in listOf(host, client)) { socket.soTimeout = 5_000; socket.tcpNoDelay = true }
                    val future = FutureTask { LanPipe(host, key, true) }
                    thread(isDaemon = true) { future.run() }
                    val guest = Endpoint(LanPipe(client, key, false), client, false)
                    val owner = Endpoint(future.get(5, TimeUnit.SECONDS), host, true)
                    while (true) {
                        owner.send(HoldemWire.state(match.view(1)))
                        val state = HoldemWire.read(guest.next(), 1)
                        assertEquals(match.view(1), state)
                        if (state.complete) break
                        match = if (state.active) {
                            guest.send(HoldemWire.command(state.revision, passive(state)))
                            HoldemWire.apply(match, 1, owner.next())
                        } else match.play(match.revision, 0, passive(match.view(0)))
                    }
                    assertEquals(listOf(0, 0), match.result()?.points)
                    println("Hold'em loopback: ${match.hand.moves.size} moves, split pot at showdown")
                }
            }
        }
    }

    private class Endpoint(pipe: LanPipe, socket: Socket, owner: Boolean) {
        private val outgoing = ArrayBlockingQueue<String>(4)
        private val incoming = ArrayBlockingQueue<String>(4)
        init {
            val wire = ConnectWire(pipe, owner, "8B-NpJ_HKaTgN757JxjjiQ") { socket.close() }
            thread(isDaemon = true) { runCatching { wire.run(outgoing) { incoming.add(it) } } }
        }
        fun send(data: String) { outgoing.add(data) }
        fun next(): String = checkNotNull(incoming.poll(5, TimeUnit.SECONDS))
    }
}
