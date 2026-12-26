package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

class SettingsScreen(host: MainActivity, private var tab: Int = TAB_GENERAL, private val section: GeneralSection? = null) : Screen(host) {
    enum class GeneralSection(val title: String) { ACCOUNT("حساب و اشتراک"), NOTICES("اعلان‌ها"), DISPLAY("تجربهٔ برنامه"), TEAMS("نام پیش‌فرض تیم‌ها"), DATA("پشتیبان و بازنشانی") }
    override val adZone: String? get() = "settings"
    override val navTab: Int get() = if (section == null) NavBar.SETTINGS else -1

    private var shalamTab = 0

    override fun build(): View = scaffold(title = section?.title ?: "تنظیمات", subtitle = "همهٔ تغییرات خودکار ذخیره می‌شوند") {
        if (section != null) {
            general(this)
            return@scaffold
        }
        addView(kit.chipRail(listOf("عمومی", "شلم", "منفی", "هزارتایی", "دو لو گشنیز", "لیگ", "راوی مافیا", "پانتومیم", "جاسوس").mapIndexed { i, label ->
            kit.chip(label, tab == i, ButtonKind.CHIP_GOLD) { tab = i; host.refresh() }.apply { setPadding(kit.dp(14), kit.dp(4), kit.dp(14), kit.dp(6)) }
        }, tab), kit.spaced(8))
        listOf("", "shalam", "menfi", "hezartaii", "dolo", "league", "mafia", "panto", "spy").getOrNull(tab)?.takeIf { it.isNotBlank() }?.let { addView(rulePresetButton(it), kit.spaced(10)) }
        when (tab) {
            TAB_SHALAM -> shalam(this)
            TAB_MENFI -> {
                addView(kit.section("قوانین منفی", RoyalIcon.EYE_OFF))
                editMenfi(this, settings.menfi.rules(), false) { r ->
                    host.updateSettings { it.copy(menfi = MenfiSettings(r.hands, r.hidden, r.highWins, r.success, r.failure, r.tieBreak, r.tieExtraHands)) }
                }
                resetButton(this, "منفی") { it.copy(menfi = MenfiSettings()) }
            }
            TAB_HEZAR -> {
                addView(kit.section("قوانین هزارتایی", RoyalIcon.CARDS))
                editHezar(this, settings.hezar.rules()) { r ->
                    host.updateSettings { it.copy(hezar = it.hezar.copy(target = r.target, rounds = r.rounds, zeroPenalty = r.zeroPenalty)) }
                }
                addView(kit.stepperRow("تعداد پیش‌فرض بازیکنان", "بدون سقف؛ در آماده‌سازی بازی هم قابل تغییر است", settings.hezar.players, 2, MAX_PLAYERS, 1) { v ->
                    host.updateSettings { it.copy(hezar = it.hezar.copy(players = v)) }
                })
                addView(kit.section("ارزش ورق‌ها", RoyalIcon.DIAMOND))
                val c = settings.hezar.cards
                addView(kit.stepperRow("۲ تا ۹", null, c.low, 0, 500, 5) { v -> host.updateSettings { it.copy(hezar = it.hezar.copy(cards = it.hezar.cards.copy(low = v))) } })
                addView(kit.stepperRow("۱۰ تا شاه", null, c.high, 0, 500, 5) { v -> host.updateSettings { it.copy(hezar = it.hezar.copy(cards = it.hezar.cards.copy(high = v))) } })
                addView(kit.stepperRow("تک (آس)", null, c.ace, 0, 500, 5) { v -> host.updateSettings { it.copy(hezar = it.hezar.copy(cards = it.hezar.cards.copy(ace = v))) } })
                addView(kit.stepperRow("جوکر", null, c.joker, 0, 500, 5) { v -> host.updateSettings { it.copy(hezar = it.hezar.copy(cards = it.hezar.cards.copy(joker = v))) } })
                addView(kit.section("ورق و پخش", RoyalIcon.CHART))
                val d = settings.deck
                addView(kit.stepperRow("تعداد دستهٔ ورق", null, d.decks, 1, 40, 1) { v -> host.updateSettings { it.copy(deck = it.deck.copy(decks = v)) } })
                addView(kit.stepperRow("تعداد کل جوکرها", null, d.jokers, 0, 80, 1) { v -> host.updateSettings { it.copy(deck = it.deck.copy(jokers = v)) } })
                addView(kit.stepperRow("حداکثر ورق هر نفر", "دست کامل هزارتایی؛ در ماشین‌حساب اگر ورق کم باشد، برنامه خودش کمتر تعیین می‌کند", d.handSize, 1, 60, 1) { v -> host.updateSettings { it.copy(deck = it.deck.copy(handSize = v)) } })
                addView(kit.stepperRow("بستهٔ اول پخش", null, d.firstPacket, 1, 20, 1) { v -> host.updateSettings { it.copy(deck = it.deck.copy(firstPacket = v)) } })
                addView(kit.stepperRow("بسته‌های بعدی", null, d.nextPacket, 1, 20, 1) { v -> host.updateSettings { it.copy(deck = it.deck.copy(nextPacket = v)) } })
                addView(kit.stepperRow("کمبود مجاز (برداشتن از زیر دسته)", "اگر تا این تعداد کم بیاید، همین تعداد کارت از زیر برداشته و بُر زده می‌شود", d.shortAllowance, 0, 30, 1) { v -> host.updateSettings { it.copy(deck = it.deck.copy(shortAllowance = v)) } })
                resetButton(this, "هزارتایی") { it.copy(hezar = HezarSettings(), deck = it.deck.copy(decks = DeckSettings().decks, jokers = DeckSettings().jokers, handSize = DeckSettings().handSize, firstPacket = DeckSettings().firstPacket, nextPacket = DeckSettings().nextPacket, shortAllowance = DeckSettings().shortAllowance)) }
            }
            TAB_DOLO -> {
                addView(kit.section("قوانین دو لو گشنیز", RoyalIcon.CLUB))
                editDolo(this, settings.dolo.rules) { r -> host.updateSettings { it.copy(dolo = it.dolo.copy(rules = r)) } }
                addView(kit.stepperRow("تعداد پیش‌فرض بازیکنان", null, settings.dolo.players, GameType.DOLO.minSides, MAX_PLAYERS, 1) { v ->
                    host.updateSettings { it.copy(dolo = it.dolo.copy(players = v)) }
                })
                addView(kit.stepperRow("تعداد کل ورق‌ها (ماشین‌حساب)", null, settings.deck.doloCards, 1, 2000, 1) { v ->
                    host.updateSettings { it.copy(deck = it.deck.copy(doloCards = v)) }
                })
                resetButton(this, "دو لو گشنیز") { it.copy(dolo = DoloSettings(), deck = it.deck.copy(doloCards = DeckSettings().doloCards)) }
            }
            TAB_LEAGUE -> {
                addView(kit.section("پیش‌فرض لیگ‌ها", RoyalIcon.TROPHY))
                editLeague(this, settings.league) { c -> host.updateSettings { it.copy(league = c) } }
                resetButton(this, "لیگ") { it.copy(league = LeagueSettings()) }
            }
            TAB_MAFIA -> mafia(this)
            TAB_PANTO -> panto(this)
            TAB_SPY -> spy(this)
            else -> general(this)
        }
    }

    /** «راوی مافیا»: the narrator's times and rules here; sounds and role pictures on their own pages. */
    private fun mafia(parent: LinearLayout) {
        mafiaGameSettings(parent)
        parent.addView(kit.section("صدا و تصویر راوی", RoyalIcon.PLAY))
        parent.addView(kit.listGroup(listOf(
            kit.listRow(kit.iconChip(RoyalIcon.PLAY), "صداها", "موزیک شب، صدای هر مرحله و هر نقش") { host.push(MafiaSettingsScreen(host, 1)) },
            kit.listRow(kit.iconChip(RoyalIcon.USER), "تصاویر نقش", "تصویر دلخواه برای کارت هر نقش") { host.push(MafiaSettingsScreen(host, 2)) }
        )))
        resetAction(parent, "راوی مافیا") {
            val d = MafiaSettings()
            host.mafia.saveSettings(mafiaSettings.copy(speakTime = d.speakTime, challengeTime = d.challengeTime, defenceTime = d.defenceTime, queryCount = d.queryCount,
                voteEdgeUp = d.voteEdgeUp, selfKill = d.selfKill, capoGun = d.capoGun, keepScreenOn = d.keepScreenOn, vibrate = d.vibrate))
        }
    }

    /** «پانتومیم»: starting values of a new match, sound, and the words. */
    private fun panto(parent: LinearLayout) {
        val d = host.panto.defaults()
        fun save(change: (PantoDefaults) -> PantoDefaults, redraw: Boolean = false) { host.panto.saveDefaults(change(host.panto.defaults()).sane()); if (redraw) host.refresh() }
        parent.addView(kit.section("پیش‌فرض مسابقهٔ جدید", RoyalIcon.TIMER))
        parent.addView(kit.stepperRow("تعداد دورها", "در صفحهٔ مسابقهٔ جدید هم قابل تغییر است", d.rounds, PantoEngine.MIN_ROUNDS, PantoEngine.MAX_ROUNDS, 1) { v -> save({ it.copy(rounds = v) }) })
        parent.addView(kit.choiceRow("نوع زمان", "خودکار: نسبت به سختی کلمه و نوع مسابقه", listOf(0 to "خودکار", 1 to "دستی"), if (d.manualTime) 1 else 0) { v -> save({ it.copy(manualTime = v == 1) }, redraw = true) })
        if (d.manualTime) parent.addView(kit.stepperRow("زمان دستی", "از ${kit.n(PantoEngine.MIN_TIME)} تا ${kit.n(PantoEngine.MAX_TIME)} ثانیه", d.seconds, PantoEngine.MIN_TIME, PantoEngine.MAX_TIME, PantoEngine.TIME_STEP,
            format = { "${kit.n(it)} ث" }) { v -> save({ it.copy(seconds = v) }) })
        parent.addView(pantoExtraTimeSetting(d.extraTimeSeconds) { v -> save({ it.copy(extraTimeSeconds = v) }, redraw = true) })
        parent.addView(kit.section("صدا", RoyalIcon.PLAY))
        parent.addView(kit.switchRow("صدای بازی", "صدای پاسخ درست و نادرست، ثانیه‌های آخر و زنگ پایان (مشترک با جاسوس)", host.spy.sound()) { host.spy.setSound(it) })
        parent.addView(kit.section("واژه‌ها", RoyalIcon.CARDS))
        parent.addView(kit.listGroup(listOf(
            kit.listRow(kit.iconChip(RoyalIcon.CARDS), "بانک واژه‌ها", "جست‌وجو در دسته‌ها و سطح‌ها") { host.push(PantoBankScreen(host)) },
            kit.listRow(kit.iconChip(RoyalIcon.EDIT), "کلمات من", "${kit.n(host.panto.userWords().size)} کلمه") { host.push(PantoWordsScreen(host)) },
            kit.listRow(kit.iconChip(RoyalIcon.RULES), "قوانین", "قوانین مشترک و هر نوع مسابقه") { host.push(PantoRulesScreen(host)) }
        )))
        resetAction(parent, "پانتومیم") { host.panto.saveDefaults(PantoDefaults()) }
    }

    /** «جاسوس»: players, spies, time, hint, sound and the words. */
    private fun spy(parent: LinearLayout) {
        val s = host.spy.settings()
        fun save(change: (SpySettings) -> SpySettings, redraw: Boolean = false) { host.spy.saveSettings(change(host.spy.settings())); if (redraw) host.refresh() }
        parent.addView(kit.section("پیش‌فرض بازی", RoyalIcon.SLIDERS))
        parent.addView(kit.stepperRow("تعداد بازیکنان", null, s.players, SpyEngine.MIN_PLAYERS, SpyEngine.MAX_PLAYERS, 1) { v ->
            save({ it.copy(players = v, spies = it.spies.coerceAtMost(v - 1)) }, redraw = true)
        })
        parent.addView(kit.stepperRow("تعداد جاسوس‌ها", "همیشه کمتر از تعداد بازیکنان", s.spies, 1, (s.players - 1).coerceAtLeast(1), 1) { v -> save({ it.copy(spies = v) }) })
        parent.addView(kit.stepperRow("زمان بازی", null, s.minutes, SpyEngine.MIN_MINUTES, SpyEngine.MAX_MINUTES, 1, format = { "${kit.n(it)} دقیقه" }) { v -> save({ it.copy(minutes = v) }) })
        parent.addView(kit.section("گزینه‌ها", RoyalIcon.SETTINGS))
        parent.addView(kit.switchRow("راهنمای دسته برای جاسوس", "جاسوس فقط دستهٔ کلمه (مثلاً «مکان») را می‌بیند؛ مناسب تازه‌کارها", s.spyHint) { v -> save({ it.copy(spyHint = v) }) })
        parent.addView(kit.switchRow("نمایش نوبت پرسش", "در زمان بازی، سؤال‌کننده و نفر بعدی مشخص‌اند", s.questionTurns) { v -> save({ it.copy(questionTurns = v) }) })
        parent.addView(kit.switchRow("صدای بازی", "زنگ پایان زمان (مشترک با پانتومیم)", host.spy.sound()) { host.spy.setSound(it) })
        parent.addView(kit.section("کلمات", RoyalIcon.CARDS))
        val enabled = spyEnabledWords()
        parent.addView(kit.settingRow("${kit.n(enabled.size)} کلمهٔ انتخاب‌شده از ${kit.n(spyAllWords().size)}", "انتخاب دسته‌ها و کلمه‌ها، و افزودن کلمات خودتان",
            kit.icon(RoyalIcon.EDIT, Royal.gold, 20)) { host.push(SpyWordsScreen(host)) })
        resetAction(parent, "جاسوس") { host.spy.saveSettings(SpySettings()) }
    }

    private fun general(parent: LinearLayout) {
        val g = settings.general
        if (section == null) {
            fun row(target: GeneralSection, icon: RoyalIcon, description: String) =
                kit.listRow(kit.iconChip(icon), target.title, description) { host.push(SettingsScreen(host, section = target)) }
            parent.addView(kit.listGroup(listOf(
                kit.listRow(kit.iconChip(RoyalIcon.STAR), "ظاهر برنامه", ThemeEngine.spec.title) { host.push(ThemeScreen(host)) },
                row(GeneralSection.ACCOUNT, RoyalIcon.CROWN, "ورود، دیوان Pro و پاداش ویدئویی"),
                row(GeneralSection.NOTICES, RoyalIcon.STAR, "اعلان‌های گوشی و داخل بازی"),
                row(GeneralSection.DISPLAY, RoyalIcon.SETTINGS, "اندازهٔ متن، اعداد، انیمیشن و لرزش"),
                row(GeneralSection.TEAMS, RoyalIcon.PLAYERS, "${g.defaultTeam1} و ${g.defaultTeam2}"),
                row(GeneralSection.DATA, RoyalIcon.SAVE, "پشتیبان‌گیری و تنظیمات پیش‌فرض")
            )))
            return
        }
        if (section == GeneralSection.ACCOUNT) {
            val rows = mutableListOf(
                kit.listRow(kit.iconChip(RoyalIcon.CROWN), "دیوان Pro", if (ProState.isPro) "فعال؛ بدون تبلیغ" else "بدون تبلیغ و با همهٔ قابلیت‌ها") { host.push(ProScreen(host)) },
                kit.listRow(kit.iconChip(RoyalIcon.USER), "اشتراک من", if (ProState.loggedIn) "حساب ${ProState.username}" else "ورود یا ساخت حساب (اختیاری)") { host.push(SubscriptionScreen(host)) }
            )
            if (!ProState.isPro && (AdEngine.rewardedAvailable()||AdsManager.proRewardAvailable())) rows += kit.listRow(kit.iconChip(RoyalIcon.PLAY), "${rewardDurationLabel()} Pro با ویدئو", "پاداش اختیاری پس از تماشای کامل") { host.push(RewardScreen(host)) }
            parent.addView(kit.listGroup(rows))
            if(ProState.isPro&&!ProState.license.lifetime)parent.addView(proTimeView(),kit.spaced(10))
            return
        }
        if (section == GeneralSection.NOTICES) {
            if (android.os.Build.DEVICE != "web" && !Notices.canPost(host)) {
                parent.addView(kit.listRow(kit.iconChip(RoyalIcon.STAR), "اعلان نسخه‌های تازه", "برای دریافت اعلان، اجازهٔ اندروید را فعال کنید") {
                    Notices.requestPermission(host)
                })
            }
            parent.addView(kit.switchRow("پیشنهادها و تخفیف‌ها", if (ProState.isPro) "با وجود Pro هم پیشنهادها در نوار اعلان بیاید (پیش‌فرض خاموش)" else "حداکثر یکی در روز در نوار اعلان گوشی",
                if (ProState.isPro) Notices.offersPro(host) else Notices.offers(host)) { v ->
                Notices.setOffers(host, v)
                if (v) { Notices.requestPermission(host); Notices.schedule(host) }
            })
            parent.addView(kit.switchRow("اعلان شناور داخل بازی", "پیشنهادهای فعال هنگام کار با دیوان نمایش داده شوند", Notices.floating(host)) { enabled ->
                Notices.setFloating(host, enabled)
                Notices.updatePushConsent(host)
                if (enabled) Notices.check(host)
            })
            parent.addView(kit.switchRow("اعلان بالای صفحهٔ گوشی", "اعلان پیشنهادها در اندروید به شکل پنجرهٔ کوتاه نمایش داده شود", Notices.headsUp(host)) { enabled ->
                Notices.setHeadsUp(host, enabled)
                if (enabled) { Notices.requestPermission(host); Notices.schedule(host) }
            })
            parent.addView(kit.switchRow("یادآوری پایان اشتراک", "سه روز پیش از پایان اشتراک زمان‌دار", Notices.reminders(host)) { v ->
                Notices.setReminders(host, v)
                if (v) { Notices.requestPermission(host); Notices.schedule(host) }
            })
            return
        }
        if (section == GeneralSection.DISPLAY) {
            parent.addView(kit.switchRow("بازخورد لمسی", "لرزش کوتاه هنگام لمس دکمه‌ها", g.haptic) { v -> host.updateSettings { it.copy(general = it.general.copy(haptic = v)) } })
            parent.addView(kit.switchRow("انیمیشن‌های روان", "جابه‌جایی نرم صفحه‌ها، پنجره‌ها و دکمه‌ها", g.animations) { v -> host.updateSettings { it.copy(general = it.general.copy(animations = v)) } })
            parent.addView(kit.switchRow("روشن ماندن صفحه نمایش", "صفحه در طول بازی خاموش نمی‌شود", g.keepScreenAwake) { v -> host.updateSettings { it.copy(general = it.general.copy(keepScreenAwake = v)) } })
            parent.addView(kit.switchRow("اعداد فارسی", "نمایش همهٔ امتیازها با رقم فارسی", g.persianDigits) { v ->
                host.updateSettings { it.copy(general = it.general.copy(persianDigits = v)) }
                host.refresh()
            })
            parent.addView(kit.choiceRow("اندازهٔ نمایش", "اندازهٔ کل برنامه روی صفحهٔ گوشی", UiScale.options, g.uiScale) { v ->
                host.updateSettings { it.copy(general = it.general.copy(uiScale = v)) }
                host.refresh()
            })
            parent.addView(kit.switchRow("متن درشت", "افزایش اندازهٔ همهٔ متن‌ها", g.largeText) { v ->
                host.updateSettings { it.copy(general = it.general.copy(largeText = v)) }
                host.refresh()
            })
            return
        }
        if (section == GeneralSection.TEAMS) {
            parent.addView(kit.settingRow("تیم اول", null, kit.text(g.defaultTeam1, TextStyle.BODY_BOLD, Royal.goldLight)) {
                kit.textPrompt("نام پیش‌فرض تیم اول", g.defaultTeam1) { v -> host.updateSettings { it.copy(general = it.general.copy(defaultTeam1 = v)) }; host.refresh() }
            })
            parent.addView(kit.settingRow("تیم دوم", null, kit.text(g.defaultTeam2, TextStyle.BODY_BOLD, Royal.goldLight)) {
                kit.textPrompt("نام پیش‌فرض تیم دوم", g.defaultTeam2) { v -> host.updateSettings { it.copy(general = it.general.copy(defaultTeam2 = v)) }; host.refresh() }
            })
            return
        }
        parent.addView(kit.button("پشتیبان‌گیری و بازگردانی همهٔ داده‌ها", ButtonKind.SECONDARY, RoyalIcon.SAVE, 44) { host.push(BackupScreen(host)) })
        resetButton(parent, "عمومی") { it.copy(general = GeneralSettings()) }
    }

    private fun shalam(parent: LinearLayout) {
        parent.addView(kit.grid(3, listOf("تنظیمات کلی", "بازی بدون جوکر", "بازی با جوکر").mapIndexed { i, label ->
            kit.chip(label, shalamTab == i) { shalamTab = i; host.refresh() }
        }, 6), kit.spaced(4))
        val s = settings.shalam
        when (shalamTab) {
            1, 2 -> {
                val joker = shalamTab == 2
                parent.addView(kit.section(if (joker) "شلم با جوکر" else "شلم بدون جوکر", RoyalIcon.SPADE))
                editShalamMode(parent, s.mode(joker), true) { m ->
                    host.updateSettings { it.copy(shalam = if (joker) it.shalam.copy(joker = m) else it.shalam.copy(noJoker = m)) }
                }
                resetButton(parent, if (joker) "با جوکر" else "بدون جوکر") {
                    it.copy(shalam = if (joker) it.shalam.copy(joker = ShalamModeRules.JOKER) else it.shalam.copy(noJoker = ShalamModeRules.NO_JOKER))
                }
            }
            else -> {
                parent.addView(kit.section("تنظیمات کلی شلم", RoyalIcon.CROWN))
                parent.addView(kit.choiceRow("حالت پیش‌فرض بازی جدید", null, listOf(0 to "بدون جوکر", 1 to "با جوکر"), if (s.defaultJoker) 1 else 0) { v ->
                    host.updateSettings { it.copy(shalam = it.shalam.copy(defaultJoker = v == 1)) }
                })
                parent.addView(kit.choiceRow("نوع بازی", "برچسب پیش‌فرض بازی‌های جدید", listOf(
                    DealType.TWELVE to DealType.title(DealType.TWELVE),
                    DealType.TWELVE_POSITIVE_ONLY to DealType.title(DealType.TWELVE_POSITIVE_ONLY),
                    DealType.FOUR to DealType.title(DealType.FOUR)
                ), s.dealType) { v -> host.updateSettings { it.copy(shalam = it.shalam.copy(dealType = v)) } })
                editShalamCommon(parent, s.rules(false)) { r ->
                    host.updateSettings {
                        it.copy(shalam = it.shalam.copy(
                            doubleType = r.doubleType,
                            contractOnly = r.contractOnly,
                            highLimitEnabled = r.highLimitEnabled,
                            highLimit = r.highLimit,
                            loserPointsAboveLimit = r.loserPointsAboveLimit
                        ))
                    }
                }
                parent.addView(kit.switchRow("استفاده از صفحه کلید برای ثبت امتیازات", "به سبک قدیم ثبت امتیازات از طریق نوشتن امتیاز توسط صفحه کلید انجام می‌شود؛ در غیر این صورت اعداد آماده نمایش داده می‌شوند.", s.keyboardInput) { v ->
                    host.updateSettings { it.copy(shalam = it.shalam.copy(keyboardInput = v)) }
                })
                resetButton(parent, "کلی شلم") {
                    val d = ShalamSettings()
                    it.copy(shalam = it.shalam.copy(
                        dealType = d.dealType, doubleType = d.doubleType, contractOnly = d.contractOnly,
                        highLimitEnabled = d.highLimitEnabled, highLimit = d.highLimit, loserPointsAboveLimit = d.loserPointsAboveLimit,
                        keyboardInput = d.keyboardInput, defaultJoker = d.defaultJoker
                    ))
                }
            }
        }
    }

    private fun resetButton(parent: LinearLayout, name: String, reset: (AppSettings) -> AppSettings) = resetAction(parent, name) { host.updateSettings(reset) }

    /** Same button for the games that keep their settings in their own store (narrator, pantomime, spy). */
    private fun resetAction(parent: LinearLayout, name: String, reset: () -> Unit) {
        parent.addView(kit.gap(8))
        parent.addView(kit.button("بازگشت به پیش‌فرض‌های $name", ButtonKind.GHOST, RoyalIcon.UNDO, 46) {
            kit.confirm("بازگشت به پیش‌فرض", "تنظیمات بخش «$name» به مقدار اولیه برگردد؟", "بازگشت") {
                reset()
                host.refresh()
            }
        })
    }

    companion object {
        const val TAB_GENERAL = 0
        const val TAB_SHALAM = 1
        const val TAB_MENFI = 2
        const val TAB_HEZAR = 3
        const val TAB_MAFIA = 6
        const val TAB_PANTO = 7
        const val TAB_SPY = 8
        const val TAB_DOLO = 4
        const val TAB_LEAGUE = 5
    }
}

/** Shared editor rows; used for global settings and for the rules of a running game. */
fun Screen.editShalamCommon(parent: LinearLayout, rules: ShalamRules, update: (ShalamRules) -> Unit) {
    var current = rules
    fun set(next: ShalamRules, redraw: Boolean = false) {
        current = next
        update(next)
        if (redraw) host.refresh()
    }
    parent.addView(kit.choiceRow(
        "دوبل",
        "با انتخاب پرسش در بازی، پس از هر بار دوبل، می‌توانید دوبل مثبت یا منفی را انتخاب کنید",
        listOf(DoubleType.POSITIVE to "مثبت", DoubleType.NEGATIVE to "منفی", DoubleType.ASK to "پرسش در بازی", DoubleType.DISABLED to "غیرفعال"),
        current.doubleType
    ) { set(current.copy(doubleType = it)) })
    parent.addView(kit.switchRow("محاسبه امتیاز تعهد", "تیم حاکم در صورت برنده شدن فقط امتیاز تعهد را می‌گیرد.", current.contractOnly) {
        set(current.copy(contractOnly = it))
    })
    parent.addView(kit.switchRow("محدودیت ثبت امتیاز بالا", "تیمی که امتیاز آن بالای امتیاز مشخص شده باشد، فقط در صورت برنده شدن امتیاز خواهد گرفت.", current.highLimitEnabled) {
        set(current.copy(highLimitEnabled = it), redraw = true)
    })
    if (current.highLimitEnabled) {
        parent.addView(kit.stepperRow("حد امتیاز", null, current.highLimit, 100, 5000, 50) { set(current.copy(highLimit = it)) })
        parent.addView(kit.switchRow("محاسبه شدن امتیاز مثبت، با منفی شدن حریف", "اگر حاکمِ حریف شکست بخورد، تیم بالای حد امتیاز خود را می‌گیرد.", current.loserPointsAboveLimit) {
            set(current.copy(loserPointsAboveLimit = it))
        })
    }
}

fun Screen.editShalamMode(parent: LinearLayout, mode: ShalamModeRules, showDefaultEnd: Boolean, update: (ShalamModeRules) -> Unit) {
    var current = mode
    fun set(next: ShalamModeRules, redraw: Boolean = false) {
        current = next
        update(next)
        if (redraw) host.refresh()
    }
    val base = kit.n(current.maxPoints * 2)
    parent.addView(kit.stepperRow("حداکثر امتیاز یک دست", "بدون جوکر ${kit.n(165)} • با جوکر ${kit.n(200)}", current.maxPoints, 100, 400, 5) {
        set(current.copy(maxPoints = it), redraw = true)
    })
    if (showDefaultEnd) {
        parent.addView(kit.stepperRow("امتیاز پایان بازی (پیش‌فرض)", "در شروع هر بازی قابل تغییر است", current.defaultEndPoint, 400, 2800, 5) {
            set(current.copy(defaultEndPoint = it))
        })
    }
    parent.addView(kit.choiceRow(
        "بدست آوردن کلیه امتیازات یک دست",
        "وقتی حاکم بدون خواندن شلم همهٔ امتیازها را بگیرد",
        listOf(CollectAll.POINT to "امتیاز (${kit.n(current.maxPoints)})", CollectAll.DOUBLE to "دوبل تعهد", CollectAll.SHELEM to "شلم", CollectAll.CUSTOM to "دلخواه"),
        current.collectAll
    ) { set(current.copy(collectAll = it), redraw = true) })
    if (current.collectAll == CollectAll.CUSTOM) {
        parent.addView(kit.stepperRow("امتیاز دلخواه", null, current.collectAllCustom, 0, 2000, 5) { set(current.copy(collectAllCustom = it)) })
    }
    parent.addView(kit.stepperRow("حد امتیاز محاسبه دوبل", "اگر حاکم شکست بخورد و حریف دست‌کم این امتیاز را بگیرد، دوبل محاسبه می‌شود", current.doubleLimit, 0, current.maxPoints, 5) {
        set(current.copy(doubleLimit = it))
    })
    parent.addView(kit.switchRow("محاسبه شلم برای تعهد", "در صورت خواندن ${kit.n(current.maxPoints)} به صورت اتوماتیک شلم محاسبه می‌شود", current.maxBidIsShelem) {
        set(current.copy(maxBidIsShelem = it))
    })
    parent.addView(kit.choiceRow(
        "نحوه محاسبه امتیاز شلم",
        "در شکست شلم، امتیاز حاکم منفی می‌شود",
        listOf(
            ShelemMode.CONTRACTOR to "$base امتیاز برای حاکم",
            ShelemMode.OPPONENT_NEGATIVE to "$base امتیاز منفی برای تیم بازنده",
            ShelemMode.CONTRACTOR_AND_OPPONENT to "$base امتیاز تیم حاکم و محاسبه امتیاز تیم بازنده",
            ShelemMode.CUSTOM to "تنظیم امتیازات دلخواه"
        ),
        current.shelemMode
    ) { set(current.copy(shelemMode = it), redraw = true) })
    if (current.shelemMode == ShelemMode.CUSTOM) {
        parent.addView(kit.stepperRow("امتیاز تیم حاکم", null, current.shelemContractor, -3000, 3000, 5, { kit.signed(it) }) { set(current.copy(shelemContractor = it)) })
        parent.addView(kit.stepperRow("امتیاز تیم حریف", null, current.shelemOpponent, -3000, 3000, 5, { kit.signed(it) }) { set(current.copy(shelemOpponent = it)) })
    }
    parent.addView(kit.choiceRow(
        "دوبل امتیازات شلم",
        "امتیاز «شلم دوبل»",
        listOf(DoubleShelemMode.DOUBLE to "دوبل امتیاز شلم", DoubleShelemMode.CUSTOM to "تنظیم امتیازات دلخواه"),
        current.doubleShelemMode
    ) { set(current.copy(doubleShelemMode = it), redraw = true) })
    if (current.doubleShelemMode == DoubleShelemMode.CUSTOM) {
        parent.addView(kit.stepperRow("امتیاز مثبت", "برد شلم دوبل", current.doubleShelemWin, 0, 5000, 5, { kit.signed(it) }) { set(current.copy(doubleShelemWin = it)) })
        parent.addView(kit.stepperRow("امتیاز منفی", "باخت شلم دوبل", current.doubleShelemLose, -5000, 0, 5, { kit.signed(it) }) { set(current.copy(doubleShelemLose = it)) })
    }
    parent.addView(kit.switchRow("پایان بازی با اختلاف", "پس از رسیدن اختلاف امتیازات به حد مشخص شده به صورت اتوماتیک بازی پایان می‌یابد.", current.endWithDiff) {
        set(current.copy(endWithDiff = it), redraw = true)
    })
    if (current.endWithDiff) {
        parent.addView(kit.stepperRow("حد اختلاف امتیازات", null, current.endDiff, 50, 5000, 50) { set(current.copy(endDiff = it)) })
    }
}

fun Screen.editMenfi(parent: LinearLayout, rules: MenfiRules, showScoring: Boolean, update: (MenfiRules) -> Unit) {
    var current = rules
    fun set(next: MenfiRules, redraw: Boolean = false) {
        current = next
        update(next)
        if (redraw) host.refresh()
    }
    parent.addView(kit.stepperRow("تعداد دست‌ها", "بازی پس از این تعداد دست تمام می‌شود", current.hands, 1, 40, 1) { set(current.copy(hands = it)) })
    parent.addView(kit.switchRow("پنهان‌بودن جمع امتیاز", "تا زمان نمایش نتیجه، جمع و امتیاز دست‌ها دیده نشود", current.hidden) { set(current.copy(hidden = it)) })
    parent.addView(kit.choiceRow("برندهٔ بازی", null, listOf(1 to "بیشترین جمع امتیاز", 0 to "کمترین جمع امتیاز"), if (current.highWins) 1 else 0) {
        set(current.copy(highWins = it == 1))
    })
    parent.addView(kit.switchRow("دست اضافه در تساوی", "اگر پس از آخرین دست جمع دو تیم برابر باشد، داور دست اضافه انتخاب می‌کند (مثلاً ۸ دست ← ۱۰ دست)", current.tieBreak) {
        set(current.copy(tieBreak = it), redraw = true)
    })
    if (current.tieBreak) {
        parent.addView(kit.stepperRow("تعداد پیش‌فرض دست اضافه", "هنگام تساوی قابل تغییر است", current.tieExtraHands, 1, 20, 1) { set(current.copy(tieExtraHands = it)) })
    }
    if (current.extraHands > 0) {
        parent.addView(kit.stepperRow("دست‌های اضافهٔ این بازی", "به‌خاطر تساوی اضافه شده است", current.extraHands, 0, 40, 1) { set(current.copy(extraHands = it)) })
    }
    if (showScoring) {
        parent.addView(kit.choiceRow("روش امتیاز این بازی", "این بازی با نسخهٔ قبلی شروع شده؛ با انتخاب جدول، همهٔ دست‌ها دوباره محاسبه می‌شوند", listOf(
            MenfiScoring.TABLE to "جدول امتیاز (± عدد، ده = +۲۰ / −۱۰)",
            MenfiScoring.LEGACY to "روش قدیمی نسخهٔ ۳"
        ), current.scoring) { set(current.copy(scoring = it), redraw = true) })
    }
    if (current.scoring == MenfiScoring.LEGACY) return
    parent.addView(kit.section("جدول امتیاز اعداد", RoyalIcon.STAR))
    parent.addView(kit.text("برای تغییر، روی هر امتیاز بزنید. گرفتن یعنی تیم دست‌کم به عدد خودش رسیده است.", TextStyle.CAPTION, Royal.muted), kit.spaced(6))
    parent.addView(kit.vertical().apply {
        background = PanelDrawable(kit.density, PanelStyle.FLAT, 14f)
        setPadding(kit.dp(10), kit.dp(6), kit.dp(10), kit.dp(9))
        layoutParams = kit.spaced(6)
        addView(kit.horizontal().apply {
            addView(kit.weight(kit.text("عدد", TextStyle.CAPTION, Royal.gold)))
            addView(kit.text("گرفتن", TextStyle.CAPTION, Royal.turquoiseLight, Gravity.CENTER), LinearLayout.LayoutParams(kit.dp(84), ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(kit.hgap(8))
            addView(kit.text("نگرفتن", TextStyle.CAPTION, Royal.crimsonLight, Gravity.CENTER), LinearLayout.LayoutParams(kit.dp(84), ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        MenfiScoring.numbers.forEachIndexed { k, n ->
            addView(kit.horizontal().apply {
                setPadding(0, kit.dp(2), 0, kit.dp(2))
                addView(kit.weight(kit.text("عدد ${kit.n(n)}", TextStyle.BODY_BOLD, Royal.ivory)))
                addView(kit.chip(kit.signed(current.success[k]), false) {
                    kit.numberPrompt("امتیاز گرفتن عدد ${kit.n(n)}", current.success[k], true) { v ->
                        set(current.copy(success = current.success.toMutableList().also { it[k] = v }), redraw = true)
                    }
                }.apply { setTextColor(Royal.turquoiseLight) }, LinearLayout.LayoutParams(kit.dp(84), kit.dp(36)))
                addView(kit.hgap(8))
                addView(kit.chip(kit.signed(current.failure[k]), false) {
                    kit.numberPrompt("امتیاز نگرفتن عدد ${kit.n(n)}", current.failure[k], true) { v ->
                        set(current.copy(failure = current.failure.toMutableList().also { it[k] = v }), redraw = true)
                    }
                }.apply { setTextColor(Royal.crimsonLight) }, LinearLayout.LayoutParams(kit.dp(84), kit.dp(36)))
            })
        }
    })
}

fun Screen.editDolo(parent: LinearLayout, rules: DoloRules, update: (DoloRules) -> Unit) {
    var current = rules
    fun set(next: DoloRules) {
        current = next
        update(next)
    }
    parent.addView(kit.stepperRow("حداقل برای ۴ نفر و کمتر", null, current.minUpTo4, 0, 20, 1) { set(current.copy(minUpTo4 = it)) })
    parent.addView(kit.stepperRow("حداقل برای ۵ و ۶ نفر", null, current.min5to6, 0, 20, 1) { set(current.copy(min5to6 = it)) })
    parent.addView(kit.stepperRow("حداقل برای ۷ نفر به بالا", null, current.minFrom7, 0, 20, 1) { set(current.copy(minFrom7 = it)) })
    parent.addView(kit.stepperRow("ضریب امتیاز گرفتن", "گرفتن = عدد × این ضریب", current.madeMultiplier, 0, 20, 1) { set(current.copy(madeMultiplier = it)) })
    parent.addView(kit.stepperRow("ضریب امتیاز نگرفتن", "نگرفتن = منفیِ عدد × این ضریب", current.failMultiplier, 0, 20, 1) { set(current.copy(failMultiplier = it)) })
    parent.addView(kit.stepperRow("تعداد دست هر دور", "صفر یعنی به تعداد بازیکنان باقی‌مانده (هر نفر یک بار پخش کند)", current.handsPerRound, 0, 60, 1, { if (it == 0) "خودکار" else kit.n(it) }) { set(current.copy(handsPerRound = it)) })
    parent.addView(kit.stepperRow("حذف پس از چند دور", null, current.eliminateEvery, 1, 10, 1) { set(current.copy(eliminateEvery = it)) })
    parent.addView(kit.stepperRow("تعداد حذف در هر نوبت", "کم‌امتیازترین‌ها؛ داور با تیک تأیید می‌کند", current.eliminateCount, 1, 10, 1) { set(current.copy(eliminateCount = it)) })
    parent.addView(kit.stepperRow("دست اضافه در تساوی", "اگر پایینی‌ها مساوی شوند", current.tieExtraHands, 1, 10, 1) { set(current.copy(tieExtraHands = it)) })
    parent.addView(kit.switchRow("صفر شدن امتیازها پس از هر حذف", "برای حذف بعدی فقط امتیاز همان مرحله حساب شود", current.resetAfterElimination) { set(current.copy(resetAfterElimination = it)) })
}

fun Screen.editLeague(parent: LinearLayout, config: LeagueSettings, update: (LeagueSettings) -> Unit) {
    var current = config
    fun set(next: LeagueSettings) {
        current = next
        update(next)
    }
    parent.addView(kit.choiceRow("قالب پیش‌فرض", null, listOf(LeagueFormat.KNOCKOUT to "حذفی دو برده", LeagueFormat.ROUND_ROBIN to "دوره‌ای (جدول)"), current.format) { set(current.copy(format = it)) })
    parent.addView(kit.stepperRow("برد لازم در هر رویارویی", "۲ = دو برده؛ در ۱–۱ بازی فینال", current.winsNeeded, 1, 5, 1) { set(current.copy(winsNeeded = it)) })
    parent.addView(kit.stepperRow("امتیاز برد (جدول)", null, current.pointsWin, 0, 10, 1) { set(current.copy(pointsWin = it)) })
    parent.addView(kit.stepperRow("امتیاز مساوی (جدول)", null, current.pointsDraw, 0, 10, 1) { set(current.copy(pointsDraw = it)) })
    parent.addView(kit.stepperRow("امتیاز باخت (جدول)", null, current.pointsLoss, -5, 10, 1) { set(current.copy(pointsLoss = it)) })
    parent.addView(kit.switchRow("رفت و برگشت", null, current.doubleRoundRobin) { set(current.copy(doubleRoundRobin = it)) })
    parent.addView(kit.switchRow("فینال بین دو تیم اول جدول", null, current.finalAfterTable) { set(current.copy(finalAfterTable = it)) })
}

fun Screen.editHezar(parent: LinearLayout, rules: HezarRules, update: (HezarRules) -> Unit) {
    var current = rules
    fun set(next: HezarRules) {
        current = next
        update(next)
    }
    parent.addView(kit.stepperRow("امتیاز هدف", "رسیدن به این امتیاز بازی را تمام می‌کند", current.target, 100, 10000, 50) { set(current.copy(target = it)) })
    parent.addView(kit.stepperRow("تعداد دورها", "صفر یعنی بدون محدودیت دور", current.rounds, 0, 100, 1, { if (it == 0) "نامحدود" else kit.n(it) }) { set(current.copy(rounds = it)) })
    parent.addView(kit.stepperRow("جریمهٔ صفر", "امتیاز صفر در یک دور با این مقدار ثبت می‌شود", current.zeroPenalty, -1000, 0, 10, { kit.signed(it) }) { set(current.copy(zeroPenalty = it)) })
}

/** Rules of one running game; every change recalculates all of its hands. */
class SessionRulesScreen(host: MainActivity, private val session: GameSession) : Screen(host) {
    override val sessionId: Long get() = session.id
    private var showScoring = false

    private fun apply(rules: GameRules) {
        session.rules = rules
        SessionOps.commit(host, session)
    }

    override fun build(): View = scaffold(
        title = "قوانین این بازی",
        subtitle = "تغییرات فقط روی همین بازی اعمال و همهٔ دست‌ها دوباره محاسبه می‌شوند",
        bottom = kit.button("شرح کامل قوانین", ButtonKind.SECONDARY, RoyalIcon.RULES) { host.push(RulesScreen(host, session)) }
    ) {
        when (session.game) {
            GameType.SHALAM -> {
                val r = session.rules.shalam
                addView(kit.section(if (r.joker) "شلم با جوکر" else "شلم بدون جوکر", RoyalIcon.SPADE))
                addView(kit.stepperRow("امتیاز پایان بازی", "از ${kit.n(400)} تا ${kit.n(2800)}", r.endPoint, 400, 2800, 5) { v ->
                    apply(session.rules.copy(shalam = session.rules.shalam.copy(endPoint = v)))
                })
                editShalamCommon(this, r) { next ->
                    apply(session.rules.copy(shalam = session.rules.shalam.copy(
                        doubleType = next.doubleType,
                        contractOnly = next.contractOnly,
                        highLimitEnabled = next.highLimitEnabled,
                        highLimit = next.highLimit,
                        loserPointsAboveLimit = next.loserPointsAboveLimit
                    )))
                }
                editShalamMode(this, r.mode, false) { m -> apply(session.rules.copy(shalam = session.rules.shalam.copy(mode = m))) }
            }
            GameType.MENFI -> {
                addView(kit.section("قوانین منفی", RoyalIcon.EYE_OFF))
                val legacyGame = session.rules.menfi.scoring == MenfiScoring.LEGACY || showScoring
                if (legacyGame) showScoring = true
                editMenfi(this, session.rules.menfi, legacyGame) { m -> apply(session.rules.copy(menfi = m)) }
            }
            GameType.HEZARTAII -> {
                addView(kit.section("قوانین هزارتایی", RoyalIcon.CARDS))
                editHezar(this, session.rules.hezar) { h -> apply(session.rules.copy(hezar = h)) }
            }
            GameType.DOLO -> {
                addView(kit.section("قوانین دو لو گشنیز", RoyalIcon.CLUB))
                editDolo(this, session.rules.dolo) { d -> apply(session.rules.copy(dolo = d)) }
            }
        }
    }
}
