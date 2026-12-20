package com.meysam.divanemtiaz.seabattle

/** A device keeps its own fleet and only the other player's public shot history. */
internal class SeaPeer private constructor(val side: Int, val fleet: SeaFleet, val history: SeaHistory, val pending: Int?) {
    fun deploy(fleet: SeaFleet): SeaPeer {
        require(history.revision == 0 && pending == null)
        return SeaPeer(side, fleet, history, null)
    }

    fun prepare(cell: Int): SeaPeer {
        require(fleet.ready && pending == null && history.turn == side && history.winner == null)
        require(cell in 0 until SeaRules.AREA && history.shots(side).none { it.cell == cell })
        return SeaPeer(side, fleet, history, cell)
    }

    fun defend(revision: Int, cell: Int): Pair<SeaPeer, SeaShot> {
        require(fleet.ready && revision >= 0 && 1 + revision % 2 == 3 - side)
        if (revision < history.revision) {
            val previous = history.entries[revision]
            require(previous.cell == cell)
            return this to previous
        }
        require(history.turn != side && revision == history.revision && pending == null)
        val shot = fleet.fire(cell, history.shots(3 - side))
        return SeaPeer(side, fleet, history.append(revision, shot), null) to shot
    }

    fun accept(revision: Int, shot: SeaShot): SeaPeer {
        require(revision >= 0 && 1 + revision % 2 == side)
        if (revision < history.revision) {
            require(history.entries[revision] == shot)
            return this
        }
        require(history.turn == side && pending == shot.cell)
        return SeaPeer(side, fleet, history.append(revision, shot), null)
    }

    fun sync(other: SeaHistory): SeaPeer {
        val common = minOf(history.revision, other.revision)
        require(other.entries.take(common) == history.entries.take(common))
        require(kotlin.math.abs(other.revision - history.revision) <= 1)
        return if (other.revision > history.revision) accept(history.revision, other.entries.last()) else this
    }

    fun encode(): String = "$side|${fleet.encode()}|${history.encode()}|${pending ?: ""}"

    companion object {
        fun new(side: Int): SeaPeer {
            require(side in 1..2)
            return SeaPeer(side, SeaFleet.empty(), SeaHistory.empty(), null)
        }

        fun decode(raw: String): SeaPeer {
            require(raw.length <= 1_020)
            val fields = raw.split('|', limit = 4)
            require(fields.size == 4)
            val side = fields[0].toInt()
            var peer = new(side).deploy(SeaFleet.decode(fields[1]))
            for (shot in SeaHistory.decode(fields[2]).entries) {
                val revision = peer.history.revision
                peer = if (peer.history.turn == side) peer.prepare(shot.cell).accept(revision, shot)
                else peer.defend(revision, shot.cell).also { require(it.second == shot) }.first
            }
            if (fields[3].isNotEmpty()) peer = peer.prepare(fields[3].toInt())
            require(peer.encode() == raw)
            return peer
        }
    }
}

internal object SeaWire {
    const val TOPIC = "SEA.BATTLE.1"
    fun fire(peer: SeaPeer): String = "fire:${peer.history.revision}:${checkNotNull(peer.pending)}"
    fun answer(revision: Int, shot: SeaShot): String = "answer:$revision:${shot.encode()}"
    fun sync(peer: SeaPeer): String = "sync:${peer.history.encode()}"

    fun readFire(raw: String): Pair<Int, Int> {
        require(raw.startsWith("fire:") && raw.length <= 14)
        val fields = raw.split(':')
        require(fields.size == 3)
        val revision = fields[1].toInt()
        val cell = fields[2].toInt()
        require(raw == "fire:$revision:$cell" && cell in 0 until SeaRules.AREA)
        return revision to cell
    }

    fun readAnswer(raw: String): Pair<Int, SeaShot> {
        require(raw.startsWith("answer:") && raw.length <= 32)
        val fields = raw.split(':')
        require(fields.size == 3)
        val revision = fields[1].toInt()
        val shot = SeaShot.decode(fields[2])
        require(raw == answer(revision, shot))
        return revision to shot
    }
}
