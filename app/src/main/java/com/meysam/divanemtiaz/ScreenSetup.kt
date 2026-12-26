package com.meysam.divanemtiaz

import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

class SetupScreen(host: MainActivity, private val game: GameType) : Screen(host) {
    internal override val ledgerGame get()=game.key
    override val adZone get() = "game_setup"
    override val idleAdGame get() = game.key
    override val audioScope: String? get() = if (game == GameType.SHALAM) "shalam" else null
    override val featureKey: String get() = game.key
    private val sides: MutableList<Side> = initialSides()
    private var joker = settings.shalam.defaultJoker
    private var endPoint = settings.shalam.mode(joker).defaultEndPoint
    private var dealType = settings.shalam.dealType
    private var menfiHands = settings.menfi.hands
    private var menfiHidden = settings.menfi.hidden
    private var hezarTarget = settings.hezar.target
    private var hezarRounds = settings.hezar.rounds
    private var hezarPenalty = settings.hezar.zeroPenalty
    private var dolo = settings.dolo.rules

    private fun initialSides(): MutableList<Side> = when (game) {
        GameType.HEZARTAII -> players(settings.hezar.players.coerceIn(2, MAX_PLAYERS))
        GameType.DOLO -> players(settings.dolo.players.coerceIn(game.minSides, MAX_PLAYERS))
        else -> mutableListOf(Side(settings.general.defaultTeam1, 0), Side(settings.general.defaultTeam2, 6))
    }

    private fun players(count: Int): MutableList<Side> =
        MutableList(count) { Side("بازیکن ${PersianText.digits(it + 1, settings.general.persianDigits)}", (it * 5) % Emblems.COUNT) }

    override fun build(): View = scaffold(
        title = "آماده‌سازی ${game.title}",
        subtitle = game.subtitle,
        bottom = kit.button("شروع داوری ${game.title}", ButtonKind.PRIMARY, RoyalIcon.PLAY) { start() }
    ) {
        addView(designButton(game), kit.spaced(8))
        addView(rulePresetButton(game.key, capture = {
            val shalam = settings.shalam.copy(defaultJoker = joker, dealType = dealType,
                noJoker = if (!joker) settings.shalam.noJoker.copy(defaultEndPoint = endPoint) else settings.shalam.noJoker,
                joker = if (joker) settings.shalam.joker.copy(defaultEndPoint = endPoint) else settings.shalam.joker)
            RulePresetPolicy.capture(settings.copy(shalam = shalam, menfi = settings.menfi.copy(hands = menfiHands, hidden = menfiHidden),
                hezar = settings.hezar.copy(target = hezarTarget, rounds = hezarRounds, zeroPenalty = hezarPenalty), dolo = settings.dolo.copy(rules = dolo)), game.key)
        }, apply = { data ->
            applyRulePreset(game.key, data)
            joker = settings.shalam.defaultJoker; endPoint = settings.shalam.mode(joker).defaultEndPoint; dealType = settings.shalam.dealType
            menfiHands = settings.menfi.hands; menfiHidden = settings.menfi.hidden
            hezarTarget = settings.hezar.target; hezarRounds = settings.hezar.rounds; hezarPenalty = settings.hezar.zeroPenalty; dolo = settings.dolo.rules
            host.refresh()
        }), kit.spaced(10))
        addView(kit.section(if (game.isTeamGame) "تیم‌ها" else "بازیکنان (${kit.n(sides.size)})", RoyalIcon.PLAYERS))
        if (game == GameType.SHALAM) addView(kit.button("صداها و موسیقی شلم", ButtonKind.GHOST, RoyalIcon.PLAY) { host.push(GameAudioSettingsScreen(host, "shalam")) })
        if (game.isTeamGame) addView(versus())
        else {
            sides.indices.forEach { addView(playerRow(it)) }
            addView(kit.grid(3, listOf(
                kit.button("+ ۱ بازیکن", ButtonKind.GHOST, null, 40) { addPlayers(1) },
                kit.button("+ ۵ بازیکن", ButtonKind.GHOST, null, 40) { addPlayers(5) },
                kit.button("از فهرست", ButtonKind.GHOST, RoyalIcon.USER, 40) {
                    rosterPicker(false, unavailable = sides.map { it.name }.toSet()) { entry ->
                        if (sides.size < game.maxSides) sides += Side(entry.name, entry.avatar, rosterId = entry.id)
                        host.refresh()
                    }
                }
            ), 6), kit.spaced(8))
        }
        addView(kit.section("قوانین این بازی", RoyalIcon.RULES))
        when (game) {
            GameType.SHALAM -> shalamOptions(this)
            GameType.MENFI -> menfiOptions(this)
            GameType.HEZARTAII -> hezarOptions(this)
            GameType.DOLO -> doloOptions(this)
        }
        if (!game.isTeamGame) {
            addView(kit.button("ماشین‌حساب ورق برای ${kit.n(sides.size)} نفر", ButtonKind.GHOST, RoyalIcon.CHART, 42) {
                host.push(DeckCalcScreen(host, game, sides.size))
            }, kit.spaced(6))
        }
        addView(kit.gap(6))
        addView(kit.button("مشاهدهٔ شرح کامل قوانین", ButtonKind.GHOST, RoyalIcon.RULES, 46) {
            host.push(RulesScreen(host, null, game))
        })
    }

    private fun addPlayers(count: Int) {
        repeat(count) {
            if (sides.size < game.maxSides) sides += Side("بازیکن ${kit.n(sides.size + 1)}", (sides.size * 5) % Emblems.COUNT)
        }
        host.refresh()
    }

    /** Compact row for individual games, so dozens of players stay manageable. */
    private fun playerRow(index: Int): View {
        val side = sides[index]
        return kit.horizontal().apply {
            background = PanelDrawable(kit.density, PanelStyle.FLAT, 14f)
            setPadding(kit.dp(8), kit.dp(4), kit.dp(8), kit.dp(7))
            layoutParams = kit.spaced(4)
            addView(kit.text(kit.n(index + 1), TextStyle.LABEL_BOLD, Royal.gold, Gravity.CENTER), LinearLayout.LayoutParams(kit.dp(24), LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(kit.avatar(side, 32).apply {
                setOnClickListener {
                    kit.tap(it)
                    avatarPicker(host.repo.currentAvatar(sides[index], game.isTeamGame)) { picked ->
                        sides[index] = sides[index].copy(avatar = picked, rosterId = -1L)
                        host.refresh()
                    }
                }
            })
            addView(kit.hgap(6))
            addView(kit.field("نام بازیکن", side.name).apply {
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                    override fun afterTextChanged(s: Editable?) {
                        if (index < sides.size) sides[index] = sides[index].copy(name = s?.toString().orEmpty())
                    }
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (sides.size > game.minSides) {
                addView(kit.hgap(6))
                addView(kit.iconButton(RoyalIcon.TRASH, "حذف بازیکن", ButtonKind.CHIP, 38) {
                    sides.removeAt(index)
                    host.refresh()
                })
            }
        }
    }

    private fun sideEditor(index: Int): View {
        val side = sides[index]
        val nameField = kit.field(if (game.isTeamGame) "نام تیم" else "نام بازیکن", side.name).apply {
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (index < sides.size) sides[index] = sides[index].copy(name = s?.toString().orEmpty())
                }
            })
        }
        return kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
            addView(kit.avatar(side, 72, true).apply {
                setOnClickListener {
                    kit.tap(it)
                    avatarPicker(host.repo.currentAvatar(sides[index], game.isTeamGame)) { picked ->
                        sides[index] = sides[index].copy(avatar = picked, rosterId = -1L)
                        host.refresh()
                    }
                }
            })
            addView(kit.text("تیم ${kit.n(index + 1)}", TextStyle.LABEL_BOLD, Royal.gold, Gravity.CENTER, 1))
            addView(kit.gap(6))
            addView(nameField.apply { gravity = Gravity.CENTER }, kit.fill())
            addView(kit.gap(6))
            addView(kit.chip(if (side.members.isEmpty()) "انتخاب دو نفر" else side.members.joinToString(" و "), side.members.isNotEmpty()) {
                memberPicker(sides[index].members, unavailable = sides.filterIndexed { i, _ -> i != index }.flatMap { it.members }.toSet()) { members ->
                    val old = sides[index]
                    val autoName = old.name.isBlank() || old.name == initialSides().getOrNull(index)?.name || old.name == old.members.joinToString(" و ")
                    sides[index] = old.copy(members = members, name = if (autoName && members.isNotEmpty()) members.joinToString(" و ") else old.name)
                    host.refresh()
                }
            }.apply { setPadding(kit.dp(8), kit.dp(4), kit.dp(8), kit.dp(6)) }, kit.fill())
            addView(kit.gap(6))
            addView(kit.button("از فهرست تیم‌ها", ButtonKind.GHOST, RoyalIcon.USER, 38) {
                rosterPicker(true, unavailable = sides.filterIndexed { i, _ -> i != index }.flatMap { it.members + it.name }.toSet(), cardTeamsOnly = true) { entry ->
                    sides[index] = Side(entry.name, entry.avatar, entry.members, entry.id)
                    host.refresh()
                }
            }, kit.fill())
        }
    }

    /** The two teams face to face with the game's seal between them. */
    private fun versus(): View = kit.horizontal(Gravity.TOP).apply {
        background = PanelDrawable(kit.density, PanelStyle.RAISED, 24f)
        setPadding(kit.dp(10), kit.dp(14), kit.dp(10), kit.dp(16))
        layoutParams = kit.spaced(10)
        addView(sideEditor(0), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
            setPadding(0, kit.dp(14), 0, 0)
            addView(GameLogoView(host, game.key), GameLogoSize.HISTORY.bounds(kit))
            addView(kit.gap(6))
            addView(kit.text("در\u00a0برابر", TextStyle.LABEL_BOLD, Royal.ivory, Gravity.CENTER), kit.fill())
        }, LinearLayout.LayoutParams(kit.dp(68), ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(sideEditor(1), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    private fun shalamOptions(parent: LinearLayout) {
        parent.addView(kit.choiceRow("جوکر", "حالت بازی؛ امتیاز هر دست ${kit.n(165)} یا با جوکر ${kit.n(200)}", listOf(0 to "بدون جوکر", 1 to "با جوکر"), if (joker) 1 else 0) {
            joker = it == 1
            endPoint = settings.shalam.mode(joker).defaultEndPoint
            host.refresh()
        })
        parent.addView(kit.stepperRow("امتیاز پایان بازی", "از ${kit.n(400)} تا ${kit.n(2800)}", endPoint, 400, 2800, 5) { endPoint = it })
        parent.addView(kit.choiceRow("نوع بازی", "برچسب این بازی در دفتر و تاریخچه", listOf(
            DealType.TWELVE to DealType.title(DealType.TWELVE),
            DealType.TWELVE_POSITIVE_ONLY to DealType.title(DealType.TWELVE_POSITIVE_ONLY),
            DealType.FOUR to DealType.title(DealType.FOUR)
        ), dealType) { dealType = it })
        val rules = settings.shalam.rules(joker, endPoint)
        parent.addView(kit.panel(PanelStyle.FLAT, 14).apply {
            layoutParams = kit.spaced(8)
            addView(kit.text("خلاصهٔ قوانین فعال", TextStyle.LABEL_BOLD, Royal.goldLight))
            RulesText.shalamSummary(rules, kit).forEach { addView(kit.text("•  $it", TextStyle.CAPTION, Royal.muted)) }
            addView(kit.gap(6))
            addView(kit.button("تغییر قوانین شلم", ButtonKind.SECONDARY, RoyalIcon.SLIDERS, 42) {
                host.push(SettingsScreen(host, SettingsScreen.TAB_SHALAM))
            })
        })
    }

    private fun menfiOptions(parent: LinearLayout) {
        parent.addView(kit.stepperRow("تعداد دست‌ها", "بازی پس از این تعداد دست تمام می‌شود", menfiHands, 1, 40, 1) { menfiHands = it })
        parent.addView(kit.switchRow("پنهان‌بودن جمع امتیاز", "جمع و امتیاز دست‌ها تا پایان بازی دیده نشود", menfiHidden) { menfiHidden = it })
        parent.addView(kit.panel(PanelStyle.FLAT, 14).apply {
            layoutParams = kit.spaced(8)
            RulesText.menfiSummary(settings.menfi.rules().copy(hands = menfiHands, hidden = menfiHidden), kit).forEach {
                addView(kit.text("•  $it", TextStyle.CAPTION, Royal.muted))
            }
        })
    }

    private fun hezarOptions(parent: LinearLayout) {
        parent.addView(kit.stepperRow("امتیاز هدف", "رسیدن به این امتیاز بازی را تمام می‌کند", hezarTarget, 100, 10000, 50) { hezarTarget = it })
        parent.addView(kit.stepperRow("تعداد دورها", "صفر یعنی بدون محدودیت دور", hezarRounds, 0, 100, 1, { if (it == 0) "نامحدود" else kit.n(it) }) { hezarRounds = it })
        parent.addView(kit.stepperRow("جریمهٔ صفر", "امتیاز صفر در یک دور با این مقدار ثبت می‌شود", hezarPenalty, -1000, 0, 10, { kit.signed(it) }) { hezarPenalty = it })
    }

    private fun doloOptions(parent: LinearLayout) {
        parent.addView(kit.text("حداقل خواندن برای ${kit.n(sides.size)} نفر: ${kit.n(dolo.minimumFor(sides.size))} (در هر دست هم قابل تغییر است)", TextStyle.LABEL_BOLD, Royal.turquoiseLight), kit.spaced(6))
        editDolo(parent, dolo) { dolo = it }
    }

    private fun start() {
        if (sides.size < game.minSides) {
            kit.toast("دست‌کم ${kit.n(game.minSides)} بازیکن لازم است")
            return
        }
        val defaults = initialSides()
        val finalSides = sides.mapIndexed { i, s ->
            s.copy(name = s.name.trim().ifBlank { defaults.getOrNull(i)?.name ?: "بازیکن ${kit.n(i + 1)}" })
        }
        if (game.isTeamGame && finalSides.any { !TeamIdentity.validCardTeam(it) }) {
            kit.toast("برای هر تیم دو نفر متفاوت انتخاب کنید، یا برای داوری سریع اعضا را خالی بگذارید")
            return
        }
        if (game.isTeamGame && finalSides.map(TeamIdentity::key).distinct().size != finalSides.size) {
            kit.toast("یک تیم را نمی‌توان در هر دو طرف قرار داد")
            return
        }
        val base = settings.rulesFor(game, joker, endPoint)
        val rules = when (game) {
            GameType.SHALAM -> base.copy(shalam = base.shalam.copy(dealType = dealType))
            GameType.MENFI -> base.copy(menfi = base.menfi.copy(hands = menfiHands, hidden = menfiHidden))
            GameType.HEZARTAII -> base.copy(hezar = HezarRules(hezarTarget, hezarRounds, hezarPenalty))
            GameType.DOLO -> base.copy(dolo = dolo)
        }
        if (game == GameType.MENFI) {
            chooseMenfiDeal(finalSides, null) { deal -> openGame(finalSides, rules, deal) }
        } else openGame(finalSides, rules, null)
    }

    private fun openGame(finalSides: List<Side>, rules: GameRules, deal: MenfiDeal?) {
        val now = host.repo.newSessionId()
        val session = GameSession(
            id = now,
            game = game,
            sides = finalSides,
            rules = rules,
            updatedAt = now,
            menfiDeal = deal,
            label = if (game == GameType.SHALAM) DealType.title(dealType) else ""
        )
        SessionOps.rosterAdd(host, finalSides, game.isTeamGame)
        if (deal != null) host.repo.save(session)
        host.replace(host.boardFor(session))
    }
}
