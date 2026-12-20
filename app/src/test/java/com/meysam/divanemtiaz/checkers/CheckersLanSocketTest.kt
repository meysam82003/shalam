package com.meysam.divanemtiaz.checkers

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

class CheckersLanSocketTest {
    @Test(timeout = 15_000) fun realTransportCompletesAResumedDamaTable() {
        val random = Random(314)
        var owner = CheckersMatch.new()
        repeat(20) {
            owner = owner.play(owner.position.turn, owner.revision, owner.position.legalMoves().random(random))
        }
        owner = CheckersMatch.restore(owner.snapshot())
        val guest = CheckersLan.Guest()
        val ip = InetAddress.getLoopbackAddress()
        val invitation = ByteArray(32) { it.toByte() }
        ServerSocket(0, 1, ip).use { server ->
            Socket(ip, server.localPort).use { guestSocket ->
                server.accept().use { hostSocket ->
                    for (socket in listOf(hostSocket, guestSocket)) {
                        socket.soTimeout = 5_000
                        socket.tcpNoDelay = true
                    }
                    val handshake = FutureTask { LanPipe(hostSocket, invitation, true) }
                    thread(isDaemon = true) { handshake.run() }
                    val guestPipe = LanPipe(guestSocket, invitation, false)
                    val host = Endpoint(handshake.get(5, TimeUnit.SECONDS), hostSocket, true)
                    val client = Endpoint(guestPipe, guestSocket, false)

                    for ((index, frame) in CheckersLan.chunks(owner).withIndex()) {
                        host.send(frame)
                        client.send("move:sync:${guest.receiveLog(client.receive())}")
                        assertEquals("move:sync:$index", host.receive())
                    }
                    assertEquals(owner.snapshot(), guest.match!!.snapshot())

                    while (owner.position.result == null) {
                        val side = owner.position.turn
                        var revision = owner.revision
                        var move = owner.position.legalMoves().random(random)
                        if (side == 2) {
                            client.send(guest.propose(move))
                            val request = CheckersLan.readMove(host.receive(), "move:turn")
                            revision = request.first
                            move = request.second
                        }
                        owner = owner.play(side, revision, move)
                        host.send(CheckersLan.command("state:turn", revision, move))
                        guest.receiveTurn(client.receive())
                    }
                    assertEquals(46, owner.revision)
                    assertEquals(CheckersResult(2, CheckersEnd.NO_MOVES), owner.position.result)
                    assertEquals(owner.position.result, guest.match!!.position.result)
                    assertEquals(owner.snapshot(), guest.match!!.snapshot())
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
        fun receive(): String = checkNotNull(incoming.poll(5, TimeUnit.SECONDS)) { "Missing Dama frame" }
    }
}
