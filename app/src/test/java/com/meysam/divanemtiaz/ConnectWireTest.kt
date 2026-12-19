package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class ConnectWireTest {
    private val channel = "8B-NpJ_HKaTgN757JxjjiQ"
    private val key = ByteArray(32) { it.toByte() }

    private fun pair(test: (LanPipe, Socket, LanPipe, Socket) -> Unit) {
        val ip = InetAddress.getLoopbackAddress()
        ServerSocket(0, 1, ip).use { server ->
            Socket(ip, server.localPort).use { guest ->
                server.accept().use { host ->
                    listOf(host, guest).forEach { it.tcpNoDelay = true; it.soTimeout = 5000 }
                    val handshake = FutureTask { LanPipe(host, key, true) }
                    thread { handshake.run() }
                    val client = LanPipe(guest, key, false)
                    test(handshake.get(5, TimeUnit.SECONDS), host, client, guest)
                }
            }
        }
    }

    private class Endpoint(
        pipe: LanPipe, val socket: Socket, owner: Boolean, id: String, data: List<String>
    ) {
        val ended = AtomicInteger()
        val wire = ConnectWire(pipe, owner, id) { ended.incrementAndGet(); socket.close() }
        val queue = ArrayBlockingQueue<String>(64).also { it.addAll(data) }
        val received = ArrayBlockingQueue<String>(64)
        val done = CountDownLatch(1)
        init {
            thread(isDaemon = true) {
                try { wire.run(queue) { received.add(it) } }
                catch (_: Exception) { /* expected on close or protocol error */ }
                finally { done.countDown() }
            }
        }
        fun checkStopped() {
            assertTrue(done.await(3, TimeUnit.SECONDS))
            assertEquals(1, ended.get())
            assertTrue(socket.isClosed)
        }
    }

    @Test(timeout = 12000) fun simultaneousBurstsArePacedOrderedAndKeepSeparatorsAndFullSize() {
        pair { hp, hs, gp, gs ->
            val states = List(56) { if (it == 2) "state:" + "a".repeat(2042) else "state:$it|دل|۳" }
            val moves = List(56) { "move:پیک|$it" }
            val host = Endpoint(hp, hs, true, channel, states)
            val guest = Endpoint(gp, gs, false, channel, moves)
            for (i in moves.indices) {
                assertEquals(states[i], guest.received.poll(3, TimeUnit.SECONDS))
                assertEquals(moves[i], host.received.poll(3, TimeUnit.SECONDS))
            }
            assertTrue(host.wire.delayMs >= 0 && guest.wire.delayMs >= 0)
            gs.close()
            guest.checkStopped()
            host.checkStopped()
        }
    }

    @Test(timeout = 10000) fun cumulativeAckFreesOnlyTheAcknowledgedWindow() {
        pair { hp, hs, gp, gs ->
            val host = Endpoint(hp, hs, true, channel, List(12) { "state:$it" })
            fun frame(i: Int) = assertEquals("D2|$channel|$i|0|state:${i-1}", gp.readFrame())
            for (i in 1..8) frame(i)
            gs.soTimeout = 200
            assertThrows(SocketTimeoutException::class.java) { gp.readFrame() }
            gs.soTimeout = 3000
            gp.sendFrame("A2|$channel|2")
            frame(9)
            frame(10)
            gp.sendFrame("A2|$channel|1")
            host.checkStopped()
        }
    }

    @Test(timeout = 10000) fun wrongSeatChannelRoleFutureAckGapOversizeAndMalformedControlsFailClosed() {
        for (frame in listOf(
            "D2|${"a".repeat(22)}|1|0|move:1",
            "D2|$channel|1|0|state:spoof",
            "D2|$channel|2|0|move:gap",
            "D2|$channel|1|0|move:" + "a".repeat(2044),
            "D2|$channel|1|0|move:",
            "A2|$channel|1",
            "A2|$channel|+0",
            "A2|$channel|0|extra"
        )) pair { hp, hs, gp, _ ->
            val host = Endpoint(hp, hs, true, channel, emptyList())
            gp.sendFrame(frame)
            host.checkStopped()
            assertTrue(host.received.isEmpty())
        }
    }

    @Test(timeout = 8000) fun duplicateLogicalMoveIsNeverDeliveredTwice() {
        pair { hp, hs, gp, _ ->
            val host = Endpoint(hp, hs, true, channel, emptyList())
            val move = "D2|$channel|1|0|move:ready"
            gp.sendFrame(move)
            assertEquals("A2|$channel|1", gp.readFrame())
            gp.sendFrame(move)
            host.checkStopped()
            assertEquals(listOf("move:ready"), host.received.toList())
        }
    }

    @Test(timeout = 8000) fun localRoleIsCheckedBeforeWriting() {
        pair { _, _, gp, gs ->
            val guest = Endpoint(gp, gs, false, channel, listOf("state:alter"))
            guest.checkStopped()
        }
    }
}
