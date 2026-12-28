package com.meysam.divanemtiaz

import org.json.JSONArray
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

class LeagueListScreen(host: MainActivity) : Screen(host) {
    override val adZone: String? get() = "leagues"
    override val featureKey: String? get() = if (host.repo.leagueIndex().any { GameTransfer.importedLeague(host.repo.store, it) }) null else "leagues"
    override val navTab: Int get() = NavBar.LEAGUES

    override fun build(): View {
        val fullAccess = ProState.access("leagues").allowed
        val leagues = host.repo.leagues().filter { fullAccess || GameTransfer.importedLeague(host.repo.store, it.id) }
        return scaffold(
            title = "لیگ‌ها",
            subtitle = "مسابقات دیوان امتیاز",
            bottom = kit.button("لیگ تازه", ButtonKind.PRIMARY, RoyalIcon.PLUS) { host.push(LeagueSetupScreen(host)) }
        ) {
            val hokm=HokmLeagues(host.repo.store)
            val hokmIds=hokm.ids()
            for(id in hokmIds) {
                val c=hokm.read(id)
                val champ=hokm.state(c).champion
                val status=if(champ==null)"در جریان" else "قهرمان "+c.teams[champ].name
                addView(kit.listRow(GameLogoView(host,"hokm").apply { layoutParams=GameLogoSize.HISTORY.bounds(kit) },
                    c.title,kit.n("حکم • ${c.teams.size} تیم • $status")){host.push(HokmLeagueScreen(host,id))},kit.spaced())
            }
            if (leagues.isEmpty() && hokmIds.isEmpty()) {
                addView(emptyState(RoyalIcon.TROPHY, "هنوز لیگی ساخته نشده", "تیم‌ها را وارد کنید؛ قرعه، رویارویی‌ها، جدول و فینال خودکار مشخص می‌شود."))
            }
            leagues.forEach { league ->
                val lookup: (Long) -> GameSession? = { host.repo.session(it) }
                val champion = LeagueEngine.champion(league, lookup)
                addView(kit.horizontal().apply {
                    background = PanelDrawable(kit.density, if (league.finished) PanelStyle.RAISED else PanelStyle.NORMAL, 16f)
                    setPadding(kit.dp(10), kit.dp(9), kit.dp(10), kit.dp(12))
                    layoutParams = kit.spaced(8)
                    addView((if (league.avatar >= 0) kit.avatar(league.avatar, 46) else GameLogoView(host, league.game.key)).apply {
                        isClickable = true
                        contentDescription = "عکس لیگ ${league.name}"
                        setOnClickListener {
                            avatarPicker(league.avatar) { picked ->
                                host.repo.league(league.id)?.let { l -> l.avatar = picked; host.repo.saveLeague(l) }
                                host.refresh()
                            }
                        }
                    }, if (league.avatar >= 0) LinearLayout.LayoutParams(kit.dp(46), kit.dp(46)) else GameLogoSize.HISTORY.bounds(kit))
                    addView(kit.hgap(10))
                    addView(kit.vertical().apply {
                        addView(kit.text(league.name, TextStyle.BODY_BOLD, Royal.goldLight, maxLines = 1))
                        addView(kit.text("${league.game.title} • ${formatTitle(league.format)} • ${kit.n(league.teams.size)} تیم", TextStyle.CAPTION, Royal.muted))
                        addView(kit.text(if (champion != null) "قهرمان: ${league.teams[champion].name}" else "در جریان", TextStyle.LABEL_BOLD, if (champion != null) Royal.turquoiseLight else Royal.ivory))
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    addView(kit.icon(RoyalIcon.NEXT, Royal.gold, 20))
                    isClickable = true
                    setOnClickListener { kit.tap(it); host.push(LeagueScreen(host, league.id)) }
                })
            }
        }
    }
}

fun formatTitle(format: Int): String = if (format == LeagueFormat.ROUND_ROBIN) "دوره‌ای (جدول)" else "حذفی دو برده"

class LeagueSetupScreen(
    host: MainActivity, private val editing: Long? = null, private val sourceGame: GameSession? = null
) : Screen(host) {
    private val existing = editing?.let { host.repo.league(it) }
    override val featureKey: String get() = "leagues"
    override val featureUsed: Int get() = if (existing == null) host.leagueCount() else -1
    private val sourceRules = sourceGame?.rules?.let { it.copy(menfi = it.menfi.copy(extraHands = 0)) }
    private var presetRules: GameRules? = sourceRules
    private var game = existing?.game ?: sourceGame?.game ?: GameType.MENFI
    private var name = existing?.name ?: "لیگ ${PersianText.digits(host.repo.leagueIndex().size + 1, host.settings.general.persianDigits)}"
    private val teams = (existing?.teams ?: sourceGame?.sides.orEmpty()).toMutableList()
    private var format = existing?.format ?: settings.league.format
    private var winsNeeded = existing?.config?.winsNeeded ?: settings.league.winsNeeded
    private var doubleRoundRobin = existing?.config?.doubleRoundRobin ?: settings.league.doubleRoundRobin
    private var finalAfterTable = existing?.config?.finalAfterTable ?: settings.league.finalAfterTable
    private var joker = (existing?.rules ?: sourceRules)?.shalam?.joker ?: settings.shalam.defaultJoker
    private var endPoint = (existing?.rules ?: sourceRules)?.shalam?.endPoint ?: settings.shalam.mode(joker).defaultEndPoint
    private var menfiHands = (existing?.rules ?: sourceRules)?.menfi?.hands ?: settings.menfi.hands
    private var hokm=false
    private var courtRules=TableRules(TableGame.HOKM)
    private var menfiHidden = (existing?.rules ?: sourceRules)?.menfi?.hidden ?: settings.menfi.hidden

    override fun build(): View = scaffold(
        title = if (existing == null) "لیگ تازه" else "ویرایش و افزودن تیم",
        subtitle = "تیم‌ها، قالب مسابقه و قوانین",
        bottom = kit.button(if (existing == null) "قرعه‌کشی نهایی و شروع لیگ" else "ذخیرهٔ تغییرات لیگ", ButtonKind.PRIMARY, RoyalIcon.PLAY) { start() }
    ) {
        addView(rulePresetButton("league", capture = {
            val base = presetRules ?: existing?.rules ?: settings.rulesFor(game, joker, endPoint)
            val rules = when (game) {
                GameType.MENFI -> base.copy(menfi = base.menfi.copy(hands = menfiHands, hidden = menfiHidden))
                GameType.SHALAM -> base.copy(shalam = base.shalam.copy(joker = joker, endPoint = endPoint, mode = if (base.shalam.joker != joker) settings.shalam.mode(joker) else base.shalam.mode))
                else -> base
            }
            RulePresetPolicy.capture(settings.copy(league = settings.league.copy(format = format, winsNeeded = winsNeeded, doubleRoundRobin = doubleRoundRobin, finalAfterTable = finalAfterTable)), "league")
                .put("_game", if(hokm)"hokm" else game.key)
                .put("_court",JSONArray(listOf(courtRules.hokmTarget,courtRules.sweep,courtRules.reverseSweep,courtRules.exactHokm,courtRules.step))).put("_rules", GameCodec.encodeRules(rules))
        }, apply = { data ->
            val selectedGame = data.optString("_game", game.key)
            if ((existing != null || sourceGame != null) && selectedGame != game.key) kit.toast("این ترکیب برای نوع دیگری از بازی است")
            else {
                if (existing == null && selectedGame in listOf("shalam", "menfi")) game = GameType.fromKey(selectedGame)
                hokm=selectedGame=="hokm"
                if(hokm)data.optJSONArray("_court")?.let { a ->
                    courtRules=TableRules(TableGame.HOKM,hokmTarget=a.optInt(0,7).coerceIn(1,21),sweep=a.optInt(1,2).coerceIn(1,7),
                        reverseSweep=a.optInt(2,3).coerceIn(1,7),exactHokm=a.optBoolean(3),step=if(a.optInt(4)==-1)-1 else 1)
                }
                applyRulePreset("league", data)
                presetRules = data.optJSONObject("_rules")?.let { GameCodec.decodeRules(it) } ?: if (data.optBoolean("_factory")) AppSettings().rulesFor(game) else settings.rulesFor(game)
                format = settings.league.format; winsNeeded = settings.league.winsNeeded
                doubleRoundRobin = settings.league.doubleRoundRobin; finalAfterTable = settings.league.finalAfterTable
                joker = presetRules!!.shalam.joker; endPoint = presetRules!!.shalam.endPoint
                menfiHands = presetRules!!.menfi.hands; menfiHidden = presetRules!!.menfi.hidden
                host.refresh()
            }
        }), kit.spaced(10))
        addView(kit.field("نام لیگ", name).apply { addTextChangedListener(watcher { name = it }) }, kit.spaced(8))
        if (existing == null && sourceGame == null) addView(kit.grid(3, listOf(GameType.MENFI, GameType.SHALAM).map { g ->
            kit.chip(g.title, !hokm && game == g, ButtonKind.CHIP_GOLD) { hokm=false; game = g; presetRules = null; host.refresh() }
        } + kit.chip("حکم",hokm,ButtonKind.CHIP_GOLD){ hokm=true; host.refresh() }, 6), kit.spaced(6))
        addView(kit.choiceRow("قالب مسابقه", null, listOf(
            LeagueFormat.KNOCKOUT to "حذفی دو برده",
            LeagueFormat.ROUND_ROBIN to "دوره‌ای (همه با همه)"
        ), format) { format = it; host.refresh() })
        addView(kit.stepperRow("تعداد برد لازم در هر رویارویی", if (format == LeagueFormat.KNOCKOUT) "۲ یعنی دو برده: در ۱–۱ بازی فینال این دو تیم انجام می‌شود" else "برای فینال پس از جدول", winsNeeded, 1, 5, 1) { winsNeeded = it })
        if (format == LeagueFormat.ROUND_ROBIN) {
            addView(kit.switchRow("رفت و برگشت", "هر دو تیم دو بار با هم بازی می‌کنند", doubleRoundRobin) { doubleRoundRobin = it })
            addView(kit.switchRow("فینال بین دو تیم اول جدول", "اگر خاموش باشد صدر جدول قهرمان است (در تساوی کامل فینال برگزار می‌شود)", finalAfterTable) { finalAfterTable = it })
        }
        if (existing != null) addView(kit.text("قوانین تازه برای بازی‌های بعدی است؛ نتایج قبلی تغییر نمی‌کنند.", TextStyle.CAPTION, Royal.muted), kit.spaced(6))
        if (hokm) {
            addView(hokmSettings(courtRules){courtRules=it})
            addView(kit.choiceRow("گردش حاکم",null,listOf(1 to "پادساعتگرد",-1 to "ساعتگرد"),courtRules.step){
                courtRules=courtRules.copy(step=it);host.refresh()
            })
        } else if (game == GameType.SHALAM) {
            addView(kit.choiceRow("جوکر", null, listOf(0 to "بدون جوکر", 1 to "با جوکر"), if (joker) 1 else 0) {
                joker = it == 1
                endPoint = settings.shalam.mode(joker).defaultEndPoint
                host.refresh()
            })
            addView(kit.stepperRow("امتیاز پایان هر بازی", null, endPoint, 400, 2800, 5) { endPoint = it })
        } else {
            addView(kit.stepperRow("تعداد دست هر بازی", null, menfiHands, 1, 40, 1) { menfiHands = it })
            addView(kit.switchRow("پنهان‌بودن جمع امتیاز", null, menfiHidden) { menfiHidden = it })
        }
        addView(kit.section("تیم‌ها (${kit.n(teams.size)})", RoyalIcon.PLAYERS, kit.button("قرعه‌کشی", ButtonKind.SECONDARY, RoyalIcon.SWAP, 34) {
            if (existing == null) teams.shuffle() else kit.toast("ترتیب تیم‌های قبلی برای حفظ سوابق ثابت است")
            host.refresh()
        }))
        addView(kit.text("ترتیب فهرست، ترتیب رویارویی‌هاست: ۱ با ۲، ۳ با ۴ و …؛ با «قرعه‌کشی» تصادفی چیده می‌شود.", TextStyle.CAPTION, Royal.muted), kit.spaced(6))
        if (teams.isEmpty()) addView(kit.text("برای شروع، دست‌کم دو تیم اضافه کنید.", TextStyle.BODY, Royal.muted, Gravity.CENTER), kit.spaced(6))
        teams.indices.forEach { i -> addView(teamRow(i)) }
        addView(kit.grid(2, listOf(
            kit.button("افزودن تیم", ButtonKind.GHOST, RoyalIcon.PLUS, 40) {
                teams += Side("تیم ${kit.n(teams.size + 1)}", (teams.size * 3) % Emblems.COUNT)
                host.refresh()
            },
            kit.button("از فهرست تیم‌ها", ButtonKind.GHOST, RoyalIcon.USER, 40) {
                rosterPicker(true, unavailable = teams.flatMap { it.members + it.name }.toSet(), cardTeamsOnly = true) { entry ->
                    teams += Side(entry.name, entry.avatar, entry.members, entry.id)
                    host.refresh()
                }
            }
        ), 6))
        if (format == LeagueFormat.KNOCKOUT) {
            addView(kit.section("رویارویی‌های مرحلهٔ اول", RoyalIcon.FLAG))
            val pairs = teams.chunked(2)
            pairs.forEach { p ->
                addView(kit.text(if (p.size == 2) "${p[0].name}  ⚔  ${p[1].name}" else "یک تیم با قرعه استراحت می‌کند و مستقیم صعود می‌کند", TextStyle.LABEL, Royal.ivory, Gravity.CENTER))
            }
        }
    }

    private fun teamRow(i: Int): View = kit.horizontal().apply {
        background = PanelDrawable(kit.density, PanelStyle.FLAT, 14f)
        setPadding(kit.dp(8), kit.dp(5), kit.dp(8), kit.dp(8))
        layoutParams = kit.spaced(5)
        addView(kit.text(kit.n(i + 1), TextStyle.LABEL_BOLD, Royal.gold, Gravity.CENTER), LinearLayout.LayoutParams(kit.dp(22), ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(kit.avatar(teams[i], 32).apply {
            setOnClickListener {
                avatarPicker(teams[i].avatar) { picked ->
                    teams[i] = teams[i].copy(avatar = picked, rosterId = -1L)
                    host.refresh()
                }
            }
        })
        addView(kit.hgap(6))
        addView(kit.weight(kit.vertical().apply {
            addView(kit.field("نام تیم", teams[i].name).apply {
                isEnabled = existing == null || i >= existing.teams.size
                addTextChangedListener(watcher { text -> if (i < teams.size) teams[i] = teams[i].copy(name = text) })
            }, kit.fill())
            addView(kit.text(if (teams[i].members.isEmpty()) "بدون عضو — لمس برای انتخاب افراد" else "اعضا: " + teams[i].members.joinToString(" و "), TextStyle.CAPTION,
                if (teams[i].members.isEmpty()) Royal.dim else Royal.turquoiseLight, maxLines = 1).apply {
                setPadding(kit.dp(4), kit.dp(2), kit.dp(4), kit.dp(2))
                isClickable = true
                setOnClickListener {
                    memberPicker(teams[i].members, unavailable = teams.filterIndexed { index, _ -> index != i }.flatMap { it.members }.toSet()) { members ->
                        val old = teams[i]
                        val auto = old.name.startsWith("تیم ") || old.name.isBlank() || old.name == old.members.joinToString(" و ")
                        teams[i] = old.copy(members = members, name = if (auto && members.isNotEmpty()) members.joinToString(" و ") else old.name)
                        host.refresh()
                    }
                }
            })
        }))
        if (teams.size > (existing?.teams?.size ?: 2) && i >= (existing?.teams?.size ?: 0)) {
            addView(kit.hgap(6))
            addView(kit.iconButton(RoyalIcon.TRASH, "حذف تیم", ButtonKind.CHIP, 38) {
                teams.removeAt(i)
                host.refresh()
            })
        }
    }

    private fun start() {
        Gate.open(this,"leagues",featureUsed) { savePermittedLeague() }
    }
    private fun savePermittedLeague() {
        val clean = teams.mapIndexed { i, t -> Side(t.name.trim().ifBlank { "تیم ${kit.n(i + 1)}" }, t.avatar, t.members, t.rosterId) }
        if (clean.size < 2) {
            kit.toast("دست‌کم دو تیم لازم است")
            return
        }
        if (clean.map { it.name }.distinct().size != clean.size) {
            kit.toast("نام تیم‌ها نباید تکراری باشد")
            return
        }
        if (clean.withIndex().any { (index, side) ->
                !TeamIdentity.validCardTeam(side) && existing?.teams?.getOrNull(index)?.members != side.members
            }) {
            kit.toast("هر تیم لیگ دو نفر متفاوت دارد. برای ثبت سریع می‌توانید نام اعضا را خالی بگذارید.")
            return
        }
        val identityKeys = clean.map(TeamIdentity::key)
        if (identityKeys.distinct().size != identityKeys.size && identityKeys != existing?.teams?.map(TeamIdentity::key)) {
            kit.toast("این ترکیب بازیکنان قبلاً در لیگ وارد شده است")
            return
        }
        if(hokm){
            val entries=clean.map { side -> CupEntry(side.name,side.members.ifEmpty {List(2){side.name.take(34)+" • "+kit.n(it+1)}}) }
            val league=runCatching { HokmLeague(name.trim().ifBlank{"لیگ حکم"},entries,courtRules,
                knockout=format==LeagueFormat.KNOCKOUT,wins=winsNeeded,returning=doubleRoundRobin,playFinal=finalAfterTable,modern=true) }.getOrNull()
            if(league==null){kit.toast("۲ تا ۳۲ تیم با اعضای غیرتکراری و نام‌های کوتاه وارد کنید.");return}
            HokmLeagues(host.repo.store).create(league)
            SessionOps.rosterAdd(host,clean,true)
            host.replace(HokmLeagueScreen(host,league.id))
            return
        }
        val base = presetRules ?: existing?.rules ?: settings.rulesFor(game, joker, endPoint)
        val rules = when (game) {
            GameType.MENFI -> base.copy(menfi = base.menfi.copy(hands = menfiHands, hidden = menfiHidden))
            GameType.SHALAM -> base.copy(shalam = base.shalam.copy(joker = joker, endPoint = endPoint,
                mode = if (existing != null && existing.rules.shalam.joker != joker) settings.shalam.mode(joker) else base.shalam.mode))
            else -> base
        }
        val config = (existing?.config ?: settings.league).copy(format = format, winsNeeded = winsNeeded, doubleRoundRobin = doubleRoundRobin, finalAfterTable = finalAfterTable)
        if (existing != null) {
            val scheduleChanged = clean != existing.teams || config != existing.config
            val apply = {
                existing.name = name.trim().ifBlank { "لیگ" }
                existing.rules = rules
                if (scheduleChanged) LeagueEngine.reconfigure(existing, clean, config)
                host.repo.saveLeague(existing)
                SessionOps.rosterAdd(host, clean, true)
                host.replace(LeagueScreen(host, existing.id))
            }
            if (scheduleChanged && existing.matches.any { it.games.isNotEmpty() }) kit.confirm("تغییر برنامهٔ لیگ", "بازی‌های ثبت‌شده حفظ می‌شوند. نتایج سازگارِ جدول دوره‌ای منتقل می‌شوند؛ سایر بازی‌ها در سوابق لیگ می‌مانند و قرعهٔ تازه ساخته می‌شود.", "ذخیره") { apply() }
            else apply()
            return
        }
        var id = System.currentTimeMillis()
        val usedIds = host.repo.leagueIndex().toSet()
        while (id in usedIds) id++
        val league = League(id, name.trim().ifBlank { "لیگ" }, game, clean, rules, format, config)
        LeagueEngine.start(league, clean.indices.toList())
        if (sourceGame != null) {
            val lookup = host.repo::session
            val keys = sourceGame.sides.map(TeamIdentity::key)
            val pair = LeagueEngine.openMatches(league, lookup).firstOrNull {
                val teams = listOfNotNull(it.teamA, it.teamB).map { index -> TeamIdentity.key(league.teams[index]) }
                teams == keys || teams == keys.reversed()
            }
            if (pair == null) {
                kit.toast("برای انتقال بازی، همان دو تیم را در یک رویارویی روبه‌روی هم بگذارید")
                return
            }
            val first = TeamIdentity.key(league.teams[pair.teamA!!]) == keys.first()
            val previousLeagueId = sourceGame.leagueId
            if (previousLeagueId != 0L && host.repo.league(previousLeagueId) != null) {
                kit.toast("این بازی از قبل در لیگ است")
                return
            }
            sourceGame.leagueId = 0L
            if (!LeagueEngine.attach(league, pair.match.id, sourceGame, first, lookup)) {
                sourceGame.leagueId = previousLeagueId
                kit.toast("افزودن بازی ممکن نشد. وضعیت بازی را بررسی کنید.")
                return
            }
            LeagueEngine.advance(league, lookup = { gameId -> if (gameId == sourceGame.id) sourceGame else lookup(gameId) })
        }
        host.repo.saveLeague(league, sourceGame)
        SessionOps.rosterAdd(host, clean, true)
        host.replace(LeagueScreen(host, id))
    }

    private fun watcher(onText: (String) -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) = onText(s?.toString().orEmpty())
    }
}

class LeagueScreen(host: MainActivity, private val leagueId: Long) : Screen(host) {
    private var awardShown=false
    override val featureKey: String? get() = if (GameTransfer.importedLeague(host.repo.store, leagueId)) null else "leagues"
    private val lookup: (Long) -> GameSession? = { host.repo.session(it) }

    override fun build(): View {
        val league = host.repo.league(leagueId) ?: return scaffold(title = "لیگ") {
            addView(emptyState(RoyalIcon.WARNING, "این لیگ پیدا نشد", "ممکن است حذف شده باشد."))
        }
        if (LeagueEngine.advance(league, lookup)) {
            league.updatedAt = System.currentTimeMillis()
            host.repo.saveLeague(league)
        }
        val champion = LeagueEngine.champion(league, lookup)
        return scaffold(
            title = league.name,
            subtitle = "${league.game.title} • ${formatTitle(league.format)} • ${kit.n(league.teams.size)} تیم",
            actions = listOf(kit.iconButton(RoyalIcon.MENU, "گزینه‌های لیگ", ButtonKind.SECONDARY, 44) { menu(league) })
        ) {
            if (champion != null) {
                addView(kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
                    background = PanelDrawable(kit.density, PanelStyle.RAISED, 20f)
                    setPadding(kit.dp(12), kit.dp(12), kit.dp(12), kit.dp(15))
                    layoutParams = kit.spaced(10)
                    addView(AwardView(this@LeagueScreen,(true && !awardShown).also { awardShown=true },TrophyView(host)), LinearLayout.LayoutParams(kit.dp(84), kit.dp(84)))
                    addView(kit.avatar(league.teams[champion], 44))
                    addView(kit.text("قهرمان لیگ: ${league.teams[champion].name}", TextStyle.TITLE, Royal.goldLight, Gravity.CENTER))
                })
            }
            if (league.format == LeagueFormat.ROUND_ROBIN) table(this, league)
            LeagueEngine.stages(league).reversed().forEach { stage ->
                addView(kit.section(LeagueEngine.stageTitle(league, stage), RoyalIcon.FLAG))
                league.matches.filter { it.stage == stage }.forEach { addView(matchCard(league, it)) }
            }
            addView(kit.section("قوانین لیگ", RoyalIcon.RULES))
            addView(kit.panel(PanelStyle.FLAT, 12).apply {
                layoutParams = kit.spaced(6)
                RulesText.leagueLines(league.format, league.config, kit).forEach { addView(kit.text("•  $it", TextStyle.LABEL, Royal.ivory)) }
            })
        }
    }

    private fun table(parent: LinearLayout, league: League) {
        parent.addView(kit.section("جدول", RoyalIcon.CHART))
        val rows = LeagueEngine.standings(league, lookup)
        parent.addView(kit.vertical().apply {
            background = PanelDrawable(kit.density, PanelStyle.FLAT, 14f)
            setPadding(kit.dp(8), kit.dp(6), kit.dp(8), kit.dp(9))
            layoutParams = kit.spaced(6)
            addView(tableRow(listOf("#", "تیم", "بازی", "برد", "مساوی", "باخت", "تفاضل", "امتیاز"), Royal.gold, true))
            rows.forEachIndexed { place, r ->
                addView(tableRow(listOf(kit.n(place + 1), league.teams[r.team].name, kit.n(r.played), kit.n(r.won), kit.n(r.drawn), kit.n(r.lost), kit.signed(r.diff), kit.n(r.leaguePoints)), if (place == 0) Royal.goldLight else Royal.ivory, false))
            }
        })
        parent.addView(kit.text("رتبه‌بندی: امتیاز لیگ، سپس تفاضل، سپس امتیاز زده، سپس تعداد برد.", TextStyle.CAPTION, Royal.muted), kit.spaced(6))
    }

    private fun tableRow(cells: List<String>, color: Int, header: Boolean): View = kit.horizontal().apply {
        setPadding(0, kit.dp(3), 0, kit.dp(3))
        val weights = listOf(0.5f, 2.4f, 0.8f, 0.8f, 0.9f, 0.8f, 1.1f, 1f)
        cells.forEachIndexed { i, c ->
            addView(kit.text(c, if (header) TextStyle.CAPTION else TextStyle.LABEL, color, if (i == 1) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER, 1),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weights[i]))
        }
    }

    private fun teamName(league: League, team: Int?, feeder: Int): String = when {
        team != null -> league.teams[team].name
        feeder >= 0 -> "برندهٔ رویارویی ${kit.n(feeder)}"
        else -> "—"
    }

    private fun matchCard(league: League, match: LeagueMatch): View {
        val st = LeagueEngine.state(league, match, lookup)
        return kit.vertical().apply {
            background = PanelDrawable(kit.density, when {
                st.decided -> PanelStyle.NORMAL
                st.isDecider || match.isFinal -> PanelStyle.RAISED
                else -> PanelStyle.SELECTED
            }, 16f)
            setPadding(kit.dp(10), kit.dp(8), kit.dp(10), kit.dp(11))
            layoutParams = kit.spaced(8)
            addView(kit.horizontal().apply {
                addView(kit.badge("رویارویی ${kit.n(match.id)}", Royal.gold))
                addView(kit.hgap(6))
                when {
                    match.isBye -> addView(kit.badge("استراحت • صعود مستقیم", Royal.turquoise))
                    st.decided && st.winner != null -> addView(kit.badge("برنده: ${league.teams[st.winner].name}", Royal.turquoise, true))
                    st.decided -> addView(kit.badge("انجام شد", Royal.turquoise))
                    st.isDecider -> addView(kit.badge("یک به یک • بازی فینال", Royal.crimsonLight, true))
                    match.isFinal -> addView(kit.badge("فینال", Royal.gold, true))
                    else -> addView(kit.badge(if (league.format == LeagueFormat.ROUND_ROBIN && !match.isFinal) "یک بازی" else "${kit.n(match.winsNeeded)} برد لازم", Royal.muted))
                }
            })
            addView(kit.gap(6))
            if (match.isBye) {
                addView(kit.text("${teamName(league, st.teamA, match.feederA)} در این مرحله بازی ندارد و به مرحلهٔ بعد می‌رود.", TextStyle.LABEL, Royal.ivory))
                return@apply
            }
            addView(kit.horizontal(Gravity.CENTER).apply {
                addView(kit.weight(kit.text(teamName(league, st.teamA, match.feederA), TextStyle.BODY_BOLD, if (st.winner != null && st.winner == st.teamA) Royal.goldLight else Royal.ivory, Gravity.CENTER, 2).apply {
                    st.teamA?.let { t -> setOnClickListener { kit.tap(it); host.push(ProfileScreen(host, league.teams[t].name, true)) } }
                }))
                addView(kit.text("${kit.n(st.winsA)}  –  ${kit.n(st.winsB)}", TextStyle.HEADING, Royal.goldLight, Gravity.CENTER))
                addView(kit.weight(kit.text(teamName(league, st.teamB, match.feederB), TextStyle.BODY_BOLD, if (st.winner != null && st.winner == st.teamB) Royal.goldLight else Royal.ivory, Gravity.CENTER, 2).apply {
                    st.teamB?.let { t -> setOnClickListener { kit.tap(it); host.push(ProfileScreen(host, league.teams[t].name, true)) } }
                }))
            })
            if (st.draws > 0) addView(kit.text("${kit.n(st.draws)} بازی مساوی" + if (league.format == LeagueFormat.KNOCKOUT || match.isFinal) " (حساب نمی‌شود و تکرار می‌شود)" else "", TextStyle.CAPTION, Royal.muted, Gravity.CENTER))
            val games = match.games.mapNotNull { id -> lookup(id) }
            if (games.isNotEmpty()) {
                addView(kit.gap(4))
                addView(kit.flow(games.mapIndexed { k, s ->
                    val totals = GameEngine.totals(s)
                    val ia = LeagueEngine.sideOfTeam(league, s, st.teamA, st.teamB)
                    val label = if (s.finished) "بازی ${kit.n(k + 1)}: ${kit.signed(totals[ia])} \u200F|\u200F ${kit.signed(totals[1 - ia])}" else "بازی ${kit.n(k + 1)}: در جریان"
                    kit.chip(label, !s.finished) { host.openSession(s) }.apply { setPadding(kit.dp(8), kit.dp(3), kit.dp(8), kit.dp(5)) }
                }, 5))
            }
            if (st.ready && !st.decided) {
                addView(kit.gap(6))
                val open = st.openGame
                addView(kit.button(
                    if (open != null) "ادامهٔ بازی ${kit.n(match.games.indexOf(open) + 1)}" else if (st.isDecider) "شروع بازی فینال" else "شروع بازی ${kit.n(st.played + 1)}",
                    if (open != null) ButtonKind.SUCCESS else ButtonKind.PRIMARY, RoyalIcon.PLAY, 40
                ) { play(league, match, st) })
            } else if (!st.ready) {
                addView(kit.text("منتظر نتیجهٔ رویارویی‌های قبلی", TextStyle.CAPTION, Royal.muted, Gravity.CENTER))
            }
        }
    }

    private fun play(league: League, match: LeagueMatch, st: MatchState) {
        st.openGame?.let { id -> lookup(id)?.let { host.openSession(it); return } }
        startLeagueGame(league, match)
    }

    private fun shareLeague(league: League) {
        val champion = LeagueEngine.champion(league, lookup)
        val card = kit.vertical().apply {
            setPadding(kit.dp(16), kit.dp(16), kit.dp(16), kit.dp(14))
            addView(kit.horizontal().apply {
                addView(GameLogoView(host, league.game.key), GameLogoSize.HISTORY.bounds(kit))
                addView(kit.hgap(10))
                addView(kit.vertical().apply {
                    addView(kit.text(league.name, TextStyle.TITLE, Royal.goldLight))
                    addView(kit.text("${league.game.title} • ${formatTitle(league.format)} • ${kit.n(league.teams.size)} تیم", TextStyle.CAPTION, Royal.muted))
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            })
            addView(kit.divider())
            if (champion != null) addView(kit.text("قهرمان: ${league.teams[champion].name}", TextStyle.HEADING, Royal.turquoiseLight, Gravity.CENTER), kit.spaced(8))
            if (league.format == LeagueFormat.ROUND_ROBIN) table(this, league)
            LeagueEngine.stages(league).reversed().forEach { stage ->
                addView(kit.text(LeagueEngine.stageTitle(league, stage), TextStyle.BODY_BOLD, Royal.gold), kit.spaced(4))
                league.matches.filter { it.stage == stage }.forEach { m ->
                    val st = LeagueEngine.state(league, m, lookup)
                    val text = if (m.isBye) "${teamName(league, st.teamA, m.feederA)}: استراحت"
                    else "${teamName(league, st.teamA, m.feederA)}  ${kit.n(st.winsA)} – ${kit.n(st.winsB)}  ${teamName(league, st.teamB, m.feederB)}"
                    addView(kit.text(text, TextStyle.LABEL, if (st.decided) Royal.ivory else Royal.muted, Gravity.CENTER))
                }
            }
            addView(kit.gap(8))
            addView(kit.text("دیوان امتیاز", TextStyle.CAPTION, Royal.dim, Gravity.CENTER))
        }
        host.shareImage(card, "لیگ ${league.name} در دیوان امتیاز")
    }

    private fun menu(league: League) {
        lateinit var dialog: android.app.Dialog
        val list = kit.vertical().apply {
            addView(kit.button("افزودن تیم و تغییر قالب لیگ", ButtonKind.SECONDARY, height = 44) {
                dialog.dismiss(); host.push(LeagueSetupScreen(host, league.id))
            }, kit.spaced(8))
            if (league.pastGames.isNotEmpty()) addView(kit.button("بازی‌های پیش از تغییر قالب", ButtonKind.SECONDARY, height = 44) {
                dialog.dismiss()
                val rows = kit.vertical().apply {
                    league.pastGames.mapNotNull { host.repo.session(it) }.forEach { s ->
                        addView(kit.button(s.sides.joinToString(" — ") { it.name }, ButtonKind.GHOST, height = 44) { host.openSession(s) }, kit.spaced(6))
                    }
                }
                kit.dialog("سوابق حفظ‌شدهٔ لیگ", null, rows, listOf(DialogAction("بستن"))).show()
            }, kit.spaced(8))
            addView(kit.button("تغییر نام لیگ", ButtonKind.SECONDARY, height = 44) {
                dialog.dismiss()
                kit.textPrompt("نام لیگ", league.name) { v ->
                    league.name = v
                    host.repo.saveLeague(league)
                    host.refresh()
                }
            }, kit.spaced(8))
            addView(kit.button("قوانین بازی‌های این لیگ", ButtonKind.SECONDARY, height = 44) {
                dialog.dismiss()
                host.push(RulesScreen(host, GameSession(0L, league.game, league.teams.take(2), rules = league.rules)))
            }, kit.spaced(8))
            addView(kit.button("انتقال لیگ به گوشی دیگر", ButtonKind.SECONDARY, height = 44) {
                dialog.dismiss()
                transferGame(TransferKind.LEAGUE, league.id)
            }, kit.spaced(8))
            addView(kit.button("اشتراک تصویر لیگ", ButtonKind.SECONDARY, height = 44) {
                dialog.dismiss()
                shareLeague(league)
            }, kit.spaced(8))
            addView(kit.button("رنک‌بندی و کارنامهٔ تیم‌ها", ButtonKind.SECONDARY, height = 44) {
                dialog.dismiss()
                host.push(RankingScreen(host))
            }, kit.spaced(8))
            addView(kit.button("حذف لیگ", ButtonKind.DANGER, height = 44) {
                dialog.dismiss()
                kit.confirm("حذف لیگ", "جدول این لیگ حذف شود؟ بازی‌های انجام‌شده در تاریخچه می‌مانند.", "حذف", true) {
                    host.repo.deleteLeague(league.id)
                    host.pop()
                }
            }, kit.spaced(8))
        }
        dialog = kit.dialog("گزینه‌های لیگ", null, list, listOf(DialogAction("بستن")))
        dialog.show()
    }
}

/** Starts the next game of a league match between its two teams (team A first). */
fun Screen.startLeagueGame(league: League, match: LeagueMatch) {
    if (!ProState.access("leagues").allowed && !GameTransfer.importedLeague(host.repo.store, league.id)) {
        Gate.open(this, "leagues") {}
        return
    }
    val lookup: (Long) -> GameSession? = { host.repo.session(it) }
    val st = LeagueEngine.state(league, match, lookup)
    val a = st.teamA ?: return
    val b = st.teamB ?: return
    val sides = listOf(league.teams[a], league.teams[b])
    fun start(deal: MenfiDeal?) {
        // Recheck after the seating dialog so double taps or a stale fixture never create a second game.
        val fresh = host.repo.league(league.id) ?: return
        val index = fresh.matches.indexOfFirst { it.id == match.id }
        if (index < 0) return
        val entry = fresh.matches[index]
        val current = LeagueEngine.state(fresh, entry, lookup)
        if (current.openGame != null) {
            lookup(current.openGame)?.let(host::openSession)
            return
        }
        if (!current.ready || current.decided || current.teamA != a || current.teamB != b) return
        val id = host.repo.newSessionId()
        val session = GameSession(id, fresh.game, sides, rules = fresh.rules,
            label = "${fresh.name} • ${LeagueEngine.stageTitle(fresh, entry.stage)}",
            leagueId = fresh.id, menfiDeal = deal, leagueSideA = 0)
        fresh.matches[index] = entry.copy(games = entry.games + id)
        fresh.updatedAt = System.currentTimeMillis()
        host.repo.saveLeague(fresh, session)
        host.push(host.boardFor(session))
    }
    if (league.game != GameType.MENFI) return start(null)
    val previous = LeagueEngine.menfiArrangement(league, match, sides, lookup)
    if (previous != null) start(previous) else chooseMenfiDeal(sides, null) { start(it) }
}

/** The league match a saved game belongs to, if any. */
fun leagueMatchOf(league: League, sessionId: Long): LeagueMatch? = league.matches.firstOrNull { sessionId in it.games }

/**
 * Adds a game that was played outside the league (finished or still running) to a league match:
 * pick the league, the match and which side is which team. A finished game counts at once;
 * a running one stays open and can be continued from the league.
 */
fun Screen.addToLeague(session: GameSession, onDone: () -> Unit) {
    if (!ProState.access("leagues").allowed) {
        Gate.open(this, "leagues") {}
        return
    }
    if (session.leagueId != 0L && host.repo.league(session.leagueId) != null) {
        kit.toast("این بازی از قبل در لیگ است")
        return
    }
    if (!session.game.isTeamGame || session.sides.size != 2) {
        kit.toast("فقط بازی‌های دو تیمی شلم و منفی به لیگ اضافه می‌شوند")
        return
    }
    val lookup: (Long) -> GameSession? = { host.repo.session(it) }
    val leagues = host.repo.leagues().filter { it.game == session.game && LeagueEngine.openMatches(it, lookup).isNotEmpty() }
    val create = DialogAction("ساخت لیگ با همین تیم‌ها", ButtonKind.PRIMARY) {
        host.push(LeagueSetupScreen(host, sourceGame = session))
    }
    if (leagues.isEmpty()) {
        kit.dialog(
            "لیگی برای این بازی نیست",
            "می‌توانید یک لیگ ${session.game.title} با نام و بازیکنان همین دو تیم بسازید.",
            null,
            listOf(create, DialogAction("بستن"))
        ).show()
        return
    }
    fun chooseSides(league: League, st: MatchState) {
        val a = league.teams[st.teamA ?: return]
        val b = league.teams[st.teamB ?: return]
        fun apply(teamAFirst: Boolean) {
            val current = host.repo.league(league.id) ?: return
            val oldLeagueId = session.leagueId
            if (oldLeagueId != 0L && host.repo.league(oldLeagueId) != null) {
                kit.toast("این بازی از قبل در لیگ است")
                return
            }
            session.leagueId = 0L
            if (!LeagueEngine.attach(current, st.match.id, session, teamAFirst, lookup)) {
                session.leagueId = oldLeagueId
                kit.toast("افزودن به لیگ ممکن نشد")
                return
            }
            if (!session.finished && session.rounds.isEmpty()) session.updatedAt = System.currentTimeMillis()
            LeagueEngine.advance(current, lookup = { id -> if (id == session.id) session else lookup(id) })
            host.repo.saveLeague(current, session)
            kit.toast(if (session.finished) "بازی به ${league.name} اضافه شد و نتیجه‌اش حساب شد" else "بازی به ${league.name} اضافه شد؛ از لیگ هم ادامه می‌یابد")
            onDone()
        }
        val s0 = session.sides[0].name
        val s1 = session.sides[1].name
        when {
            TeamIdentity.key(session.sides[0]) == TeamIdentity.key(a) && TeamIdentity.key(session.sides[1]) == TeamIdentity.key(b) -> apply(true)
            TeamIdentity.key(session.sides[0]) == TeamIdentity.key(b) && TeamIdentity.key(session.sides[1]) == TeamIdentity.key(a) -> apply(false)
            else -> kit.dialog(
                "کدام تیم، کدام است؟",
                "مشخص کنید نتیجهٔ هر تیم برای کدام تیم لیگ حساب شود. نام و بازیکنان این بازی حفظ می‌شوند.",
                null,
                listOf(
                    DialogAction("«$s0» = ${a.name}  •  «$s1» = ${b.name}", ButtonKind.PRIMARY) { apply(true) },
                    DialogAction("«$s0» = ${b.name}  •  «$s1» = ${a.name}", ButtonKind.PRIMARY) { apply(false) },
                    DialogAction("انصراف")
                )
            ).show()
        }
    }
    fun chooseMatch(league: League) {
        val open = LeagueEngine.openMatches(league, lookup)
        val teams = session.sides.map(TeamIdentity::key).toSet()
        // Matches between the same two teams come first.
        val sorted = open.sortedByDescending { st -> listOfNotNull(st.teamA, st.teamB).count { TeamIdentity.key(league.teams[it]) in teams } }
        if (sorted.size == 1) return chooseSides(league, sorted[0])
        kit.dialog(
            "کدام رویارویی؟",
            "${league.name} • بازی به این رویارویی اضافه می‌شود.",
            null,
            sorted.map { st ->
                DialogAction("${LeagueEngine.stageTitle(league, st.match.stage)}: ${league.teams[st.teamA!!].name} – ${league.teams[st.teamB!!].name}  (${kit.n(st.winsA)}–${kit.n(st.winsB)})") { chooseSides(league, st) }
            } + DialogAction("انصراف")
        ).show()
    }
    kit.dialog("افزودن بازی به لیگ", null, null,
        leagues.map { league -> DialogAction(league.name, ButtonKind.SECONDARY) { chooseMatch(league) } } +
            listOf(create, DialogAction("انصراف"))
    ).show()
}
