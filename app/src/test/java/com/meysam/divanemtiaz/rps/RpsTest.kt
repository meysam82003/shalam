package com.meysam.divanemtiaz.rps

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

class RpsTest {
    private val room = "b50ba8a4-cd56-423d-9406-a2dd56ad212d"
    private val rock = RpsGesture.ROCK
    private val paper = RpsGesture.PAPER
    private val scissors = RpsGesture.SCISSORS

    @Test fun allNineOutcomesAreCorrect() {
        assertEquals(1, RpsRound(rock, scissors).winner)
        assertEquals(1, RpsRound(scissors, paper).winner)
        assertEquals(1, RpsRound(paper, rock).winner)
        assertEquals(2, RpsRound(scissors, rock).winner)
        assertEquals(2, RpsRound(paper, scissors).winner)
        assertEquals(2, RpsRound(rock, paper).winner)
        for (gesture in RpsGesture.values()) assertEquals(0, RpsRound(gesture, gesture).winner)
    }

    @Test fun quickRoundAndBestOfRoundsFinishAndResume() {
        assertEquals(2, RpsMatch.new(1).play(RpsRound(rock, paper)).result)
        val first = RpsMatch.new(3).play(RpsRound(rock, scissors))
        val saved = RpsMatch.decode(first.encode())
        assertEquals(1, saved.play(RpsRound(rock, scissors)).result)
        val three = saved.play(RpsRound(rock, paper)).play(RpsRound(rock, rock))
        assertEquals(0, three.result)
        assertEquals(1, three.ties)
        assertThrows(IllegalArgumentException::class.java) { three.play(RpsRound(paper, rock)) }
        val bot = rpsBot(Random(11))
        val results = RpsGesture.values().map { RpsRound(it, bot) }
        assertTrue(results.all { it.second == bot })
    }

    @Test fun choiceCannotBeRevealedBeforeBothLockAndOnlyMatchingRevealScores() {
        val first = RpsPeer.new(room, 1, 3).pick(RpsChoice.new(rock))
        val second = RpsPeer.new(room, 2, 3).pick(RpsChoice.new(scissors))
        assertThrows(IllegalArgumentException::class.java) { first.revealed() }
        assertThrows(IllegalArgumentException::class.java) { first.acceptReveal(0, second.own!!) }
        assertEquals(64, first.commitment().length)
        val lockedFirst = first.acceptLock(0, second.commitment())
        val lockedSecond = second.acceptLock(0, first.commitment())
        assertThrows(IllegalArgumentException::class.java) { lockedFirst.acceptLock(0, first.commitment()) }
        assertThrows(IllegalArgumentException::class.java) { lockedFirst.acceptReveal(0, RpsChoice.new(paper)) }
        assertThrows(IllegalArgumentException::class.java) { lockedFirst.acceptReveal(1, lockedSecond.revealed()) }
        val done = lockedFirst.acceptReveal(0, lockedSecond.revealed())
        assertEquals(1, done.match.firstScore)
        assertEquals(1, done.revision)
        assertSame(done, done.acceptReveal(0, lockedSecond.revealed()))
    }

    @Test fun storageAndPublicLogRecoverAnInterruptedReveal() {
        val first = RpsPeer.new(room, 1, 3).pick(RpsChoice.new(paper))
        val second = RpsPeer.new(room, 2, 3).pick(RpsChoice.new(rock))
        val lockedFirst = first.acceptLock(0, second.commitment())
        val lockedSecond = second.acceptLock(0, first.commitment())
        val current = lockedFirst.acceptReveal(0, lockedSecond.revealed())
        val restored = RpsPeer.decode(lockedSecond.encode()).sync(RpsPeer.publicLog(current.publicLog()))
        assertEquals(current.publicLog(), restored.publicLog())
        assertEquals(1, restored.match.firstScore)
        assertFalse(lockedSecond.publicLog().contains(lockedSecond.own!!.nonce))
    }

    @Test(timeout = 12_000) fun realLanCompletesThreeRoundsAndBothPeersSeeTheSameResult() {
        var first = RpsPeer.new(room, 1, 3)
        var second = RpsPeer.new(room, 2, 3)
        val ip = InetAddress.getLoopbackAddress()
        val code = ByteArray(32) { it.toByte() }
        ServerSocket(0, 1, ip).use { server ->
            Socket(ip, server.localPort).use { guest ->
                server.accept().use { host ->
                    for (socket in listOf(host, guest)) {
                        socket.soTimeout = 5_000
                        socket.tcpNoDelay = true
                    }
                    val handshake = FutureTask { LanPipe(host, code, true) }
                    thread(isDaemon = true) { handshake.run() }
                    val guestPipe = LanPipe(guest, code, false)
                    val left = Transport(handshake.get(5, TimeUnit.SECONDS), host, true)
                    val right = Transport(guestPipe, guest, false)
                    val rounds = listOf(rock to scissors, rock to paper, paper to rock)
                    for ((revision, pair) in rounds.withIndex()) {
                        first = first.pick(RpsChoice.new(pair.first))
                        second = second.pick(RpsChoice.new(pair.second))
                        assertFalse(first.readyToReveal)
                        assertFalse(second.readyToReveal)
                        left.send("lock:$revision:${first.commitment()}")
                        right.send("lock:$revision:${second.commitment()}")
                        val theirLock = left.next().split(':')
                        val myLock = right.next().split(':')
                        assertEquals("lock", theirLock.first())
                        assertEquals("lock", myLock.first())
                        first = first.acceptLock(theirLock[1].toInt(), theirLock[2])
                        second = second.acceptLock(myLock[1].toInt(), myLock[2])
                        left.send("reveal:$revision:${first.revealed().encode()}")
                        right.send("reveal:$revision:${second.revealed().encode()}")
                        val theirReveal = left.next().split(':')
                        val myReveal = right.next().split(':')
                        assertEquals("reveal", theirReveal.first())
                        assertEquals("reveal", myReveal.first())
                        first = first.acceptReveal(theirReveal[1].toInt(), RpsChoice.decode(theirReveal[2]))
                        second = second.acceptReveal(myReveal[1].toInt(), RpsChoice.decode(myReveal[2]))
                        assertEquals(first.publicLog(), second.publicLog())
                    }
                    assertEquals(3, first.revision)
                    assertEquals(1, first.match.result)
                    assertEquals(first.match.result, second.match.result)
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
