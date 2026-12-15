package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class BoardTest {
    @Test fun linesGravityAndTactics() {
        val t = LineBoard.restore("THREE:0,1,4,2")
        assertEquals(8, t.pick())
        t.place(1,4,8)
        assertEquals(1,t.result)
        assertTrue(t.legal().isEmpty())
        assertEquals(0, LineBoard.restore("THREE:0,1,2,4,3,5,7,6,8").result)
        val f = LineBoard(BoardKind.FOUR)
        assertThrows(IllegalArgumentException::class.java) { f.place(1,0,0) }
        listOf(35,36,28,29,21,22).forEach { f.place(f.turn, f.revision, it) }
        assertEquals(14, f.pick())
        f.place(1,6,14)
        assertEquals(1, f.result)
        assertEquals(1, LineBoard.restore("FOUR:35,41,36,40,37,39,38").result)
        assertThrows(IllegalArgumentException::class.java) { LineBoard.restore("FOUR:0") }
        assertThrows(IllegalArgumentException::class.java) { LineBoard.restore("THREE:1,1") }
    }

    @Test fun flipsAndResync() {
        val b = LineBoard(BoardKind.FLIP)
        assertEquals(listOf(19,26,37,44),b.legal())
        b.place(1,0,19)
        assertEquals(4,b.count(1))
        assertThrows(IllegalArgumentException::class.java) { b.place(1,1,18) }
        assertThrows(IllegalArgumentException::class.java) { b.place(2,0,18) }
        for (kind in BoardKind.values()) repeat(12) {
            val board = LineBoard(kind)
            val rng = Random(it)
            while (board.result == null) {
                val p = if (board.turn == 1) board.pick() else board.legal().random(rng)
                board.place(board.turn,board.revision,p)
                assertTrue(board.revision <= 64)
            }
            val replay = LineBoard.restore(board.snapshot())
            assertEquals(board.result,replay.result)
            assertEquals(board.count(1),replay.count(1))
        }
    }

    @Test fun inviteScope() {
        val invite = Invite(InetAddress.getByName("192.168.10.8"), 20240, ByteArray(32), BoardKind.FOUR)
        assertEquals(invite.qr(), Invite.parse(invite.qr(), BoardKind.FOUR).qr())
        assertThrows(IllegalArgumentException::class.java) { Invite.parse(invite.qr(), BoardKind.THREE) }
        val invalid = Invite(InetAddress.getLoopbackAddress(), 20240, ByteArray(32), BoardKind.FOUR)
        assertThrows(IllegalArgumentException::class.java) { Invite.parse(invalid.qr(), BoardKind.FOUR) }
    }

    private fun loopback(sameKey: Boolean) {
        val address = InetAddress.getLoopbackAddress()
        ServerSocket(0, 1, address).use { server ->
            val key = ByteArray(32) { it.toByte() }
            val peer = FutureTask {
                server.accept().use { socket ->
                    socket.soTimeout = 4000
                    val pipe = LanPipe(socket,key,true)
                    pipe.send("state:THREE:4")
                    val cmd = pipe.read()
                    pipe.send("state:THREE:4,1")
                    cmd
                }
            }
            Thread(peer).start()
            Socket(address,server.localPort).use { socket ->
                socket.soTimeout = 4000
                if (!sameKey) {
                    assertThrows(java.security.GeneralSecurityException::class.java) { LanPipe(socket,ByteArray(32),false) }
                    assertThrows(java.util.concurrent.ExecutionException::class.java) { peer.get(5,TimeUnit.SECONDS) }
                } else {
                    val pipe = LanPipe(socket,key,false)
                    assertEquals("state:THREE:4",pipe.read())
                    assertThrows(IllegalArgumentException::class.java) { pipe.send("x".repeat(2049)) }
                    pipe.send("move:1:1")
                    assertEquals("state:THREE:4,1",pipe.read())
                    assertEquals("move:1:1",peer.get(5,TimeUnit.SECONDS))
                }
            }
        }
    }

    @Test(timeout = 12000) fun encryptedRoundTrip() = loopback(true)
    @Test(timeout = 12000) fun wrongInvitationRejected() = loopback(false)
}
