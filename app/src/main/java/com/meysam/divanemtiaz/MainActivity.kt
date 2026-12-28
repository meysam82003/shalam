package com.meysam.divanemtiaz

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

abstract class Screen(val host: MainActivity) {
    internal val motionKeys=mutableMapOf<String,Any?>()
    val kit: RoyalKit get() = host.kit
    val settings: AppSettings get() = host.settings

    internal open val ledgerGame:String? get()=if(mafiaArea)"mafia" else null
    abstract fun build(): View

    /** Returns true when the screen handled back itself. */
    open fun onBack(): Boolean = false
    open val fitCourt get() = false
    open val rotateTable get() = false
    open fun onShow() {}
    open fun onForeground() {}
    open fun onHide() {}
    internal open fun onActivityPause() = onHide()
    internal open fun onActivityDestroy() {}

    /** Scroll position of the page, kept while another page is on top and across rebuilds. */
    var savedScroll = 0

    /** Pages of a running game keep a compact page bar instead of the large title. */
    open val compactHeader: Boolean get() = sessionId != null

    /** Tab of the bottom navigation this page belongs to ([NavBar]); -1 = no navigation bar. */
    open val navTab: Int get() = -1

    /** Where on this page ads may appear (home, history, …); null for every game, timer and input page. */
    internal var inlineAdReserved = false
    open val adZone: String? get() = null
    open val idleAdSection: String? get() = adZone
    open val idleAdGame: String? get() = adTarget?.takeIf { it in AdEngine.gameTargets }
    open val idleAdEligible: Boolean get() = idleAdSection != null
    open val adTarget: String? get() = featureKey ?: adZone
    internal val dismissedStickyAds = mutableSetOf<String>()
    internal open val stickyGame: String? get() = idleAdGame
        ?: adTarget?.substringBefore('_')?.takeIf { it in AdEngine.gameTargets }
    internal val adPages: Set<String> get() = setOfNotNull(adTarget, adZone, idleAdSection, stickyGame,
        "other".takeIf { adZone == null && idleAdSection == null && stickyGame == null })

    /** Module of this page for the free / Pro rules of the panel (null: always open). */
    open val featureKey: String? get() = null
    open val mafiaArea: Boolean get() = false
    open val audioScope: String? get() = null

    /** For count-limited modules: how many the player already has when this page creates a new one (-1: not a create page). */
    open val featureUsed: Int get() = -1

    /** Session shown by this screen, used to restore the game after process death. */
    open val sessionId: Long? get() = null

    /** Subtitle of the page bar (pages update it in place). */
    var subtitleView: android.widget.TextView? = null
        private set

    fun scaffold(
        title: String,
        subtitle: String? = null,
        showBack: Boolean = true,
        actions: List<View> = emptyList(),
        bottom: View? = null,
        content: LinearLayout.() -> Unit
    ): View {
        val root = kit.vertical().apply { layoutDirection = View.LAYOUT_DIRECTION_RTL }
        val light = ThemeEngine.spec.light
        val barFill = android.graphics.drawable.ColorDrawable(Royal.alpha(Royal.scrim, if (light) 0.86f else 0.80f)).apply { alpha = 0 }
        val bar = kit.horizontal().apply {
            setPadding(kit.dp(12), kit.dp(6), kit.dp(12), kit.dp(6))
            minimumHeight = kit.dp(54)
            background = barFill
        }
        if (showBack) {
            bar.addView(kit.iconButton(RoyalIcon.BACK, "بازگشت", ButtonKind.SECONDARY, 42) { host.onBackPressedCompat() })
            bar.addView(kit.hgap(10))
        }
        // Game pages keep a compact title; other pages show a large title that slides into the bar on scroll.
        val large = !compactHeader
        val smallTitle = kit.vertical().apply {
            addView(kit.text(title, if (large) TextStyle.HEADING else TextStyle.TITLE, Royal.title, maxLines = 1))
            subtitleView = null
            if (!large && !subtitle.isNullOrBlank()) addView(kit.text(subtitle, TextStyle.CAPTION, Royal.muted, maxLines = 1).also { subtitleView = it })
            if (large) alpha = 0f
        }
        bar.addView(smallTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        adTarget?.takeIf(GameLogoView::supports)?.let { game ->
            bar.addView(GameLogoView(host, game), GameLogoSize.HEADER.bounds(kit))
            bar.addView(kit.hgap(6))
        }
        actions.forEach {
            bar.addView(kit.hgap(6))
            bar.addView(it)
        }
        if(fitCourt) {
            bar.minimumHeight=kit.dp(44)
            bar.setPadding(kit.dp(8),0,kit.dp(8),0)
            subtitleView?.visibility=View.GONE
            if (!subtitle.isNullOrBlank()) bar.addView(kit.text(subtitle,TextStyle.CAPTION,Royal.muted,Gravity.CENTER,1))
        }
        root.addView(bar)
        val hairline = View(host).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.RIGHT_LEFT,
                intArrayOf(0, Royal.alpha(Royal.gold, if (light) 0.35f else 0.55f), 0)
            )
            if (large) alpha = 0f
        }
        root.addView(hairline, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, kit.dp(1)))
        val header = if (large) kit.vertical().apply {
            setPadding(kit.dp(4), kit.dp(2), kit.dp(4), kit.dp(14))
            addView(kit.text(title, TextStyle.DISPLAY, Royal.title, maxLines = 2).apply { setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, kit.textSize(26f)) })
            if (!subtitle.isNullOrBlank()) addView(kit.text(subtitle, TextStyle.LABEL, Royal.muted, maxLines = 2).also { subtitleView = it })
            addView(View(host).apply {
                background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.RIGHT_LEFT,
                    ThemeEngine.spec.primary).apply { cornerRadius = kit.dpf(2f) }
            }, LinearLayout.LayoutParams(kit.dp(34), kit.dp(3)).apply { topMargin = kit.dp(8) })
        } else null
        val column = kit.vertical().apply {
            setPadding(kit.dp(16), kit.dp(if (large) 2 else 10), kit.dp(16), kit.dp(22))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            if (header != null) addView(header, kit.fill())
            content()
            val placement = when (adZone) {
                "history", "ranking", "leagues", "result" -> "result_bottom"
                "hub", "settings", "game_setup" -> "hub_inline"
                else -> null
            }
            if (placement != null) AdEngine.slot(this@Screen, placement)?.let { addView(it) }
        }
        // Keep live round information outside the ledger and scrolling area.
        if (this is BoardScreen || this is MenfiHandScreen) {
            val pinned=kit.vertical().apply { setPadding(kit.dp(16),kit.dp(3),kit.dp(16),0) }
            val items=(0 until column.childCount).map { column.getChildAt(it) }.filter { it.tag=="round-info" }
            for(item in items){ column.removeView(item);pinned.addView(item) }
            if(items.isNotEmpty())root.addView(pinned,kit.fill())
        }
        if(fitCourt) {
            column.setPadding(kit.dp(8),kit.dp(3),kit.dp(8),kit.dp(4))
            root.addView(CourtViewport(column),LinearLayout.LayoutParams(-1,0,1f))
        } else root.addView(object : ScrollView(host) {
            override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
                super.onScrollChanged(l, t, oldl, oldt)
                if (header == null) return
                val f = (t / maxOf(1f, header.height * 0.75f)).coerceIn(0f, 1f)
                smallTitle.alpha = f
                hairline.alpha = f
                barFill.alpha = (255 * f).toInt()
            }
        }.apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(column)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        if (bottom != null) {
            root.addView(FrameLayout(host).apply {
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Royal.alpha(Royal.scrim, 0.2f), Royal.alpha(Royal.scrim, 0.92f))
                )
                setPadding(kit.dp(14), kit.dp(8), kit.dp(14), kit.dp(10))
                addView(bottom, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            })
        }
        if (navTab >= 0) root.addView(NavBar.view(this, navTab))
        return root
    }
}

open class MainActivity : Activity() {
    internal val writingQueue = WritingQueue()
    var adPreview: AdPreview? = null

    lateinit var repo: GameRepository
        private set
    lateinit var settings: AppSettings
        private set
    lateinit var kit: RoyalKit
        private set
    private lateinit var container: FrameLayout
    private lateinit var frame: LinearLayout
    private val proListener: () -> Unit = { handler.post { onProChanged() } }
    private lateinit var topAd: FrameLayout
    private lateinit var bottomAd: FrameLayout
    private lateinit var rootView: FrameLayout
    private val stack = ArrayList<Screen>()
    private val handler = Handler(Looper.getMainLooper())
    private var resumed = false
    internal val adForeground: Boolean get() = resumed
    private val accessHandler = Handler(Looper.getMainLooper())
    private var lastNoticeCheck = 0L
    private var lastScheduleMinute = -1L
    private var lastScheduleKey = ""
    private var lastUpdate: AppUpdate? = null
    private var promptedUpdateCode = 0
    private var updateDialog: android.app.Dialog? = null
    private var idleScreen: Screen? = null
    private var lastInteractionAt = 0L
    private var lastIdleAttemptAt = 0L
    private var idleShownAt = -120_000L
    private var idleShownSinceTouch = false
    private var touching = false
    private val updateLocked: Boolean get() = current is RequiredUpdateScreen
    private val accessTick = object : Runnable {
        override fun run() {
            if (!resumed) return
            if (android.os.SystemClock.uptimeMillis() - lastNoticeCheck >= 60_000) {
                lastNoticeCheck = android.os.SystemClock.uptimeMillis()
                Notices.check(this@MainActivity)
                if (!updateLocked) AdsManager.refresh(this@MainActivity)
            }
            reconcileAppUpdate()
            if (updateLocked) {
                accessHandler.postDelayed(this, 1000)
                return
            }
            val page = current
            if (page is HomeScreen && !kit.hasOpenDialogs() && ProState.consumeExpiredReward()) {
                kit.dialog("سپاس از همراهی شما", "زمان دسترسی هدیهٔ Pro تمام شد. بازی و اطلاعات شما محفوظ است؛ می‌توانید رایگان ادامه دهید یا اشتراک تهیه کنید.", null,
                    listOf(DialogAction("ادامهٔ رایگان",ButtonKind.PRIMARY),DialogAction("دیدن اشتراک‌ها"){push(ProScreen(this@MainActivity))})).show()
            } else if (page?.mafiaArea == true && !Gate.mafiaAccess(page)) {
                kit.dismissDialogs()
                if (audioUsed) { audio.stopCue(); audio.stopMusic() }
                current?.onHide()
                stack += ProScreen(this@MainActivity, "زمان تست مافیا تمام شد؛ برای ادامه اشتراک Pro بخرید. بازی شما ذخیره شده است.")
                render()
            }
            val minute = ProState.now() / 60
            if (lastScheduleMinute != minute) {
                lastScheduleMinute = minute
                val screen = current
                val schedule = screen?.let(AdEngine::activeScheduleKey).orEmpty()
                if (schedule != lastScheduleKey) {
                    lastScheduleKey = schedule
                    if (screen is HomeScreen) screen.resetCarousel()
                    if (screen?.adZone != null) refresh() else updateStickyAds()
                }
            }
            val key = current?.featureKey
            if (key != null && key in Features.newProModules && !ProState.access(key).allowed) refresh()
            if (page != null && !playing(page) && Gate.itemLocked("themes", ThemeEngine.spec.id)) applyTheme(settings.general.theme)
            checkIdleAd()
            accessHandler.postDelayed(this, 1000)
        }
    }

    val current: Screen? get() = stack.lastOrNull()

    /** Mafia narrator games and settings, kept in the same store as the score games. */
    val mafia: MafiaRepository by lazy { MafiaRepository(repo.store) }

    /** «پانتومیم» matches and words, and «جاسوس» games and words, in the same store. */
    val panto: PantoRepository by lazy { PantoRepository(repo.store) }
    val spy: SpyRepository by lazy { SpyRepository(repo.store) }

    /** Narrator cues, night music and voice recording. */
    val audio: MafiaAudio by lazy { MafiaAudio(this) }
    val gameAudio: GameAudio by lazy { GameAudio(this) }
    private var audioUsed = false
    fun audio(): MafiaAudio { audioUsed = true; return audio }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preview = adPreview
        repo = preview?.repository() ?: GameStore.open(this)
        settings = repo.settings()
        if(settings.general.paletteGeometry.isBlank()){
            settings=settings.copy(general=settings.general.copy(paletteGeometry=LegacyThemes.byId(settings.general.theme).id))
            repo.saveSettings(settings)
        }
        Themes.configureGeometry(settings.general.paletteGeometry)
        kit = RoyalKit(this) { settings }
        if (preview == null) {
            ProState.init(this)
            ThemeEngine.apply(availableTheme(settings.general.theme))
            LaunchLook.remember(this, ThemeEngine.spec, settings.general)
            PhotoStore.init(this)
            AdEngine.init(this)
        } else {
            val savedLook = getSharedPreferences(LaunchLook.PREFS, MODE_PRIVATE).getString("look", null)
            val savedTheme = savedLook?.let { runCatching { org.json.JSONObject(it).optString("id") }.getOrNull() }
            ThemeEngine.apply(Themes.byId(preview.theme.ifBlank { savedTheme ?: "midnight" }))
        }
        MafiaRoleRegistry.user = mafia.roleDefs()
        val root = FrameLayout(this).apply {
            background = BackdropDrawable(resources.displayMetrics.density)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        rootView = root
        container = FrameLayout(this)
        // Pages sit between two fixed ad bars (hidden unless the panel turns them on); the bars take their own
        // space, so they never cover a button, and they stay still while pages change.
        frame = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        topAd = FrameLayout(this).apply { visibility = View.GONE }
        bottomAd = FrameLayout(this).apply { visibility = View.GONE }
        frame.addView(topAd, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        frame.addView(container, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        frame.addView(bottomAd, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(frame, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (preview == null) {
            ProState.listeners += proListener
            ProSync.signedOutElsewhere = { showToast(it, long = true) }
        }
        setContentView(root)
        fitSystemBars(root)
        applyWindowSettings()
        if (preview != null) {
            val screen = preview.screen(this)
            stack += screen
            render(animate = false, notify = false)
            if (preview.pointsDialog && screen is PantoCategoryScreen) rootView.post { screen.previewPoints() }
            if (preview.placement == "referee_idle" && screen.idleAdEligible) showIdleAd(screen, preview.ad)
            if (preview.media != null || preview.ad.mediaKind.isNullOrBlank() || Build.DEVICE == "web") showPreviewPlayer()
            return
        }
        val restored = savedInstanceState?.getLong(STATE_SESSION, 0L)?.takeIf { it != 0L }?.let { repo.session(it) }
        if (restored != null) {
            stack += HomeScreen(this)
            stack += if (restored.finished) ResultScreen(this, restored) else boardFor(restored)
        } else if (savedInstanceState != null) {
            stack += HomeScreen(this)
        } else {
            stack += when {
                Build.DEVICE == "web" -> HomeScreen(this)
                Themes.isChosen(settings.general.theme) -> HomeScreen(this)
                else -> ThemeWelcomeScreen(this)
            }
        }
        if (!reconcileAppUpdate()) render(animate = false)
        root.post {
            if(!isFinishing && !isDestroyed) {
                Notices.channels(applicationContext)
                Notices.schedule(applicationContext)
            }
        }
        // Opened from a notification or a payment page: act once the first page is on screen.
        // (Behind the logo screen it waits for the logo to hand over to home; that hand-over clears pending posts.)
        if (intent?.data != null || intent?.hasExtra(Notices.EXTRA_TARGET) == true || TransferPlatform.receivedFile(intent) != null) {
            if (stack.lastOrNull() is SplashScreen) openAfterSplash = intent else post(500) { openFromIntent(intent) }
        }
    }

    protected fun updateAdPreviewMedia(file: java.io.File?) {
        val preview = adPreview ?: return
        preview.media = file
        render(animate = false, notify = false)
        val screen = current ?: return
        if (preview.placement == "referee_idle" && screen.idleAdEligible) showIdleAd(screen, preview.ad)
        showPreviewPlayer()
    }

    fun updateAdPreviewStyle(cropX: Int, cropY: Int, radius: Int) {
        val preview = adPreview ?: return
        preview.setStyle(cropX, cropY, radius)
        val screen = current ?: return
        if (preview.fullscreen || preview.placement == "referee_idle") {
            preview.dialog?.dismiss()
            if (preview.fullscreen) showPreviewPlayer()
            else if (screen.idleAdEligible) showIdleAd(screen, preview.ad)
        } else render(animate = false, notify = false)
    }

    private fun showPreviewPlayer() {
        val preview = adPreview ?: return
        val screen = current ?: return
        if (preview.fullscreen) rootView.post {
            if (!isFinishing) AdEngine.fullScreen(screen, preview.placement, preview.ad, preview.rewarded, countImpression = false) {}
        }
    }

    /** «Back to the app» link of the payment page (divan://pay/…): just shows the Pro page, which asks the server. */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openFromIntent(intent)
    }

    fun openFromIntent(intent: android.content.Intent?) {
        if (updateLocked || adPreview != null) return
        TransferPlatform.receivedFile(intent)?.let { file ->
            if (stack.lastOrNull() is SplashScreen) openAfterSplash = intent
            else current?.readTransferFile(file)
            return
        }
        val data = intent?.data
        TransferLink.read(data)?.let { code ->
            if (current is SplashScreen) openAfterSplash = intent else current?.receiveTransferLink(code)
            return
        }
        if (data != null && data.scheme == "divan" && data.host == "pay" && ProState.pendingOrder != null) {
            if (current !is ProScreen) push(ProScreen(this)) else current?.onShow()
            return
        }
        // A tapped notification: opens an allowed in-app page only.
        Notices.opened(this, intent)
    }

    fun showUpdateFromNotice() = showUpdate(manual = true)

    fun showUpdate(manual: Boolean = false) {
        if (!resumed || current is SplashScreen || updateLocked || kit.hasOpenDialogs()) return
        val update = AppUpdates.available(this)?.takeUnless { it.required } ?: return
        if (!manual && promptedUpdateCode == update.versionCode) return
        promptedUpdateCode = update.versionCode
        updateDialog = AppUpdates.showOptional(this, update)
    }

    /** Keeps the navigation stack intact while showing the mandatory update instead of the current page. */
    private fun reconcileAppUpdate(): Boolean {
        val update = AppUpdates.available(this)
        val changed = update != lastUpdate
        if (changed) {
            updateDialog?.dismiss()
            lastUpdate = update
        }
        val lock = current as? RequiredUpdateScreen
        if (update?.required == true) {
            if (lock == null) {
                saveScroll()
                current?.onHide()
                cancelPosts()
                kit.dismissDialogs()
                gameAudio.pause()
                if (audioUsed) {
                    audio.stopCue()
                    audio.stopMusic()
                    if (audio.isRecording) audio.stopRecording(discard = true)
                }
                pendingTransferScan = null
                pendingResult = null
                pendingPermission = null
                stack += RequiredUpdateScreen(this, update)
                render(animate = false)
                return true
            }
            if (changed) {
                lock.update = update
                refresh()
            }
            return false
        }
        if (lock != null) {
            stack.removeAt(stack.lastIndex)
            render(animate = false)
            return true
        }
        if (changed && resumed && current is HomeScreen) refresh()
        showUpdate()
        return false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        stack.lastOrNull { it.sessionId != null }?.sessionId?.let { outState.putLong(STATE_SESSION, it) }
    }

    private var firstResume = true

    override fun onResume() {
        super.onResume()
        if (adPreview != null) return
        // Plans, module access and the account are refreshed in the background; games never wait for it.
        if (Build.FINGERPRINT != "robolectric") ProSync.onStart()
        resumed = true
        restartIdleClock()
        accessHandler.removeCallbacks(accessTick)
        accessHandler.postDelayed(accessTick, if(firstResume) 1000L else 0L)
        gameAudio.enter(current?.audioScope)
        // Home was just built by onCreate. A real foreground return still refreshes its data.
        if (!firstResume || current !is HomeScreen) current?.onForeground()
        firstResume = false
        current?.onShow()
        BoardNetwork.resumeHotspot(this)
        Notices.enterForeground(this)
        lastNoticeCheck = android.os.SystemClock.uptimeMillis()
        Notices.check(this)
        // Native-only bridge: the web build has no Firebase dependency.
        runCatching { Class.forName("com.meysam.divanpush.PushRuntime").getField("INSTANCE").get(null).let { runtime -> runtime.javaClass.getMethod("connect", android.content.Context::class.java, String::class.java, String::class.java).invoke(runtime, this, StoreInfo.apiBase, StoreInfo.storeId) } }
        if (!updateLocked) {
            AdsManager.refresh(this)
            AdsManager.recover(this)
        }
    }

    override fun onPause() {
        if (adPreview != null) { super.onPause(); return }
        BoardNetwork.hideHotspot(this)
        touching = false
        Notices.leaveForeground(this)
        AdEngine.flush()
        gameAudio.pause()
        current?.onActivityPause()
        resumed = false
        accessHandler.removeCallbacks(accessTick)
        if (audioUsed) {
            audio.stopMusic()
            if (audio.isRecording) audio.stopRecording(discard = true)
        }
        super.onPause()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> adInteraction(true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> adInteraction(false)
        }
        return super.dispatchTouchEvent(event)
    }

    fun adInteraction(pointerDown: Boolean) {
        if (adPreview != null) return
        touching = pointerDown
        restartIdleClock()
    }

    private fun restartIdleClock() {
        lastInteractionAt = android.os.SystemClock.uptimeMillis()
        idleShownSinceTouch = false
    }

    private fun checkIdleAd() {
        val screen = current ?: return
        if (!resumed || !AdEngine.idleEnabled(screen) || !rootView.hasWindowFocus() || kit.hasOpenDialogs() ||
            rootView.findFocus() is android.widget.EditText) {
            restartIdleClock()
            return
        }
        val now = android.os.SystemClock.uptimeMillis()
        if (touching || idleShownSinceTouch || now - lastInteractionAt < AdEngine.idleDelayMs() ||
            idleShownAt >= 0L && now - idleShownAt < AdEngine.fullScreenGapMs() || now - lastIdleAttemptAt < 5_000L) return
        lastIdleAttemptAt = now
        if (AdEngine.showIdleInterstitial(screen)) { idleShownAt = now; idleShownSinceTouch = true }
    }

    private fun showIdleAd(screen: Screen, ad: DirectAd) {
        AdEngine.fullScreen(screen, "referee_idle", ad, rewarded = false, countImpression = false) {}
    }

    override fun onDestroy() {
        if (adPreview != null) { super.onDestroy(); return }
        current?.onActivityDestroy()
        BoardNetwork.stopHotspot(this)
        AdsManager.release()
        ProState.listeners -= proListener
        ProSync.signedOutElsewhere = null
        gameAudio.release()
        if (audioUsed) audio.release()
        super.onDestroy()
    }

    private var adKeyboardVisible = false

    /**
     * Draws behind the status and navigation bars on every Android version (Android 15 forces this)
     * and pads the content by the bars, display cutout and keyboard so nothing is hidden under them.
     */
    @Suppress("DEPRECATION")
    private fun fitSystemBars(root: FrameLayout) {
        paintSystemBars()
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
        } else {
            root.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        root.setOnApplyWindowInsetsListener { _, insets ->
            val oldPadding = frame.paddingTop + frame.paddingBottom
            val keyboard = if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val ime = insets.getInsets(WindowInsets.Type.ime())
                frame.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
                ime.bottom > bars.bottom
            } else {
                frame.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                root.findFocus() is android.widget.EditText && insets.systemWindowInsetBottom > kit.dp(100)
            }
            if (keyboard != adKeyboardVisible || oldPadding != frame.paddingTop + frame.paddingBottom) {
                adKeyboardVisible = keyboard
                root.post { updateStickyAds() }
            }
            insets
        }
        root.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) root.post { updateStickyAds() }
        }
        root.requestApplyInsets()
    }

    /** Bar colours of the active style; light styles get dark status and navigation icons. */
    @Suppress("DEPRECATION")
    private fun paintSystemBars() {
        val light = ThemeEngine.spec.light
        window.statusBarColor = Royal.alpha(Royal.scrim, if (light) 0.72f else 0.55f)
        window.navigationBarColor = Royal.alpha(Royal.scrim, if (light) 0.9f else 0.75f)
        if (Build.VERSION.SDK_INT >= 30) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (light) mask else 0, mask)
        } else if (Build.VERSION.SDK_INT >= 23) {
            var flags = rootView.systemUiVisibility
            val lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or if (Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
            flags = if (light) flags or lightFlags else flags and lightFlags.inv()
            rootView.systemUiVisibility = flags
        }
    }

    private fun availableTheme(id: String): ThemeSpec {
        val requested = Themes.byId(id)
        if (!Gate.itemLocked("themes", requested.id)) return requested
        return Themes.all.firstOrNull { !Gate.itemLocked("themes", it.id) } ?: Themes.FALLBACK
    }

    /** Switches the whole interface to another style without losing the page stack. */
    fun applyTheme(id: String) {
        Themes.configureGeometry(settings.general.paletteGeometry)
        val next = availableTheme(id)
        if (next === ThemeEngine.spec) return
        ThemeEngine.apply(next)
        LaunchLook.remember(this, next, settings.general)
        rootView.background = BackdropDrawable(resources.displayMetrics.density)
        paintSystemBars()
        refresh()
    }

    fun applyWindowSettings() {
        if (settings.general.keepScreenAwake) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val before = settings.general
        settings = transform(settings)
        repo.saveSettings(settings)
        if (settings.general.animations != before.animations) LaunchLook.remember(this, ThemeEngine.spec, settings.general)
        applyWindowSettings()
        if (settings.general.theme != before.theme || settings.general.paletteGeometry != before.paletteGeometry) applyTheme(settings.general.theme)
    }

    fun push(screen: Screen) {
        if (updateLocked) return
        if (!Gate.allows(this, screen)) return
        saveScroll()
        current?.onHide()
        stack += screen
        render()
    }

    /** Replaces the top screen (for example board → result) without growing the back stack. */
    fun replace(screen: Screen) {
        if (updateLocked) return
        if (!Gate.allows(this, screen)) return
        current?.onHide()
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        stack += screen
        render()
    }

    fun resetTo(vararg screens: Screen) {
        if (updateLocked) return
        screens.lastOrNull()?.let { if (!Gate.allows(this, it)) return }
        current?.onHide()
        stack.clear()
        stack.addAll(screens)
        render()
    }

    /** Return directly to the result on a winning hand. Avoid building two boards in one frame. */
    internal fun returnFromScore(session:GameSession,index:Int,ended:Boolean,edited:Boolean=false) {
        val board=stack.getOrNull(stack.lastIndex-1) as? BoardScreen
        if(board?.session===session && !updateLocked) {
            if(ended) {
                current?.onHide()
                stack.removeAt(stack.lastIndex)
                replace(ResultScreen(this,session,index))
                return
            }
            board.newEntry=index
            if(!edited && design(session.game)!=ScoreDesign.CLASSIC)board.savedScroll=0
        }
        pop()
        if(ended)replace(ResultScreen(this,session,index))
    }

    fun pop() {
        if (updateLocked) return
        if (stack.size <= 1) {
            finish()
            return
        }
        current?.onHide()
        stack.removeAt(stack.lastIndex)
        render(forward = false)
    }

    internal fun refreshScore() {
        current?.savedScroll=0
        render(animate=false,notify=false)
    }

    /** Rebuilds the visible screen, e.g. after its state changed. */
    fun refresh() {
        saveScroll()
        render(animate = false, notify = false)
    }

    /** Remembers how far the page on screen is scrolled (the last child is the page being shown). */
    private fun saveScroll() {
        val screen = current ?: return
        val page = container.getChildAt(container.childCount - 1) ?: return
        findScroll(page)?.let { screen.savedScroll = it.scrollY }
    }

    /** Puts a rebuilt or returning page back where the user left it, once it is laid out. */
    private fun restoreScroll(view: View, y: Int) {
        if (y <= 0) return
        val sv = findScroll(view) ?: return
        sv.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (sv.viewTreeObserver.isAlive) sv.viewTreeObserver.removeOnPreDrawListener(this)
                sv.scrollTo(0, y)
                return true
            }
        })
    }

    private var toastView: View? = null
    private var toastHide: Runnable? = null
    /** Own timer of the toast: page changes clear [handler]'s posts, which must never leave a toast on screen. */
    private val toastHandler = Handler(Looper.getMainLooper())

    /**
     * The app's own toast: a framed pill in the active style (panel colours, metal border, the app's font) that springs
     * up above the bottom bar and fades away; a new message replaces the one on screen.
     */
    fun showFloatingNotice(title: String, body: String) {
        showToast(listOf(title, body).filter(String::isNotBlank).joinToString("\n"), long = true, atTop = true)
    }

    fun showToast(message: String, long: Boolean = false, atTop: Boolean = false) {
        if (isFinishing || message.isBlank()) return
        val d = resources.displayMetrics.density
        toastHide?.let { toastHandler.removeCallbacks(it) }
        toastView?.let { it.animate().cancel(); rootView.removeView(it) }
        val t = TextView(this).apply {
            text = message
            setTextColor(Royal.ivory)
            textSize = 14f
            typeface = RoyalFonts.get(context, true)
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_RTL
            setLineSpacing(0f, 1.3f)
            maxWidth = (resources.displayMetrics.widthPixels * 0.86f).toInt()
            setPadding((20 * d).toInt(), (12 * d).toInt(), (20 * d).toInt(), (13 * d).toInt())
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Royal.panelTop, Royal.panelBottom)
            ).apply { cornerRadius = 22 * d; setStroke((1.4f * d).toInt().coerceAtLeast(1), Royal.alpha(Royal.metal, 0.9f)) }
            elevation = 12 * d
        }
        val verticalGravity = if (atTop) Gravity.TOP else Gravity.BOTTOM
        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, verticalGravity or Gravity.CENTER_HORIZONTAL)
            .apply {
                if (atTop) topMargin = frame.paddingTop + (12 * d).toInt()
                else bottomMargin = frame.paddingBottom + (92 * d).toInt()
            }
        rootView.addView(t, lp)
        toastView = t
        t.alpha = 0f; t.translationY = 26 * d; t.scaleX = 0.86f; t.scaleY = 0.86f
        t.animate().translationY(0f).scaleX(1f).scaleY(1f).setDuration(Motion.SPRING_ITEM).setInterpolator(Motion.JELLY).withLayer().start()
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 200; interpolator = Motion.EASE_OUT
            addUpdateListener { t.alpha = it.animatedValue as Float }
            start()
        }
        val hide = Runnable {
            t.animate().alpha(0f).translationY(14 * d).scaleX(0.94f).scaleY(0.94f).setDuration(220).setInterpolator(Motion.EASE_IN)
                .withEndAction { rootView.removeView(t); if (toastView === t) toastView = null }.start()
            // Safety net: gone even if the animation never ends (system animations off, view detached).
            toastHandler.postDelayed({ if (t.parent != null) rootView.removeView(t); if (toastView === t) toastView = null }, 400)
        }
        toastHide = hide
        toastHandler.postDelayed(hide, if (long || message.length > 60) 3800L else 2400L)
    }

    fun onBackPressedCompat() {
        if (adPreview != null) { finish(); return }
        if (current?.onBack() == true) return
        pop()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        onBackPressedCompat()
    }

    fun post(delayMs: Long, action: () -> Unit) {
        handler.postDelayed(action, delayMs)
    }

    /** A notification or payment link that opened the app, acted on once the logo screen has given way to home. */
    var openAfterSplash: Intent? = null

    fun cancelPosts() {
        handler.removeCallbacksAndMessages(null)
    }

    private var pendingResult: ((Uri?) -> Unit)? = null

    /** Opens the system file picker; [onResult] gets the chosen document (null when cancelled). */
    fun pickDocument(create: Boolean, fileName: String, onResult: (Uri?) -> Unit) {
        val intent = if (create) {
            Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = when(fileName.substringAfterLast('.')){"pdf"->"application/pdf";"csv"->"text/csv";else->"application/json"}
                putExtra(Intent.EXTRA_TITLE, fileName)
            }
        } else {
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
        }
        pendingResult = onResult
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_DOCUMENT)
        } catch (e: Exception) {
            pendingResult = null
            kit.toast("انتخاب فایل در این گوشی در دسترس نیست")
        }
    }

    /** Opens the system picker for any of [mimeTypes] (e.g. audio or images). */
    fun pickFile(mimeTypes: Array<String>, onResult: (Uri?) -> Unit) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (mimeTypes.size == 1) mimeTypes[0] else "*/*"
            if (mimeTypes.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
        }
        pendingResult = onResult
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_DOCUMENT)
        } catch (e: Exception) {
            pendingResult = null
            kit.toast("انتخاب فایل در این گوشی در دسترس نیست")
        }
    }

    private var pendingPermission: ((Boolean) -> Unit)? = null

    /** Asks for the microphone (Android 6+); older versions grant it at install. */
    fun requestMicrophone(onResult: (Boolean) -> Unit) {
        if (Build.VERSION.SDK_INT < 23 || checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            onResult(true)
            return
        }
        pendingPermission = onResult
        requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        BoardNetwork.hotspotPermission(this,requestCode)
        if(requestCode==7001){Notices.updatePushConsent(this);Notices.check(this)}
        if (requestCode != REQUEST_MIC) return
        val callback = pendingPermission ?: return
        pendingPermission = null
        callback(grantResults.isNotEmpty() && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED)
    }

    @Deprecated("Deprecated in Java")
    private var pendingTransferScan: ((String?) -> Unit)? = null

    internal var networkResult: ((Int, Intent?) -> Unit)? = null

    fun scanTransfer(onResult: (String?) -> Unit) {
        if (!TransferPlatform.available() || pendingTransferScan != null) return
        pendingTransferScan = onResult
        if (runCatching { TransferPlatform.startScan(this) }.isFailure) {
            pendingTransferScan = null
            kit.toast("دوربین برای اسکن باز نشد")
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 7145) {
            val callback=networkResult
            networkResult=null
            callback?.invoke(resultCode,data)
            return
        }
        if (TransferPlatform.isScan(requestCode)) {
            val callback = pendingTransferScan
            pendingTransferScan = null
            callback?.invoke(TransferPlatform.result(requestCode, resultCode, data))
            return
        }
        if (requestCode != REQUEST_DOCUMENT) return
        val callback = pendingResult ?: return
        pendingResult = null
        callback(if (resultCode == RESULT_OK) data?.data else null)
    }

    /**
     * Draws [view] at the given width into a PNG and opens the share sheet. The view is laid out
     * off screen, so it never disturbs the current page.
     */
    fun shareImage(view: View, title: String, widthPx: Int = kit.dp(420)) {
        try {
            view.layoutDirection = View.LAYOUT_DIRECTION_RTL
            view.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            // Bound memory for continuous ledgers on small devices without clipping old hands.
            val w=view.measuredWidth.coerceAtLeast(1)
            val h=view.measuredHeight.coerceAtLeast(1)
            val scale=minOf(1f, 16000f/h, kotlin.math.sqrt(5000000f/w/h))
            val bitmap=Bitmap.createBitmap(kotlin.math.ceil(w*scale).toInt(),kotlin.math.ceil(h*scale).toInt(),Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            BackdropDrawable(resources.displayMetrics.density).apply { setBounds(0, 0, bitmap.width, bitmap.height) }.draw(canvas)
            canvas.scale(scale,scale)
            view.draw(canvas)
            val file = java.io.File(shareDirectory(), "divan-${System.currentTimeMillis()}.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            val uri = Uri.parse("content://${ShareProvider.authority(packageName)}/${file.name}")
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, title)
                clipData = android.content.ClipData.newRawUri(title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "اشتراک تصویر").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: Exception) {
            kit.toast("ساخت تصویر ممکن نشد")
        }
    }

    /** Sends a text file (a backup) to any app the user picks, e.g. a messenger or cloud drive. */
    fun shareFile(name: String, text: String, mime: String) = shareBytes(name,text.toByteArray(Charsets.UTF_8),mime)

    fun shareBytes(name:String, bytes:ByteArray, mime:String) {
        try {
            val file = java.io.File(shareDirectory(), name)
            file.writeBytes(bytes)
            val uri = Uri.parse("content://${ShareProvider.authority(packageName)}/${file.name}")
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = android.content.ClipData.newRawUri(name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, if (mime == GameTransfer.MIME) "ارسال بازی یا لیگ" else if(name.startsWith("divan-studio")) "اشتراک گزارش" else "ارسال فایل پشتیبان").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: Exception) {
            kit.toast("ارسال فایل ممکن نشد")
        }
    }

    private fun shareDirectory() = java.io.File(cacheDir, ShareProvider.DIR).apply {
        mkdirs()
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
    }

    /** Reads settings again after a backup replaced them. */
    fun reloadSettings() {
        settings = repo.settings()
        applyWindowSettings()
        applyTheme(settings.general.theme)
    }

    fun boardFor(session: GameSession): Screen = when (session.game) {
        GameType.SHALAM -> ShalamBoardScreen(this, session)
        GameType.MENFI -> MenfiBoardScreen(this, session)
        GameType.HEZARTAII -> HezarBoardScreen(this, session)
        GameType.DOLO -> DoloBoardScreen(this, session)
    }

    /** Opens a stored game: unfinished games go to their board, finished ones to the result page. */
    fun openSession(session: GameSession) {
        push(if (session.finished) ResultScreen(this, session) else boardFor(session))
    }

    private var transition = 0

    /** The running fade-in of the newest page (stopped when another page replaces it mid-way). */
    private var pageFade: android.animation.ValueAnimator? = null

    private var tableOrientation = false
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        reflowTable()
    }

    // Keep the screen, its engine, revision and pending bot callback. Recreate only the layout.
    fun reflowTable() {
        val screen=current ?: return
        if(!screen.rotateTable || adPreview!=null) return
        // The referee lays itself out on size changes. Rebuilding it cancels the entry and crown animations.
        if(screen is HokmRefereeScreen) return
        screen.savedScroll=0
        render(animate=false,notify=false)
    }

    private var immersiveCourt=false
    @Suppress("DEPRECATION")
    private fun courtBars(active:Boolean) {
        if(immersiveCourt==active) return
        immersiveCourt=active
        if(Build.VERSION.SDK_INT>=30) {
            window.insetsController?.apply {
                if(active) {
                    systemBarsBehavior=WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsets.Type.systemBars())
                } else {
                    show(WindowInsets.Type.systemBars())
                    systemBarsBehavior=WindowInsetsController.BEHAVIOR_SHOW_BARS_BY_TOUCH
                }
            }
        } else {
            val mask=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            rootView.systemUiVisibility=if(active) rootView.systemUiVisibility or mask else rootView.systemUiVisibility and mask.inv()
        }
        rootView.requestApplyInsets()
    }

    private fun render(animate: Boolean = true, forward: Boolean = true, notify: Boolean = true) {
        val screen = current ?: return
        if (idleScreen !== screen) {
                restartIdleClock()
            idleScreen = screen
        }
        val restricted = screen.featureKey?.takeIf { adPreview == null && it in Features.newProModules && !ProState.access(it).allowed }
        if (restricted != null) {
            kit.dismissDialogs()
            screen.onHide()
            stack.removeAt(stack.lastIndex)
            stack += ProScreen(this, "«${Features.titles[restricted]}» از امکانات Pro است.")
            render(animate, forward, notify)
            return
        }
        if (adPreview == null && screen.mafiaArea && !Gate.mafiaAccess(screen)) {
            kit.dismissDialogs()
            if (audioUsed) { audio.stopCue(); audio.stopMusic() }
            screen.onHide()
            stack += ProScreen(this, "مافیا به اشتراک Pro نیاز دارد؛ تست ۱۰ دقیقه‌ای فقط یک بار پس از ثبت‌نام فعال می‌شود.")
            render(animate, forward, notify)
            return
        }
        pageFade?.cancel()
        pageFade = null
        if (adPreview == null) AdsManager.releaseBanners()
        if(adPreview==null && tableOrientation!=screen.rotateTable) {
            tableOrientation=screen.rotateTable
            setRequestedOrientation(if(tableOrientation) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER
                else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        }
        screen.inlineAdReserved = false
        courtBars(screen.fitCourt)
        val view = screen.build()
        if (adPreview == null) restoreScroll(view, screen.savedScroll) else adPreview?.prepare(view)
        if (view.parent === container) {
            // The turn control stays attached while its board updates.
            transition++
            for (i in container.childCount-1 downTo 0) {
                val child=container.getChildAt(i)
                child.animate().cancel()
                if(child!==view)container.removeViewAt(i)
            }
            view.alpha=1f
            view.translationX=0f
        } else if (!animate || !settings.general.animations) {
            transition++
            for (i in 0 until container.childCount) container.getChildAt(i).animate().cancel()
            container.removeAllViews()
            container.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        } else {
            // Slide + fade on hardware layers (RTL: a new page enters from the left, going back slides it to the right).
            // The motion starts only after the new page's first frame is drawn, so building and drawing a heavy page
            // never eats the animation's frames.
            val shift = container.width.takeIf { it > 0 }?.let { it * 0.22f } ?: kit.dpf(80f)
            // Only the page on screen slides out; anything left from an interrupted transition goes at once.
            val children = (0 until container.childCount).map { container.getChildAt(it) }
            children.forEach { it.animate().cancel() }
            children.dropLast(1).forEach { container.removeView(it) }
            val olds = children.takeLast(1).onEach { it.isEnabled = false; it.alpha = 1f; it.translationX = 0f }
            val id = ++transition
            container.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            view.alpha = 0f
            view.translationX = if (forward) -shift else shift
            val entrance = Entrance.prepare(view, resources.displayMetrics.density)
            ArtWarmer.hold(Motion.PAGE_IN + 400)
            val start = Runnable {
                if (id != transition) return@Runnable
                olds.forEach { old ->
                    old.animate().alpha(0f).translationX(if (forward) shift * 0.6f else -shift * 0.6f).setDuration(Motion.PAGE_OUT)
                        .setInterpolator(Motion.EASE_IN_OUT).withLayer().withEndAction { container.removeView(old) }.start()
                }
                // The new page slides in on a soft spring (a little past its place, then settles); it fades in quickly.
                view.animate().translationX(0f).setDuration(Motion.SPRING_PAGE).setInterpolator(Motion.SPRING).withLayer().start()
                pageFade = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = Motion.PAGE_IN
                    interpolator = Motion.EASE_OUT
                    addUpdateListener { view.alpha = it.animatedValue as Float }
                    start()
                }
                Entrance.play(entrance)
            }
            view.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnPreDrawListener(this)
                    view.post(start)
                    return true
                }
            })
        }
        if (resumed) gameAudio.enter(screen.audioScope)
        if (notify && resumed) screen.onShow()
        updateStickyAds()
    }

    /** Fixed top / bottom ad bars for pages that allow them; an ad that is already showing is left in place. */
    fun updateStickyAds() {
        val screen = current
        val windowHeight = rootView.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        val height = (windowHeight - frame.paddingTop - frame.paddingBottom) / kit.density
        val safe = screen != null && screen !is SplashScreen && screen !is ThemeWelcomeScreen && screen !is PlayScreen && !adKeyboardVisible
        AdEngine.sticky(screen.takeIf { adPreview != null || safe && height >= 460 }, "sticky_bottom", bottomAd)
        AdEngine.sticky(screen.takeIf { adPreview != null || safe && height >= 320 && (bottomAd.childCount == 0 || height >= 600) },
            "sticky_top", topAd)
    }

    /** New plans, rules or ads from the server, Pro bought or ended: pages that show ads or Pro are redrawn. */
    private fun playing(screen: Screen) = screen is PlayScreen || screen is MafiaScreen ||
        screen is PantoScreen || screen is SpyTimerScreen || screen is SpyRevealScreen || screen.sessionId != null

    private fun onProChanged() {
        val screen = current ?: return
        if (playing(screen)) {
            updateStickyAds()
            return
        }
        val chosen = Themes.byId(settings.general.theme)
        if (Gate.itemLocked("themes", ThemeEngine.spec.id) ||
            (chosen.id != ThemeEngine.spec.id && !Gate.itemLocked("themes", chosen.id) && screen !is ThemeWelcomeScreen && settings.general.theme.isNotBlank())) {
            applyTheme(settings.general.theme)
        } else if (screen.adZone != null || screen is ThemeScreen || screen is ThemeWelcomeScreen) refresh()
        else updateStickyAds()
    }

    private fun findScroll(view: View): ScrollView? {
        if (view is ScrollView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) findScroll(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    companion object {
        private const val STATE_SESSION = "session_id"
        private const val REQUEST_DOCUMENT = 4101
        private const val REQUEST_MIC = 4102
    }
}
