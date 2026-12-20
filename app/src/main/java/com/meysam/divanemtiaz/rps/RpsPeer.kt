package com.meysam.divanemtiaz.rps

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

internal data class RpsChoice(val gesture: RpsGesture, val nonce: String) {
    init { require(nonce.matches(Regex("[0-9a-f]{32}"))) }
    fun encode() = "${gesture.code}$nonce"

    companion object {
        fun new(gesture: RpsGesture): RpsChoice {
            val nonce = ByteArray(16).apply { SecureRandom().nextBytes(this) }
            return RpsChoice(gesture, rpsHex(nonce))
        }

        fun decode(raw: String): RpsChoice {
            require(raw.length == 33)
            return RpsChoice(RpsGesture.read(raw.first()), raw.drop(1))
        }
    }
}

internal data class RpsProof(val first: RpsChoice, val second: RpsChoice) {
    val round get() = RpsRound(first.gesture, second.gesture)
    fun choice(side: Int) = if (side == 1) first else second
    fun encode() = first.encode() + second.encode()

    companion object {
        fun decode(raw: String): RpsProof {
            require(raw.length == 66)
            return RpsProof(RpsChoice.decode(raw.take(33)), RpsChoice.decode(raw.drop(33)))
        }
    }
}

internal class RpsPeer private constructor(
    val room: String,
    val side: Int,
    val match: RpsMatch,
    val proofs: List<RpsProof>,
    val own: RpsChoice?,
    val remoteLock: String?
) {
    val revision get() = proofs.size
    val readyToReveal get() = own != null && remoteLock != null

    fun pick(choice: RpsChoice): RpsPeer {
        require(own == null && match.result == null)
        return RpsPeer(room, side, match, proofs, choice, remoteLock)
    }

    fun commitment(): String = digest(side, revision, checkNotNull(own))

    fun acceptLock(revision: Int, remote: String): RpsPeer {
        require(revision >= 0 && remote.matches(Regex("[0-9a-f]{64}")))
        if (revision < this.revision) {
            require(remote == digest(3 - side, revision, proofs[revision].choice(3 - side)))
            return this
        }
        require(revision == this.revision && match.result == null)
        if (remoteLock != null) { require(remoteLock == remote); return this }
        return RpsPeer(room, side, match, proofs, own, remote)
    }

    fun acceptReveal(revision: Int, remote: RpsChoice): RpsPeer {
        require(revision >= 0)
        if (revision < this.revision) {
            require(proofs[revision].choice(3 - side) == remote)
            return this
        }
        require(revision == this.revision && readyToReveal)
        val expected = digest(3 - side, revision, remote)
        require(MessageDigest.isEqual(checkNotNull(remoteLock).toByteArray(), expected.toByteArray()))
        val secret = checkNotNull(own)
        val proof = if (side == 1) RpsProof(secret, remote) else RpsProof(remote, secret)
        return RpsPeer(room, side, match.play(proof.round), proofs + proof, null, null)
    }

    fun revealed(): RpsChoice = checkNotNull(own).also { require(readyToReveal) }

    fun sync(remote: List<RpsProof>): RpsPeer {
        val common = minOf(remote.size, proofs.size)
        require(remote.take(common) == proofs.take(common) && kotlin.math.abs(remote.size - proofs.size) <= 1)
        if (remote.size <= proofs.size) return this
        val missing = remote.last()
        require(missing.choice(side) == own)
        return acceptReveal(revision, missing.choice(3 - side))
    }

    fun publicLog() = proofs.joinToString(",") { it.encode() }
    fun encode() = "$room|$side|${match.limit}|${publicLog()}|${own?.encode().orEmpty()}|${remoteLock.orEmpty()}"

    private fun digest(prover: Int, revision: Int, choice: RpsChoice): String = rpsHex(
        MessageDigest.getInstance("SHA-256").digest("rps-v1|$room|$revision|$prover|${choice.encode()}".toByteArray(Charsets.UTF_8))
    )

    companion object {
        fun new(room: String, side: Int, limit: Int): RpsPeer {
            require(side in 1..2 && UUID.fromString(room).toString() == room)
            return RpsPeer(room, side, RpsMatch.new(limit), emptyList(), null, null)
        }

        fun publicLog(raw: String): List<RpsProof> {
            require(raw.length <= 468)
            return if (raw.isEmpty()) emptyList() else raw.split(',').map(RpsProof::decode)
        }

        fun decode(raw: String): RpsPeer {
            require(raw.length <= 615)
            val fields = raw.split('|', limit = 6)
            require(fields.size == 6)
            val initial = new(fields[0], fields[1].toInt(), fields[2].toInt())
            val proofs = publicLog(fields[3])
            val match = proofs.fold(initial.match) { state, proof -> state.play(proof.round) }
            var peer = RpsPeer(initial.room, initial.side, match, proofs, null, null)
            if (fields[4].isNotEmpty()) peer = peer.pick(RpsChoice.decode(fields[4]))
            if (fields[5].isNotEmpty()) peer = peer.acceptLock(peer.revision, fields[5])
            require(peer.encode() == raw)
            return peer
        }
    }
}

private fun rpsHex(bytes: ByteArray): String = buildString(bytes.size * 2) {
    val digits = "0123456789abcdef"
    for (byte in bytes) {
        val number = byte.toInt() and 255
        append(digits[number ushr 4])
        append(digits[number and 15])
    }
}
