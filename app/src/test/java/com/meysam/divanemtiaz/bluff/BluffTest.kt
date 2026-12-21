package com.meysam.divanemtiaz.bluff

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

class BluffTest {
    private fun start(players: Int = 2) = BluffGame.new(players, (0..51).toList())
    private fun advance(game: BluffGame) = game.play(game.revision, BluffAction.Elapse, 0)
    private fun checkDeck(game: BluffGame) {
        assertEquals(52, game.inventory.size)
        assertEquals((0..51).toSet(), game.inventory.toSet())
    }

    @Test fun trueAndFalseObjectionsRevealOnlyTheClaimedCards() {
        var game = start().play(0, BluffAction.Place(0, listOf(12)))
        assertNull(game.public().reveal)
        game = game.play(1, BluffAction.Object(1), 2000)
        assertEquals(BluffReveal(1, 1, listOf(12)), game.public().reveal)
        assertEquals(listOf(25, 27), game.public().counts)
        game = advance(game)
        assertNull(game.public().reveal)
        game = game.play(game.revision, BluffAction.Place(1, listOf(1)))
        game = advance(game)
        game = game.play(game.revision, BluffAction.Place(0, listOf(0, 2)))
        assertEquals(3, game.public().pileSize)
        game = game.play(game.revision, BluffAction.Object(1), 1)
        assertEquals(BluffReveal(1, 0, listOf(0, 2)), game.public().reveal)
        assertTrue(1 in game.view(0).hand)
        assertFalse(1 in game.public().reveal!!.cards)
        checkDeck(game)
    }

    @Test fun lastCardsDoNotWinUntilTheClockClosesAndAValidChallengeCanPreventWinning() {
        var before = start()
        repeat(12) {
            val seat = before.turn
            before = advance(before.play(before.revision, BluffAction.Place(seat, before.view(seat).hand.take(4))))
        }
        val claim = before.play(before.revision, BluffAction.Place(0, before.view(0).hand))
        assertEquals(BluffPhase.OBJECT, claim.phase)
        assertTrue(claim.winners.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { claim.play(claim.revision, BluffAction.Elapse, 1) }
        assertThrows(IllegalArgumentException::class.java) { claim.play(claim.revision, BluffAction.Object(1), 0) }
        assertEquals(listOf(0), advance(claim).winners)
        val caught = claim.play(claim.revision, BluffAction.Object(1), 250)
        assertTrue(advance(caught).winners.isEmpty())
        assertEquals(50, caught.view(0).hand.size)
        checkDeck(caught)
    }

    @Test fun saveDuringChallengeRedactsPileAndRetriesAreIdempotent() {
        val first = BluffMatch.new(List(3) { false }, Skill.NORMAL).copy(game = start(3))
        val mine = first.game.view(0).hand.take(3)
        val command = BluffWire.command(0, BluffAction.Place(0, mine))
        assertThrows(IllegalArgumentException::class.java) { BluffWire.apply(first, 1, command, 0) }
        val current = BluffWire.apply(first, 0, command, 0).copy(remaining = 1750)
        assertSame(current, BluffWire.apply(current, 0, command, 1750))
        val saved = BluffMatch.decode(current.encode())
        assertEquals(1750L, saved.remaining)
        val view = BluffWire.read(BluffWire.state(saved.game.view(1), saved.remaining), 1)
        assertEquals(saved.game.view(1), view.view)
        assertTrue(mine.none { it in view.view.hand })
        assertNull(view.view.table.reveal)
        assertEquals(1750L, view.remaining)
        assertThrows(IllegalArgumentException::class.java) { BluffWire.read(BluffWire.state(view.view, 1750), 2) }
        val challenge = BluffWire.command(saved.game.revision, BluffAction.Object(1))
        val caught = BluffWire.apply(saved, 1, challenge, saved.remaining)
        assertSame(caught, BluffWire.apply(caught, 1, challenge, caught.remaining))
        assertEquals(mine, caught.game.public().reveal?.cards)
        assertEquals(caught.game.view(1), BluffWire.read(BluffWire.state(caught.game.view(1), caught.remaining), 1).view)
        assertEquals(advance(caught.game).encode(), advance(BluffMatch.decode(caught.encode()).game).encode())
    }

    @Test fun completeBotGameResumesFromAnObjectionAndProducesOneResult() {
        var table = BluffMatch.new(List(4) { true }, Skill.STRONG, Random(331))
        val random = Random(331)
        var restored: BluffMatch? = null
        while (!table.complete) {
            val current = table.game.public()
            if (current.phase == BluffPhase.OBJECT && restored == null) restored = BluffMatch.decode(table.copy(remaining = 1250).encode())
            val action = when (current.phase) {
                BluffPhase.PLACE -> bluffPlace(table.game.view(current.turn), table.skill, random)
                BluffPhase.OBJECT -> {
                    val seat = table.bots.indices.firstOrNull { it != current.turn && bluffObject(current, it, table.skill, random) }
                    if (seat != null) BluffAction.Object(seat) else BluffAction.Elapse
                }
                else -> BluffAction.Elapse
            }
            val left = if (action == BluffAction.Elapse) 0 else table.remaining
            table = table.apply(table.game.revision, action, left)
            restored = restored?.let { it.apply(it.game.revision, action, if (action == BluffAction.Elapse) 0 else it.remaining) }
            if (restored != null) assertEquals(table.encode(), restored.encode())
            checkDeck(table.game)
        }
        val result = checkNotNull(table.result())
        assertEquals(result, BluffResult.decode(result.encode()))
        assertEquals(result, restored?.result())
        val history = emptyList<BluffResult>().addOnce(result)
        assertSame(history, history.addOnce(result))
        println("Bluff: ${result.turns} placements, remaining ${result.counts}, winners ${result.winners}")
    }

    @Test(timeout = 15_000) fun localSocketCompletesWithoutSharingThePile() {
        var match = BluffMatch.new(listOf(false, false), Skill.NORMAL).copy(game = start())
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
                        owner.send(BluffWire.state(match.game.view(1), match.remaining))
                        val state = BluffWire.read(guest.next(), 1)
                        assertEquals(match.game.view(1), state.view)
                        assertNull(state.view.table.reveal)
                        if (match.complete) break
                        match = when {
                            match.game.phase == BluffPhase.OBJECT -> match.apply(state.view.revision, BluffAction.Elapse, 0)
                            state.view.table.turn == 1 -> {
                                guest.send(BluffWire.command(state.view.revision, BluffAction.Place(1, state.view.hand.take(4))))
                                BluffWire.apply(match, 1, owner.next(), 0)
                            }
                            else -> match.apply(state.view.revision, BluffAction.Place(0, match.game.view(0).hand.take(4)))
                        }
                    }
                    assertEquals(listOf(0), match.game.winners)
                    println("Bluff loopback: ${match.game.plays} placements, no private pile transmitted")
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
