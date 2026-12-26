package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import kotlin.math.roundToInt

/**
 * People and teams. Every person is entered once and used everywhere: as a member of a team in شلم and منفی
 */
class PlayersScreen(host: MainActivity) : Screen(host) {
    override val adZone: String? get() = "players"
    private var teams = false
    private var query = ""

    override fun build(): View {
        if (teams && !ProState.access("teams").allowed) teams = false
        val roster = host.repo.roster()
        val shown = roster.filter { it.isTeam == teams }
        val stats = allPeopleStats()
        val sessions = host.repo.sessions()
        return scaffold(
            title = "افراد و تیم‌ها",
            subtitle = "${kit.n(roster.count { !it.isTeam })} نفر • ${kit.n(roster.count { it.isTeam })} تیم",
            bottom = kit.button(if (teams) "افزودن تیم" else "افزودن فرد", ButtonKind.PRIMARY, RoyalIcon.PLUS) { edit(null) }
        ) {
            addView(kit.listRow(kit.iconChip(RoyalIcon.TROPHY),"باشگاه دوستان","فصل‌ها، رقابت‌ها و افتخارات") {
                Gate.open(this@PlayersScreen,"club") { host.push(ClubLobby(host)) }
            },kit.spaced(8))
            addView(kit.grid(2, listOf(
                kit.chip("افراد", !teams, ButtonKind.CHIP_GOLD) { teams = false; host.refresh() },
                kit.chip(if (ProState.access("teams").allowed) "تیم‌ها" else "تیم‌ها · Pro", teams, ButtonKind.CHIP_GOLD) {
                    Gate.open(this@PlayersScreen, "teams") { teams = true; host.refresh() }
                }
            ), 6), kit.spaced(10))
            addView(kit.text(if (!teams) "افراد را یک بار ثبت کنید و در بازی‌ها انتخاب کنید."
                else "تیم‌های ثبت‌شده در شلم و منفی قابل انتخاب‌اند.", TextStyle.BODY, Royal.muted), kit.spaced())
            if (shown.isEmpty()) {
                addView(emptyState(RoyalIcon.PLAYERS, if (teams) "هنوز تیمی ثبت نشده" else "هنوز کسی ثبت نشده", "از دکمهٔ افزودن استفاده کنید."))
            }
            val rows = ArrayList<Pair<View, String>>()
            val searchSlot = android.widget.FrameLayout(host)
            if (shown.size >= 7) addView(searchSlot, kit.spaced(8))
            shown.forEach { entry ->
                val caption = if (teams) {
                    val related = sessions.filter { s -> s.game.isTeamGame && s.sides.any { TeamIdentity.key(it) == TeamIdentity.key(entry) } }
                    val wins = related.count { s -> s.finished && GameEngine.winners(s).any { TeamIdentity.key(s.sides[it]) == TeamIdentity.key(entry) } }
                    (if (entry.members.isEmpty()) "بدون عضو" else entry.members.joinToString(" و ")) + "  •  ${kit.n(related.size)} بازی  •  ${kit.n(wins)} برد"
                } else {
                    val r = stats[entry.name]
                    if (r == null || r.totalGames == 0) "هنوز بازی پایان‌یافته‌ای ندارد"
                    else "${kit.n(r.totalGames)} بازی  •  ${kit.n(r.totalWins)} برد"
                }
                addView(kit.horizontal().apply {
                    rows += this to entry.name
                    background = PanelDrawable(kit.density, PanelStyle.NORMAL, 16f)
                    setPadding(kit.dp(10), kit.dp(7), kit.dp(10), kit.dp(10))
                    layoutParams = kit.spaced(6)
                    addView(kit.avatar(entry.avatar, 40))
                    addView(kit.hgap(10))
                    addView(kit.vertical().apply {
                        addView(kit.text(entry.name, TextStyle.BODY_BOLD, Royal.goldLight, maxLines = 1))
                        addView(kit.text(caption, TextStyle.CAPTION, Royal.muted, maxLines = 2))
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    val open = { if (teams) host.push(ProfileScreen(host, entry.name, true, TeamIdentity.key(entry))) else host.push(PersonProfileScreen(host, entry.name)) }
                    isClickable = true
                    setOnClickListener { kit.tap(it); open() }
                    addView(kit.iconButton(RoyalIcon.CHART, "کارنامهٔ ${entry.name}", ButtonKind.CHIP, 44) { open() })
                    addView(kit.hgap(6))
                    addView(kit.iconButton(RoyalIcon.EDIT, "ویرایش ${entry.name}", ButtonKind.CHIP, 44) { edit(entry) })
                    addView(kit.hgap(6))
                    addView(kit.iconButton(RoyalIcon.TRASH, "حذف ${entry.name}", ButtonKind.CHIP, 44) {
                        kit.confirm("حذف از فهرست", "«${entry.name}» از فهرست و رنک‌بندی حذف شود؟ نتیجهٔ بازی‌های ثبت‌شده حفظ می‌شود.", "حذف", true) {
                            host.repo.removeFromRoster(entry)
                            host.refresh()
                        }
                    })
                })
            }
            if (shown.size >= 7) kit.searchFilter("جست‌وجوی نام", rows, query) { query = it }?.let { searchSlot.addView(it) }
        }
    }

    private fun edit(entry: RosterEntry?) {
        var avatar = entry?.avatar ?: (host.repo.roster().size * 3) % Emblems.COUNT
        var members = entry?.members ?: emptyList()
        val name = kit.field(if (teams) "نام تیم" else "نام فرد", entry?.name ?: "")
        val avatarView = kit.avatar(avatar, 64)
        avatarView.setOnClickListener {
            avatarPicker(avatar) { picked ->
                avatar = picked
                avatarView.avatar = picked
            }
        }
        val membersLabel = kit.text("", TextStyle.LABEL_BOLD, Royal.turquoiseLight, Gravity.CENTER)
        fun showMembers() { membersLabel.text = if (members.isEmpty()) "بدون عضو" else "اعضا: " + members.joinToString(" و ") }
        showMembers()
        val error = kit.text("", TextStyle.CAPTION, Royal.crimsonLight, Gravity.CENTER)
        lateinit var dialog: android.app.Dialog
        dialog = kit.dialog(if (entry == null) (if (teams) "تیم تازه" else "فرد تازه") else "ویرایش", null, kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
            addView(avatarView)
            addView(kit.text("برای تغییر نشان لمس کنید", TextStyle.CAPTION, Royal.muted, Gravity.CENTER))
            addView(kit.gap(8))
            addView(name, kit.fill())
            if (teams) {
                addView(kit.gap(8))
                addView(membersLabel)
                addView(kit.text("برای شلم و منفی دو نفر انتخاب کنید.",TextStyle.CAPTION,Royal.muted))
                addView(kit.button("انتخاب اعضا از افراد", ButtonKind.SECONDARY, RoyalIcon.PLAYERS, 42) {
                    memberPicker(members, 999) { picked ->
                        members = picked
                        showMembers()
                        if (name.text.isBlank() && picked.isNotEmpty()) name.setText(picked.joinToString(" و "))
                    }
                }, kit.fill())
            }
            addView(error)
        }, listOf(
            DialogAction("ذخیره", ButtonKind.PRIMARY, dismiss = false) {
                val value = name.text.toString().trim()
                val roster = host.repo.roster().toMutableList()
                when {
                    value.isEmpty() -> error.text = "نام را وارد کنید"
                    teams && members.size >= 2 && roster.any {
                        it.isTeam && it.id != entry?.id && TeamIdentity.key(it) == TeamIdentity.key(value, members)
                    } -> error.text = "این ترکیب اعضا قبلاً به‌عنوان تیم ثبت شده است"
                    roster.any { TeamIdentity.person(it.name) == TeamIdentity.person(value) && it.isTeam == teams && it.id != entry?.id } ->
                        error.text = "این نام قبلاً ثبت شده است"
                    else -> {
                        dialog.dismiss()
                        if (entry == null) roster += RosterEntry(System.currentTimeMillis(), value, avatar, teams, members)
                        else {
                            val i = roster.indexOfFirst { it.id == entry.id }
                            if (i >= 0) roster[i] = entry.copy(name = value, avatar = avatar, members = members)
                        }
                        host.repo.saveRoster(roster)
                        if (entry == null) host.repo.restoreRank(TeamIdentity.key(RosterEntry(0L, value, avatar, teams, members)))
                        host.refresh()
                    }
                }
            },
            DialogAction("انصراف")
        ))
        dialog.show()
    }
}

fun Screen.allPeopleStats(): Map<String, PersonRecord> = PersonStats.compute(host.repo.sessions())

fun Screen.peopleRanking(parent: LinearLayout, sessions: List<GameSession>, game: GameType?, withChips: Boolean = true, onFilter: (GameType?) -> Unit) {
    val all = PersonStats.compute(sessions)
    if (withChips) {
    val chips = ArrayList<android.widget.TextView>()
    chips += kit.chip("همهٔ بازی‌ها", game == null) { onFilter(null) }
    GameType.values().forEach { g -> chips += kit.chip(g.title, game == g) { onFilter(g) } }
    chips.forEach { it.setPadding(kit.dp(12), kit.dp(4), kit.dp(12), kit.dp(6)) }
    val selectedChip = if(game==null) 0 else 1 + GameType.values().indexOf(game)
    parent.addView(kit.chipRail(chips, selectedChip), kit.spaced(10))
    }
    val hidden = host.repo.hiddenRanks()
    val list = PersonStats.leaderboard(all, game)
        .filterNot { "person:${TeamIdentity.person(it.name)}" in hidden }
    if (list.isEmpty()) {
        parent.addView(emptyState(RoyalIcon.TROPHY, "هنوز آماری نیست",
            "تیم‌ها را از افراد بسازید تا با پایان هر بازی، رتبهٔ هر نفر ساخته شود."))
        return
    }
    val roster = host.repo.roster()
    fun figures(r: PersonRecord): Triple<String, String, Float> = when {
            game != null -> r.byGame[game]!!.let { l -> Triple(kit.n(l.rating.roundToInt()), "${kit.n(l.wins)} برد • ${kit.n(l.draws)} مساوی • ${kit.n(l.losses)} باخت • ${StatsEngine.tier(l.rating)}", l.winRate) }
            else -> Triple(kit.n(PersonStats.overall(r).roundToInt()), "${kit.n(r.totalGames)} بازی • ${kit.n(r.totalWins)} برد", if (r.totalGames == 0) 0f else r.totalWins.toFloat() / r.totalGames)
        }
    if (list.size >= 3) parent.addView(podium(list.take(3).map { r ->
        PodiumItem(r.name, roster.firstOrNull { it.name == r.name && !it.isTeam }?.avatar ?: 0, figures(r).first, figures(r).second.substringBefore(" • ")) { host.push(PersonProfileScreen(host, r.name)) }
    }))
    list.forEachIndexed { place, r ->
        if (list.size >= 3 && place < 3) return@forEachIndexed
        val avatar = roster.firstOrNull { it.name == r.name && !it.isTeam }?.avatar ?: 0
        val (value, caption, rate) = figures(r)
        parent.addView(kit.horizontal().apply {
            background = PanelDrawable(kit.density, if (place == 0) PanelStyle.RAISED else PanelStyle.NORMAL, 16f)
            setPadding(kit.dp(10), kit.dp(6), kit.dp(10), kit.dp(9))
            layoutParams = kit.spaced(5)
            val medal = when (place) { 0 -> ButtonKind.CHIP_GOLD; 1 -> ButtonKind.CHIP_SELECTED; else -> ButtonKind.CHIP }
            addView(kit.text(kit.n(place + 1), TextStyle.LABEL_BOLD, ButtonDrawable.textColor(medal), Gravity.CENTER).apply {
                background = ButtonDrawable(kit.density, medal, 14f)
                setPadding(0, 0, 0, kit.dp(2))
            }, LinearLayout.LayoutParams(kit.dp(30), kit.dp(30)))
            addView(kit.hgap(8))
            addView(kit.avatar(avatar, 36))
            addView(kit.hgap(8))
            addView(kit.vertical().apply {
                addView(kit.text(r.name, TextStyle.BODY_BOLD, Royal.ivory, maxLines = 1))
                addView(kit.text(caption, TextStyle.CAPTION, Royal.muted, maxLines = 1))
                addView(kit.progress(rate, Royal.turquoise, 4))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(kit.hgap(8))
            addView(kit.text(value, TextStyle.HEADING, Royal.goldLight))
            isClickable = true
            setOnClickListener { kit.tap(it); host.push(PersonProfileScreen(host, r.name)) }
        })
    }
}

class PersonProfileScreen(host: MainActivity, private val name: String) : Screen(host) {
    override val featureKey: String get() = "profiles"
    override fun build(): View {
        val all = allPeopleStats()
        val r = all[name]
        val avatar = host.repo.roster().firstOrNull { it.name == name && !it.isTeam }?.avatar ?: 0
        return scaffold(name, "کارنامهٔ فردی") {
            addView(kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
                background = PanelDrawable(kit.density, PanelStyle.RAISED, 20f)
                setPadding(kit.dp(12), kit.dp(12), kit.dp(12), kit.dp(14))
                layoutParams = kit.spaced(8)
                addView(kit.avatar(avatar, 64))
                addView(kit.text(name, TextStyle.TITLE, Royal.goldLight, Gravity.CENTER))
                if (r != null && r.cardGames > 0) addView(kit.text("رتبهٔ کلی ${kit.n(PersonStats.overall(r).roundToInt())} • ${StatsEngine.tier(PersonStats.overall(r))}", TextStyle.LABEL_BOLD, Royal.turquoiseLight, Gravity.CENTER))
            })
            if (r == null || r.totalGames == 0) {
                addView(emptyState(RoyalIcon.CHART, "هنوز بازی پایان‌یافته‌ای نیست", "در شلم و منفی تیم را از افراد بسازید؛ در هزارتایی، دو لو گشنیز نام همین فرد را انتخاب کنید."))
                return@scaffold
            }
            addView(tiles(listOf(
                "بازی" to kit.n(r.totalGames),
                "برد" to kit.n(r.totalWins),
                "درصد برد" to kit.n(if (r.totalGames == 0) 0 else (r.totalWins * 100 / r.totalGames)) + "٪"
            )))
            r.byGame.filter { it.value.games > 0 }.forEach { (game, l) ->
                addView(kit.section(game.title, RoyalIcon.CARDS))
                addView(tiles(listOf(
                    "رتبه" to kit.n(l.rating.roundToInt()),
                    "بازی" to kit.n(l.games),
                    "برد" to kit.n(l.wins),
                    "مساوی" to kit.n(l.draws),
                    "باخت" to kit.n(l.losses),
                    "بهترین امتیاز" to kit.signed(l.bestScore)
                )))
                if (l.games > 0 && (l.pointsFor != 0 || l.pointsAgainst != 0)) addView(kit.text("امتیاز گرفته ${kit.signed(l.pointsFor)} • امتیاز داده ${kit.signed(l.pointsAgainst)}", TextStyle.CAPTION, Royal.muted), kit.spaced(4))
            }
            if (r.partners.isNotEmpty()) {
                addView(kit.section("هم‌تیمی‌ها", RoyalIcon.PLAYERS))
                r.partners.entries.sortedByDescending { it.value.first }.forEach { (partner, gw) ->
                    addView(line(partner, "${kit.n(gw.first)} بازی • ${kit.n(gw.second)} برد • ${kit.n(if (gw.first == 0) 0 else gw.second * 100 / gw.first)}٪") { host.push(PersonProfileScreen(host, partner)) })
                }
            }
            if (r.teams.isNotEmpty()) {
                addView(kit.section("تیم‌ها", RoyalIcon.FLAG))
                r.teams.entries.sortedByDescending { it.value }.forEach { (team, n) -> addView(line(team, "${kit.n(n)} بازی") { host.push(ProfileScreen(host, team, true)) }) }
            }
        }
    }

    private fun tiles(items: List<Pair<String, String>>): View = kit.grid(3, items.map { (label, value) ->
        kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
            background = PanelDrawable(kit.density, PanelStyle.FLAT, 14f)
            setPadding(kit.dp(4), kit.dp(8), kit.dp(4), kit.dp(10))
            addView(kit.text(value, TextStyle.HEADING, Royal.goldLight, Gravity.CENTER, 1))
            addView(kit.text(label, TextStyle.CAPTION, Royal.muted, Gravity.CENTER, 1))
        }
    }, 6).apply { layoutParams = kit.spaced(8) }

    private fun line(title: String, value: String, onClick: (() -> Unit)?): View = kit.horizontal().apply {
        background = PanelDrawable(kit.density, PanelStyle.FLAT, 14f)
        setPadding(kit.dp(10), kit.dp(7), kit.dp(10), kit.dp(9))
        layoutParams = kit.spaced(5)
        addView(kit.weight(kit.text(title, TextStyle.BODY_BOLD, Royal.ivory, maxLines = 1)))
        addView(kit.text(value, TextStyle.LABEL, Royal.muted, maxLines = 1))
        if (onClick != null) {
            isClickable = true
            setOnClickListener { kit.tap(it); onClick() }
        }
    }
}
