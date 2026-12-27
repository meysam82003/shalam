package com.meysam.divanemtiaz

import java.util.concurrent.BlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One channel per authenticated seat connection. TCP already retransmits bytes.
 * An ACK here means delivery to this session's consumer, not a committed move.
 * After loss the host republishes its checkpoint. Never replay a command from
 * a previous channel just because its last ACK was lost.
 */
internal class ConnectWire(
    private val pipe: LanPipe,
    private val host: Boolean,
    private val channel: String,
    private val onError: () -> Unit
) {
    companion object {
        private const val WINDOW = 8
        private const val KEEPALIVE = 2_000L
        private const val ACK_TIMEOUT = 8_000L
        private const val WAKE = "" // internal queue signal, never sent as data
        private fun now() = System.nanoTime() / 1_000_000L
    }

    init { require(channel.matches(Regex("[a-zA-Z0-9_-]{22}"))) }

    private val stopped = AtomicBoolean()
    private val lock = Object()
    private val sentAt = LongArray(WINDOW)
    @Volatile private var lastFrame=now()
    private var sent = 0L
    private var acknowledged = 0L
    private var received = 0L
    @Volatile var delayMs = -1L
        private set

    private class Budget(private val perSecond: Int, private val burst: Int) {
        private var balance = 1000L * burst
        private var last = now()

        fun charge() {
            val t = now()
            balance = minOf(burst * 1000L, balance + (t - last) * perSecond)
            last = t
            require(balance >= 1000)
            balance -= 1000
        }
    }

    private fun checkPayload(text: String, fromHost: Boolean) {
        val role = if (fromHost) "state:" else "move:"
        require(text.startsWith(role) && text.length > role.length && text.toByteArray().size <= 2048)
    }

    private fun acknowledge(raw: String) = synchronized(lock) {
        val ack = raw.toLong()
        require(ack.toString() == raw && ack in acknowledged..sent)
        if (ack > acknowledged) {
            delayMs = now() - sentAt[((ack - 1) % WINDOW).toInt()]
            acknowledged = ack
            lock.notifyAll()
        }
    }

    private fun read(outgoing: BlockingQueue<String>, deliver: (String) -> Unit) {
        val data = Budget(40, 20)
        val control = Budget(60, 32)
        while (!stopped.get()) {
            val parts = pipe.readFrame().split('|', limit = 5)
            lastFrame=now()
            require(parts.size >= 3 && parts[1] == channel)
            when (parts[0]) {
                "A2" -> {
                    control.charge()
                    require(parts.size == 3)
                    acknowledge(parts[2])
                }
                "D2" -> {
                    data.charge()
                    require(parts.size == 5 && parts[2] == (received + 1).toString())
                    checkPayload(parts[4], !host)
                    acknowledge(parts[3])
                    deliver(parts[4])
                    synchronized(lock) {
                        received++
                        lock.notifyAll()
                    }
                    // If data is already queued, the next frame carries this ACK.
                    if (outgoing.isEmpty()) outgoing.offer(WAKE)
                }
                else -> error("Unknown Divan Connect frame")
            }
        }
    }

    private fun write(outgoing: BlockingQueue<String>) {
        var lastAck = 0L
        var nextData = now()
        while (!stopped.get()) {
            val text = outgoing.poll(KEEPALIVE, TimeUnit.MILLISECONDS)
            val hasData = text != null && text != WAKE
            if (hasData) checkPayload(requireNotNull(text), host)
            do {
                var wroteData = false
                val frame = synchronized(lock) {
                    val t = now()
                    if (sent > acknowledged) {
                        require(t - sentAt[(acknowledged % WINDOW).toInt()] < ACK_TIMEOUT)
                    }
                    if (hasData && sent - acknowledged < WINDOW && t >= nextData) {
                        // Reserve before writing so even an immediate ACK is valid.
                        sentAt[(sent % WINDOW).toInt()] = t
                        sent++
                        nextData = t + 32L
                        lastAck = received
                        wroteData = true
                        "D2|$channel|$sent|$received|$text"
                    } else if (lastAck != received || text == null) {
                        lastAck = received
                        "A2|$channel|$received"
                    } else {
                        if (hasData) lock.wait(if (t < nextData) nextData - t else KEEPALIVE)
                        null
                    }
                }
                if (frame != null) pipe.sendFrame(frame)
            } while (hasData && !wroteData && !stopped.get())
        }
    }

    private fun stop() {
        if (stopped.compareAndSet(false, true)) onError()
    }

    fun run(outgoing: BlockingQueue<String>, deliver: (String) -> Unit) {
        val writer = Thread({
            try { write(outgoing) }
            catch (_: Exception) { stop() }
        }, "Divan Connect writer")
        // RFCOMM has no SO_TIMEOUT. Close even if both native stream calls block.
        val deadline=Thread({
            try{
                while(!stopped.get()){
                    Thread.sleep(KEEPALIVE)
                    if(now()-lastFrame>14000L)stop()
                }
            }catch(_:InterruptedException){}
        },"Divan Connect deadline")
        lastFrame=now()
        deadline.start()
        writer.start()
        try {
            read(outgoing, deliver)
        } finally {
            stop()
            deadline.interrupt()
            writer.interrupt()
        }
    }
}
