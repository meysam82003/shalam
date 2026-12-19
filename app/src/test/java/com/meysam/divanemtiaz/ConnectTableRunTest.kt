package com.meysam.divanemtiaz

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.random.Random
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Three concurrent, encrypted guest links. Android discovery and radio handoff are outside this test. */
class ConnectTableRunTest {
    private class Store(val records: MutableMap<String,String> = mutableMapOf()) : KeyValueStore {
        override fun get(key: String) = records[key]
        override fun write(changes: Map<String,String?>) {
            changes.forEach { (k,v) -> if (v == null) records.remove(k) else records[k] = v }
        }
        fun restore() = Store(records.toMutableMap())
    }

    private class Endpoint(val socket: Socket, pipe: LanPipe, host: Boolean, id: String) {
        private val inbox = ArrayBlockingQueue<String>(8)
        private val outbox = ArrayBlockingQueue<String>(8)
        private val worker = thread(isDaemon = true) {
            try {
                ConnectWire(pipe, host, id) { socket.close() }.run(outbox) { inbox.add(it) }
            } catch (_: IOException) {
                // A disconnected socket ends its authenticated channel.
            }
        }
        fun send(data: String) { outbox.add(data) }
        fun read(): String = checkNotNull(inbox.poll(3, TimeUnit.SECONDS)) { "No game frame received" }
        fun awaitClose() {
            worker.join(3000)
            assertFalse(worker.isAlive)
            assertTrue(socket.isClosed)
        }
    }

    private class SeatLink(val channel: String, val host: Endpoint, val guest: Endpoint) {
        fun action(command: String): String {
            guest.send(command)
            return host.read()
        }
        fun disconnect() {
            guest.socket.close()
            guest.awaitClose()
            host.awaitClose()
        }
    }

    private fun connect(m: TableMatch, seat: Int, stores: List<Store>): SeatLink {
        val ip = InetAddress.getLoopbackAddress()
        val topic = tableTopic(m.rules.game, seat)
        ServerSocket(0, 1, ip).use { server ->
            // Exercise the ticket paths using a simulated LAN address. Only the socket
            // transport is redirected to loopback. No Android discovery service is assumed.
            val address = InetAddress.getByName("192.168.43.1") as java.net.Inet4Address
            val invite = Invite.issue(address,server.localPort,topic)
            val listing = ConnectListing.create(invite.label,topic)
            val service = requireNotNull(ConnectListing.parse(ConnectListing.TYPE,listing.name))
            val ticket = when(seat) {
                1 -> Invite.parse(invite.qr(),topic)
                2 -> Invite.fromAddress(invite.manualAddress(),invite.code(),listOf(topic))
                else -> Invite.manual(requireNotNull(address.hostAddress),server.localPort,invite.code(),service.topic)
            }
            assertEquals(service.label,ticket.label)
            val gs = Socket(ip, ticket.port)
            val hs = server.accept()
            listOf(gs, hs).forEach { it.soTimeout = 5000; it.tcpNoDelay = true }
            val task = FutureTask {
                val pipe = LanPipe(hs, invite.key, true)
                pipe to ConnectSession.accept(pipe, stores[0], topic, m.id, m.rules.toString())
            }
            val worker = thread(isDaemon = true) { task.run() }
            try {
                val gp = LanPipe(gs, ticket.key, false)
                val guest = ConnectSession.join(gp, stores[seat], topic)
                val (hp, host) = task.get(4, TimeUnit.SECONDS)
                assertEquals(host.channel, guest.channel)
                val link = SeatLink(host.channel, Endpoint(hs, hp, true, host.channel),
                    Endpoint(gs, gp, false, guest.channel))
                val offer=ConnectLobby.offer(m,seat,30)
                link.host.send("state:lobby:"+offer.encode())
                val welcome=ConnectLobby.decode(link.guest.read().removePrefix("state:lobby:"),m.rules.game,seat)
                offer.verify(seat,link.action(welcome.ready()))
                host.approve()
                return link
            } catch (failure: Throwable) {
                hs.close()
                gs.close()
                throw failure
            } finally {
                worker.join(3000)
            }
        }
    }

    private fun broadcast(m: TableMatch, links: Map<Int,SeatLink>): Map<Int,SeatPacket> {
        links.forEach { (seat, link) -> link.host.send("state:" + SeatPacket.forSeat(m, seat).encode()) }
        return links.mapValues { (seat, link) ->
            val frame = link.guest.read()
            assertTrue(frame.startsWith("state:"))
            val raw = frame.removePrefix("state:")
            val json = JSONObject(raw)
            assertFalse(listOf("deck","events","hands","kitty","history","pair").any { json.has(it) })
            val packet = SeatPacket.decode(raw, m.rules.game, seat)
            val own = m.table.view(seat)
            assertEquals(own.hand, packet.view.hand)
            assertEquals(own.legal, packet.view.legal)
            assertEquals(own.revision, packet.view.revision)
            assertEquals(own.turn, packet.view.turn)
            assertEquals(own.trick, packet.view.trick)
            assertEquals(own.archive, packet.view.archive)
            assertEquals(m.complete, packet.complete)
            assertEquals(m.totals, packet.totals)
            for (other in 0..3) if (other != seat) {
                assertTrue(packet.view.hand.intersect(m.table.view(other).hand.toSet()).isEmpty())
            }
            packet
        }
    }

    @Test(timeout = 20000) fun fourHumanSeatsFinishHokmAcrossHostRestoreAndGuestLoss() {
        val r = TableRules(TableGame.HOKM, fixedSpades = true, hokmTarget = 1)
        var match = TableMatch(r, List(4) { "بازیکن $it" }, List(4) { false }, false,
            initialDeck = r.deck.shuffled(Random(5621)), network = true)
        var stores = List(4) { Store() }
        val links = mutableMapOf<Int,SeatLink>()
        val played = mutableSetOf<Int>()
        var resumed = false
        var earlierMove: String? = null
        try {
            for (seat in 1..3) links[seat] = connect(match, seat, stores)
            while (true) {
                val visible = broadcast(match, links)
                if (match.complete) {
                    assertTrue(visible.values.all { it.view.phase == Phase.END && it.view.scores == match.totals })
                    break
                }
                val seat = match.table.turn
                if (!resumed && seat == 2 && earlierMove != null) {
                    val checkpoint = match.encode()
                    val channels = links.mapValues { it.value.channel }
                    links.remove(seat)!!.disconnect()
                    for (link in links.values) {
                        link.host.send("state:pause")
                        assertEquals("state:pause", link.guest.read())
                        link.disconnect()
                    }
                    links.clear()
                    stores = stores.map { it.restore() }
                    match = TableMatch.decode(checkpoint)
                    assertTrue(match.network)
                    assertEquals(seat, match.table.turn)
                    for (i in 1..3) {
                        links[i] = connect(match, i, stores)
                        assertNotEquals(channels[i], links.getValue(i).channel)
                    }
                    val recovered = broadcast(match, links)
                    for (i in 1..3) assertEquals(visible.getValue(i).view, recovered.getValue(i).view)
                    val revision = match.table.revision
                    assertFalse(SeatPacket.accept(match, seat, links.getValue(seat).action(earlierMove)))
                    assertEquals(revision, match.table.revision)
                    assertEquals(seat, match.table.turn)
                    resumed = true
                    continue
                }
                // A guest chooses solely from that guest's decoded packet.
                val packet = if (seat == 0) SeatPacket.forSeat(match, 0) else visible.getValue(seat)
                val card = packet.view.legal.first()
                assertTrue(played.add(card))
                val command = packet.command(card)
                val input = if (seat == 0) command else links.getValue(seat).action(command)
                assertTrue(SeatPacket.accept(match, seat, input))
                if (seat == 2) earlierMove = input
                assertEquals(played.size, match.table.revision)
            }
            assertTrue(resumed)
            assertTrue(played.size in 28..52)
            assertEquals(7, match.table.view(0).wins.max())
            assertEquals(1, match.ledger().size)
            val final = TableMatch.decode(match.encode())
            assertTrue(final.complete)
            assertEquals(match.totals, final.totals)
            assertEquals(match.table.view(0).archive, final.table.view(0).archive)
        } finally {
            links.values.forEach { it.disconnect() }
        }
    }
}
