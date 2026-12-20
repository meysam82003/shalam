package com.meysam.divanemtiaz.blackjack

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

class BlackjackTest {
    private fun deal(vararg first: Int): List<Int> = first.toList() + (0..51).filter { it !in first }

    @Test fun flexibleAcesAndDealerStandsOnSoft17() {
        assertEquals(TwentyOneValue(12, true, false), TwentyOneValue.of(listOf(12, 25)))
        assertEquals(TwentyOneValue(12, false, false), TwentyOneValue.of(listOf(12, 25, 9)))
        val hand = TwentyOneHand.new(1, deal(6, 12, 7, 4))
        val next = hand.play(0, TwentyOneMove.STAND)
        val view = next.view(0, 0, 1, listOf(TwentyOneStats(0, 0, 1)))
        assertEquals(listOf(12, 4), view.dealer)
        assertEquals(TwentyOneValue(17, true, false), TwentyOneValue.of(view.dealer))
        assertEquals(listOf(TwentyOneResult.PUSH), next.outcomes)
    }

    @Test fun naturalWinsAgainstNonNaturalAndPushesAgainstNatural() {
        val natural = TwentyOneHand.new(1, deal(12, 4, 8, 5, 6))
        assertNull(natural.turn)
        assertEquals(TwentyOneResult.WIN, natural.outcomes.single())
        assertEquals(21, TwentyOneValue.of(natural.view(0, 0, 1, listOf(TwentyOneStats(1))).dealer).total)
        val twice = TwentyOneHand.new(1, deal(12, 25, 8, 9))
        assertEquals(TwentyOneResult.PUSH, twice.outcomes.single())
        val house = TwentyOneHand.new(1, deal(3, 25, 4, 9))
        assertEquals(TwentyOneResult.LOSS, house.outcomes.single())
    }

    @Test fun bustIsFinalAndOutOfTurnRejected() {
        val hand = TwentyOneHand.new(1, deal(8, 3, 9, 5, 6))
        assertThrows(IllegalArgumentException::class.java) { hand.play(1, TwentyOneMove.HIT) }
        val next = hand.play(0, TwentyOneMove.HIT)
        assertEquals(TwentyOneResult.LOSS, next.outcomes.single())
        assertTrue(TwentyOneValue.of(next.view(0, 0, 1, listOf(TwentyOneStats(0, 1))).hand).bust)
        assertEquals((0..51).toSet(), next.inventory().toSet())
        assertEquals(52, next.inventory().size)
        assertThrows(IllegalArgumentException::class.java) { next.play(0, TwentyOneMove.STAND) }
    }

    @Test fun fiveRoundMatchRestoresAndRecordsOnce() {
        var table = BlackjackTable.new(List(3) { true }, Skill.STRONG, 5, Random(502))
        var restored = BlackjackTable.decode(table.encode())
        var moves = 0
        while (!table.complete) {
            val seat = table.hand.turn
            if (seat == null) {
                val seed = 120 + table.past.size
                table = table.next(Random(seed))
                restored = restored.next(Random(seed))
            } else {
                val move = blackjackBot(table.view(seat), Skill.STRONG)
                table = table.play(table.revision, seat, move)
                restored = restored.play(restored.revision, seat, move)
                if (++moves == 4) restored = BlackjackTable.decode(restored.encode())
            }
            assertEquals(table.encode(), restored.encode())
            assertEquals(52, table.hand.inventory().distinct().size)
        }
        val event = checkNotNull(table.result())
        assertEquals(event, BlackjackResult.decode(event.encode()))
        assertEquals(event, BlackjackTable.decode(restored.encode()).result())
        val history = emptyList<BlackjackResult>().addOnce(event)
        assertSame(history, history.addOnce(event))
        println("Blackjack: five rounds, $moves moves, W/L/P ${event.stats.map(TwentyOneStats::encode)}")
    }

    @Test fun projectionHidesTheDeckOtherPlayersAndDealerHoleCard() {
        val hand = TwentyOneHand.new(3, deal(1, 2, 3, 4, 5, 6, 7, 8))
        val table = BlackjackTable.new(List(3) { false }, Skill.NORMAL, 1).copy(hand = hand)
        val view = BlackjackWire.read(BlackjackWire.state(table.view(1)), 1)
        assertEquals(listOf(2, 6), view.hand)
        assertEquals(listOf(4), view.dealer)
        assertTrue(view.shown.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { BlackjackWire.read(BlackjackWire.state(view), 2) }
        val request = BlackjackWire.move(0, TwentyOneMove.HIT)
        assertThrows(IllegalArgumentException::class.java) { BlackjackWire.apply(table, 1, request) }
        val next = BlackjackWire.apply(table, 0, request)
        assertSame(next, BlackjackWire.apply(next, 0, request))
        assertEquals(view.hand, BlackjackWire.read(BlackjackWire.state(next.view(1)), 1).hand)
    }

    @Test(timeout = 15_000) fun localSocketSeatsCompleteOneHand() {
        var table = BlackjackTable.new(listOf(false, false), Skill.NORMAL, 1).copy(hand = TwentyOneHand.new(2, deal(1, 2, 3, 4, 5, 6)))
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
                        owner.send(BlackjackWire.state(table.view(1)))
                        val state = BlackjackWire.read(guest.next(), 1)
                        assertEquals(table.view(1), state)
                        if (state.complete) break
                        table = if (state.active) {
                            guest.send(BlackjackWire.move(state.revision, blackjackBot(state, Skill.NORMAL)))
                            BlackjackWire.apply(table, 1, owner.next())
                        } else table.play(table.revision, 0, blackjackBot(table.view(0), Skill.NORMAL))
                    }
                    assertTrue(table.complete)
                    println("Blackjack loopback: W/L/P ${table.stats.map(TwentyOneStats::encode)}")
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
