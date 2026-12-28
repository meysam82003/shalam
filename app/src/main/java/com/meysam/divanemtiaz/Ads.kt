package com.meysam.divanemtiaz

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.VideoView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.math.pow

/*
 * Ads for free users, always labelled «تبلیغات». Live scoring uses a separate inactivity placement.
 * Pro users get nothing: no ad is chosen, no image is downloaded and the ad network is never started.
 */

data class AdCreative(val url: String, val kind: String, val sha: String, val mime: String, val size: Long, val portrait: Boolean) {
    companion object {
        fun from(media: JSONObject) = AdCreative(
            media.optString("url"), media.optString("kind"), media.optString("sha256"), media.optString("mime"), media.optLong("size"),
            media.optInt("width") > 0 && media.optInt("height") > media.optInt("width") * 1.35
        )
    }
}

/** One direct ad from the panel. */
data class DirectAd(
    val id: Int, val format: String, val title: String, val body: String, val mediaUrl: String?, val mediaKind: String?, val mediaSha: String?,
    val target: String?, val cta: String?, val bg: Int, val fg: Int, val accent: Int, val closable: Boolean, val dailyCap: Int?,
    val minIntervalSec: Int, val priority: Int, val placements: List<String>, val endsAt: Long?,
    val closeDelaySeconds: Int = 5, val rewardSeconds: Int = 30, val mediaMime: String? = null,
    val placementSizes: Map<String, AdSize> = emptyMap(), val creativeUrl: String? = null, val portraitMedia: Boolean = false,
    val cropX: Float = .5f, val cropY: Float = .5f, val slideSeconds: Int? = null, val weight: Int = 1,
    val internalBrowser: Boolean = false, val pages: Set<String> = emptySet(),
    val mediaSize: Long = 0, val creatives: List<AdCreative> = emptyList(), val groupOrder: Int = Int.MAX_VALUE,
    val startMinute: Int = -1, val endMinute: Int = -1, val offsetMinutes: Int = 0, val cornerRadius: Int? = null,
    val excludedPages: Set<String> = emptySet()
) {
    val slideKey: Pair<Int, String?> get() = id to mediaSha

    fun slides(): List<DirectAd> = if (creatives.isEmpty()) listOf(this) else creatives.map { creative ->
        copy(mediaUrl = creative.url, mediaKind = creative.kind, mediaSha = creative.sha, mediaMime = creative.mime,
            mediaSize = creative.size, portraitMedia = creative.portrait, creatives = emptyList())
    }

    fun insideHours(now: Long): Boolean {
        if (startMinute < 0 || endMinute < 0) return true
        val minute = (((now / 60L + offsetMinutes) % 1440 + 1440) % 1440).toInt()
        return if (startMinute < endMinute) minute in startMinute until endMinute else minute >= startMinute || minute < endMinute
    }

    companion object {
        private fun color(s: String?, d: Int): Int = runCatching { if (s != null && s.startsWith("#")) Color.parseColor(s) else d }.getOrDefault(d)

        fun from(j: JSONObject): DirectAd {
            val m = j.optJSONObject("media")
            val st = j.optJSONObject("style") ?: JSONObject()
            val pl = j.optJSONArray("placements") ?: JSONArray()
            val sizes = j.optJSONObject("placement_sizes")
            val placementSizes = mutableMapOf<String, AdSize>()
            sizes?.keys()?.forEach { key ->
                AdSize.from(sizes.optJSONObject(key))?.let { placementSizes[key] = it }
            }
            return DirectAd(
                j.optInt("id"), j.optString("format"), j.optString("title").takeIf { it != "null" }.orEmpty(), j.optString("body").takeIf { it != "null" }.orEmpty(),
                m?.optString("url"), m?.optString("kind"), m?.optString("sha256"),
                j.optString("target_url").takeIf { it.startsWith("http") || it.startsWith("divan://") }, j.optString("cta").takeIf { it.isNotBlank() && it != "null" },
                color(st.optString("bg", null), 0xFF1C2A4A.toInt()), color(st.optString("fg", null), Color.WHITE), color(st.optString("accent", null), 0xFFC39A4A.toInt()),
                j.optBoolean("closable", true), if (j.isNull("daily_cap")) null else j.optInt("daily_cap"), j.optInt("min_interval_sec"), j.optInt("priority"),
                (0 until pl.length()).map { pl.optString(it) }, if (j.isNull("ends_at")) null else j.optLong("ends_at"),
                j.optInt("close_delay_seconds", 4).coerceIn(0, 60), j.optInt("reward_seconds", 30).coerceIn(1, 3600), m?.optString("mime"), placementSizes, m?.optString("creative_url")?.takeIf { it.startsWith("https://") },
                m != null && m.optInt("width") > 0 && m.optInt("height") > m.optInt("width") * 1.35,
                st.optInt("crop_x", 50).coerceIn(0, 100) / 100f, st.optInt("crop_y", 50).coerceIn(0, 100) / 100f,
                st.optInt("slide_seconds").takeIf { it in 2..30 }, st.optInt("weight", 1).coerceIn(1, 100),
                st.optBoolean("internal_browser"), st.optString("pages").split(',').filter(String::isNotBlank).toSet(),
                m?.optLong("size") ?: 0L,
                j.optJSONArray("slides")?.let { items -> (0 until items.length().coerceAtMost(20)).mapNotNull { i ->
                    items.optJSONObject(i)?.let(AdCreative::from)
                } }.orEmpty(),
                st.optInt("group_order", Int.MAX_VALUE), j.optInt("start_minute", -1), j.optInt("end_minute", -1),
                j.optInt("schedule_offset_minutes"), st.optInt("corner_radius", -1).takeIf { it in 0..32 },
                st.optString("excluded_pages").split(',').filter(String::isNotBlank).toSet()
            )
        }
    }
}

/** Frequency rules, kept pure for the unit tests. */
object AdRules {
    class Seen(val day: Long, val count: Int, val last: Long)

    fun eligible(ad: DirectAd, placement: String, slotFormats: List<String>, now: Long, seen: Seen?): Boolean {
        if (placement !in ad.placements || ad.format !in slotFormats) return false
        if (ad.endsAt != null && ad.endsAt <= now || !ad.insideHours(now)) return false
        val today = now / 86400
        if (seen != null && seen.day == today && ad.dailyCap != null && seen.count >= ad.dailyCap) return false
        if (seen != null && ad.minIntervalSec > 0 && now - seen.last < ad.minIntervalSec) return false
        return true
    }

    fun interstitialAllowed(now: Long, last: Long, todayCount: Int, lastDay: Long, minMinutes: Int, dailyCap: Int): Boolean {
        if (dailyCap <= 0) return false
        if (now - last < minMinutes * 60L) return false
        return !(lastDay == now / 86400 && todayCount >= dailyCap)
    }
}

/** Ad network bridge; only builds made with a Tapsell app key contain an implementation. */
interface NetworkAds {
    fun init(activity: Activity, appId: String, test: Boolean)
    fun banner(activity: Activity, zone: String, container: FrameLayout, done: (Boolean) -> Unit)
    fun interstitial(activity: Activity, zone: String, done: (Boolean) -> Unit)
    fun rewarded(activity: Activity, zone: String, done: (Boolean) -> Unit)
    fun destroy(container: FrameLayout) {}
}

object AdEngine {
    internal const val AD_VIEW_TAG = "divan-rendered-ad"
    private val MEDIA_FORMATS = setOf("image", "gif", "video", "corner", "interstitial", "rewarded")
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val downloading = HashSet<String>()
    private val events = JSONArray()
    private var networkStarted = false

    private val network: NetworkAds? by lazy {
        if (StoreInfo.tapsellAppId.isBlank()) null
        else runCatching { Class.forName("com.meysam.divanemtiaz.TapsellBridge").getDeclaredConstructor().newInstance() as NetworkAds }.getOrNull()
    }

    private fun cfg(): JSONObject? = if (!ProState.adsAllowed) null else ProState.config.optJSONObject("ads")?.takeIf { it.optBoolean("enabled") }

    internal val gameTargets = setOf("shalam", "menfi", "hezartaii", "dolo", "hokm", "mafia", "panto", "spy", "builder")

    private fun display() = cfg()?.optJSONObject("display")
    internal fun idleEnabled(screen: Screen): Boolean {
        if (!screen.idleAdEligible) return false
        val display = display()
        fun includes(key: String, target: String?): Boolean {
            val selection = display?.optJSONArray(key) ?: return true
            return target == null || (0 until selection.length()).any { selection.optString(it) == target }
        }
        return includes("idle_games", screen.idleAdGame) && includes("idle_sections", screen.idleAdSection)
    }
    fun idleDelayMs() = (display()?.optInt("idle_seconds", 30) ?: 30).coerceIn(15, 600) * 1_000L
    fun fullScreenGapMs() = (display()?.optInt("gap_seconds", 120) ?: 120).coerceIn(30, 3600) * 1_000L
    fun carouselCloseMs() = (display()?.optInt("carousel_close_seconds", 8) ?: 8).coerceIn(0, 60) * 1_000L
    fun slideDelayMs(ad: DirectAd) = (ad.slideSeconds ?: display()?.optInt("slide_seconds", 5) ?: 5).coerceIn(2, 30) * 1_000L

    @Suppress("DEPRECATION")
    fun online(context: Context): Boolean {
        val service = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        return service?.activeNetworkInfo?.isConnected == true
    }

    private fun DirectAd.matches(screen: Screen?): Boolean {
        val targets = screen?.adPages ?: return true
        return targets.none { it in excludedPages } && (pages.isEmpty() || targets.any { it in pages })
    }


    private fun slotFormats(c: JSONObject, key: String, network: Boolean): List<String>? {
        val a = c.optJSONArray("placements") ?: return null
        for (i in 0 until a.length()) {
            val p = a.getJSONObject(i)
            if (p.optString("key") == key) {
                if (!p.optBoolean("active", true)) return null
                val f = p.optJSONArray(if (network) "network_formats" else "formats") ?: return emptyList()
                return (0 until f.length()).map { f.optString(it) }
            }
        }
        return null
    }

    private fun ads(c: JSONObject): List<DirectAd> = c.optJSONArray("ads")?.let { a -> (0 until a.length()).mapNotNull { runCatching { DirectAd.from(a.getJSONObject(it)) }.getOrNull() } }.orEmpty()

    private val stats: JSONObject by lazy { runCatching { JSONObject(prefs?.getString("ad_seen", "{}") ?: "{}") }.getOrDefault(JSONObject()) }
    private var prefs: android.content.SharedPreferences? = null
    private var cacheDir: File? = null
    private var audience: String? = null

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.getSharedPreferences("divan_ads", Context.MODE_PRIVATE)
        cacheDir = File(context.cacheDir, "ads").apply { mkdirs() }
        audience = prefs?.getString("ad_audience", null) ?: java.util.UUID.randomUUID().toString().also {
            prefs?.edit()?.putString("ad_audience", it)?.apply()
        }
    }

    private fun seen(id: Int): AdRules.Seen? = stats.optJSONArray(id.toString())?.let { AdRules.Seen(it.optLong(0), it.optInt(1), it.optLong(2)) }

    private fun markShown(id: Int) {
        val now = ProState.now()
        val s = seen(id)
        val day = now / 86400
        stats.put(id.toString(), JSONArray().put(day).put(if (s != null && s.day == day) s.count + 1 else 1).put(now))
        prefs?.edit()?.putString("ad_seen", stats.toString())?.apply()
    }

    // ---------------------------------------------------------------- events
    fun event(event: String, placement: String, adId: Int = 0, network: Boolean = false) {
        if (!ProState.adsAllowed) return
        synchronized(events) {
            events.put(JSONObject().put("event", event).put("placement", placement).put("ad_id", adId).put("source", if (network) "network" else "direct")
                .put("audience", audience).put("day", java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(ProState.now() * 1000))))
        }
        if (events.length() >= 20) flush()
    }

    fun flush() {
        val batch = synchronized(events) {
            if (events.length() == 0) return
            val copy = JSONArray(events.toString())
            while (events.length() > 0) events.remove(0)
            copy
        }
        Api.call("POST", "v1/ads/events", JSONObject().put("events", batch), null) { _, _ -> }
    }

    // ---------------------------------------------------------------- media cache
    private fun mustWaitForMedia(ad: DirectAd, key: String): Boolean =
        isSticky(key) || ad.portraitMedia || ad.format == "story" || ad.mediaKind in setOf("html", "video") ||
            ad.format in MEDIA_FORMATS || (key in ad.placementSizes && ad.format != "text")

    private fun pixelSize(kit: RoyalKit, size: AdSize): AdSize =
        AdSize((size.width * kit.density + 0.5f).toInt(), (size.height * kit.density + 0.5f).toInt())

    private fun cached(ad: DirectAd): File? {
        val sha = ad.mediaSha ?: return null
        return File(cacheDir ?: return null, sha).takeIf { it.isFile && it.length() > 0 }
    }

    private val downloadWaiters = HashMap<String, MutableList<(Boolean) -> Unit>>()
    private fun download(ad: DirectAd, done: ((Boolean) -> Unit)? = null) {
        val url = ad.mediaUrl
        val sha = ad.mediaSha
        val dir = cacheDir
        if (url == null || sha == null || dir == null || !sha.matches(Regex("[a-f0-9]{64}"))) {
            done?.invoke(false)
            return
        }
        if (cached(ad) != null) { done?.invoke(true); return }
        synchronized(downloading) {
            if (done != null) downloadWaiters.getOrPut(sha) { mutableListOf() }.add(done)
            if (!downloading.add(sha)) return
        }
        io.execute {
            val tmp = File(dir, "$sha.part")
            val ok = runCatching {
                val c = URL(url).openConnection() as HttpURLConnection
                try {
                    Tls.apply(c)
                    c.connectTimeout = 12_000
                    c.readTimeout = 18_000
                    c.instanceFollowRedirects = false
                    check(c.responseCode == 200)
                    val md = MessageDigest.getInstance("SHA-256")
                    var total = 0L
                    c.inputStream.use { input -> tmp.outputStream().use { out ->
                        val buf = ByteArray(16384)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            check(total <= (ad.mediaSize.takeIf { it > 0 } ?: 16L * 1024 * 1024))
                            md.update(buf, 0, n)
                            out.write(buf, 0, n)
                        }
                    } }
                    val hex = md.digest().joinToString("") { "%02x".format(it) }
                    total > 0 && (ad.mediaSize <= 0 || total == ad.mediaSize) && hex == sha && tmp.renameTo(File(dir, sha))
                } finally { c.disconnect() }
            }.getOrDefault(false)
            tmp.delete()
            if (ok) dir.listFiles()?.filter { it.name.matches(Regex("[a-f0-9]{64}")) && it.name != sha }
                ?.sortedByDescending { it.lastModified() }?.drop(29)?.forEach { it.delete() }
            main.post {
                val waiters = synchronized(downloading) {
                    downloading.remove(sha)
                    downloadWaiters.remove(sha)
                }
                waiters?.forEach { it(ok) }
                if (ok) ProState.notifyChanged()
            }
        }
    }

    private fun bitmap(file: File, maxWidth: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        var sample = 1
        while (o.outWidth / sample > maxWidth * 2) sample *= 2
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    private fun sourceReady(ad: DirectAd, key: String): Boolean {
        if (ad.mediaUrl == null || cached(ad) != null || streamingVideo(ad, key) != null) return true
        download(ad)
        return key != "home_carousel" && !mustWaitForMedia(ad, key)
    }

    /** Keep the first slide first even while its media is still loading. */
    private fun ready(c: JSONObject, key: String, formats: List<String>, keepVisible: Int? = null,
                      screen: Screen? = null, alongside: Int? = null): Sequence<DirectAd> {
        val now = ProState.now()
        val eligible = ads(c).filter {
            AdRules.eligible(it, key, formats, now, if (it.id == keepVisible || it.id == alongside) null else seen(it.id)) &&
                (key != "rewarded_offer" || it.mediaKind == "video") &&
                (key != "home_carousel" || it.mediaKind in setOf("image", "gif", "video")) && it.matches(screen)
        }
        val candidates = when {
            key == "rewarded_offer" -> eligible.shuffled()
            key == "home_carousel" -> eligible.sortedWith(compareByDescending<DirectAd> { it.startMinute >= 0 }
                .thenBy { it.groupOrder }.thenByDescending { it.priority }.thenBy { it.id }).let { sorted ->
                if (sorted.firstOrNull()?.startMinute?.let { it >= 0 } == true) sorted.take(1) else sorted
            }
            else -> eligible.map { it to kotlin.random.Random.nextDouble().pow(1.0 / it.weight) }
                .sortedWith(compareByDescending<Pair<DirectAd, Double>> { it.first.startMinute >= 0 }
                    .thenBy { it.first.groupOrder }.thenByDescending { it.first.priority }
                    .thenByDescending { it.first.id == keepVisible }.thenByDescending { it.second }).map { it.first }
        }
        if (key == "home_carousel" && candidates.isNotEmpty()) {
            val first = candidates.first().slides().first()
            val ready = sourceReady(first, key)
            if (!ready) return emptySequence()
            return candidates.asSequence()
        }
        return candidates.asSequence().filter { ad ->
            val slides = ad.slides()
            if (slides.size > 1) slides.drop(1).forEach { sourceReady(it, key) }
            sourceReady(slides.first(), key)
        }
    }

    fun activeScheduleKey(screen: Screen): String {
        val config = cfg() ?: return ""
        val now = ProState.now()
        return ads(config).filter { it.startMinute >= 0 && it.matches(screen) && it.insideHours(now) }
            .joinToString(",") { it.id.toString() }
    }

    private fun pick(c: JSONObject, key: String, formats: List<String>): DirectAd? = ready(c, key, formats).firstOrNull()

    fun campaigns(screen: Screen, key: String, keepVisible: Int? = null): List<DirectAd> {
        screen.host.adPreview?.let { return if (key == it.placement) it.campaigns() else emptyList() }
        if (!online(screen.host)) return emptyList()
        val config = cfg()?.takeUnless { it.optString("priority") == "network_only" } ?: return emptyList()
        val groups = ready(config, key, slotFormats(config, key, false) ?: return emptyList(), keepVisible, screen)
        return if (key == "home_carousel") groups.flatMap { it.slides().asSequence() }.toList() else groups.take(1).toList()
    }

    private fun streamingVideo(ad: DirectAd, key: String): String? =
        ad.mediaUrl?.takeIf { key != "rewarded_offer" && ad.mediaKind == "video" && it.startsWith("https://") }

    fun slideMedia(screen: Screen, key: String, ad: DirectAd, cover: Boolean, failed: (() -> Unit)? = null): View? {
        val file = screen.host.adPreview?.media ?: cached(ad)
        if (ad.mediaKind == "video") {
            val source = screen.host.adPreview?.videoSource ?: file?.path ?: streamingVideo(ad, key) ?: return null
            return AdClipVideo(screen.host, source, cover, ad.cropX, ad.cropY, screen.kit.dpf(ad.cornerRadius?.toFloat() ?: 14f), failed)
        }
        if (ad.mediaKind == "html") return file?.let { htmlCreative(screen, ad, it) }
        if (file != null) return AdImageView(screen.host, file, cover, ad.cropX, ad.cropY)
        sourceReady(ad, key)
        if (screen.host.adPreview?.sample != true) return null
        return screen.kit.text(ad.title.ifBlank { "طرح تبلیغ" }, TextStyle.HEADING, Royal.goldLight, Gravity.CENTER)
    }

    fun preloadSlide(ad: DirectAd) { sourceReady(ad, "home_carousel") }

    fun carouselShown(screen: Screen, ad: DirectAd) {
        if (screen.host.adPreview != null) return
        markShown(ad.id)
        event("impression", "home_carousel", ad.id)
    }

    fun openCarousel(screen: Screen, ad: DirectAd) = open(screen, ad, "home_carousel")

    fun campaignCard(screen: Screen, key: String, ad: DirectAd, compact: Boolean = false,
                     countImpression: Boolean = true, onClose: (() -> Unit)? = null): View =
        render(screen, key, ad, compact, countImpression, onClose)

    // ---------------------------------------------------------------- inline slots
    /** A ready ad for [key], or null (Pro, ads off, nothing to show). Never blocks. */
    fun slot(screen: Screen, key: String): View? {
        if (screen.inlineAdReserved || screen.host.adPreview == null && !online(screen.host)) return null
        return inlineSlot(screen, key)?.also { screen.inlineAdReserved = true }
    }

    private fun inlineSlot(screen: Screen, key: String): View? {
        screen.host.adPreview?.let { return if (it.placement == key) render(screen, key, it.ad, compact = true) else null }
        val c = cfg() ?: return AdsManager.banner(screen, key)
        val priority = c.optString("priority", "direct_first")
        val direct = if (priority != "network_only") slotFormats(c, key, false)?.let { ready(c, key, it, screen = screen).firstOrNull() } else null
        if (direct != null && priority != "network_first") return render(screen, key, direct.copy(closable = true), compact = true)
        if (priority != "direct_only") AdsManager.banner(screen, key) { direct?.let { render(screen, key, it.copy(closable = true), compact = true) } }?.let { return it }
        val zone = c.optJSONObject("network")?.takeIf { it.optBoolean("enabled") }?.optJSONObject("zones")?.optString("banner").orEmpty()
        val netFormats = slotFormats(c, key, true).orEmpty()
        if (priority != "direct_only" && zone.isNotBlank() && "banner" in netFormats && network != null) {
            return networkBanner(screen, key, zone) { direct?.let { render(screen, key, it.copy(closable = true), compact = true) } }
        }
        return direct?.let { render(screen, key, it.copy(closable = true), compact = true) }
    }

    private fun startNetwork(activity: Activity): NetworkAds? {
        if (!ProState.adsAllowed) return null
        val n = network ?: return null
        if (!networkStarted) {
            val test = ProState.config.optJSONObject("ads")?.optJSONObject("network")?.optBoolean("test") ?: false
            runCatching { n.init(activity, StoreInfo.tapsellAppId, test) }.onFailure { return null }
            networkStarted = true
        }
        return n
    }

    private fun networkBanner(screen: Screen, key: String, zone: String, fallback: () -> View?): View {
        val kit = screen.kit
        val box = FrameLayout(screen.host)
        val wrap = labelled(screen, box, closable = false) {}
        event("request", key, network = true)
        val n = startNetwork(screen.host)
        if (n == null) { fallback()?.let { box.addView(it) } ?: run { wrap.visibility = View.GONE }; return wrap }
        n.banner(screen.host, zone, box) { ok ->
            if (ok) { event("fill", key, network = true); event("impression", key, network = true) }
            else {
                event("error", key, network = true)
                val f = fallback()
                if (f != null) box.addView(f) else wrap.visibility = View.GONE
            }
        }
        wrap.minimumHeight = kit.dp(56)
        return wrap
    }

    /** Frame with the «تبلیغات» label and an optional close button. */
    private fun labelled(screen: Screen, content: View, closable: Boolean, onClose: () -> Unit): LinearLayout {
        val kit = screen.kit
        return kit.vertical().apply {
            layoutParams = kit.spaced(12)
            addView(kit.horizontal().apply {
                addView(kit.badge("تبلیغات", Royal.dim))
                addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
                if (closable) addView(kit.text("✕", TextStyle.BODY_BOLD, Royal.dim, Gravity.CENTER).apply {
                    setPadding(kit.dp(10), 0, kit.dp(4), 0)
                    contentDescription = "بستن تبلیغ"
                    setOnClickListener { this@apply.let { (parent?.parent as? View)?.visibility = View.GONE }; onClose() }
                })
            }, kit.spaced(4))
            addView(content, kit.fill().apply { gravity = Gravity.CENTER_HORIZONTAL })
        }
    }

    /** Opens one of the allowed in-app destinations (ads and notifications); anything unknown opens the Pro page. */
    fun openInApp(host: MainActivity, url: String) {
        val path = url.removePrefix("divan://").trim('/')
        when {
            path == "pro" -> host.push(ProScreen(host))
            path.startsWith("plan/") -> host.push(ProScreen(host, focusPlan = path.removePrefix("plan/")))
            path == "subscription" -> host.push(SubscriptionScreen(host))
            path == "rewarded" -> host.current?.let { screen -> showRewarded(screen) { _ -> } }
            path == "screen/mafia" -> host.push(MafiaHomeScreen(host))
            path == "screen/panto" -> host.push(PantoHomeScreen(host))
            path == "screen/spy" -> host.push(SpyHomeScreen(host))
            path == "screen/leagues" -> host.push(LeagueListScreen(host))
            path == "screen/themes" -> host.push(ThemeScreen(host))
            path == "screen/settings" -> host.push(SettingsScreen(host))
            path == "screen/history" -> Gate.open(host.current ?: return, "history") { host.push(HistoryScreen(host)) }
            path == "screen/ranking" -> Gate.open(host.current ?: return, "rankings") { host.push(RankingScreen(host)) }
            path.startsWith("game/") -> GameType.values().firstOrNull { it.key == path.removePrefix("game/") }?.let { game ->
                Gate.open(host.current ?: return, game.key) { host.push(SetupScreen(host, game)) }
            }
            path == "" || path == "home" -> host.resetTo(HomeScreen(host))
            else -> host.push(ProScreen(host))
        }
    }

    private fun open(screen: Screen, ad: DirectAd, key: String) {
        if (screen.host.adPreview != null) return
        event("click", key, ad.id)
        val url = ad.target ?: return
        val host = screen.host
        // In-app destinations chosen in the panel: divan://pro, divan://plan/m3, divan://subscription, divan://screen/…
        if (url.startsWith("divan://")) { openInApp(host, url); return }
        if (!url.startsWith("https://")) return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            if (ad.internalBrowser) intent.putExtra("android.support.customtabs.extra.SESSION", null as android.os.Parcelable?)
            host.startActivity(intent)
        }
    }

    private fun render(screen: Screen, key: String, ad: DirectAd, compact: Boolean = false,
                       countImpression: Boolean = true, onClose: (() -> Unit)? = null): View {
        val slides = ad.slides()
        if (slides.size <= 1) return renderCreative(screen, key, slides.first(), compact, countImpression, onClose)
        var index = 0
        return object : FrameLayout(screen.host) {
            private val advance = object : Runnable {
                override fun run() {
                    if (!isAttachedToWindow || screen.host.current !== screen || !isShown) return
                    if (screen.host.adForeground || screen.host.adPreview != null) {
                        if (!ad.insideHours(ProState.now())) { visibility = GONE; return }
                        val next = (1 until slides.size).asSequence().map { (index + it) % slides.size }
                            .firstOrNull { sourceReady(slides[it], key) }
                        if (next != null) {
                            index = next
                            show(index)
                        }
                    }
                    postDelayed(this, slideDelayMs(slides[index]))
                }
            }

            init {
                tag = AD_VIEW_TAG
                layoutParams = screen.kit.spaced(if (compact) 0 else 10)
                show(0)
            }

            private fun show(index: Int) {
                removeAllViews()
                addView(renderCreative(screen, key, slides[index], compact, countImpression && index == 0) {
                    removeCallbacks(advance)
                    visibility = GONE
                    onClose?.invoke()
                }, LayoutParams(-1, -2))
            }

            override fun onAttachedToWindow() {
                super.onAttachedToWindow()
                postDelayed(advance, slideDelayMs(slides[index]))
            }

            override fun onDetachedFromWindow() {
                removeCallbacks(advance)
                super.onDetachedFromWindow()
            }
        }
    }

    private fun renderCreative(screen: Screen, key: String, ad: DirectAd, compact: Boolean = false,
                       countImpression: Boolean = true, onClose: (() -> Unit)? = null): View {
        if (isSticky(key) && ad.mediaKind in setOf("image", "gif", "video")) {
            return renderStickyMedia(screen, key, ad, countImpression, onClose)
        }
        val profile = if (compact) AdPlacementLayout.STRIP else AdPlacementLayout.forKey(key)
        val playable = ad.mediaKind == "video" || ad.format == "story"
        val file = screen.host.adPreview?.media ?: cached(ad)
        val canPlay = playable && (file != null || streamingVideo(ad, key) != null)
        val showFull = playable || ad.portraitMedia && profile != AdPlacementLayout.PORTRAIT
        val action: (() -> Unit)? = when {
            showFull && (file != null || canPlay) -> fun() {
                fullScreen(screen, key, ad, false, countImpression = false) {}
            }
            ad.mediaKind == "html" && ad.creativeUrl != null -> { { openHtml(screen, ad.creativeUrl) } }
            ad.target != null -> { { open(screen, ad, key) } }
            else -> null
        }
        val close = if (ad.closable || onClose != null) {
            { if (screen.host.adPreview == null) event("close", key, ad.id); onClose?.invoke(); Unit }
        } else null
        val kit = screen.kit
        val thumbnail = file?.takeIf { ad.mediaKind in setOf("image", "gif") && ad.format != "text" }
        val label = if (playable) "پخش تمام‌صفحه" else if (showFull || ad.mediaKind == "html") "نمایش کامل" else ad.cta ?: "مشاهده"
        val strip = profile in setOf(AdPlacementLayout.STRIP, AdPlacementLayout.NATIVE) || showFull
        val view = kit.vertical().apply {
            tag = AD_VIEW_TAG
            layoutParams = kit.spaced(if (compact) 0 else 10)
            background = GradientDrawable().apply {
                cornerRadius = kit.dpf(ad.cornerRadius?.toFloat() ?: 14f)
                setColor(ad.bg)
                setStroke(kit.dp(1), Royal.alpha(ad.fg, .20f))
            }
            contentDescription = "تبلیغ · ${ad.title}"
            if (action != null) setOnClickListener { action() }
        }
        val textBlock = kit.vertical().apply {
            addView(kit.text("تبلیغات", TextStyle.CAPTION, ad.fg, maxLines = 1))
            val title = ad.title.ifBlank { ad.body.ifBlank { if (playable) "ویدئوی حامی دیوان" else "پیشنهاد حامی دیوان" } }
            addView(kit.text(title, TextStyle.LABEL_BOLD, ad.fg, maxLines = 1))
            if (profile == AdPlacementLayout.NATIVE && ad.body.isNotBlank() && ad.body != title) {
                addView(kit.text(ad.body, TextStyle.CAPTION, ad.fg, maxLines = 1))
            }
        }
        val header = kit.horizontal().apply {
            setPadding(kit.dp(10), kit.dp(3), kit.dp(6), kit.dp(3))
            if (strip && thumbnail != null) {
                val reference = profile.frame(ad.placementSizes[key])
                val icon = if (profile == AdPlacementLayout.NATIVE) 54 else reference.height.coerceIn(32, 46)
                addView(adImage(screen, thumbnail, ad), LinearLayout.LayoutParams(kit.dp(icon), kit.dp(icon)))
                addView(kit.hgap(8))
            }
            addView(textBlock, LinearLayout.LayoutParams(0, -2, 1f))
            if (action != null) addView(kit.text(label, TextStyle.LABEL_BOLD, ad.accent, Gravity.CENTER, 1).apply {
                setPadding(kit.dp(6), kit.dp(6), kit.dp(6), kit.dp(6))
                setOnClickListener { action() }
            })
            if (close != null) addView(kit.iconButton(RoyalIcon.CLOSE, "بستن تبلیغ", ButtonKind.GHOST, 40) {
                view.visibility = View.GONE
                close()
            })
        }
        if (strip) {
            if (showFull || compact) {
                val reference = profile.frame(ad.placementSizes[key])
                val visual = if (canPlay || compact && thumbnail != null) slideMedia(screen, key, ad, cover = true) else null
                if (visual != null) {
                    val mediaFrame = AdMediaFrame(screen.host, pixelSize(kit, reference), visual,
                        radius = kit.dpf(ad.cornerRadius?.toFloat() ?: 0f))
                    screen.host.adPreview?.trackMediaBounds(mediaFrame)
                    view.addView(mediaFrame,
                        LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
                }
            }
            view.addView(header, kit.fill())
        } else {
            val creative = when {
                thumbnail != null -> adImage(screen, thumbnail, ad)
                screen.host.adPreview?.sample == true -> kit.vertical(Gravity.CENTER).apply {
                    setBackgroundColor(Royal.panelTop)
                    addView(kit.icon(RoyalIcon.CARDS, Royal.gold, 38))
                    addView(kit.text("نمونهٔ تصویر", TextStyle.CAPTION, Royal.ivory, Gravity.CENTER))
                }
                ad.mediaKind == "html" && file != null -> android.widget.ScrollView(screen.host).apply {
                    addView(htmlCreative(screen, ad, file))
                }
                else -> null
            }
            if (creative != null) {
                val size = pixelSize(kit, profile.frame(ad.placementSizes[key]))
                val media = AdMediaFrame(screen.host, size, creative, radius = kit.dpf(ad.cornerRadius?.toFloat() ?: 0f))
                screen.host.adPreview?.trackMediaBounds(media)
                view.addView(media, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
            }
            view.addView(header, kit.fill())
            if (creative == null && ad.body.isNotBlank() && ad.title.isNotBlank()) {
                view.addView(kit.text(ad.body, TextStyle.CAPTION, ad.fg, maxLines = 2).apply {
                    setPadding(kit.dp(10), 0, kit.dp(10), kit.dp(8))
                })
            }
            if (profile == AdPlacementLayout.PORTRAIT && creative != null) {
                val size = pixelSize(kit, profile.frame(ad.placementSizes[key]))
                val width = minOf(size.width, (screen.host.resources.displayMetrics.widthPixels - kit.dp(32)).coerceAtLeast(1))
                view.layoutParams = LinearLayout.LayoutParams(width, -2).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = kit.dp(10) }
            }
        }
        if (countImpression && screen.host.adPreview == null) trackImpression(view, key, ad)
        return view
    }

    private fun isSticky(key: String) = key == "sticky_top" || key == "sticky_bottom"

    private fun renderStickyMedia(screen: Screen, key: String, ad: DirectAd, countImpression: Boolean, onClose: (() -> Unit)?): View {
        val kit = screen.kit
        val preview = screen.host.adPreview != null
        val visual = slideMedia(screen, key, ad, cover = true) ?: return View(screen.host)
        val size = ad.placementSizes[key] ?: AdPlacementLayout.STICKY.frame(null)
        val radius = kit.dpf(ad.cornerRadius?.toFloat() ?: 14f)
        val box = AdMediaFrame(screen.host, pixelSize(kit, size), visual, fullWidth = true, radius = radius).apply {
            tag = AD_VIEW_TAG
            contentDescription = ad.title.ifBlank { "تبلیغ" }
            if (ad.target != null && !preview) setOnClickListener { open(screen, ad, key) }
        }
        screen.host.adPreview?.trackMediaBounds(box)
        val close = FrameLayout(screen.host).apply {
            contentDescription = "بستن تبلیغ"
            val icon = kit.icon(RoyalIcon.CLOSE, Color.WHITE, 16).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0xB3000000.toInt())
                }
                setPadding(kit.dp(3), kit.dp(3), kit.dp(3), kit.dp(3))
            }
            addView(icon, FrameLayout.LayoutParams(kit.dp(22), kit.dp(22), Gravity.CENTER))
            setOnClickListener {
                box.visibility = View.GONE
                if (!preview) event("close", key, ad.id)
                onClose?.invoke()
            }
        }
        box.addView(close, FrameLayout.LayoutParams(kit.dp(36), kit.dp(36), Gravity.TOP or Gravity.END).apply {
            topMargin = kit.dp(3)
            marginEnd = kit.dp(4)
        })
        if (countImpression && !preview) trackImpression(box, key, ad)
        return box
    }

    private fun adImage(screen: Screen, file: File, ad: DirectAd): View {
        if (ad.mediaKind == "gif" || ad.mediaMime == "image/gif" || ad.cornerRadius != null)
            return AdImageView(screen.host, file, cover = ad.cornerRadius != null, cropX = ad.cropX, cropY = ad.cropY)
        return ImageView(screen.host).apply {
            setImageBitmap(bitmap(file, screen.host.resources.displayMetrics.widthPixels))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
    }

    private fun trackImpression(view: View, key: String, ad: DirectAd) {
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.removeOnAttachStateChangeListener(this)
                markShown(ad.id)
                event("impression", key, ad.id)
            }
            override fun onViewDetachedFromWindow(v: View) {}
        })
    }

    // ---------------------------------------------------------------- fixed top / bottom bar
    private val stickyShown = HashMap<String, String>()
    fun invalidateNetworkSticky() { stickyShown.entries.removeAll { it.value.startsWith("iran:") } }

    /**
     * Fixed bar for [key] (sticky_top / sticky_bottom) on pages whose zone the panel allows. The bar is laid out
     * outside the page, so it never covers content, and the same ad is kept in place while pages change.
     */
    fun sticky(screen: Screen?, key: String, bar: FrameLayout) {
        val preview = screen?.host?.adPreview
        if (preview != null) {
            bar.removeAllViews()
            bar.setPadding(0, 0, 0, 0)
            bar.visibility = if (preview.placement == key) View.VISIBLE else View.GONE
            if (preview.placement == key) {
                val creative = render(screen, key, preview.ad, compact = true, countImpression = false) {
                    bar.removeAllViews()
                    bar.visibility = View.GONE
                }
                bar.addView(creative, FrameLayout.LayoutParams(-1, -2))
            }
            return
        }
        fun hide() {
            bar.removeAllViews()
            bar.visibility = View.GONE
            stickyShown.remove(key)
        }
        if (screen == null || !online(screen.host) || key in screen.dismissedStickyAds) {
            hide()
            return
        }
        val c = cfg()
        val placements = c?.optJSONArray("placements")
        val placement = placements?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optString("key") == key } }
        if (c != null && (placement == null || !placement.optBoolean("active") || !bannerAllowed(screen, placement))) {
            hide()
            return
        }
        val identity = System.identityHashCode(screen)
        val networkTag = "iran:$identity:${ProState.isPro}"
        val previous = stickyShown[key]
        val previousId = currentBannerId(previous, identity)
        val sibling = if (key == "sticky_bottom") "sticky_top" else "sticky_bottom"
        val siblingId = currentBannerId(stickyShown[sibling], identity)
        val priority = c?.optString("priority")
        val formats = placement?.optJSONArray("formats")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        val ad = if (c != null && priority != "network_only") ready(c, key, formats, previousId, screen, siblingId).firstOrNull() else null
        val directTag = ad?.let { "ad:${it.id}:${it.hashCode()}:$identity" }
        val networkFirst = priority in setOf("network_first", "network_only")
        val keepNetwork = previous == networkTag && priority != "direct_only" && (networkFirst || ad == null)
        if (bar.childCount > 0 && (previous == directTag || keepNetwork)) return
        fun direct(): View? = ad?.let { campaign ->
            render(screen, key, campaign, compact = true, countImpression = false) {
                screen.dismissedStickyAds += key
                hide()
                screen.host.updateStickyAds()
            }.also {
                if (campaign.id != siblingId && campaign.id != previousId) markShown(campaign.id)
                event("impression", key, campaign.id)
            }
        }
        var tag = directTag ?: networkTag
        val strip = if (priority != "direct_only" && (networkFirst || ad == null)) {
            AdsManager.banner(screen, key, if (ad == null) null else { { direct() } })?.also { tag = networkTag }
                ?: direct()
        } else direct()
        if (strip == null) {
            val zoneId = c?.optJSONObject("network")?.takeIf { it.optBoolean("enabled") }?.optJSONObject("zones")?.optString("banner").orEmpty()
            val provider = if (priority != "direct_only" && zoneId.isNotBlank()) startNetwork(screen.host) else null
            if (provider == null) { hide(); return }
            if (previous == networkTag && bar.childCount > 0) return
            val box = FrameLayout(screen.host)
            bar.removeAllViews()
            bar.setPadding(0, 0, 0, 0)
            bar.addView(box, FrameLayout.LayoutParams(-1, -2))
            bar.visibility = View.VISIBLE
            stickyShown[key] = networkTag
            provider.banner(screen.host, zoneId, box) { filled ->
                event(if (filled) "impression" else "error", key, network = true)
                if (!filled && box.parent === bar) hide()
            }
            return
        }
        bar.removeAllViews()
        bar.setPadding(0, 0, 0, 0)
        bar.addView(strip, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        bar.visibility = View.VISIBLE
        stickyShown[key] = tag
    }

    private fun currentBannerId(tag: String?, identity: Int): Int? =
        tag?.takeIf { it.startsWith("ad:") && it.endsWith(":$identity") }?.split(':')?.getOrNull(1)?.toIntOrNull()

    private fun bannerAllowed(screen: Screen, placement: JSONObject): Boolean {
        val rules = placement.optJSONArray("excluded_screens")
        if (rules != null) return (0 until rules.length()).none { rules.optString(it) in screen.adPages }
        val legacy = placement.optJSONArray("screens") ?: return true
        if (legacy.length() == 0) return false
        // Old servers listed only their original sections. Keep any exclusions among those sections.
        val zone = screen.adZone
        return zone !in legacyStickyPages || (0 until legacy.length()).any { legacy.optString(it) == zone }
    }

    private val legacyStickyPages = setOf("home", "history", "result", "ranking", "settings", "leagues", "players", "hub", "about")

    private fun openHtml(screen: Screen, url: String) {
        if (screen.host.adPreview != null) return
        // A Custom Tab returns directly to the game. Browsers without Custom Tabs handle the same HTTPS intent.
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .putExtra("android.support.customtabs.extra.SESSION", null as android.os.Parcelable?)
            .putExtra("android.support.customtabs.extra.TOOLBAR_COLOR", Royal.panelTop)
        runCatching { screen.host.startActivity(intent) }.onFailure { screen.kit.toast("مرورگر در دسترس نیست") }
    }

    private fun htmlCreative(screen: Screen, ad: DirectAd, file: File): View {
        val blocks = runCatching { JSONObject(file.readText()).getJSONArray("blocks") }.getOrDefault(JSONArray())
        return screen.kit.vertical().apply {
            setBackgroundColor(ad.bg)
            setPadding(screen.kit.dp(16), screen.kit.dp(12), screen.kit.dp(16), screen.kit.dp(12))
            for (i in 0 until minOf(3, blocks.length())) {
                val block = blocks.getJSONObject(i)
                val style = if (block.optBoolean("heading")) TextStyle.HEADING else TextStyle.BODY
                addView(screen.kit.text(block.getString("text"), style, ad.fg, maxLines = 3))
            }
            ad.creativeUrl?.let { url ->
                addView(screen.kit.button("نمایش طرح HTML", ButtonKind.SECONDARY, null, 42) {
                    openHtml(screen, url)
                })
            }
        }
    }

    // ---------------------------------------------------------------- full-screen
    fun showIdleInterstitial(screen: Screen): Boolean {
        if (!idleEnabled(screen) || !online(screen.host)) return false
        val c = cfg() ?: return AdsManager.maybeInterstitial(screen, idle = true)
        val p = prefs ?: return false
        val now = ProState.now()
        val day = now / 86400
        val count = if (p.getLong("int_day", -1) == day) p.getInt("int_count", 0) else 0
        if (count >= c.optInt("interstitial_daily_cap", 3) || now - p.getLong("int_last", 0) < fullScreenGapMs() / 1000) return false
        val priority = c.optString("priority", "direct_first")
        if (priority in setOf("network_first", "network_only") && AdsManager.maybeInterstitial(screen, idle = true)) return true
        if (priority == "network_only") return false
        for (key in listOf("between_games", "referee_idle")) {
            val formats = slotFormats(c, key, false) ?: continue
            val ad = ready(c, key, formats, screen = screen).firstOrNull() ?: continue
            p.edit().putLong("int_last", now).putInt("int_count", count + 1).putLong("int_day", day).apply()
            fullScreen(screen, key, ad, rewarded = false) {}
            return true
        }
        return priority != "direct_only" && AdsManager.maybeInterstitial(screen, idle = true)
    }

    /** Optional video the player chooses to watch for an ad-free hour. */
    fun rewardedAvailable(realOnly: Boolean = false): Boolean {
        val c = cfg() ?: return false
        val direct = slotFormats(c, "rewarded_offer", false)?.let { pick(c, "rewarded_offer", it) }
        val zone = c.optJSONObject("network")?.takeIf { it.optBoolean("enabled") }?.optJSONObject("zones")?.optString("rewarded").orEmpty()
        return direct != null || (zone.isNotBlank() && network != null && (!realOnly || !c.optJSONObject("network")!!.optBoolean("test")))
    }

    private var rewardBusy = false
    fun showRewarded(screen: Screen, done: (Boolean) -> Unit) {
        if (!ProState.loggedIn) { screen.host.push(AccountScreen(screen.host)); return done(false) }
        if (rewardBusy || AdsManager.proRewardPending() || ProState.now() < ProState.rewardNextAt) return done(false)
        rewardBusy = true
        val uid = ProState.userId
        fun current() = !screen.host.isFinishing && screen.host.current === screen && ProState.userId == uid
        fun finish(ok: Boolean, message: String? = null) {
            rewardBusy = false
            if (message != null && current()) screen.kit.toast(message)
            done(ok)
        }
        fun launch(direct: DirectAd?, networkZone: String? = null, retry: Boolean = true) {
            if (!current()) { finish(false); return }
            val request = JSONObject().put("ad_id", direct?.id ?: 0)
            Api.call("POST", "v1/rewards/start", request, ProState.token) { data, err ->
                if (!current()) { finish(false); return@call }
                if (data == null || data.optString("watch_token").isBlank()) {
                    if (retry && err != null && (err.status == 0 || err.status >= 500)) {
                        main.postDelayed({ launch(direct, networkZone, retry = false) }, 800L)
                    } else finish(false, err?.message ?: "آغاز ویدئو ممکن نشد")
                    return@call
                }
                val result: (Boolean) -> Unit = { complete ->
                    if (!complete) finish(false, "پخش ویدئو کامل نشد؛ پاداشی ثبت نشد.")
                    else AdsManager.completeDirect(screen.host, data) { ok, message -> finish(ok, message) }
                }
                if (direct != null) {
                    fullScreen(screen, "rewarded_offer", direct, true, abandon = {
                        AdsManager.abandonDirect(screen.host, data) { message -> finish(false, message) }
                    }, done = result)
                } else {
                    val adapter = startNetwork(screen.host)
                    if (adapter == null || networkZone.isNullOrBlank()) finish(false, "ویدئوی شبکه آماده نیست.")
                    else adapter.rewarded(screen.host, networkZone, result)
                }
            }
        }
        fun choose(c: JSONObject?) {
            if (!current()) { finish(false); return }
            val formats = c?.let { slotFormats(it, "rewarded_offer", false) }.orEmpty()
            val direct = if (c?.optString("priority") == "network_only") emptyList() else c?.let { config ->
                ads(config).filter { ad ->
                    ad.mediaKind == "video" && ad.mediaUrl != null && ad.mediaSha != null &&
                        AdRules.eligible(ad, "rewarded_offer", formats, ProState.now(), seen(ad.id))
                }.shuffled().sortedByDescending { cached(it) != null }
            }.orEmpty()
            fun fallback() {
                if (!current()) { finish(false); return }
                if (AdsManager.active()) {
                    AdsManager.reward(screen, { if (current()) screen.kit.toast(it) }, { ok -> finish(ok) }, proReward = true)
                    return
                }
                val zone = c?.optJSONObject("network")?.takeIf { it.optBoolean("enabled") }
                    ?.optJSONObject("zones")?.optString("rewarded").orEmpty()
                if (zone.isNotBlank() && network != null) launch(null, zone)
                else finish(false, "ویدئویی برای نمایش آماده نشد؛ اتصال یا زمان‌بندی تبلیغ را دوباره بررسی کنید.")
            }
            fun tryDirect(i: Int) {
                if (!current()) { finish(false); return }
                val ad = direct.getOrNull(i)
                if (ad == null) { fallback(); return }
                if (cached(ad) != null) { launch(ad); return }
                screen.kit.toast("در حال آماده‌سازی ویدئو…")
                download(ad) { ok -> if (ok) launch(ad) else tryDirect(i + 1) }
            }
            tryDirect(0)
        }
        if (cfg() != null) choose(cfg())
        else ProSync.refreshConfig(force = true) { choose(cfg()) }
    }

    internal fun fullScreen(screen: Screen, key: String, ad: DirectAd, rewarded: Boolean, countImpression: Boolean = true, abandon: (() -> Unit)? = null, done: (Boolean) -> Unit) {
        val kit = screen.kit
        val ctx = screen.host
        val file = ctx.adPreview?.media ?: cached(ad)
        val playablePath = ctx.adPreview?.videoSource ?: file?.path ?: streamingVideo(ad, key)
        if (rewarded && (ad.mediaKind != "video" || file == null) && ctx.adPreview == null) { done(false); return }
        val d = Dialog(ctx, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        var finished = false
        var closed = false
        var prepared = false
        var video: VideoView? = null
        var openedAt = 0L
        var confirmedExit = false
        var confirming = false
        val closeDelay = ad.closeDelaySeconds
        val closeBtn = kit.iconButton(RoyalIcon.CLOSE, "بستن تبلیغ", ButtonKind.SECONDARY, 44) {
            if (abandon == null) d.dismiss()
            else if (!confirming) {
                confirming = true
                video?.pause()
                if (android.os.Build.DEVICE == "web") video?.visibility = View.INVISIBLE
                kit.dialog("خروج از ویدئوی جایزه‌دار؟",
                    "اگر خارج شوید، جایزه‌ای دریافت نمی‌کنید و فرصت بعدی ۲۴ ساعت دیگر است.", null, listOf(
                        DialogAction("ادامهٔ تماشا", ButtonKind.PRIMARY) {
                            confirming = false
                            if (!closed) { video?.visibility = View.VISIBLE; video?.start() }
                        },
                        DialogAction("خروج و از دست دادن فرصت") { confirmedExit = true; d.dismiss() }
                    )).apply { setCancelable(false); show() }
            }
        }
        val countdown = kit.text("", TextStyle.LABEL_BOLD, Royal.ivory, Gravity.CENTER)
        closeBtn.visibility = if (closeDelay == 0) View.VISIBLE else View.INVISIBLE
        d.setCancelable(closeDelay == 0 && abandon == null)
        d.setCanceledOnTouchOutside(false)
        d.setOnKeyListener { _, key, event ->
            if (key != android.view.KeyEvent.KEYCODE_BACK || abandon == null) false
            else {
                if (event.action == android.view.KeyEvent.ACTION_UP && closeBtn.visibility == View.VISIBLE) closeBtn.performClick()
                true
            }
        }
        val root = object : FrameLayout(ctx) {
            override fun onWindowVisibilityChanged(visibility: Int) {
                super.onWindowVisibilityChanged(visibility)
                if (visibility == View.VISIBLE && !confirming) video?.start() else video?.pause()
            }
        }.apply {
            setBackgroundColor(Royal.scrim)
            setPadding(kit.dp(14), kit.dp(16), kit.dp(14), kit.dp(16))
        }
        val panel = kit.vertical().apply {
            background = PanelDrawable(kit.density, PanelStyle.RAISED, 26f)
            setPadding(kit.dp(12), kit.dp(9), kit.dp(12), kit.dp(12))
        }
        root.addView(panel, FrameLayout.LayoutParams(-1, -1))
        val slides = ad.slides()
        val media: View = if (!rewarded && slides.size > 1) {
            object : FrameLayout(ctx) {
                private var position = 0
                private val rotate = object : Runnable {
                    override fun run() {
                        if (closed || !isAttachedToWindow) return
                        if (!ad.insideHours(ProState.now())) { d.dismiss(); return }
                        if (ctx.adForeground || ctx.adPreview != null) {
                            val next = (position + 1) % slides.size
                            if (showSlide(next)) position = next
                        }
                        postDelayed(this, slideDelayMs(slides[position]))
                    }
                }
                private fun showSlide(index: Int): Boolean {
                    val visual = slideMedia(screen, key, slides[index], cover = false) ?: return false
                    removeAllViews()
                    addView(visual, LayoutParams(-1, -1))
                    return true
                }
                override fun onAttachedToWindow() {
                    super.onAttachedToWindow()
                    showSlide(0)
                    postDelayed(rotate, slideDelayMs(slides[0]))
                }
                override fun onDetachedFromWindow() {
                    removeCallbacks(rotate)
                    super.onDetachedFromWindow()
                }
            }
        } else when (ad.mediaKind) {
            "video" -> if (playablePath == null) kit.text("ویدئو آمادهٔ نمایش نیست", TextStyle.HEADING, Color.WHITE, Gravity.CENTER) else VideoView(ctx).apply {
                video = this
                // VideoView draws on a separate surface; a rounded Canvas clip or opaque parent can hide it.
                setZOrderOnTop(true)
                setOnPreparedListener { player ->
                    if (android.os.Build.DEVICE != "web" && (player.videoWidth <= 0 || player.videoHeight <= 0)) { d.dismiss(); return@setOnPreparedListener }
                    prepared = true
                    openedAt = android.os.SystemClock.uptimeMillis()
                    player.isLooping = !rewarded
                    if (!closed && !confirming && root.windowVisibility == View.VISIBLE) start()
                }
                setOnCompletionListener {
                    finished = true
                    if (rewarded) d.dismiss() else start()
                }
                setOnErrorListener { _, _, _ -> if (!closed) { finished = false; d.dismiss() }; true }
                setVideoPath(playablePath)
            }
            "html" -> if (file != null) android.widget.ScrollView(ctx).apply { addView(htmlCreative(screen, ad, file)) }
                else kit.text(ad.title, TextStyle.DISPLAY, Color.WHITE, Gravity.CENTER)
            else -> if (file != null) AdImageView(ctx, file, cover = ad.cornerRadius != null, cropX = ad.cropX, cropY = ad.cropY)
            else kit.vertical(Gravity.CENTER).apply {
                setPadding(kit.dp(24), 0, kit.dp(24), 0)
                addView(kit.text(ad.title, TextStyle.DISPLAY, Color.WHITE, Gravity.CENTER))
                if (ad.body.isNotBlank()) addView(kit.text(ad.body, TextStyle.BODY, Color.WHITE, Gravity.CENTER))
            }
        }
        media.contentDescription = if (ad.mediaKind == "video") "ویدئوی تمام‌صفحه" else "محتوای تبلیغ"
        val controls = kit.horizontal().apply {
            minimumHeight = kit.dp(44)
            setPadding(kit.dp(4), 0, kit.dp(4), 0)
            addView(kit.badge(if (rewarded) "ویدئوی جایزه‌ای" else "تبلیغات", Royal.goldLight, true))
            addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
            addView(countdown)
            addView(closeBtn)
        }
        panel.addView(controls, kit.fill())
        panel.addView(kit.gap(8))
        val corner = kit.dpf(ad.cornerRadius?.toFloat() ?: 14f)
        val player = object : FrameLayout(ctx) {
            private val clip = android.graphics.Path()
            private val rect = android.graphics.RectF()
            override fun dispatchDraw(canvas: android.graphics.Canvas) {
                if (video != null) { super.dispatchDraw(canvas); return }
                rect.set(0f, 0f, width.toFloat(), height.toFloat())
                clip.reset()
                clip.addRoundRect(rect, corner, corner, android.graphics.Path.Direction.CW)
                val save = canvas.save()
                canvas.clipPath(clip)
                super.dispatchDraw(canvas)
                canvas.restoreToCount(save)
            }
        }.apply {
            background = GradientDrawable().apply { setColor(Royal.panelTop); cornerRadius = corner }
            addView(media, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        }
        ctx.adPreview?.trackMediaBounds(player)
        panel.addView(player, LinearLayout.LayoutParams(-1, 0, 1f))
        panel.addView(kit.gap(8))
        if (ad.target != null && (!rewarded || abandon == null)) {
            val cta = kit.button(ad.cta ?: "مشاهده", ButtonKind.PRIMARY, null, 44) { open(screen, ad, key) }
            panel.addView(cta, kit.fill())
        } else {
            panel.addView(kit.text(if (rewarded) "برای دریافت جایزه، ویدئو را تا پایان ببینید" else "پس از بستن، به همان بازی برمی‌گردید", TextStyle.CAPTION, Royal.muted, Gravity.CENTER, 1), kit.fill())
        }
        val update = object : Runnable {
            override fun run() {
                if (closed) return
                val now = android.os.SystemClock.uptimeMillis()
                val left = (closeDelay * 1000L - (now - (if (openedAt == 0L) now else openedAt))).coerceAtLeast(0)
                countdown.text = if (left > 0) "${kit.n(((left + 999) / 1000).toInt())} ثانیه" else ""
                if (left > 0) main.postDelayed(this, minOf(200L, left))
                else { closeBtn.visibility = View.VISIBLE; d.setCancelable(abandon == null) }
            }
        }
        d.setContentView(root)
        ctx.adPreview?.dialog = d
        d.setOnDismissListener {
            if (ctx.adPreview?.dialog === d) ctx.adPreview?.dialog = null
            if (!closed) {
                closed = true; main.removeCallbacks(update); video?.setOnErrorListener(null); video?.setOnCompletionListener(null); video?.stopPlayback()
                if (!finished && ctx.adPreview == null) event("close", key, ad.id)
                if (confirmedExit && abandon != null) abandon() else done(if (rewarded) finished else true)
            }
        }
        if (countImpression && ctx.adPreview == null) { markShown(ad.id); event("impression", key, ad.id) }
        root.setFitsSystemWindows(true)
        d.show()
        if (video == null) openedAt = android.os.SystemClock.uptimeMillis()
        val vw = ctx.resources.displayMetrics.widthPixels
        d.window?.setLayout(minOf(vw, kit.dp(540)), ViewGroup.LayoutParams.MATCH_PARENT)
        if (video == null && screen.settings.general.animations) {
            panel.alpha = 0f
            panel.animate().alpha(1f).setDuration(220).start()
        }
        main.post(update)
        if (video != null) main.postDelayed({ if (!closed && !prepared) d.dismiss() }, 15_000L)
    }
}
