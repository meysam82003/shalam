package com.meysam.divanemtiaz

import android.app.Dialog
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

/** One draft rendered with the real screens and ad renderer, against disposable example data. */
class AdPreview(private val draft: JSONObject, var media: File?) {
    val placement: String = draft.optString("placement")
    var ad: DirectAd = DirectAd.from(draft)
        private set
    val theme: String = draft.optString("theme")
    val fullscreen: Boolean get() = placement == "between_games" || placement == "rewarded_offer"
    val pointsDialog get() = draft.optString("page") == "panto_points"
    val sample: Boolean = draft.optBoolean("sample")
    val videoSource: String? = draft.optJSONObject("media")?.optString("preview_source")?.takeIf { it.isNotBlank() }
    internal var dialog: Dialog? = null
    fun interface MediaBoundsListener { fun changed(width: Int, height: Int) }
    var mediaBoundsListener: MediaBoundsListener? = null
    fun campaigns(): List<DirectAd> {
        val count = if (sample && placement == "home_carousel") draft.optInt("sample_count", 1).coerceIn(1, 20) else 1
        return List(count) { i -> if (i == 0) ad else ad.copy(id = ad.id + i, cropX = i.toFloat() / (count - 1)) }
    }
    val rewarded: Boolean get() = placement == "rewarded_offer"

    internal fun setStyle(cropX: Int, cropY: Int, radius: Int) {
        ad = ad.copy(cropX = cropX.coerceIn(0, 100) / 100f, cropY = cropY.coerceIn(0, 100) / 100f,
            cornerRadius = radius.coerceIn(0, 32))
    }

    internal fun trackMediaBounds(view: View): View {
        val listener = mediaBoundsListener ?: return view
        view.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            val density = view.resources.displayMetrics.density
            if (right > left && bottom > top) {
                listener.changed(((right - left) / density).roundToInt(), ((bottom - top) / density).roundToInt())
            }
        }
        return view
    }

    internal fun setMediaDimensions(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val media = draft.optJSONObject("media") ?: return
        media.put("width", width).put("height", height)
        ad = DirectAd.from(draft)
    }

    private fun sample(game: GameType, index: Int, finished: Boolean): GameSession {
        val id = 1_792_000_000_000L - index * 86_400_000L
        val sides = listOf(Side("شاهین", 0, listOf("آرین", "نیلوفر")), Side("سرو", 1, listOf("سام", "رها")))
        val players = if (game == GameType.DOLO) sides + Side("باران", 2) + Side("دریا", 3) else sides
        val scores = when (game) {
            GameType.SHALAM -> listOf(120, 45)
            GameType.DOLO -> listOf(7, 6, 5, 4)
            else -> listOf(7, 6)
        }
        return GameSession(id, game, players, listOf(Round(RoundKind.FIXED, scores), Round(RoundKind.FIXED, scores)),
            GameRules(), finished = finished, endedAt = id.takeIf { finished })
    }

    internal fun repository(): GameRepository {
        val values = mutableMapOf<String, String>()
        val repo = GameRepository(object : KeyValueStore {
            override fun get(key: String): String? = values[key]
            override fun write(changes: Map<String, String?>) {
                changes.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
            }
        })
        repeat(6) { index -> repo.save(sample(GameType.values()[index % 4], index + 1, finished = true)) }
        repo.save(sample(GameType.SHALAM, 0, finished = false))
        return repo
    }

    internal fun screen(host: MainActivity): Screen {
        val page = when (placement) {
            "history_inline" -> "history"
            "hub_inline", "result_bottom", "sticky_top", "sticky_bottom" -> draft.optString("page").ifBlank { if (placement == "result_bottom") "result" else "home" }
            "ranking_inline" -> "ranking"
            "settings_bottom" -> "settings"
            "referee_idle" -> draft.optString("page").ifBlank { "referee" }
            "between_games" -> draft.optString("page").ifBlank { "referee" }
            else -> "home"
        }
        val scoreGame = GameType.values().firstOrNull { page == "${it.key}_board" || page == "${it.key}_result" }
        if (scoreGame != null) {
            val finished = page.endsWith("_result")
            val session = sample(scoreGame, 0, finished)
            return if (finished) ResultScreen(host, session) else host.boardFor(session)
        }
        return when (page) {
            "game_setup", "shalam_setup" -> SetupScreen(host, GameType.SHALAM)
            "menfi_setup" -> SetupScreen(host, GameType.MENFI)
            "hezartaii_setup" -> SetupScreen(host, GameType.HEZARTAII)
            "dolo_setup" -> SetupScreen(host, GameType.DOLO)
            "panto_setup" -> PantoSetupScreen(host)
            "panto_category", "panto_points", "panto_result" -> {
                val match = PantoEngine.create(1_792_000_000_000L, PantoMode.NORMAL,
                    listOf(PantoTeam("شاهین", points = 12), PantoTeam("سرو", points = 8)), 3, null)
                match.finished = page == "panto_result"
                host.panto.save(match)
                if (match.finished) PantoResultScreen(host, match.id) else PantoCategoryScreen(host, match.id)
            }
            "history" -> HistoryScreen(host)
            "ranking" -> RankingScreen(host)
            "settings" -> SettingsScreen(host)
            "shop" -> ProScreen(host)
            "result" -> ResultScreen(host, sample(GameType.SHALAM, 1, finished = true))
            "spy_result" -> {
                val match = SpyGame(1_792_000_000_000L).apply {
                    players += listOf("آرین", "نیلوفر", "سام", "رها")
                    spies.add(2)
                    word = "کتابخانه"
                    accused = 2
                    outcome = SpyOutcome.FOUND
                    finished = true
                }
                host.spy.save(match)
                SpyResultScreen(host, match.id)
            }
            "referee", "panto_board" -> {
                val game = if (page == "panto_board") "panto" else draft.optString("game")
                if (game == "panto") {
                    val match = PantoMatch(1_792_000_000_000L)
                    match.teams += PantoTeam("شاهین", points = 12)
                    match.teams += PantoTeam("سرو", points = 8)
                    host.panto.save(match)
                    PantoBoardScreen(host, match.id)
                } else host.boardFor(sample(GameType.fromKey(game), 0, finished = false))
            }
            "mafia" -> MafiaHomeScreen(host)
            "panto", "hub" -> PantoHomeScreen(host)
            "spy" -> SpyHomeScreen(host)
            "people", "players" -> PlayersScreen(host)
            "leagues" -> LeagueListScreen(host)
            "about" -> AboutScreen(host)
            else -> HomeScreen(host)
        }
    }

    /** Keep real scrolling and ad controls available while isolating actions on the sample screen. */
    internal fun prepare(view: View) {
        var adView: View? = null
        fun walk(child: View) {
            if (child.tag == AdEngine.AD_VIEW_TAG) {
                adView = child
                return
            }
            child.setOnClickListener(null)
            child.isClickable = false
            child.setOnLongClickListener(null)
            child.isLongClickable = false
            if (child is ViewGroup) for (i in 0 until child.childCount) walk(child.getChildAt(i))
        }
        walk(view)
        if (placement == "home_carousel" || pointsDialog || draft.optString("page") == "panto_category") return
        val ad = adView ?: return
        ad.post {
            var offset = ad.top
            var parent = ad.parent
            while (parent is View && parent !is ScrollView) {
                offset += parent.top
                parent = (parent as View).parent
            }
            (parent as? ScrollView)?.scrollTo(0, (offset - 16).coerceAtLeast(0))
        }
    }

    companion object {
        const val EXTRA = "com.meysam.divan.AD_PREVIEW"
        const val ACTION = "com.meysam.divan.PREVIEW_AD"
    }
}
