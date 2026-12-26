package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

const val APP_VERSION_NAME = "5.6.21"
const val APP_VERSION_LABEL = "نسخهٔ ۵.۶.۲۱"

class SplashScreen(host: MainActivity) : Screen(host) {
    /**
     * The entrance plays on the phone; the web versions already played it on their loading page (same picture),
     * and with «انیمیشن‌های روان» off the logo is shown still.
     */
    private val animated: Boolean get() = settings.general.animations && android.os.Build.DEVICE != "web"
    private val staged = ArrayList<Pair<View, Long>>()

    override fun build(): View = FrameLayout(host).apply {
        staged.clear()
        val fan = SplashFanView(host)
        addView(kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
            addView(fan, LinearLayout.LayoutParams(kit.dp(280), kit.dp(215)))
            addView(kit.gap(6))
            addView(stage(kit.text("دیوان امتیاز", TextStyle.DISPLAY, Royal.goldLight, Gravity.CENTER).apply { textSize = kit.textSize(34f) }, 1160))
            addView(stage(kit.text("داور و دفتر امتیاز شاهانه", TextStyle.BODY, Royal.muted, Gravity.CENTER), 1320))
            addView(kit.gap(10))
            addView(stage(kit.divider(), 1430), LinearLayout.LayoutParams(kit.dp(220), kit.dp(18)))
            addView(stage(kit.text(gameNames(), TextStyle.LABEL_BOLD, Royal.gold, Gravity.CENTER).apply { setLineSpacing(kit.dpf(4f), 1f) }, 1530))
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        addView(stage(kit.text("$APP_VERSION_LABEL  •  آفلاین", TextStyle.CAPTION, Royal.dim, Gravity.CENTER), 1660),
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply { bottomMargin = kit.dp(28) })
        isClickable = true
        setOnClickListener { goHome() }
        if (animated) {
            fan.play()
            staged.forEach { (v, delay) -> rise(v, delay) }
        } else {
            fan.still()
        }
    }

    private fun stage(v: View, delay: Long): View {
        staged += v to delay
        if (animated) { v.alpha = 0f; v.translationY = kit.dpf(18f) }
        return v
    }

    /** One line of text coming up into place on the spring while it fades in. */
    private fun rise(v: View, delay: Long) {
        v.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(340).setInterpolator(Motion.EASE_OUT).start()
    }

    private var done = false

    /** Games in the same order as Home. */
    private fun gameNames(): String {
        val names = GameType.values().map { it.title } + "حکم" + partyGames.values
        return names.chunked(4).joinToString("\n") { it.joinToString("  •  ") }
    }

    private fun goHome() {
        if (done) return
        done = true
        host.cancelPosts()
        host.resetTo(if (Themes.isChosen(settings.general.theme)) HomeScreen(host) else ThemeWelcomeScreen(host))
        host.openAfterSplash?.let { intent -> host.openAfterSplash = null; host.post(350) { host.openFromIntent(intent) } }
    }

    /** Home follows once the logo has been seen (after its entrance, or briefly when it is still); a touch skips it. */
    override fun onShow() {
        host.post(if (animated) ENTRANCE_MS else LOGO_MS) { goHome() }
    }

    companion object {
        const val LOGO_MS = 650L
        /** The whole entrance plus a short look at the finished logo (a touch skips it). */
        const val ENTRANCE_MS = 2250L
        @Volatile var askedThisRun = false
    }

    override fun onHide() {
        host.cancelPosts()
    }
}

class HomeScreen(host: MainActivity) : Screen(host) {
    private var campaignId: Int? = null
    private var selectedSlide: Pair<Int, String?>? = null
    private var carousel: HomeAdCarousel? = null
    private var firstAdShown = -1L
    private var carouselDismissed = false
    /** First run: one clear question about offers in the notification bar (Pro players are not asked). */
    private fun askAboutOffers() {
        if (Notices.asked(host) || ProState.isPro || SplashScreen.askedThisRun) return
        SplashScreen.askedThisRun = true
        host.post(900) {
            if (host.current !== this || kit.hasOpenDialogs()) return@post
            kit.dialog("اعلان پیشنهادها",
                "دیوان می‌تواند پیشنهادها و تخفیف‌های خودش را (حداکثر یکی در روز) در نوار اعلان گوشی نشان دهد. هر وقت خواستید از «تنظیمات ← اعلان‌ها» خاموشش کنید.",
                null, listOf(
                    DialogAction("بله، اعلان بده", ButtonKind.PRIMARY) { Notices.setOffers(host, true); Notices.requestPermission(host); Notices.schedule(host) },
                    DialogAction("نه، ممنون") { Notices.setOffers(host, false) }
                )).show()
        }
    }

    override fun onShow() {
        super.onShow()
        askAboutOffers()
        AdsManager.prepareReward(host)
        RewardInvitation.offer(this)
    }

    override fun onHide() {
        resetCarousel()
    }

    internal fun resetCarousel() {
        carousel?.stopForExit()
        carousel = null
        campaignId = null
        selectedSlide = null
        firstAdShown = -1L
        carouselDismissed = false
    }

    override fun onForeground() {
        host.refresh()
    }

    override val adZone: String? get() = "home"
    override fun build(): View {
        val column = kit.vertical().apply {
            setPadding(kit.dp(16), kit.dp(6), kit.dp(16), kit.dp(18))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        column.addView(topBar())
        if (AppUpdates.available(host) != null) {
            column.addView(kit.button("به‌روزرسانی برنامه", ButtonKind.PRIMARY, height = 44) { host.showUpdate(manual = true) }, kit.spaced(8))
        }
        GameType.values().forEach { column.addView(tableRow(it),kit.spaced(7)) }
        column.addView(tableRow(null),kit.spaced(7))
        column.addView(kit.grid(3,partyGames.map { (key,title)->
            kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
                background=PanelDrawable(kit.density,PanelStyle.RAISED,16f)
                setPadding(kit.dp(2),kit.dp(6),kit.dp(2),kit.dp(7))
                addView(GameLogoView(host,key),GameLogoSize.CONTINUE.bounds(kit))
                addView(kit.text(title,TextStyle.LABEL_BOLD,Royal.ivory,Gravity.CENTER,1))
                contentDescription=title
                isFocusable=true
                setOnClickListener {
                    kit.tap(it)
                    when(key) {
                        "panto"->host.push(PantoHomeScreen(host))
                        "spy"->host.push(SpyHomeScreen(host))
                        else->host.push(MafiaHomeScreen(host))
                    }
                }
                setOnLongClickListener { chooseLook(key,title);true }
            }
        }),kit.spaced(7))
        column.addView(kit.button("بازی‌ساز",ButtonKind.SECONDARY,RoyalIcon.EDIT,48) {
            host.push(BuilderHome(host))
        },kit.spaced(10))
        if (AdEngine.campaigns(this, "home_carousel", campaignId).isNotEmpty()) column.addView(homeCarousel())
        column.addView(kit.button("انتقال بازی و لیگ", ButtonKind.SECONDARY, RoyalIcon.SHARE, 48) {
            host.push(TransferScreen(host))
        }, kit.spaced(8))
        column.addView(kit.section("دیوان", RoyalIcon.CROWN))
        column.addView(kit.vertical().apply {
            background = PanelDrawable(kit.density, PanelStyle.NORMAL, 22f)
            setPadding(kit.dp(6), kit.dp(10), kit.dp(6), kit.dp(12))
            addView(kit.grid(5, listOf(
                kit.toolTile(RoyalIcon.TROPHY, "لیگ‌ها") { host.push(LeagueListScreen(host)) },
                kit.toolTile(RoyalIcon.HISTORY, "تاریخچه") { Gate.open(this@HomeScreen, "history") { host.push(HistoryScreen(host)) } },
                kit.toolTile(RoyalIcon.PLAYERS, "افراد و تیم‌ها") { host.push(PlayersScreen(host)) },
                kit.toolTile(RoyalIcon.CROWN, "رنک‌بندی") { Gate.open(this@HomeScreen, "rankings") { host.push(RankingScreen(host)) } },
                kit.toolTile(RoyalIcon.RULES, "قوانین") { host.push(RulesScreen(host, null)) },
                kit.toolTile(RoyalIcon.CHART, "ماشین‌حساب ورق") { Gate.open(this@HomeScreen, "deck_calc") { host.push(DeckCalcScreen(host)) } },
                kit.toolTile(RoyalIcon.SAVE, "پشتیبان") { Gate.open(this@HomeScreen, "backup") { host.push(BackupScreen(host)) } },
                kit.toolTile(RoyalIcon.SHARE, "اشتراک") {
                    Gate.open(this@HomeScreen, "share") {
                        val last = host.repo.sessions().firstOrNull()
                        if (last == null) kit.toast("هنوز بازی‌ای ثبت نشده است") else shareSession(last)
                    }
                },
                kit.toolTile(RoyalIcon.STAR, "ظاهر برنامه") { host.push(ThemeScreen(host)) },
                kit.toolTile(RoyalIcon.HEART, "درباره") { host.push(AboutScreen(host)) }
            ), 4))
        }, kit.spaced(12))
        column.addView(kit.button("ثبت تبلیغ و اسپانسری", ButtonKind.GHOST, RoyalIcon.STAR, 44) { host.push(SponsorshipScreen(host)) }, kit.spaced(8))
        column.addView(kit.text("$APP_VERSION_LABEL  •  آفلاین" + if (ProState.isPro) "  •  Pro" else "", TextStyle.CAPTION, Royal.dim, Gravity.CENTER))
        return kit.vertical().apply {
            addView(ScrollView(host).apply {
                isVerticalScrollBarEnabled = false
                addView(column)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(NavBar.view(this@HomeScreen, NavBar.HOME))
        }
    }

    /** App name and the two shortcuts of the page. */
    private fun topBar(): View = kit.horizontal().apply {
        layoutParams = kit.spaced(10)
        setPadding(kit.dp(2), kit.dp(6), kit.dp(2), 0)
        addView(kit.vertical().apply {
            addView(kit.text(greeting(), TextStyle.LABEL, Royal.muted, maxLines = 1))
            addView(kit.text("دیوان امتیاز", TextStyle.TITLE, Royal.title, maxLines = 1))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(giftButton())
        addView(kit.wordButton("Pro", "دیوان Pro", if (ProState.isPro) ButtonKind.SUCCESS else ButtonKind.PRIMARY, 42) {
            host.push(if (ProState.loggedIn) SubscriptionScreen(host) else ProScreen(host))
        })
        addView(kit.hgap(8))
        addView(kit.iconButton(RoyalIcon.STAR, "ظاهر برنامه", ButtonKind.SECONDARY, 42) { host.push(ThemeScreen(host)) })
        addView(kit.hgap(8))
        addView(kit.iconButton(RoyalIcon.SETTINGS, "تنظیمات", ButtonKind.SECONDARY, 42) { host.push(SettingsScreen(host)) })
    }

    private fun greeting(): String {
        val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        return when (h) { in 5..11 -> "صبح بخیر"; in 12..16 -> "روز بخیر"; in 17..20 -> "عصر بخیر"; else -> "شب بخیر" }
    }

    private fun homeCarousel(): View {
        val scorebook = banner()
        if (carouselDismissed) return scorebook
        val ads = AdEngine.campaigns(this, "home_carousel", campaignId)
        if (ads.isEmpty()) return scorebook
        if (firstAdShown < 0L) firstAdShown = android.os.SystemClock.uptimeMillis()
        return HomeAdCarousel(this, scorebook, ads, firstAdShown, selectedSlide, onSlide = { ad ->
            if (campaignId != ad.id) AdEngine.carouselShown(this, ad)
            campaignId = ad.id
            selectedSlide = ad.slideKey
        }, onClose = { carouselDismissed = true }).also { carousel = it }
    }

    /** Headline card: the card-fan crest, the promise of the app and three counters. */
    private fun banner(): View = kit.vertical().apply {
        background = PanelDrawable(kit.density, PanelStyle.RAISED, 26f)
        setPadding(kit.dp(14), kit.dp(12), kit.dp(14), kit.dp(16))
        layoutParams = kit.spaced(12)
        contentDescription = "آمار دیوان، باز کردن تاریخچه"
        setOnClickListener { kit.tap(it); host.push(HistoryScreen(host)) }
        addView(kit.horizontal().apply {
            addView(kit.vertical().apply {
                addView(kit.text("دفتر امتیاز دورهمی‌ها", TextStyle.LABEL_BOLD, Royal.gold, maxLines = 1))
                addView(kit.text("بازی کن،\nامتیاز ثبت کن", TextStyle.TITLE, Royal.title).apply { setLineSpacing(0f, 1.05f) })
                addView(kit.text("هشت بازی در یک دیوان", TextStyle.CAPTION, Royal.muted, maxLines = 1))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(HeroCrestView(host), LinearLayout.LayoutParams(kit.dp(138), kit.dp(106)))
        })
        addView(kit.gap(10))
        val games = host.repo.sessions().size
        val people = host.repo.roster().count { !it.isTeam }
        val leagues = host.repo.leagues().size
        addView(kit.grid(3, listOf(kit.stat(kit.n(games), "بازی ثبت‌شده"), kit.stat(kit.n(people), "نفر"), kit.stat(kit.n(leagues), "لیگ")), 8))
    }

    // Hokm uses the table referee. The other four use their scorebook setup screens.
    private fun tableRow(game:GameType?):View {
        val title=when(game) {
            null -> "حکم"
            GameType.HEZARTAII -> "هزارتایی (غارت)"
            else -> game.title
        }
        return kit.horizontal(Gravity.CENTER_VERTICAL).apply {
            background=PanelDrawable(kit.density,PanelStyle.RAISED,20f)
            setPadding(kit.dp(7),kit.dp(7),kit.dp(7),kit.dp(7))
            addView(GameLogoView(host,game?.key ?: "hokm"),GameLogoSize.CONTINUE.bounds(kit))
            addView(kit.hgap(4))
            addView(kit.weight(kit.text(title,TextStyle.LABEL_BOLD,Royal.ivory,Gravity.START or Gravity.CENTER_VERTICAL,2),1.02f))
            addView(kit.weight(kit.button("داوری و ثبت امتیاز",ButtonKind.SECONDARY,height=48) {
                if(game==null)host.push(TableSetup(host,TableGame.HOKM,true))
                else Gate.open(this@HomeScreen,game.key){host.push(SetupScreen(host,game))}
            }.apply {
                contentDescription="داوری و ثبت امتیاز • $title"
                setPadding(kit.dp(2),0,kit.dp(2),kit.dp(3))
                (getChildAt(0) as android.widget.TextView).textSize=kit.textSize(13f)
            },1.47f))
            addView(kit.hgap(5))
            addView(kit.weight(kit.button("بازی",ButtonKind.PRIMARY,height=48) {
                when(game) {
                    GameType.HEZARTAII -> Gate.open(this@HomeScreen,"play.hezar"){host.push(HezarSetup(host))}
                    GameType.DOLO -> Gate.open(this@HomeScreen,"play.dolo"){host.push(DoloSetup(host))}
                    GameType.SHALAM -> host.push(TableSetup(host,TableGame.SHALAM))
                    GameType.MENFI -> host.push(TableSetup(host,TableGame.MENFI))
                    null -> host.push(TableSetup(host,TableGame.HOKM))
                }
            }.apply { contentDescription="بازی • $title";setPadding(0,0,0,kit.dp(3)) },.73f))
        }
    }
}
