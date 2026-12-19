package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class ConnectSessionTest {
    private val seat = "COURT2.MENFI.1"
    private val peer = "COURT2.MENFI.2"
    private val room = "test-match"
    private val rules = "spades-13"
    private val ip = InetAddress.getByAddress(byteArrayOf(192.toByte(),168.toByte(),43,1)) as Inet4Address

    private class Store(val records: MutableMap<String, String> = mutableMapOf()) : KeyValueStore {
        var writes = 0
        override fun get(key: String) = records[key]
        override fun write(changes: Map<String, String?>) {
            writes++
            changes.forEach { (k,v) -> if (v == null) records.remove(k) else records[k] = v }
        }
        fun restart() = Store(records.toMutableMap())
    }

    private class Pairing(val host: Result<ConnectSession>, val guest: Result<ConnectSession>) {
        fun accepted(): ConnectSession {
            val session = host.getOrThrow()
            assertEquals(session.channel, guest.getOrThrow().channel)
            assertEquals(16, B64.decode(session.channel).size)
            return session
        }
        fun rejected() {
            assertTrue(host.isFailure && guest.isFailure)
            assertTrue(host.exceptionOrNull() is IllegalArgumentException ||
                guest.exceptionOrNull() is IllegalArgumentException)
        }
    }

    /** Exercise both directions over real encrypted TCP streams. Rotate the invitation on every dial. */
    private fun dial(
        owner: Store,
        client: Store,
        topic: String = seat,
        requested: String = topic,
        policy: String = rules,
        serverAction: (LanPipe) -> ConnectSession = { ConnectSession.accept(it, owner, topic, room, policy) },
        guestAction: (LanPipe) -> ConnectSession = { ConnectSession.join(it, client, requested) }
    ): Pairing {
        val loop = InetAddress.getLoopbackAddress()
        ServerSocket(0, 1, loop).use { listener ->
            val invitation = Invite.issue(ip, listener.localPort, topic)
            val manual = Invite.fromAddress(invitation.manualAddress(), invitation.code(), listOf(topic))
            Socket(loop, listener.localPort).use { guest ->
                val host = listener.accept()
                val task = FutureTask {
                    host.use {
                        it.soTimeout = 3000
                        runCatching { serverAction(LanPipe(it, invitation.key, true)) }
                    }
                }
                thread(isDaemon = true) { task.run() }
                val result = guest.use {
                    it.soTimeout = 3000
                    runCatching { guestAction(LanPipe(it, manual.key, false)) }
                }
                return Pairing(task.get(4, TimeUnit.SECONDS), result)
            }
        }
    }

    @Test(timeout = 12000) fun onlyApprovedGuestCanResumeAfterProcessDeath() {
        val owner = Store()
        val rejected = Store()
        val allowed = Store()
        val refused = dial(owner, rejected).accepted()
        assertTrue(owner.records.isEmpty())
        val enrolled = dial(owner, allowed).accepted()
        assertTrue(owner.records.isEmpty())
        enrolled.approve()
        enrolled.approve()
        assertEquals(1, owner.writes)
        assertThrows(IllegalStateException::class.java) { refused.approve() }
        val host = owner.restart()
        val player = allowed.restart()
        dial(host, rejected).rejected()
        dial(host, Store()).rejected()
        val reconnect = dial(host, player).accepted()
        reconnect.approve()
        assertNotEquals(enrolled.channel, reconnect.channel)
        assertEquals(0, host.writes)
        assertEquals(0, player.writes)
        assertEquals(owner.records, host.records)
        assertEquals(allowed.records, player.records)
    }

    @Test(timeout = 12000) fun occupiedSeatsAreBoundToGuestTopicAndRules() {
        val host = Store()
        val first = Store()
        val second = Store()
        dial(host, first).accepted().approve()
        dial(host, second, peer).accepted().approve()
        val saved = host.records.toMap()
        dial(host, first, peer).rejected()
        dial(host, second, seat).rejected()
        dial(host, first, requested = peer).rejected()
        dial(host, first, policy = "different").rejected()
        val wrongProof = first.restart()
        wrongProof.records[wrongProof.records.keys.single()] = B64.encode(ByteArray(32), true)
        dial(host, wrongProof).rejected()
        assertEquals(saved, host.records)
        dial(host, first).accepted().approve()
        dial(host, second, peer).accepted().approve()
        assertEquals(saved, host.records)
    }

    @Test(timeout = 10000) fun freshEnrollmentForSameMatchDoesNotReplaceOldCredentialOrEnterBackup() {
        val host = Store()
        val guest = Store()
        dial(host, guest).accepted().approve()
        val previous = guest.records.values.single()
        dial(Store(), guest).accepted().approve()
        assertEquals(2, guest.records.values.toSet().size)
        assertTrue(previous in guest.records.values)
        dial(host, guest).accepted()
        // Export also migrates legacy preferences. Snapshot only the pairing secrets before that write.
        val secrets = guest.records.values.toList()
        assertEquals(2, secrets.size)
        for (device in listOf(host, guest)) {
            val backup = GameRepository(device).exportBackup().toString()
            assertFalse(backup.contains("connect_owner_"))
            assertFalse(backup.contains("connect_guest_"))
            for (secret in secrets) assertFalse(backup.contains(secret))
        }
    }

    @Test(timeout = 10000) fun malformedHeadersAndUnconfirmedHostNeverPersistASeat() {
        val host = Store()
        val guest = Store()
        val tag = B64.encode(ByteArray(16), true)
        val secret = B64.encode(ByteArray(32), true)
        for (invalid in listOf("DIVAN1", "DIVAN2|$seat|$tag|$tag|bad|$tag", "DIVAN2|$seat|$tag|$tag|$tag|$tag|extra")) {
            val result = dial(host, guest, serverAction = {
                it.send(invalid)
                error("fixture closed")
            })
            assertTrue(result.guest.exceptionOrNull() is IllegalArgumentException)
        }
        val denied = dial(host, guest, serverAction = {
            it.send("DIVAN2|$seat|$tag|$tag|$tag|$tag")
            it.read()
            it.send("OK2|$tag|$secret")
            error("fixture closed")
        })
        assertTrue(denied.guest.exceptionOrNull() is IllegalArgumentException)
        val stale = dial(host, guest, guestAction = {
            it.read()
            it.send("JOIN2|$tag|$secret")
            error("fixture closed")
        })
        assertTrue(stale.host.exceptionOrNull() is IllegalArgumentException)
        assertTrue(host.records.isEmpty() && guest.records.isEmpty())
    }

    @Test fun canonicalQrAndPrivateCodeProduceIdenticalTickets() {
        val ticket = Invite.issue(ip, 4422, seat)
        assertTrue(ticket.label.matches(Regex("[0-9]{6}")))
        assertEquals(22, ticket.code().length)
        assertEquals("192.168.43.1:4422/$seat", ticket.manualAddress())
        val qr = Invite.parse(ticket.qr(), seat)
        val manual = Invite.fromAddress(ticket.manualAddress(), ticket.code(), listOf(peer, seat))
        assertEquals(ticket.qr(), manual.qr())
        assertArrayEquals(qr.key, manual.key)
        assertEquals(qr.label, manual.label)
        assertFalse(ticket.manualAddress().contains(ticket.code()))
        assertNotEquals(ticket.code(), Invite.issue(ip, 4422, seat).code())
        for (code in listOf(ticket.label, ticket.code() + "=", ticket.code().dropLast(1) + "!")) {
            assertThrows(IllegalArgumentException::class.java) {
                Invite.fromAddress(ticket.manualAddress(), code, listOf(seat))
            }
        }
    }

    @Test fun unsupportedInvitationVersionsAreDistinctFromMalformedCurrentInvitations() {
        val current = Invite.issue(ip, 4422, seat).qr()
        val old = current.replaceBefore('|', "DIVAN-LAN-1")
        val newer = current.replaceBefore('|', "DIVAN-LAN-3")
        assertEquals(1, Invite.unsupportedQrVersion(old))
        assertEquals(3, Invite.unsupportedQrVersion(newer))
        for (text in listOf(current, current + "=", old.replaceBefore('|', "DIVAN-LAN-01"), "DIVAN-LAN-1",
            "1|unrelated", old + " ".repeat(Invite.MAX_QR_LENGTH))) {
            assertNull(Invite.unsupportedQrVersion(text))
        }
        for (text in listOf(old, newer)) {
            assertThrows(IllegalArgumentException::class.java) { Invite.parse(text, seat) }
        }
    }

    @Test fun rejectUnscopedRoutesWrongTopicsOldVersionsAndNonCanonicalEncoding() {
        val ticket = Invite.issue(ip, 4422, seat)
        val qr = ticket.qr()
        for (text in listOf(
            qr.replace("DIVAN-LAN-2", "DIVAN-LAN-1"), qr.replace(seat, peer),
            qr.replace("|4422|", "|04422|"), qr + "=", qr + "|extra", qr + " ".repeat(160)
        )) assertThrows(IllegalArgumentException::class.java) { Invite.parse(text, seat) }
        for (address in listOf(
            "localhost", "127.0.0.1", "8.8.8.8", "169.254.1.1", "0.0.0.0", "224.0.0.1",
            "192.168.43.256", "192.168.043.1", "192.168.43", "192.168.43.+1"
        )) assertThrows(IllegalArgumentException::class.java) {
            Invite.manual(address, 4422, ticket.code(), seat)
        }
        for (port in listOf("80", "65536", "04422", "+4422", "0")) {
            assertThrows(IllegalArgumentException::class.java) {
                Invite.fromAddress("192.168.43.1:$port/$seat", ticket.code(), listOf(seat))
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            Invite.fromAddress(ticket.manualAddress(), ticket.code(), listOf(peer))
        }
    }
}
