package com.meysam.divanemtiaz.seabattle

import kotlin.random.Random

internal object SeaRules {
    const val ID = "sea-8-v1"
    const val SIZE = 8
    const val AREA = SIZE * SIZE
    val ships = listOf(4, 3, 3, 2)

    fun line(start: Int, length: Int, vertical: Boolean): List<Int>? {
        if (start !in 0 until AREA || length !in 2..4) return null
        val offset = if (vertical) start / SIZE else start % SIZE
        if (offset + length > SIZE) return null
        val stride = if (vertical) SIZE else 1
        return List(length) { start + stride * it }
    }

    fun straight(cells: List<Int>): Boolean = cells.isNotEmpty() &&
        (line(cells.first(), cells.size, false) == cells || line(cells.first(), cells.size, true) == cells)
}

/** Each ship is placed explicitly. Ships may touch, but may never overlap. */
internal class SeaFleet private constructor(val ships: List<List<Int>>) {
    val ready get() = ships.size == SeaRules.ships.size
    val occupied get() = ships.flatten().toSet()
    val nextLength get() = SeaRules.ships.getOrNull(ships.size)

    fun place(start: Int, vertical: Boolean): SeaFleet {
        val cells = requireNotNull(SeaRules.line(start, checkNotNull(nextLength), vertical))
        require(cells.none { it in occupied })
        return SeaFleet(ships + listOf(cells))
    }

    fun removeLast() = SeaFleet(ships.dropLast(1))

    fun fire(cell: Int, prior: List<SeaShot>): SeaShot {
        require(ready && cell in 0 until SeaRules.AREA && prior.none { it.cell == cell })
        val ship = ships.firstOrNull { cell in it } ?: return SeaShot(cell, false)
        val targets = prior.mapTo(mutableSetOf()) { it.cell }.apply { add(cell) }
        return SeaShot(cell, true, ship.takeIf { targets.containsAll(it) }.orEmpty())
    }

    fun encode(): String = ships.joinToString(";") { ship -> ship.joinToString(",") }

    companion object {
        fun empty() = SeaFleet(emptyList())

        fun decode(raw: String): SeaFleet {
            require(raw.length <= 48)
            if (raw.isEmpty()) return empty()
            var fleet = empty()
            for (record in raw.split(';')) {
                val cells = record.split(',').map(String::toInt)
                require(cells.size == fleet.nextLength && SeaRules.straight(cells))
                fleet = fleet.place(cells.first(), cells[1] - cells[0] == SeaRules.SIZE)
            }
            require(fleet.encode() == raw)
            return fleet
        }

        fun random(random: Random = Random.Default): SeaFleet {
            var result = empty()
            for (length in SeaRules.ships) {
                val occupied = result.occupied
                val candidate = (0 until SeaRules.AREA).flatMap { cell ->
                    listOf(false, true).mapNotNull { vertical ->
                        SeaRules.line(cell, length, vertical)?.takeIf { ship -> ship.none { it in occupied } }
                            ?.let { cell to vertical }
                    }
                }.random(random)
                result = result.place(candidate.first, candidate.second)
            }
            return result
        }
    }
}

internal data class SeaShot(val cell: Int, val hit: Boolean, val sunk: List<Int> = emptyList()) {
    init {
        require(cell in 0 until SeaRules.AREA)
        require(sunk.isEmpty() || (hit && cell in sunk && SeaRules.straight(sunk)))
    }
    fun encode(): String {
        val result = when { !hit -> "m"; sunk.isEmpty() -> "h"; else -> sunk.joinToString(",") }
        return "$cell=$result"
    }

    companion object {
        fun decode(raw: String): SeaShot {
            require(raw.length <= 18)
            val fields = raw.split('=')
            require(fields.size == 2)
            val cell = fields[0].toInt()
            val shot = when (fields[1]) {
                "m" -> SeaShot(cell, false)
                "h" -> SeaShot(cell, true)
                else -> SeaShot(cell, true, fields[1].split(',').map(String::toInt))
            }
            require(shot.encode() == raw)
            return shot
        }
    }
}

/** Public shot log only, suitable for previews and resynchronization without revealing a fleet. */
internal class SeaHistory private constructor(val entries: List<SeaShot>, private val red: List<SeaShot>, private val blue: List<SeaShot>) {
    val turn get() = 1 + entries.size % 2
    val revision get() = entries.size
    val winner: Int? get() = when {
        sunk(1) == SeaRules.ships.size -> 1
        sunk(2) == SeaRules.ships.size -> 2
        else -> null
    }
    fun shots(player: Int): List<SeaShot> = if (player == 1) red else blue
    fun sunk(player: Int): Int = shots(player).count { it.sunk.isNotEmpty() }
    fun append(revision: Int, shot: SeaShot): SeaHistory {
        require(winner == null && revision == this.revision)
        val before = shots(turn)
        require(before.none { it.cell == shot.cell })
        if (shot.sunk.isNotEmpty()) {
            val available = SeaRules.ships.toMutableList()
            val alreadySunk = mutableSetOf<Int>()
            for (old in before.filter { it.sunk.isNotEmpty() }) {
                check(available.remove(old.sunk.size))
                alreadySunk.addAll(old.sunk)
            }
            require(available.remove(shot.sunk.size) && shot.sunk.none { it in alreadySunk })
            require(shot.sunk.all { cell -> cell == shot.cell || before.any { it.cell == cell && it.hit } })
        }
        val totalHits = before.count { it.hit } + (if (shot.hit) 1 else 0)
        val totalSunk = before.count { it.sunk.isNotEmpty() } + (if (shot.sunk.isNotEmpty()) 1 else 0)
        require(totalHits < SeaRules.ships.sum() || (totalHits == SeaRules.ships.sum() && totalSunk == SeaRules.ships.size))
        if (turn == 1) return SeaHistory(entries + shot, red + shot, blue)
        return SeaHistory(entries + shot, red, blue + shot)
    }
    fun encode() = entries.joinToString(";") { it.encode() }

    companion object {
        fun empty() = SeaHistory(emptyList(), emptyList(), emptyList())

        fun decode(raw: String): SeaHistory {
            require(raw.length <= 900)
            var result = empty()
            if (raw.isNotEmpty()) for (token in raw.split(';')) result = result.append(result.revision, SeaShot.decode(token))
            return result
        }
    }
}

internal class SeaLocal(val red: SeaFleet, val blue: SeaFleet, val history: SeaHistory) {
    val ready get() = red.ready && blue.ready
    fun fleet(player: Int): SeaFleet = if (player == 1) red else blue
    fun withFleet(player: Int, fleet: SeaFleet): SeaLocal {
        require(history.revision == 0)
        return if (player == 1) SeaLocal(fleet, blue, history) else SeaLocal(red, fleet, history)
    }
    fun fire(cell: Int): SeaLocal {
        require(ready && history.winner == null)
        val player = history.turn
        val result = fleet(3 - player).fire(cell, history.shots(player))
        return SeaLocal(red, blue, history.append(history.revision, result))
    }
    fun encode(): String = "${SeaRules.ID}|${red.encode()}|${blue.encode()}|${history.encode()}"

    companion object {
        fun new() = SeaLocal(SeaFleet.empty(), SeaFleet.empty(), SeaHistory.empty())
        fun decode(raw: String): SeaLocal {
            require(raw.length <= 1_020)
            val fields = raw.split('|', limit = 4)
            require(fields.size == 4 && fields[0] == SeaRules.ID)
            var local = SeaLocal(SeaFleet.decode(fields[1]), SeaFleet.decode(fields[2]), SeaHistory.empty())
            for (shot in SeaHistory.decode(fields[3]).entries) {
                local = local.fire(shot.cell)
                require(local.history.entries.last() == shot)
            }
            return local
        }
    }
}
