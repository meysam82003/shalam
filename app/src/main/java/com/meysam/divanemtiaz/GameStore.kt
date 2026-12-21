package com.meysam.divanemtiaz

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

interface KeyValueStore {
    fun get(key: String): String?

    /** Applies every change in one transaction; a null value removes the key. */
    fun write(changes: Map<String, String?>)
}

class PrefsKeyValueStore(private val prefs: SharedPreferences) : KeyValueStore {
    override fun get(key: String): String? = prefs.getString(key, null)

    override fun write(changes: Map<String, String?>) {
        val editor = prefs.edit()
        changes.forEach { (key, value) -> if (value == null) editor.remove(key) else editor.putString(key, value) }
        editor.apply()
    }
}

/** Raw data written by earlier versions; it is only read, never modified or deleted. */
data class LegacyData(val v1History: String? = null, val v2History: String? = null, val v2Settings: String? = null) {
    companion object {
        val NONE = LegacyData()
    }
}

class GameRepository(private val kv: KeyValueStore, private val legacy: () -> LegacyData = { LegacyData.NONE }) {
    /** The underlying store, shared with the mafia narrator's own keys. */
    val store: KeyValueStore get() = kv

    private var migrated = false

    @Synchronized
    fun migrateIfNeeded() {
        if (migrated) return
        migrated = true
        if ((kv.get(KEY_SCHEMA)?.toIntOrNull() ?: 0) >= SCHEMA) return
        val data = legacy()
        val changes = linkedMapOf<String, String?>()
        val settings = data.v2Settings?.let { runCatching { LegacyCodec.settingsFromV2(JSONObject(it)) }.getOrNull() }
            ?: AppSettings()
        if (kv.get(KEY_SETTINGS) == null) changes[KEY_SETTINGS] = GameCodec.encodeSettings(settings).toString()
        val sessions = mutableListOf<GameSession>()
        data.v2History?.let { raw ->
            runCatching {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    array.optJSONObject(i)?.let { item ->
                        runCatching { LegacyCodec.sessionFromV2(item, settings) }.getOrNull()?.let(sessions::add)
                    }
                }
            }
        }
        data.v1History?.let { raw ->
            runCatching {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    array.optJSONObject(i)?.let { item ->
                        runCatching { LegacyCodec.sessionFromV1(item, settings) }.getOrNull()?.let { session ->
                            if (sessions.none { it.id == session.id }) sessions.add(session)
                        }
                    }
                }
            }
        }
        val existing = index().toMutableList()
        sessions.filter { kv.get(gameKey(it.id)) == null }.forEach { session ->
            changes[gameKey(session.id)] = GameCodec.encodeSession(session).toString()
            existing.add(session.id)
        }
        val ordered = existing.distinct().mapNotNull { id ->
            val updated = sessions.firstOrNull { it.id == id }?.updatedAt
                ?: kv.get(gameKey(id))?.let { runCatching { JSONObject(it).optLong("updatedAt", id) }.getOrNull() }
            updated?.let { id to it }
        }.sortedByDescending { it.second }.map { it.first }
        changes[KEY_INDEX] = JSONArray(ordered).toString()
        changes[KEY_SCHEMA] = SCHEMA.toString()
        kv.write(changes)
    }

    fun index(): List<Long> = kv.get(KEY_INDEX)?.let { raw ->
        runCatching {
            val array = JSONArray(raw)
            List(array.length()) { array.getLong(it) }
        }.getOrNull()
    } ?: emptyList()

    fun session(id: Long): GameSession? {
        migrateIfNeeded()
        return kv.get(gameKey(id))?.let { raw -> runCatching { GameCodec.decodeSession(JSONObject(raw)) }.getOrNull() }
    }

    fun sessions(): List<GameSession> {
        migrateIfNeeded()
        return index().mapNotNull { session(it) }.sortedByDescending { it.updatedAt }
    }

    fun latestUnfinished(): GameSession? = sessions().firstOrNull { !it.finished && it.rounds.isNotEmpty() }

    fun newSessionId(): Long {
        migrateIfNeeded()
        var id = System.currentTimeMillis()
        val used = index().toSet()
        while (id in used) id++
        return id
    }

    fun save(session: GameSession) {
        migrateIfNeeded()
        kv.write(sessionChanges(session))
    }

    private fun sessionChanges(session: GameSession): Map<String, String?> {
        val ids = index().filterNot { it == session.id }
        return mapOf(
            gameKey(session.id) to GameCodec.encodeSession(session).toString(),
            KEY_INDEX to JSONArray(listOf(session.id) + ids).toString()
        )
    }

    fun delete(id: Long) {
        migrateIfNeeded()
        kv.write(mapOf(gameKey(id) to null, KEY_INDEX to JSONArray(index().filterNot { it == id }).toString()))
    }

    fun clearHistory() {
        migrateIfNeeded()
        val changes = linkedMapOf<String, String?>()
        index().forEach { changes[gameKey(it)] = null }
        changes[KEY_INDEX] = JSONArray().toString()
        kv.write(changes)
    }

    fun settings(): AppSettings {
        migrateIfNeeded()
        return kv.get(KEY_SETTINGS)?.let { raw -> runCatching { GameCodec.decodeSettings(JSONObject(raw)) }.getOrNull() }
            ?: AppSettings()
    }

    fun saveSettings(settings: AppSettings) {
        kv.write(mapOf(KEY_SETTINGS to GameCodec.encodeSettings(settings).toString()))
    }

    fun leagueIndex(): List<Long> = kv.get(KEY_LEAGUES)?.let { raw ->
        runCatching {
            val array = JSONArray(raw)
            List(array.length()) { array.getLong(it) }
        }.getOrNull()
    } ?: emptyList()

    fun league(id: Long): League? =
        kv.get(leagueKey(id))?.let { raw -> runCatching { GameCodec.decodeLeague(JSONObject(raw)) }.getOrNull() }

    fun leagues(): List<League> = leagueIndex().mapNotNull { league(it) }.sortedByDescending { it.updatedAt }

    fun saveLeague(league: League, session: GameSession? = null) {
        if (session != null) migrateIfNeeded()
        val ids = leagueIndex().filterNot { it == league.id }
        kv.write(
            mapOf(
                leagueKey(league.id) to GameCodec.encodeLeague(league).toString(),
                KEY_LEAGUES to JSONArray(listOf(league.id) + ids).toString()
            ) + (session?.let(::sessionChanges) ?: emptyMap())
        )
    }

    /** Removes the league table only; its games stay in the history. */
    fun deleteLeague(id: Long) {
        kv.write(mapOf(leagueKey(id) to null, KEY_LEAGUES to JSONArray(leagueIndex().filterNot { it == id }).toString()))
    }

    /** Everything the user has: settings, teams and players, every game and every league. */
    fun exportBackup(app: String = "android"): JSONObject {
        migrateIfNeeded()
        return JSONObject().apply {
            put("format", BACKUP_FORMAT)
            put("version", 1)
            put("app", app)
            put("exportedAt", System.currentTimeMillis())
            put("settings", GameCodec.encodeSettings(settings()))
            put("rule_presets", RulePresetBook(kv).export())
            put("builder", BuilderBook(kv).backup())
            put("nard", NardBook(kv).backup())
            put("nardCups", NardCups(kv).backup())
            put("family",FamilyBook(kv).backup())
            put("sudoku",SudokuBook(kv).backup())
            put("clubs",ClubBook(kv).backup())
            put("courtResults", CourtBook(kv).backup())
            put("sevens",SevenBook(kv).backup())
            put("hezarDigital",HezarBook(kv).backup())
            put("doloDigital",DoloBook(kv).backup())
            put("doloLeagues",DoloLeagues(kv).backup())
            put("hezarLeagues",HezarLeagues(kv).backup())
            put("sevensLeagues",SevenLeagues(kv).backup())
            put("roster", GameCodec.encodeRoster(roster()))
            put("rankingHidden", JSONObject(hiddenRanks()))
            put("sessions", JSONArray().apply { sessions().forEach { put(GameCodec.encodeSession(it)) } })
            put("leagues", JSONArray().apply { leagues().forEach { put(GameCodec.encodeLeague(it)) } })
            // Gallery pictures of people, teams and leagues (small JPEGs), so they come back with the data.
            val photos = PhotoStore.export()
            if (photos.isNotEmpty()) put("photos", JSONObject().apply { photos.forEach { (k, v) -> put(k.toString(), v) } })
        }
    }

    data class BackupSummary(val sessions: Int, val leagues: Int, val roster: Int, val exportedAt: Long)

    fun inspectBackup(o: JSONObject): BackupSummary {
        require(o.optString("format") == BACKUP_FORMAT) { "not a backup" }
        return BackupSummary(
            o.optJSONArray("sessions")?.length() ?: 0,
            o.optJSONArray("leagues")?.length() ?: 0,
            o.optJSONArray("roster")?.length() ?: 0,
            o.optLong("exportedAt", 0L)
        )
    }

    data class ImportResult(val sessionsAdded: Int, val sessionsUpdated: Int, val leaguesAdded: Int, val rosterAdded: Int)

    /**
     * Merge (default): new games and leagues are added, a newer copy replaces an older one, teams
     * are united by name and settings stay. Replace: games, leagues and teams are cleared first and
     * the backup's settings are applied too.
     */
    fun importBackup(o: JSONObject, replace: Boolean): ImportResult {
        inspectBackup(o)
        migrateIfNeeded()
        val incomingSessions = o.optJSONArray("sessions")?.let { a -> List(a.length()) { a.optJSONObject(it) }.filterNotNull() } ?: emptyList()
        val incomingLeagues = o.optJSONArray("leagues")?.let { a -> List(a.length()) { a.optJSONObject(it) }.filterNotNull() } ?: emptyList()
        val sessions = incomingSessions.mapNotNull { runCatching { GameCodec.decodeSession(it) }.getOrNull() }
        val leagues = incomingLeagues.mapNotNull { runCatching { GameCodec.decodeLeague(it) }.getOrNull() }
        val roster = o.optJSONArray("roster")?.let { runCatching { GameCodec.decodeRoster(it) }.getOrNull() } ?: emptyList()
        val changes = linkedMapOf<String, String?>()
        if (replace) {
            index().forEach { changes[gameKey(it)] = null }
            leagueIndex().forEach { changes[leagueKey(it)] = null }
        }
        val gameIds = if (replace) mutableListOf() else index().toMutableList()
        var added = 0
        var updated = 0
        sessions.forEach { s ->
            val existing = if (replace) null else session(s.id)
            when {
                existing == null -> { added++; gameIds += s.id; changes[gameKey(s.id)] = GameCodec.encodeSession(s).toString() }
                s.updatedAt > existing.updatedAt -> { updated++; changes[gameKey(s.id)] = GameCodec.encodeSession(s).toString() }
            }
        }
        val leagueIds = if (replace) mutableListOf() else leagueIndex().toMutableList()
        var leaguesAdded = 0
        leagues.forEach { l ->
            val existing = if (replace) null else league(l.id)
            if (existing == null) { leaguesAdded++; leagueIds += l.id }
            if (existing == null || l.updatedAt > existing.updatedAt) changes[leagueKey(l.id)] = GameCodec.encodeLeague(l).toString()
        }
        val mergedRoster = if (replace) mutableListOf() else roster().toMutableList()
        var rosterAdded = 0
        roster.forEach { e ->
            if (mergedRoster.none { TeamIdentity.key(it) == TeamIdentity.key(e) }) {
                mergedRoster += e.copy(id = if (mergedRoster.any { it.id == e.id }) System.currentTimeMillis() + mergedRoster.size else e.id)
                rosterAdded++
            }
        }
        val allGames = (gameIds.distinct()).mapNotNull { id ->
            val raw = changes[gameKey(id)] ?: kv.get(gameKey(id)) ?: return@mapNotNull null
            id to runCatching { JSONObject(raw).optLong("updatedAt", id) }.getOrDefault(id)
        }.sortedByDescending { it.second }.map { it.first }
        changes[KEY_INDEX] = JSONArray(allGames).toString()
        changes[KEY_LEAGUES] = JSONArray(leagueIds.distinct()).toString()
        changes[KEY_ROSTER] = GameCodec.encodeRoster(mergedRoster).toString()
        if (replace) o.optJSONObject("settings")?.let { st ->
            runCatching { GameCodec.decodeSettings(st) }.getOrNull()?.let { changes[KEY_SETTINGS] = GameCodec.encodeSettings(it).toString() }
        }
        o.optJSONObject("rule_presets")?.let { incoming -> changes[RulePresetBook.KEY] = RulePresetBook.merge(RulePresetBook(kv).export(), incoming, replace).toString() }
        o.optJSONObject("builder")?.let { changes.putAll(BuilderBook(kv).restore(it)) }
        o.optJSONArray("nard")?.let { changes.putAll(NardBook(kv).merge(it)) }
        o.optJSONArray("nardCups")?.let { changes.putAll(NardCups(kv).restore(it,changes)) }
        o.optJSONArray("sudoku")?.let { changes.putAll(SudokuBook(kv).merge(it)) }
        o.optJSONArray("clubs")?.let { changes.putAll(ClubBook(kv).merge(it)) }
        o.optJSONArray("family")?.let { changes.putAll(FamilyBook(kv).merge(it)) }
        o.optJSONArray("courtResults")?.let { changes.putAll(CourtBook(kv).merge(it)) }
        o.optJSONArray("sevens")?.let { changes.putAll(SevenBook(kv).merge(it)) }
        o.optJSONArray("hezarDigital")?.let { changes.putAll(HezarBook(kv).merge(it)) }
        o.optJSONArray("doloDigital")?.let { changes.putAll(DoloBook(kv).merge(it)) }
        o.optJSONArray("doloLeagues")?.let { changes.putAll(DoloLeagues(kv).restore(it,changes)) }
        o.optJSONArray("hezarLeagues")?.let { changes.putAll(HezarLeagues(kv).restore(it,changes)) }
        o.optJSONArray("sevensLeagues")?.let { changes.putAll(SevenLeagues(kv).restore(it,changes)) }
        val hidden = if (replace) mutableMapOf() else hiddenRanks().toMutableMap()
        o.optJSONObject("rankingHidden")?.let { incoming ->
            incoming.keys().asSequence().forEach { key -> hidden[key] = incoming.optString(key) }
        }
        changes[KEY_RANKING_HIDDEN] = JSONObject(hidden).toString()
        kv.write(changes)
        o.optJSONObject("photos")?.let { p ->
            PhotoStore.import(p.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to p.optString(k) } }.toMap())
        }
        return ImportResult(added, updated, leaguesAdded, rosterAdded)
    }

    fun roster(): List<RosterEntry> = kv.get(KEY_ROSTER)?.let { raw ->
        runCatching { GameCodec.decodeRoster(JSONArray(raw)).distinctBy(TeamIdentity::key) }.getOrNull()
    } ?: emptyList()

    private var lastAvatarRoster: String? = null
    private var avatarRoster: List<RosterEntry> = emptyList()

    /** A deleted linked entry retains its last saved image. A custom game-only pick (-1) is kept as well. */
    fun currentAvatar(side: Side, team: Boolean? = null): Int {
        val source = kv.get(KEY_ROSTER)
        if (lastAvatarRoster != source) {
            avatarRoster = roster()
            lastAvatarRoster = source
        }
        if (side.rosterId != null) return avatarRoster.firstOrNull { it.id == side.rosterId && side.rosterId >= 0L }?.avatar ?: side.avatar
        val name = TeamIdentity.person(side.name)
        val key = TeamIdentity.key(side)
        return avatarRoster.singleOrNull { entry ->
            (team == null || team == entry.isTeam) &&
                if (entry.isTeam) key == TeamIdentity.key(entry)
                else side.members.size < 2 && name == TeamIdentity.person(entry.name)
        }?.avatar ?: side.avatar
    }

    fun saveRoster(entries: List<RosterEntry>) {
        kv.write(mapOf(KEY_ROSTER to GameCodec.encodeRoster(entries.distinctBy(TeamIdentity::key)).toString()))
    }

    fun hiddenRanks(): Map<String, String> {
        val stored = runCatching { JSONObject(kv.get(KEY_RANKING_HIDDEN) ?: "{}") }.getOrElse { JSONObject() }
        return stored.keys().asSequence().associateWith { stored.optString(it) }
    }

    fun hideRank(key: String, name: String) {
        kv.write(mapOf(KEY_RANKING_HIDDEN to JSONObject(hiddenRanks() + (key to name)).toString()))
    }

    fun restoreRank(key: String) {
        kv.write(mapOf(KEY_RANKING_HIDDEN to JSONObject(hiddenRanks() - key).toString()))
    }

    fun removeFromRoster(entry: RosterEntry) {
        val key = TeamIdentity.key(entry)
        val remaining = roster().filterNot { TeamIdentity.key(it) == key }
        kv.write(mapOf(
            KEY_ROSTER to GameCodec.encodeRoster(remaining).toString(),
            KEY_RANKING_HIDDEN to JSONObject(hiddenRanks() + (key to entry.name)).toString()
        ))
    }

    companion object {
        const val KEY_RANKING_HIDDEN = "ranking_hidden"
        const val SCHEMA = 3
        const val KEY_SCHEMA = "schema"
        const val KEY_INDEX = "index"
        const val KEY_SETTINGS = "settings"
        const val KEY_ROSTER = "roster"
        const val KEY_LEAGUES = "leagues"
        const val BACKUP_FORMAT = "divan-emtiaz-backup"
        fun gameKey(id: Long) = "game_$id"
        fun leagueKey(id: Long) = "league_$id"
    }
}

object GameStore {
    private const val PREFS_V3 = "divan_emtiaz_v3"
    private const val PREFS_V2 = "divan_emtiaz_v2"
    private const val PREFS_V1 = "divan_prefs"

    @Volatile private var instance: GameRepository? = null

    fun open(context: Context): GameRepository = instance ?: synchronized(this) {
        instance ?: run {
            val app = context.applicationContext ?: context
            GameRepository(PrefsKeyValueStore(app.getSharedPreferences(PREFS_V3, Context.MODE_PRIVATE))) {
                val v2 = app.getSharedPreferences(PREFS_V2, Context.MODE_PRIVATE)
                val v1 = app.getSharedPreferences(PREFS_V1, Context.MODE_PRIVATE)
                LegacyData(
                    v1History = v1.getString("history", null),
                    v2History = v2.getString("history_v2", null),
                    v2Settings = v2.getString("settings_v2", null)
                )
            }.also { instance = it }
        }
    }
}

object GameCodec {
    fun encodeSession(session: GameSession): JSONObject = JSONObject().apply {
        put("v", GameRepository.SCHEMA)
        put("id", session.id)
        put("game", session.game.key)
        put("finished", session.finished)
        put("updatedAt", session.updatedAt)
        put("elapsed", session.elapsedMs)
        session.endedAt?.let { put("endedAt", it) }
        put("label", session.label)
        if (session.leagueId != 0L) put("league", session.leagueId)
        session.leagueSideA?.let { put("leagueSideA", it) }
        session.menfiDeal?.let {
            put("menfiDeal", JSONArray(it.order))
            put("menfiSeats", JSONArray(it.seats))
        }
        put("sides", JSONArray().apply {
            session.sides.forEach { side -> put(encodeSide(side)) }
        })
        put("rules", encodeRules(session.rules))
        put("rounds", JSONArray().apply { session.rounds.forEach { put(encodeRound(it)) } })
        put("teamA", session.sides.getOrNull(0)?.name ?: "")
        put("teamB", session.sides.getOrNull(1)?.name ?: "")
        put("avatarA", session.sides.getOrNull(0)?.avatar ?: 0)
        put("avatarB", session.sides.getOrNull(1)?.avatar ?: 1)
        put("timestamp", session.updatedAt)
    }

    fun decodeSession(o: JSONObject): GameSession {
        val game = GameType.fromKey(o.optString("game"))
        val sidesJson = o.optJSONArray("sides")
        val sides = if (sidesJson != null && sidesJson.length() > 0) {
            List(sidesJson.length()) { i ->
                val s = sidesJson.optJSONObject(i) ?: JSONObject()
                Side(s.optString("name", "بازیکن ${i + 1}"), s.optInt("avatar", i), members(s), s.optLong("rosterId").takeIf { s.has("rosterId") })
            }
        } else {
            listOf(
                Side(o.optString("teamA", "تیم اول"), o.optInt("avatarA", 0)),
                Side(o.optString("teamB", "تیم دوم"), o.optInt("avatarB", 1))
            )
        }
        val roundsJson = o.optJSONArray("rounds") ?: JSONArray()
        val rounds = List(roundsJson.length()) { i -> decodeRound(roundsJson.optJSONObject(i) ?: JSONObject()) }
        val id = o.optLong("id", o.optLong("timestamp"))
        return GameSession(
            id = id,
            game = game,
            sides = sides,
            rounds = rounds,
            rules = o.optJSONObject("rules")?.let(::decodeRules) ?: GameRules(),
            finished = o.optBoolean("finished"),
            updatedAt = o.optLong("updatedAt", o.optLong("timestamp", id)),
            elapsedMs = o.optLong("elapsed", 0L),
            endedAt = if (o.has("endedAt")) o.optLong("endedAt") else null,
            label = o.optString("label", ""),
            leagueId = o.optLong("league", 0L),
            leagueSideA = o.optInt("leagueSideA", -1).takeIf { it in 0..1 },
            menfiDeal = o.optJSONArray("menfiDeal")?.let { a ->
                val seats = o.optJSONArray("menfiSeats")
                MenfiDeal.restore(List(a.length().coerceAtMost(5)) { a.optInt(it, -1) },
                    List((seats?.length() ?: 0).coerceAtMost(5)) { seats?.optInt(it, -1) ?: -1 })
            }
        )
    }

    fun encodeRound(r: Round): JSONObject = JSONObject().apply {
        put("k", r.kind.key)
        put("s", ints(r.scores))
        if (r.note.isNotEmpty()) put("n", r.note)
        if (r.contractTeam >= 0) put("ct", r.contractTeam)
        if (r.bid != 0) put("bid", r.bid)
        if (r.taken != 0) put("tk", r.taken)
        if (r.suit != Suit.NONE) put("su", r.suit)
        if (r.double != DoubleChoice.AUTO) put("db", r.double)
        if (r.numbers.isNotEmpty()) put("num", ints(r.numbers))
        if (r.outcome >= 0) put("oc", r.outcome)
        if (r.raw.isNotEmpty()) put("raw", ints(r.raw))
        if (r.dealerName.isNotBlank()) put("dealerName", r.dealerName)
        if (r.dealerTeam in 0..1) put("dealerTeam", r.dealerTeam)
        put("teamA", r.score(0))
        put("teamB", r.score(1))
    }

    fun decodeRound(o: JSONObject): Round {
        val scores = o.optJSONArray("s")?.let(::intList) ?: listOf(o.optInt("teamA"), o.optInt("teamB"))
        return Round(
            kind = RoundKind.fromKey(o.optString("k", RoundKind.FIXED.key)),
            scores = scores,
            note = o.optString("n", o.optString("note", "")),
            contractTeam = o.optInt("ct", -1),
            bid = o.optInt("bid", 0),
            taken = o.optInt("tk", 0),
            suit = o.optInt("su", Suit.NONE),
            double = o.optInt("db", DoubleChoice.AUTO),
            numbers = o.optJSONArray("num")?.let(::intList) ?: emptyList(),
            outcome = o.optInt("oc", -1),
            raw = o.optJSONArray("raw")?.let(::intList) ?: emptyList(),
            dealerName = o.optString("dealerName", ""),
            dealerTeam = o.optInt("dealerTeam", -1)
        )
    }

    fun encodeRules(rules: GameRules): JSONObject = JSONObject().apply {
        val s = rules.shalam
        put("shalam", JSONObject().apply {
            put("joker", s.joker)
            put("endPoint", s.endPoint)
            put("mode", encodeMode(s.mode))
            put("doubleType", s.doubleType)
            put("contractOnly", s.contractOnly)
            put("highLimitEnabled", s.highLimitEnabled)
            put("highLimit", s.highLimit)
            put("loserPointsAboveLimit", s.loserPointsAboveLimit)
            put("dealType", s.dealType)
        })
        put("menfi", JSONObject().apply {
            put("hands", rules.menfi.hands)
            put("hidden", rules.menfi.hidden)
            put("threeSuccess", rules.menfi.threeSuccess)
            put("threeFailure", rules.menfi.threeFailure)
            put("highWins", rules.menfi.highWins)
            put("scoring", rules.menfi.scoring)
            put("success", ints(rules.menfi.success))
            put("failure", ints(rules.menfi.failure))
            put("tieBreak", rules.menfi.tieBreak)
            put("tieExtraHands", rules.menfi.tieExtraHands)
            put("extraHands", rules.menfi.extraHands)
        })
        put("hezar", JSONObject().apply {
            put("target", rules.hezar.target)
            put("rounds", rules.hezar.rounds)
            put("zeroPenalty", rules.hezar.zeroPenalty)
        })
        put("dolo", encodeDolo(rules.dolo))
    }

    fun encodeDolo(d: DoloRules): JSONObject = JSONObject().apply {
        put("minUpTo4", d.minUpTo4)
        put("min5to6", d.min5to6)
        put("minFrom7", d.minFrom7)
        put("madeMultiplier", d.madeMultiplier)
        put("failMultiplier", d.failMultiplier)
        put("handsPerRound", d.handsPerRound)
        put("eliminateEvery", d.eliminateEvery)
        put("eliminateCount", d.eliminateCount)
        put("tieExtraHands", d.tieExtraHands)
        put("resetAfterElimination", d.resetAfterElimination)
    }

    fun decodeDolo(o: JSONObject?): DoloRules {
        val d = DoloRules()
        if (o == null) return d
        return DoloRules(
            minUpTo4 = o.optInt("minUpTo4", d.minUpTo4),
            min5to6 = o.optInt("min5to6", d.min5to6),
            minFrom7 = o.optInt("minFrom7", d.minFrom7),
            madeMultiplier = o.optInt("madeMultiplier", d.madeMultiplier),
            failMultiplier = o.optInt("failMultiplier", d.failMultiplier),
            handsPerRound = o.optInt("handsPerRound", d.handsPerRound),
            eliminateEvery = o.optInt("eliminateEvery", d.eliminateEvery),
            eliminateCount = o.optInt("eliminateCount", d.eliminateCount),
            tieExtraHands = o.optInt("tieExtraHands", d.tieExtraHands),
            resetAfterElimination = o.optBoolean("resetAfterElimination", d.resetAfterElimination)
        )
    }

    fun decodeRules(o: JSONObject): GameRules {
        val d = GameRules()
        val s = o.optJSONObject("shalam") ?: JSONObject()
        val joker = s.optBoolean("joker", d.shalam.joker)
        val mode = s.optJSONObject("mode")?.let { decodeMode(it, if (joker) ShalamModeRules.JOKER else ShalamModeRules.NO_JOKER) }
            ?: if (joker) ShalamModeRules.JOKER else ShalamModeRules.NO_JOKER
        val m = o.optJSONObject("menfi") ?: JSONObject()
        val h = o.optJSONObject("hezar") ?: JSONObject()
        return GameRules(
            shalam = ShalamRules(
                joker = joker,
                endPoint = s.optInt("endPoint", mode.defaultEndPoint),
                mode = mode,
                doubleType = s.optInt("doubleType", d.shalam.doubleType),
                contractOnly = s.optBoolean("contractOnly", d.shalam.contractOnly),
                highLimitEnabled = s.optBoolean("highLimitEnabled", d.shalam.highLimitEnabled),
                highLimit = s.optInt("highLimit", d.shalam.highLimit),
                loserPointsAboveLimit = s.optBoolean("loserPointsAboveLimit", d.shalam.loserPointsAboveLimit),
                dealType = s.optInt("dealType", d.shalam.dealType)
            ),
            menfi = MenfiRules(
                hands = m.optInt("hands", d.menfi.hands),
                hidden = m.optBoolean("hidden", d.menfi.hidden),
                threeSuccess = m.optInt("threeSuccess", d.menfi.threeSuccess),
                threeFailure = m.optInt("threeFailure", d.menfi.threeFailure),
                highWins = m.optBoolean("highWins", d.menfi.highWins),
                // Games saved before the scoring table existed keep their original scoring.
                scoring = m.optInt("scoring", MenfiScoring.LEGACY),
                success = MenfiScoring.normalize(m.optJSONArray("success")?.let(::intList), MenfiScoring.defaultSuccess),
                failure = MenfiScoring.normalize(m.optJSONArray("failure")?.let(::intList), MenfiScoring.defaultFailure),
                tieBreak = m.optBoolean("tieBreak", d.menfi.tieBreak),
                tieExtraHands = m.optInt("tieExtraHands", d.menfi.tieExtraHands),
                extraHands = m.optInt("extraHands", 0)
            ),
            hezar = HezarRules(
                target = h.optInt("target", d.hezar.target),
                rounds = h.optInt("rounds", d.hezar.rounds),
                zeroPenalty = h.optInt("zeroPenalty", d.hezar.zeroPenalty)
            ),
            dolo = decodeDolo(o.optJSONObject("dolo"))
        )
    }

    fun encodeMode(m: ShalamModeRules): JSONObject = JSONObject().apply {
        put("maxPoints", m.maxPoints)
        put("collectAll", m.collectAll)
        put("collectAllCustom", m.collectAllCustom)
        put("doubleLimit", m.doubleLimit)
        put("maxBidIsShelem", m.maxBidIsShelem)
        put("shelemMode", m.shelemMode)
        put("shelemContractor", m.shelemContractor)
        put("shelemOpponent", m.shelemOpponent)
        put("endWithDiff", m.endWithDiff)
        put("endDiff", m.endDiff)
        put("doubleShelemMode", m.doubleShelemMode)
        put("doubleShelemWin", m.doubleShelemWin)
        put("doubleShelemLose", m.doubleShelemLose)
        put("defaultEndPoint", m.defaultEndPoint)
    }

    fun decodeMode(o: JSONObject, d: ShalamModeRules): ShalamModeRules = ShalamModeRules(
        maxPoints = o.optInt("maxPoints", d.maxPoints),
        collectAll = o.optInt("collectAll", d.collectAll),
        collectAllCustom = o.optInt("collectAllCustom", d.collectAllCustom),
        doubleLimit = o.optInt("doubleLimit", d.doubleLimit),
        maxBidIsShelem = o.optBoolean("maxBidIsShelem", d.maxBidIsShelem),
        shelemMode = o.optInt("shelemMode", d.shelemMode),
        shelemContractor = o.optInt("shelemContractor", d.shelemContractor),
        shelemOpponent = o.optInt("shelemOpponent", d.shelemOpponent),
        endWithDiff = o.optBoolean("endWithDiff", d.endWithDiff),
        endDiff = o.optInt("endDiff", d.endDiff),
        doubleShelemMode = o.optInt("doubleShelemMode", d.doubleShelemMode),
        doubleShelemWin = o.optInt("doubleShelemWin", d.doubleShelemWin),
        doubleShelemLose = o.optInt("doubleShelemLose", d.doubleShelemLose),
        defaultEndPoint = o.optInt("defaultEndPoint", d.defaultEndPoint)
    )

    fun encodeSettings(s: AppSettings): JSONObject = JSONObject().apply {
        put("v", GameRepository.SCHEMA)
        put("general", JSONObject().apply {
            put("haptic", s.general.haptic)
            put("keepScreenAwake", s.general.keepScreenAwake)
            put("animations", s.general.animations)
            put("persianDigits", s.general.persianDigits)
            put("largeText", s.general.largeText)
            put("defaultTeam1", s.general.defaultTeam1)
            put("defaultTeam2", s.general.defaultTeam2)
            put("uiScale", s.general.uiScale)
            put("theme", s.general.theme)
            put("paletteGeometry", s.general.paletteGeometry)
        })
        put("shalam", JSONObject().apply {
            put("dealType", s.shalam.dealType)
            put("doubleType", s.shalam.doubleType)
            put("contractOnly", s.shalam.contractOnly)
            put("highLimitEnabled", s.shalam.highLimitEnabled)
            put("highLimit", s.shalam.highLimit)
            put("loserPointsAboveLimit", s.shalam.loserPointsAboveLimit)
            put("keyboardInput", s.shalam.keyboardInput)
            put("defaultJoker", s.shalam.defaultJoker)
            put("noJoker", encodeMode(s.shalam.noJoker))
            put("joker", encodeMode(s.shalam.joker))
        })
        put("menfi", JSONObject().apply {
            put("hands", s.menfi.hands)
            put("hidden", s.menfi.hidden)
            put("highWins", s.menfi.highWins)
            put("success", ints(s.menfi.success))
            put("failure", ints(s.menfi.failure))
            put("tieBreak", s.menfi.tieBreak)
            put("tieExtraHands", s.menfi.tieExtraHands)
        })
        put("hezar", JSONObject().apply {
            put("target", s.hezar.target)
            put("rounds", s.hezar.rounds)
            put("zeroPenalty", s.hezar.zeroPenalty)
            put("players", s.hezar.players)
            put("cardLow", s.hezar.cards.low)
            put("cardHigh", s.hezar.cards.high)
            put("cardAce", s.hezar.cards.ace)
            put("cardJoker", s.hezar.cards.joker)
        })
        put("dolo", encodeDolo(s.dolo.rules).put("players", s.dolo.players))
        put("deck", JSONObject().apply {
            put("decks", s.deck.decks)
            put("jokers", s.deck.jokers)
            put("handSize", s.deck.handSize)
            put("firstPacket", s.deck.firstPacket)
            put("nextPacket", s.deck.nextPacket)
            put("shortAllowance", s.deck.shortAllowance)
            put("doloCards", s.deck.doloCards)
            put("autoHand", s.deck.autoHand)
            put("customTotalEnabled", s.deck.customTotalEnabled)
            put("customTotal", s.deck.customTotal)
        })
        put("league", encodeLeagueConfig(s.league))
    }

    fun encodeLeagueConfig(c: LeagueSettings): JSONObject = JSONObject().apply {
        put("format", c.format)
        put("winsNeeded", c.winsNeeded)
        put("pointsWin", c.pointsWin)
        put("pointsDraw", c.pointsDraw)
        put("pointsLoss", c.pointsLoss)
        put("doubleRoundRobin", c.doubleRoundRobin)
        put("finalAfterTable", c.finalAfterTable)
    }

    fun decodeLeagueConfig(o: JSONObject?): LeagueSettings {
        val d = LeagueSettings()
        if (o == null) return d
        return LeagueSettings(
            format = o.optInt("format", d.format),
            winsNeeded = o.optInt("winsNeeded", d.winsNeeded),
            pointsWin = o.optInt("pointsWin", d.pointsWin),
            pointsDraw = o.optInt("pointsDraw", d.pointsDraw),
            pointsLoss = o.optInt("pointsLoss", d.pointsLoss),
            doubleRoundRobin = o.optBoolean("doubleRoundRobin", d.doubleRoundRobin),
            finalAfterTable = o.optBoolean("finalAfterTable", d.finalAfterTable)
        )
    }

    fun encodeLeague(l: League): JSONObject = JSONObject().apply {
        put("id", l.id)
        put("name", l.name)
        put("game", l.game.key)
        put("format", l.format)
        put("updatedAt", l.updatedAt)
        put("finished", l.finished)
        put("avatar", l.avatar)
        put("pastGames", JSONArray(l.pastGames))
        put("config", encodeLeagueConfig(l.config))
        put("rules", encodeRules(l.rules))
        put("teams", JSONArray().apply { l.teams.forEach { put(encodeSide(it)) } })
        put("matches", JSONArray().apply {
            l.matches.forEach { m ->
                put(JSONObject().apply {
                    put("id", m.id)
                    put("stage", m.stage)
                    put("a", m.teamA)
                    put("b", m.teamB)
                    put("fa", m.feederA)
                    put("fb", m.feederB)
                    put("wins", m.winsNeeded)
                    put("final", m.isFinal)
                    put("games", JSONArray().apply { m.games.forEach { put(it) } })
                })
            }
        })
    }

    fun decodeLeague(o: JSONObject): League {
        val teamsJson = o.optJSONArray("teams") ?: JSONArray()
        val matchesJson = o.optJSONArray("matches") ?: JSONArray()
        val id = o.optLong("id")
        return League(
            id = id,
            name = o.optString("name", "لیگ"),
            game = GameType.fromKey(o.optString("game")),
            teams = List(teamsJson.length()) { i ->
                val t = teamsJson.optJSONObject(i) ?: JSONObject()
                Side(t.optString("name", "تیم ${i + 1}"), t.optInt("avatar", i), members(t), t.optLong("rosterId").takeIf { t.has("rosterId") })
            },
            rules = o.optJSONObject("rules")?.let(::decodeRules) ?: GameRules(),
            format = o.optInt("format", LeagueFormat.KNOCKOUT),
            config = decodeLeagueConfig(o.optJSONObject("config")),
            matches = List(matchesJson.length()) { i ->
                val m = matchesJson.optJSONObject(i) ?: JSONObject()
                val games = m.optJSONArray("games") ?: JSONArray()
                LeagueMatch(
                    id = m.optInt("id", i + 1),
                    stage = m.optInt("stage", 1),
                    teamA = m.optInt("a", -1),
                    teamB = m.optInt("b", -1),
                    feederA = m.optInt("fa", -1),
                    feederB = m.optInt("fb", -1),
                    winsNeeded = m.optInt("wins", 1),
                    games = List(games.length()) { games.optLong(it) },
                    isFinal = m.optBoolean("final", false)
                )
            },
            updatedAt = o.optLong("updatedAt", id),
            finished = o.optBoolean("finished", false),
            avatar = o.optInt("avatar", -1),
            pastGames = o.optJSONArray("pastGames")?.let { a -> List(a.length()) { a.optLong(it) } }.orEmpty()
        )
    }

    fun decodeSettings(o: JSONObject): AppSettings {
        val d = AppSettings()
        val g = o.optJSONObject("general") ?: JSONObject()
        val s = o.optJSONObject("shalam") ?: JSONObject()
        val m = o.optJSONObject("menfi") ?: JSONObject()
        val h = o.optJSONObject("hezar") ?: JSONObject()
        return AppSettings(
            general = GeneralSettings(
                haptic = g.optBoolean("haptic", d.general.haptic),
                keepScreenAwake = g.optBoolean("keepScreenAwake", d.general.keepScreenAwake),
                animations = g.optBoolean("animations", d.general.animations),
                persianDigits = g.optBoolean("persianDigits", d.general.persianDigits),
                largeText = g.optBoolean("largeText", d.general.largeText),
                defaultTeam1 = g.optString("defaultTeam1", d.general.defaultTeam1),
                defaultTeam2 = g.optString("defaultTeam2", d.general.defaultTeam2),
                uiScale = g.optInt("uiScale", d.general.uiScale),
                theme = g.optString("theme", d.general.theme),
                paletteGeometry = g.optString("paletteGeometry", d.general.paletteGeometry)
            ),
            shalam = ShalamSettings(
                dealType = s.optInt("dealType", d.shalam.dealType),
                doubleType = s.optInt("doubleType", d.shalam.doubleType),
                contractOnly = s.optBoolean("contractOnly", d.shalam.contractOnly),
                highLimitEnabled = s.optBoolean("highLimitEnabled", d.shalam.highLimitEnabled),
                highLimit = s.optInt("highLimit", d.shalam.highLimit),
                loserPointsAboveLimit = s.optBoolean("loserPointsAboveLimit", d.shalam.loserPointsAboveLimit),
                keyboardInput = s.optBoolean("keyboardInput", d.shalam.keyboardInput),
                defaultJoker = s.optBoolean("defaultJoker", d.shalam.defaultJoker),
                noJoker = s.optJSONObject("noJoker")?.let { decodeMode(it, ShalamModeRules.NO_JOKER) } ?: ShalamModeRules.NO_JOKER,
                joker = s.optJSONObject("joker")?.let { decodeMode(it, ShalamModeRules.JOKER) } ?: ShalamModeRules.JOKER
            ),
            menfi = MenfiSettings(
                hands = m.optInt("hands", d.menfi.hands),
                hidden = m.optBoolean("hidden", d.menfi.hidden),
                highWins = m.optBoolean("highWins", d.menfi.highWins),
                success = MenfiScoring.normalize(m.optJSONArray("success")?.let(::intList), MenfiScoring.defaultSuccess),
                failure = MenfiScoring.normalize(m.optJSONArray("failure")?.let(::intList), MenfiScoring.defaultFailure),
                tieBreak = m.optBoolean("tieBreak", d.menfi.tieBreak),
                tieExtraHands = m.optInt("tieExtraHands", d.menfi.tieExtraHands)
            ),
            hezar = HezarSettings(
                target = h.optInt("target", d.hezar.target),
                rounds = h.optInt("rounds", d.hezar.rounds),
                zeroPenalty = h.optInt("zeroPenalty", d.hezar.zeroPenalty),
                players = h.optInt("players", d.hezar.players),
                cards = CardValues(
                    low = h.optInt("cardLow", d.hezar.cards.low),
                    high = h.optInt("cardHigh", d.hezar.cards.high),
                    ace = h.optInt("cardAce", d.hezar.cards.ace),
                    joker = h.optInt("cardJoker", d.hezar.cards.joker)
                )
            ),
            dolo = o.optJSONObject("dolo").let { dj -> DoloSettings(decodeDolo(dj), dj?.optInt("players", d.dolo.players) ?: d.dolo.players) },
            deck = o.optJSONObject("deck").let { k ->
                if (k == null) d.deck else DeckSettings(
                    decks = k.optInt("decks", d.deck.decks),
                    jokers = k.optInt("jokers", d.deck.jokers),
                    handSize = k.optInt("handSize", d.deck.handSize),
                    firstPacket = k.optInt("firstPacket", d.deck.firstPacket),
                    nextPacket = k.optInt("nextPacket", d.deck.nextPacket),
                    shortAllowance = k.optInt("shortAllowance", d.deck.shortAllowance),
                    doloCards = k.optInt("doloCards", d.deck.doloCards),
                    autoHand = k.optBoolean("autoHand", d.deck.autoHand),
                    customTotalEnabled = k.optBoolean("customTotalEnabled", d.deck.customTotalEnabled),
                    customTotal = k.optInt("customTotal", d.deck.customTotal)
                )
            },
            league = decodeLeagueConfig(o.optJSONObject("league"))
        )
    }

    fun encodeRoster(entries: List<RosterEntry>): JSONArray = JSONArray().apply {
        entries.forEach { e ->
            put(JSONObject().put("id", e.id).put("name", e.name).put("avatar", e.avatar).put("team", e.isTeam).apply {
                if (e.members.isNotEmpty()) put("members", JSONArray(e.members))
            })
        }
    }

    fun decodeRoster(array: JSONArray): List<RosterEntry> = List(array.length()) { i ->
        val o = array.optJSONObject(i) ?: JSONObject()
        RosterEntry(o.optLong("id", i.toLong()), o.optString("name"), o.optInt("avatar", 0), o.optBoolean("team", true), members(o))
    }.filter { it.name.isNotBlank() }

    private fun ints(values: List<Int>): JSONArray = JSONArray().apply { values.forEach { put(it) } }

    private fun encodeSide(side: Side): JSONObject = JSONObject().put("name", side.name).put("avatar", side.avatar).apply {
        if (side.members.isNotEmpty()) put("members", JSONArray(side.members))
        side.rosterId?.let { put("rosterId", it) }
    }

    private fun members(o: JSONObject): List<String> =
        o.optJSONArray("members")?.let { a -> List(a.length()) { a.optString(it) }.filter { it.isNotBlank() } } ?: emptyList()

    private fun intList(array: JSONArray): List<Int> = List(array.length()) { array.optInt(it) }
}

/** Converts data saved by versions 1 and 2 without changing any recorded score. */
object LegacyCodec {
    fun settingsFromV2(o: JSONObject): AppSettings {
        val d = AppSettings()
        val endDifference = o.optInt("shalamEndDifference", 0)
        val target = o.optInt("shalamTarget", 1650)
        var noJoker = ShalamModeRules.NO_JOKER
        var joker = ShalamModeRules.JOKER
        if (endDifference > 0) {
            noJoker = noJoker.copy(endWithDiff = true, endDiff = endDifference)
            joker = joker.copy(endWithDiff = true, endDiff = endDifference)
        }
        if (target != 1650) noJoker = noJoker.copy(defaultEndPoint = roundToFive(target.coerceIn(400, 2800)))
        if (o.optInt("shalamValue", 330) == 400) {
            noJoker = noJoker.copy(shelemMode = ShelemMode.CUSTOM, shelemContractor = 400, shelemOpponent = 0)
        }
        return d.copy(
            general = d.general.copy(
                haptic = o.optBoolean("haptic", d.general.haptic),
                keepScreenAwake = o.optBoolean("keepScreenAwake", d.general.keepScreenAwake),
                persianDigits = o.optBoolean("persianDigits", d.general.persianDigits),
                largeText = o.optBoolean("largeText", d.general.largeText)
            ),
            shalam = d.shalam.copy(
                contractOnly = o.optBoolean("shalamAwardContractOnly", false),
                defaultJoker = o.optBoolean("shalamWithJoker", false),
                doubleType = if (o.optBoolean("shalamAskDouble", true)) DoubleType.ASK else DoubleType.NEGATIVE,
                noJoker = noJoker,
                joker = joker
            ),
            menfi = d.menfi.copy(
                hands = o.optInt("menfiHands", d.menfi.hands),
                hidden = o.optBoolean("menfiHiddenUntilReveal", d.menfi.hidden)
            ),
            hezar = d.hezar.copy(
                rounds = o.optInt("hezartaiiRounds", d.hezar.rounds),
                zeroPenalty = o.optInt("hezartaiiZeroPenalty", d.hezar.zeroPenalty),
                players = 2
            )
        )
    }

    fun sessionFromV2(o: JSONObject, settings: AppSettings): GameSession {
        val game = GameType.fromKey(o.optString("game"))
        val roundsJson = o.optJSONArray("rounds") ?: JSONArray()
        val rounds = List(roundsJson.length()) { i ->
            val r = roundsJson.optJSONObject(i) ?: JSONObject()
            val a = r.optInt("teamA")
            val b = r.optInt("teamB")
            val sourceA = if (r.has("sourceA")) r.optInt("sourceA") else null
            val sourceB = if (r.has("sourceB")) r.optInt("sourceB") else null
            val contract = if (r.has("contract")) r.optString("contract") else null
            val contractTeam = if (r.has("contractTeam")) r.optInt("contractTeam") - 1 else -1
            var note = r.optString("note")
            if (game == GameType.SHALAM && contract != null && contractTeam in 0..1 && !note.contains(contract)) {
                note = if (note.isBlank()) contract else "$note • $contract"
            }
            val numbers = if (game == GameType.MENFI && sourceA != null && sourceB != null) listOf(sourceA, sourceB) else emptyList()
            val legacyMenfi = MenfiRules(scoring = MenfiScoring.LEGACY)
            val outcome = if (numbers.size == 2 && numbers.all { it in MenfiEngine.readyNumbers }) {
                MenfiEngine.outcomes(numbers[0], numbers[1], legacyMenfi).firstOrNull { it.teamAScore == a && it.teamBScore == b }?.index ?: -1
            } else -1
            Round(
                kind = RoundKind.FIXED,
                scores = listOf(a, b),
                note = note,
                contractTeam = contractTeam,
                numbers = numbers,
                outcome = outcome,
                raw = if (game == GameType.HEZARTAII && sourceA != null && sourceB != null) listOf(sourceA, sourceB) else emptyList()
            )
        }
        val id = o.optLong("id", o.optLong("timestamp"))
        return GameSession(
            id = id,
            game = game,
            sides = listOf(
                Side(o.optString("teamA", "تیم اول"), o.optInt("avatarA", 0)),
                Side(o.optString("teamB", "تیم دوم"), o.optInt("avatarB", 1))
            ),
            rounds = rounds,
            rules = legacyRules(game, settings),
            finished = o.optBoolean("finished"),
            updatedAt = o.optLong("timestamp", id),
            label = "نسخهٔ ۲"
        )
    }

    fun sessionFromV1(o: JSONObject, settings: AppSettings): GameSession {
        val game = GameType.fromKey(o.optString("game"))
        val timestamp = o.optLong("timestamp")
        val hands = o.optInt("rounds", 0)
        return GameSession(
            id = timestamp,
            game = game,
            sides = listOf(
                Side(o.optString("teamA", "تیم اول"), o.optInt("avatarA", 0)),
                Side(o.optString("teamB", "تیم دوم"), o.optInt("avatarB", 1))
            ),
            rounds = listOf(
                Round(
                    kind = RoundKind.FIXED,
                    scores = listOf(o.optInt("scoreA"), o.optInt("scoreB")),
                    note = "جمع ثبت‌شده در نسخهٔ ۱ • $hands دست"
                )
            ),
            rules = legacyRules(game, settings),
            finished = true,
            updatedAt = timestamp,
            label = "نسخهٔ ۱"
        )
    }

    /** Earlier versions ranked «منفی» by the lowest total; migrated games keep that meaning. */
    private fun legacyRules(game: GameType, settings: AppSettings): GameRules {
        val rules = settings.rulesFor(game, withJoker = false)
        return rules.copy(menfi = rules.menfi.copy(highWins = false, scoring = MenfiScoring.LEGACY))
    }

    private fun roundToFive(value: Int): Int = (value / 5) * 5
}
