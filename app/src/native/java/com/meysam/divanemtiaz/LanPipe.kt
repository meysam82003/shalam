package com.meysam.divanemtiaz

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** One pair per room. A fresh 256-bit invitation is delivered visually, never over TCP.
 * Both peers contribute a challenge. Direction-specific keys and strict sequences prevent
 * reflection and replay, including when a socket is replaced. No passwords or account data. */
internal class LanPipe(input:java.io.InputStream,output:java.io.OutputStream,invitation: ByteArray, host: Boolean) {
    constructor(socket: Socket, invitation: ByteArray, host: Boolean):this(socket.getInputStream(),socket.getOutputStream(),invitation,host)
    private val source = DataInputStream(input)
    private val sink = DataOutputStream(output)
    private var sent = 0L
    private var received = 0L
    private val tx: SecretKeySpec
    private val rx: SecretKeySpec
    init {
        require(invitation.size == 32)
        val local = ByteArray(32).also { SecureRandom().nextBytes(it) }
        sink.write(local)
        sink.flush()
        val remote = ByteArray(32).also { source.readFully(it) }
        val context = if (host) local + remote else remote + local
        fun derive(direction: String): SecretKeySpec {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(invitation, "HmacSHA256"))
            return SecretKeySpec(mac.doFinal("Divan/1/$direction".toByteArray() + context), "AES")
        }
        tx = derive(if (host) "host" else "guest")
        rx = derive(if (host) "guest" else "host")
        send("DIVAN1")
        require(read() == "DIVAN1")
    }
    private fun cipher(key: SecretKeySpec, seq: Long, mode: Int) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        val nonce = ByteBuffer.allocate(12).putInt(1).putLong(seq).array()
        init(mode, key, GCMParameterSpec(128, nonce))
    }
    /** Single writer and single reader. Abort this channel on any framing or authentication failure. */
    fun send(text: String) = write(text, 2048)
    fun read(): String = receive(2048)

    // Preserve the full legacy payload budget. Only the authenticated v2 envelope
    // gets up to 72 extra bytes for its channel and two decimal sequence numbers.
    fun sendFrame(text: String) = write(text, 2048 + 72)
    fun readFrame(): String = receive(2048 + 72)

    private fun write(text: String, limit: Int) {
        val bytes = text.toByteArray()
        require(bytes.size in 1..limit)
        val sealed = cipher(tx, sent++, Cipher.ENCRYPT_MODE).doFinal(bytes)
        sink.writeInt(sealed.size)
        sink.write(sealed)
        sink.flush()
    }
    private fun receive(limit: Int): String {
        val size = source.readInt()
        require(size in 17..limit + 16)
        val sealed = ByteArray(size).also { source.readFully(it) }
        return cipher(rx, received++, Cipher.DECRYPT_MODE).doFinal(sealed).toString(Charsets.UTF_8)
    }
}
