package com.meysam.divanemtiaz

/** One person's record in one card game (a team game counts for every person of the team). */
class PersonGameLine {
    var rating = StatsEngine.START
    var games = 0
    var wins = 0
    var draws = 0
    var losses = 0
    var pointsFor = 0
    var pointsAgainst = 0
    var bestScore = Int.MIN_VALUE
    val history = mutableListOf<Pair<Long, Double>>()
    val winRate: Float get() = if (games == 0) 0f else wins.toFloat() / games
}

class PersonRecord(val name: String) {
    val byGame = linkedMapOf<GameType, PersonGameLine>()
    /** Partner → (games together, wins together) in team games. */
    val partners = linkedMapOf<String, Pair<Int, Int>>()
    val teams = linkedMapOf<String, Int>()
    val sessions = mutableListOf<Long>()

    val cardGames: Int get() = byGame.values.sumOf { it.games }
    val cardWins: Int get() = byGame.values.sumOf { it.wins }
    val totalGames: Int get() = cardGames
    val totalWins: Int get() = cardWins
    fun line(game: GameType) = byGame.getOrPut(game) { PersonGameLine() }
}

/**
 * Per-person statistics across every game: Elo per card game (a team's rating is the average of its people),
 */
object PersonStats {

    /** The people behind a side: the team's members, or the player himself in individual games. */
    fun people(s: GameSession, side: Side): List<String> =
        if (s.game.isTeamGame) side.members.map { it.trim() }.filter { it.isNotEmpty() } else listOf(side.name.trim())

    fun compute(sessions: List<GameSession>): Map<String, PersonRecord> {
        val out = linkedMapOf<String, PersonRecord>()
        fun of(name: String) = out.getOrPut(name) { PersonRecord(name) }
        sessions.filter { it.finished && it.sides.size >= 2 }.sortedWith(compareBy<GameSession> { StatsEngine.time(it) }.thenBy { it.id }).forEach { s ->
            val groups = s.sides.map { people(s, it) }
            if (groups.any { it.isEmpty() }) return@forEach
            if (groups.flatten().distinct().size != groups.flatten().size) return@forEach
            val totals = GameEngine.totals(s)
            val winners = GameEngine.winners(s)
            val place = StatsEngine.placeOf(s, totals)
            val lines = groups.map { g -> g.map { of(it).line(s.game) } }
            val teamRating = lines.map { l -> l.map { it.rating }.average() }
            val n = groups.size
            val kEff = StatsEngine.K / (n - 1)
            val delta = DoubleArray(n)
            for (i in 0 until n) for (j in i + 1 until n) {
                val score = StatsEngine.pairScore(place[i], place[j])
                val e = StatsEngine.expected(teamRating[i], teamRating[j])
                delta[i] += kEff * (score - e)
                delta[j] -= kEff * (score - e)
            }
            val sign = if (GameEngine.highWins(s)) 1 else -1
            val t = StatsEngine.time(s)
            groups.forEachIndexed { i, people ->
                val result = when {
                    winners.size == 1 && winners[0] == i -> 1
                    winners.isEmpty() || i in winners -> 0
                    else -> -1
                }
                people.forEachIndexed { k, name ->
                    val rec = of(name)
                    val line = lines[i][k]
                    line.games++
                    when (result) { 1 -> line.wins++; 0 -> line.draws++; else -> line.losses++ }
                    line.bestScore = maxOf(line.bestScore, totals[i])
                    if (n == 2) { line.pointsFor += totals[i] * sign; line.pointsAgainst += totals[1 - i] * sign }
                    line.rating += delta[i]
                    line.history += t to line.rating
                    rec.sessions += s.id
                    if (s.game.isTeamGame) {
                        rec.teams[s.sides[i].name] = (rec.teams[s.sides[i].name] ?: 0) + 1
                        people.filter { it != name }.forEach { partner ->
                            val (g0, w0) = rec.partners[partner] ?: (0 to 0)
                            rec.partners[partner] = (g0 + 1) to (w0 + if (result == 1) 1 else 0)
                        }
                    }
                }
            }
        }
        return out
    }

    fun leaderboard(all: Map<String, PersonRecord>, game: GameType?): List<PersonRecord> = when {
        game != null -> all.values.filter { (it.byGame[game]?.games ?: 0) > 0 }
            .sortedWith(compareByDescending<PersonRecord> { it.byGame[game]!!.rating }.thenByDescending { it.byGame[game]!!.wins }.thenBy { it.name })
        else -> all.values.filter { it.totalGames > 0 }
            .sortedWith(compareByDescending<PersonRecord> { overall(it) }.thenByDescending { it.totalWins }.thenBy { it.name })
    }

    /** Overall strength: card-game ratings averaged by games played. */
    fun overall(r: PersonRecord): Double {
        val lines = r.byGame.values.filter { it.games > 0 }
        if (lines.isEmpty()) return StatsEngine.START
        return lines.sumOf { it.rating * it.games } / lines.sumOf { it.games }
    }
}
