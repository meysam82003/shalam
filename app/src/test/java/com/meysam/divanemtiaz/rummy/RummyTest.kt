package com.meysam.divanemtiaz.rummy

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

class RummyTest {
    @Test fun aceLowSetsAndDiscardRestrictions() {
        assertTrue(RummyRules.valid(listOf(12, 0, 1)))
        assertTrue(RummyRules.valid(listOf(0, 13, 26, 39)))
        assertFalse(RummyRules.valid(listOf(10, 11, 12)))
        assertFalse(RummyRules.valid(listOf(0, 0, 13)))
        assertEquals(1, RummyRules.value(12))
        assertEquals(10, RummyRules.value(11))
        val match = RummyMatch.new(3, 1, Random(5))
        val top = checkNotNull(match.view(0).top)
        assertThrows(IllegalArgumentException::class.java) { match.play(0, RummyMove.Draw(1, true)) }
        val next = match.play(0, RummyMove.Draw(0, true))
        assertThrows(IllegalArgumentException::class.java) { next.play(next.revision, RummyMove.Discard(0, top)) }
        assertThrows(IllegalArgumentException::class.java) { next.play(next.revision, RummyMove.Meld(0, listOf(0, 1, 13))) }
    }

    @Test fun meldThenLayOffAndRecycleRetainsAll52Cards() {
        val prefix = listOf(0, 3, 12, 5, 1, 7, 2, 9)
        val deck = prefix + (0..51).filter { it !in prefix }
        var hand = RummyHand.new(0, 2, deck)
        hand = hand.play(RummyMove.Draw(0, false))
        hand = hand.play(RummyMove.Meld(0, listOf(0, 1, 12)))
        hand = hand.play(RummyMove.Add(0, 0, 2))
        assertEquals(listOf(0, 1, 2, 12), hand.view(0, listOf(0, 0), 1).melds.single().cards)
        val totals = listOf(0, 0)
        var recycled = false
        while (hand.result == null) {
            val view = hand.view(hand.turn, totals, 1)
            hand = if (view.phase == RummyPhase.DRAW) {
                val next = hand.play(RummyMove.Draw(hand.turn, false))
                if (view.stockCount == 0) {
                    recycled = true
                    assertEquals(view.top, next.view(hand.turn, totals, 1).top)
                }
                next
            } else hand.play(RummyMove.Discard(hand.turn, view.hand.first()))
            assertEquals(52, hand.cardCount())
            assertEquals((0..51).toSet(), hand.allCards())
        }
        assertTrue(recycled)
        assertEquals(RummyEnd.TURN_LIMIT, hand.result?.reason)
    }

    @Test fun fullHandsRestoreAndThreeHandMatchRecordsExactlyOnce() {
        for (players in 2..4) {
            var match = RummyMatch.new(players, 3, Random(101 + players))
            var checkpoint: RummyMatch? = null
            val played = mutableListOf<Int>()
            while (!match.complete) {
                val state = match
                if (state.hand.result != null) {
                    played += state.hand.turns
                    match = state.advance(Random(200 + state.hand.number))
                    continue
                }
                if (state.hand.revision == 5) checkpoint = RummyMatch.decode(state.encode())
                val move = RummyBot.choose(state.view(state.hand.turn), Skill.STRONG)
                match = state.play(state.revision, move)
                checkpoint?.takeIf { it.revision == state.revision }?.let {
                    val restored = it.play(it.revision, RummyBot.choose(it.view(it.hand.turn), Skill.STRONG))
                    assertEquals(match.encode(), restored.encode())
                    checkpoint = restored
                }
                assertEquals(52, match.hand.cardCount())
                assertEquals(52, match.hand.allCards().size)
            }
            played += match.hand.turns
            assertEquals(match.totals, RummyMatch.decode(match.encode()).totals)
            val table = RummyTable.new(List(players) { true }, Skill.STRONG, 3).copy(match = match)
            val result = checkNotNull(table.result())
            assertEquals(result, RummyTable.decode(table.encode()).result())
            assertEquals(result, RummyResult.decode(result.encode()))
            val records = emptyList<RummyResult>().recordRummyOnce(result)
            assertSame(records, records.recordRummyOnce(result))
            assertThrows(IllegalArgumentException::class.java) { match.play(match.revision, RummyMove.Draw(match.hand.turn, false)) }
            println("Rummy $players players: turns $played, totals ${match.totals}")
        }
    }

    @Test fun projectionAndReplayUseOnlyTheInvitedSeat() {
        val match = RummyMatch.new(4, 1, Random(2))
        val raw = RummyWire.state(match.view(1))
        val guest = RummyWire.readState(raw, 1)
        assertEquals(7, guest.hand.size)
        assertEquals(match.view(1), guest)
        assertTrue((guest.hand + guest.melds.flatMap { it.cards }).none { it in match.view(2).hand })
        assertThrows(IllegalArgumentException::class.java) { RummyWire.readState(raw, 2) }
        val request = RummyWire.move(0, RummyMove.Draw(0, false))
        assertThrows(IllegalArgumentException::class.java) { RummyWire.apply(match, 1, request) }
        val next = RummyWire.apply(match, 0, request)
        assertSame(next, RummyWire.apply(next, 0, request))
        assertEquals(guest.hand, RummyWire.readState(RummyWire.state(next.view(1)), 1).hand)
    }

    @Test(timeout = 15_000) fun loopbackCompletesOneHand() {
        var match = RummyMatch.new(2, 1, Random(819))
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
                    do {
                        owner.send(RummyWire.state(match.view(1)))
                        val state = RummyWire.readState(guest.next(), 1)
                        assertEquals(match.view(1), state)
                        if (state.complete) break
                        match = if (state.active) {
                            guest.send(RummyWire.move(state.revision, RummyBot.choose(state, Skill.NORMAL)))
                            RummyWire.apply(match, 1, owner.next())
                        } else match.play(match.revision, RummyBot.choose(match.view(0), Skill.NORMAL))
                    } while (true)
                    assertTrue(match.complete)
                    println("Rummy loopback: ${match.hand.turns} turns, totals ${match.totals}")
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
