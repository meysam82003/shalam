package com.meysam.divanemtiaz.hearts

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

class HeartsTest {
    private fun next(match: HeartsMatch, random: Random): HeartMove {
        val seat = if (match.hand.phase == HeartsPhase.PASS) (0..3).first { it !in match.hand.passed() } else match.hand.turn
        return HeartsBot.choose(match.view(seat), Skill.STRONG, random)
    }

    @Test fun passesArePrivateAndSettledAtOnce() {
        val base = HeartsMatch.new(50, Random(5))
        val oldHands = (0..3).map { base.view(it).hand }
        var game = base
        val selected = oldHands.map { it.takeLast(3) }
        for (seat in 0..3) {
            game = HeartsWire.apply(game, seat, HeartsWire.move(0, HeartMove.Pass(seat, selected[seat])))
            if (seat < 3) assertEquals(oldHands, (0..3).map { game.view(it).hand })
        }
        for (seat in 0..3) {
            assertEquals((oldHands[seat] - selected[seat].toSet() + selected[(seat + 3) % 4]).sorted(), game.view(seat).hand)
        }
        assertEquals(HeartsPhase.PLAY, game.hand.phase)
        assertEquals(listOf(HeartsRules.TWO_CLUBS), game.view(game.hand.turn).legal)
        assertEquals(listOf(HeartsPass.LEFT, HeartsPass.RIGHT, HeartsPass.ACROSS, HeartsPass.HOLD, HeartsPass.LEFT), (0..4).map(HeartsRules::pass))
    }

    @Test fun followsLeadRestrictsFirstTrickAndOpensHeartsOnlyWhenBroken() {
        val kingOfClubs = 50
        val lead = listOf(HeartPlay(0, HeartsRules.TWO_CLUBS))
        val queen = HeartsRules.QUEEN_SPADES
        assertEquals(listOf(kingOfClubs), HeartsRules.legal(listOf(queen, 13, kingOfClubs), lead, true, false))
        assertEquals(listOf(26), HeartsRules.legal(listOf(queen, 13, 26), lead, true, false))
        assertEquals(listOf(queen, 13), HeartsRules.legal(listOf(queen, 13), lead, true, false))
        assertEquals(listOf(26), HeartsRules.legal(listOf(13, 26), emptyList(), false, false))
        assertEquals(listOf(13), HeartsRules.legal(listOf(13), emptyList(), false, false))
        assertEquals(listOf(13, 26), HeartsRules.legal(listOf(13, 26), emptyList(), false, true))
        assertEquals(2, HeartsRules.trickWinner(lead + listOf(HeartPlay(1, 25), HeartPlay(2, 45), HeartPlay(3, 10))).seat)
        assertEquals(listOf(26, 0, 26, 26), HeartsRules.handScores(listOf(0, 26, 0, 0)))
        assertEquals(listOf(13, 0, 7, 6), HeartsRules.handScores(listOf(13, 0, 7, 6)))
    }

    @Test fun completedSavedHandKeepsEveryPhysicalCardAndCountsPenalties() {
        var first = HeartsMatch.new(50, Random(481))
        var resumed: HeartsMatch? = null
        val random = Random(23)
        while (first.hand.phase != HeartsPhase.SCORE) {
            val move = next(first, random)
            first = first.play(first.revision, move)
            resumed = if (first.hand.revision == 27) HeartsMatch.decode(first.encode()) else resumed?.let { it.play(it.revision, move) }
            resumed?.let { assertEquals(first.encode(), it.encode()) }
            val public = first.hand.exposed.map { it.card }
            val privateCards = (0..3).flatMap { first.view(it).hand }
            assertEquals(52, public.size + privateCards.size)
            assertEquals((0..51).toSet(), (public + privateCards).toSet())
        }
        assertEquals(52, first.hand.exposed.size)
        assertTrue(first.totals.sum() in listOf(26, 78))
        assertEquals(first.totals, resumed?.totals)
        println("Hearts hand: 13 tricks, saved after operation 27, penalties ${first.totals}")
    }

    @Test fun fullMatchRanksLowerPenaltyFirstAndRejectsMovesAfterEnd() {
        val random = Random(19)
        var table = HeartsTable.new(List(4) { true }, Skill.STRONG, 50)
        table = table.copy(match = HeartsMatch.new(50, random), skill = Skill.STRONG)
        while (!table.match.complete) {
            val m = table.match
            val next = if (m.hand.phase == HeartsPhase.SCORE) m.advance(random) else m.play(m.revision, next(m, random))
            table = table.copy(match = next)
        }
        val result = checkNotNull(table.result())
        assertEquals(result, HeartsTable.decode(table.encode()).result())
        assertEquals(result, HeartsResult.decode(result.encode()))
        assertTrue(result.winners.all { result.points[it] == result.points.min() })
        assertThrows(IllegalArgumentException::class.java) { table.match.play(table.match.revision, HeartMove.Play(0, 39)) }
        println("Hearts match: ${result.hands} hands, penalties ${result.points}, winners ${result.winners}")
    }

    @Test fun sameResultEventIsRecordedOnlyOnceAndAllSeatCombinationsAreSupported() {
        val result = HeartsResult("b50ba8a4-cd56-423d-9406-a2dd56ad212d", 7, listOf(44, 59, 50, 29))
        val recorded = emptyList<HeartsResult>().recordHeartsOnce(result)
        assertSame(recorded, recorded.recordHeartsOnce(result))
        assertThrows(IllegalArgumentException::class.java) { recorded.recordHeartsOnce(result.copy(points = listOf(43, 59, 50, 29))) }
        for (mask in 0..15) {
            val bots = (0..3).map { (mask and (1 shl it)) != 0 }
            val table = HeartsTable.new(bots, Skill.NORMAL, 50)
            assertEquals(bots, HeartsTable.decode(table.encode()).bots)
        }
    }

    @Test fun peerPacketDoesNotContainOtherHandsOrPassSelections() {
        val game = HeartsMatch.new(50, Random(33))
        val firstGuest = game.view(1)
        val codec = HeartsWire.state(firstGuest)
        assertEquals(firstGuest, HeartsWire.readState(codec, 1))
        assertEquals(13, codec.removePrefix("state:hand:").split('|')[5].split(',').size)
        assertTrue(firstGuest.exposed.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { HeartsWire.readState(codec, 2) }
        val own = HeartMove.Pass(0, game.view(0).hand.take(3))
        assertThrows(IllegalArgumentException::class.java) { HeartsWire.apply(game, 1, HeartsWire.move(game.revision, own)) }
        val a = HeartsWire.apply(game, 0, HeartsWire.move(game.revision, own))
        assertSame(a, HeartsWire.apply(a, 0, HeartsWire.move(game.revision, own)))
        assertEquals(firstGuest.hand, HeartsWire.readState(HeartsWire.state(a.view(1)), 1).hand)
    }

    @Test(timeout = 15_000) fun realLoopbackCompletesAHandWithOnlyOneSeatsProjection() {
        var game = HeartsMatch.new(50, Random(71))
        val random = Random(8)
        val ip = InetAddress.getLoopbackAddress()
        val key = ByteArray(32) { it.toByte() }
        ServerSocket(0, 1, ip).use { server ->
            Socket(ip, server.localPort).use { client ->
                server.accept().use { host ->
                    for (socket in listOf(host, client)) { socket.soTimeout = 5_000; socket.tcpNoDelay = true }
                    val ready = FutureTask { LanPipe(host, key, true) }
                    thread(isDaemon = true) { ready.run() }
                    val clientPipe = LanPipe(client, key, false)
                    val a = Endpoint(ready.get(5, TimeUnit.SECONDS), host, true)
                    val b = Endpoint(clientPipe, client, false)
                    a.send(HeartsWire.state(game.view(1)))
                    var remote = HeartsWire.readState(b.next(), 1)
                    while (game.hand.phase != HeartsPhase.SCORE) {
                        val move = next(game, random)
                        game = if (move.seat == 1) {
                            val request = HeartsBot.choose(remote, Skill.NORMAL, random)
                            b.send(HeartsWire.move(remote.revision, request))
                            HeartsWire.apply(game, 1, a.next())
                        } else game.play(game.revision, move)
                        a.send(HeartsWire.state(game.view(1)))
                        remote = HeartsWire.readState(b.next(), 1)
                        assertEquals(game.view(1), remote)
                    }
                    assertEquals(52, remote.exposed.size)
                    assertEquals(game.totals, remote.totals)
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
