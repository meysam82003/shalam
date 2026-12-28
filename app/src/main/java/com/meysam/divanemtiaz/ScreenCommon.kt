package com.meysam.divanemtiaz

import android.app.Dialog
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar

/** Saving, recalculation and end-of-game handling shared by every live board. */
object SessionOps {
    fun commit(host: MainActivity, session: GameSession) {
        GameEngine.recompute(session)
        session.updatedAt = System.currentTimeMillis()
        host.repo.save(session)
    }

    /** Commits and, when the rules say the game is over, marks it finished. Returns true if it ended. */
    fun commitAndCheck(host: MainActivity, session: GameSession): Boolean {
        GameEngine.recompute(session)
        val complete = GameEngine.isComplete(session)
        if (complete) {
            session.finished = true
            session.endedAt = System.currentTimeMillis()
        }
        session.updatedAt = System.currentTimeMillis()
        host.repo.save(session)
        return complete
    }

    fun rosterAdd(host: MainActivity, sides: List<Side>, isTeam: Boolean) {
        val roster = host.repo.roster().toMutableList()
        var changed = false
        sides.forEach { side ->
            val key = TeamIdentity.key(RosterEntry(0L, side.name, side.avatar, isTeam, side.members))
            val existing = roster.indexOfFirst { TeamIdentity.key(it) == key }
            if (existing < 0) {
                roster += RosterEntry(System.currentTimeMillis() + roster.size, side.name, side.avatar, isTeam, side.members)
                changed = true
            } else if (roster[existing].avatar != side.avatar || (side.members.isNotEmpty() && roster[existing].members.isEmpty())) {
                roster[existing] = roster[existing].copy(avatar = side.avatar, members = roster[existing].members.ifEmpty { side.members })
                changed = true
            }
            // Every person of a team is kept in the people list too.
            side.members.forEach { m ->
                if (roster.none { !it.isTeam && TeamIdentity.person(it.name) == TeamIdentity.person(m) }) {
                    roster += RosterEntry(System.currentTimeMillis() + roster.size, m, (roster.size * 7 + 3) % Emblems.COUNT, false)
                    changed = true
                }
            }
        }
        if (changed) host.repo.saveRoster(roster)
    }
}

object JalaliDate {
    /** Gregorian → Solar Hijri, the standard arithmetic conversion. */
    fun toJalali(gy: Int, gm: Int, gd: Int): IntArray {
        val gdm = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val gy2 = if (gm > 2) gy + 1 else gy
        var days = 355666 + 365 * gy + (gy2 + 3) / 4 - (gy2 + 99) / 100 + (gy2 + 399) / 400 + gd + gdm[gm - 1]
        var jy = -1595 + 33 * (days / 12053)
        days %= 12053
        jy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            jy += (days - 1) / 365
            days = (days - 1) % 365
        }
        val jm = if (days < 186) 1 + days / 31 else 7 + (days - 186) / 30
        val jd = 1 + if (days < 186) days % 31 else (days - 186) % 30
        return intArrayOf(jy, jm, jd)
    }

    fun format(timestamp: Long, digits: Boolean): String {
        val c = Calendar.getInstance().apply { timeInMillis = timestamp }
        val j = toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        val text = String.format(java.util.Locale.US, "%04d/%02d/%02d  %02d:%02d", j[0], j[1], j[2], c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
        return PersianText.digits(text, digits)
    }
}

fun Screen.avatarPicker(current: Int, onPick: (Int) -> Unit): Dialog {
    lateinit var dialog: Dialog
    val entries = AvatarRegistry.all(host)
    val chosen = AvatarRegistry.get(host, current)?.number
    val cells = kit.vertical()
    val screenWidth = host.resources.displayMetrics.widthPixels
    val available = minOf(screenWidth - kit.dp(32), kit.dp(440)) - kit.dp(32)
    val columns = if (available >= kit.avatarPixels(84 * 4) + kit.dp(6 * 3)) 4 else 3
    val size = minOf(kit.avatarPixels(84), ((available - kit.dp(6 * (columns - 1))) / columns).coerceAtLeast(1))
    val grid = kit.grid(columns, emptyList(), 6)
    val empty = kit.text("شخصیتی پیدا نشد", TextStyle.LABEL, Royal.muted, Gravity.CENTER)
    cells.addView(grid)
    cells.addView(empty)
    val tiles = mutableMapOf<Int, Pair<View, EmblemAvatarView>>()
    var visibleTiles = emptyList<Pair<View, EmblemAvatarView>>()
    var lastScroll = -1
    var lastHeight = -1
    fun normalized(text: String) = text.replace('ي', 'ی').replace('ى', 'ی').replace('ك', 'ک').trim().replace("‌", "").replace(" ", "")
    val names = entries.associateWith { normalized(it.name) }
    var query = ""
    var gender = ""
    val filters = linkedMapOf("" to "همه", "male" to "مردان", "female" to "زنان")
    val chips = mutableMapOf<String, TextView>()

    fun rebuild() {
        val search = normalized(query)
        val matching = entries.filter { entry ->
            (gender.isEmpty() || entry.gender == gender) && names.getValue(entry).contains(search)
        }
        grid.removeAllViews()
        empty.visibility = if (matching.isEmpty()) View.VISIBLE else View.GONE
        visibleTiles = matching.map { entry ->
            tiles.getOrPut(entry.number) {
                val selected = entry.number == chosen
                val emblem = EmblemAvatarView(host, entry.number).apply {
                    selectedRing = selected
                    loadImage = AvatarImages.web
                }
                val frame = FrameLayout(host)
                frame.addView(emblem, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
                if (selected) frame.addView(kit.icon(RoyalIcon.CHECK, Royal.turquoise, 18),
                    FrameLayout.LayoutParams(kit.dp(18), kit.dp(18), Gravity.TOP or Gravity.END))
                val tile = kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
                    addView(frame, LinearLayout.LayoutParams(size, size))
                    addView(kit.avatarNamePlate(entry.name), LinearLayout.LayoutParams(size, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = -kit.avatarPixels(10)
                    })
                    contentDescription = entry.name
                    setOnClickListener { view ->
                        emblem.selectedRing = true
                        kit.tap(view)
                        view.postDelayed({ if (dialog.isShowing) { dialog.dismiss(); onPick(entry.number) } }, 140L)
                    }
                }
                tile to emblem
            }.also { (tile, emblem) ->
                emblem.loadImage = AvatarImages.web
                grid.addView(tile)
            }
        }
        lastScroll = -1
        (cells.parent as? android.widget.ScrollView)?.scrollTo(0, 0)
    }
    val refreshSearch = Runnable { rebuild() }

    val controls = kit.vertical().apply {
        addView(kit.button("انتخاب عکس از گالری", ButtonKind.PRIMARY, RoyalIcon.PLUS, 46) {
            Gate.open(this@avatarPicker, "photos", PhotoStore.count()) { host.pickFile(arrayOf("image/*")) { uri ->
                if (uri == null) return@pickFile
                Thread {
                    val id = PhotoStore.save(host, uri)
                    host.runOnUiThread {
                        if (id == null) kit.toast("این عکس باز نشد") else { dialog.dismiss(); onPick(id) }
                    }
                }.start()
            } }
        }, kit.spaced(8))
        addView(kit.searchBox("جست‌وجوی نام شخصیت") {
            query = it
            cells.removeCallbacks(refreshSearch)
            cells.postDelayed(refreshSearch, 80)
        }, kit.spaced(8))
        addView(kit.grid(3, filters.map { (key, label) ->
            kit.chip(label, key == gender) {
                if (gender == key) return@chip
                gender = key
                cells.removeCallbacks(refreshSearch)
                chips.forEach { (id, chip) -> kit.setChip(chip, id == gender) }
                rebuild()
            }.also { chips[key] = it }
        }, 6))
    }
    if (entries.none { it.gender.isNotEmpty() }) controls.getChildAt(controls.childCount - 1).visibility = View.GONE
    rebuild()
    dialog = kit.dialog("انتخاب آواتار", body = cells, actions = listOf(DialogAction("بستن")), fixedControls = controls)
    dialog.show()
    val stopTracking = if (!AvatarImages.web) {
        val scroll = cells.parent as android.widget.ScrollView
        val observer = cells.viewTreeObserver
        // Check the viewport once per scroll or layout change. Keep one row decoded ahead.
        val track = android.view.ViewTreeObserver.OnPreDrawListener {
            val top = scroll.scrollY
            if (top != lastScroll || scroll.height != lastHeight || grid.isLayoutRequested) {
                lastScroll = top
                lastHeight = scroll.height
                val bottom = top + scroll.height
                visibleTiles.forEach { (tile, emblem) ->
                    emblem.loadImage = tile.bottom + grid.top >= top - size && tile.top + grid.top <= bottom + size
                }
            }
            true
        }
        observer.addOnPreDrawListener(track)
        ({ if (observer.isAlive) observer.removeOnPreDrawListener(track) })
    } else null
    dialog.setOnDismissListener {
        cells.removeCallbacks(refreshSearch)
        stopTracking?.invoke()
    }
    return dialog
}

/**
 * Chooses the people of a team (up to [max]) from the saved people, or adds a new person.
 * Teams built from people let every person have his own record in every game.
 */
fun Screen.memberPicker(current: List<String>, max: Int = 2, title: String = "اعضای تیم", unavailable: Set<String> = emptySet(), onDone: (List<String>) -> Unit) {
    val chosen = current.distinctBy(TeamIdentity::person).toMutableList()
    val blocked = unavailable.map(TeamIdentity::person).toSet()
    val grid = kit.grid(3, emptyList(), 6)
    val selection = kit.vertical()
    var query = ""
    var showSelected = false

    fun fill() {
        selection.removeAllViews()
        selection.addView(kit.text(if (max < 99) "${kit.n(chosen.size)} از ${kit.n(max)} نفر انتخاب شده" else "${kit.n(chosen.size)} نفر انتخاب شده",
            TextStyle.LABEL_BOLD, Royal.turquoiseLight))
        if (chosen.isNotEmpty()) {
            selection.addView(kit.flow(chosen.map { name ->
                kit.chip("$name ×", true) { chosen.remove(name); fill() }
            }, 5))
        }
        grid.removeAllViews()
        val chosenKeys = chosen.map(TeamIdentity::person).toSet()
        val entries = host.repo.roster().filter {
            val key = TeamIdentity.person(it.name)
            !it.isTeam && SearchText.matches(query, it.name) && (showSelected || key !in chosenKeys && key !in blocked)
        }
        entries.forEach { entry ->
            val key = TeamIdentity.person(entry.name)
            val selected = key in chosenKeys
            grid.addView(kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
                background = PanelDrawable(kit.density, if (selected) PanelStyle.SELECTED else PanelStyle.FLAT, 14f)
                setPadding(kit.dp(4), kit.dp(6), kit.dp(4), kit.dp(8))
                addView(kit.avatar(entry.avatar, 42))
                addView(kit.text(entry.name, TextStyle.LABEL_BOLD, Royal.ivory, Gravity.CENTER, 1))
                if (key in blocked && !selected) addView(kit.text("تیم دیگر", TextStyle.CAPTION, Royal.muted))
                isClickable = true
                contentDescription = entry.name
                setOnClickListener {
                    kit.tap(it)
                    when {
                        selected -> chosen.removeAll { TeamIdentity.person(it) == key }
                        max == 1 -> { chosen.clear(); chosen.add(entry.name) }
                        chosen.size < max -> chosen.add(entry.name)
                        else -> kit.toast("برای انتخاب نفر دیگر، ابتدا یکی از انتخاب‌ها را بردارید")
                    }
                    fill()
                }
            })
        }
    }
    fill()
    val body = kit.vertical().apply {
        addView(selection, kit.spaced(8))
        addView(kit.searchBox("جست‌وجوی نام") { text -> query = text; fill() }, kit.spaced(6))
        addView(kit.switchRow("نمایش افراد انتخاب‌شده", "افراد انتخاب‌شده در این تیم یا تیم‌های دیگر هم نمایش داده شوند", showSelected) { showSelected = it; fill() }, kit.spaced(6))
        addView(grid)
        addView(kit.button("فرد جدید", ButtonKind.GHOST, RoyalIcon.PLUS, 40) {
            kit.textPrompt("نام فرد", "") { name ->
                val roster = host.repo.roster().toMutableList()
                val key = TeamIdentity.person(name)
                val existing = roster.firstOrNull { !it.isTeam && TeamIdentity.person(it.name) == key }
                if (existing == null && key.isNotBlank()) {
                    roster += RosterEntry(System.currentTimeMillis(), name, (roster.size * 7 + 3) % Emblems.COUNT, false)
                    host.repo.saveRoster(roster)
                }
                val display = existing?.name ?: name
                if (key.isNotBlank() && chosen.none { TeamIdentity.person(it) == key }) {
                    if (max == 1) chosen.clear()
                    if (chosen.size < max) chosen += display
                    else kit.toast("فرد به فهرست اضافه شد. برای انتخاب او یک جای خالی لازم است.")
                }
                fill()
            }
        }, kit.spaced(8))
    }
    kit.dialog(title, null, body, listOf(
        DialogAction("تأیید", ButtonKind.PRIMARY) { onDone(chosen.toList()) },
        DialogAction("لغو")
    )).show()
}

fun Screen.rosterPicker(isTeam: Boolean, unavailable: Set<String> = emptySet(), cardTeamsOnly: Boolean = false, onPick: (RosterEntry) -> Unit) {
    if (isTeam && !ProState.access("teams").allowed) {
        Gate.open(this, "teams") {}
        return
    }
    val occupied = unavailable.map(TeamIdentity::person).toSet()
    val entries = host.repo.roster().filter { entry ->
        entry.isTeam == isTeam && (!cardTeamsOnly || TeamIdentity.validCardTeam(Side(entry.name, entry.avatar, entry.members, entry.id)))
    }
    if (entries.isEmpty()) {
        kit.toast(if (isTeam) "هنوز تیمی در فهرست نیست" else "هنوز بازیکنی در فهرست نیست")
        return
    }
    lateinit var dialog: Dialog
    val list = kit.vertical().apply {
        entries.forEach { entry ->
            addView(kit.horizontal().apply {
                background = PanelDrawable(kit.density, PanelStyle.FLAT, 14f)
                setPadding(kit.dp(10), kit.dp(8), kit.dp(10), kit.dp(10))
                layoutParams = kit.spaced(6)
                addView(kit.avatar(entry.avatar, 40))
                addView(kit.hgap(10))
                addView(kit.weight(kit.vertical().apply {
                    addView(kit.text(entry.name, TextStyle.BODY_BOLD))
                    if (isTeam && entry.members.isNotEmpty()) {
                        addView(kit.text(entry.members.joinToString(" و "), TextStyle.CAPTION, Royal.muted))
                    }
                }))
                isClickable = true
                setOnClickListener {
                    kit.tap(it)
                    dialog.dismiss()
                    onPick(entry)
                }
            })
        }
    }
    var showSelected = false
    var query = ""
    fun filter() {
        entries.forEachIndexed { i, entry ->
            val selected = (entry.members + entry.name).any { TeamIdentity.person(it) in occupied }
            list.getChildAt(i).visibility = if (SearchText.matches(query, entry.name, entry.members.joinToString(" ")) && (showSelected || !selected)) View.VISIBLE else View.GONE
        }
    }
    val body = kit.vertical().apply {
        if (unavailable.isNotEmpty()) addView(kit.switchRow("نمایش افراد انتخاب‌شده", "تیم‌ها و افراد استفاده‌شده هم نمایش داده شوند", false) { showSelected = it; filter() }, kit.spaced(8))
        if (isTeam || entries.size >= 7) addView(kit.searchBox("جست‌وجوی نام") { query = it; filter() }, kit.spaced(8))
        addView(list)
    }
    filter()
    dialog = kit.dialog(if (isTeam) "انتخاب از تیم‌ها" else "انتخاب از بازیکنان", null, body, listOf(DialogAction("بستن")))
    dialog.show()
}

/** Large score medallion card used at the top of every board. */
fun Screen.sideScoreCard(
    side: Side,
    total: String,
    caption: String?,
    leader: Boolean,
    progress: Float?,
    accent: Int = Royal.gold,
    onAvatar: (() -> Unit)? = null
): View = kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
    background = PanelDrawable(kit.density, if (leader) PanelStyle.RAISED else PanelStyle.NORMAL, 18f)
    setPadding(kit.dp(8), kit.dp(8), kit.dp(8), kit.dp(11))
    addView(FrameLayout(host).apply {
        addView(kit.avatar(side, 50).apply {
            layoutParams = FrameLayout.LayoutParams(kit.dp(50), kit.dp(50), Gravity.CENTER)
            if (onAvatar != null) setOnClickListener { kit.tap(it); onAvatar() }
        })
        if (leader) {
            addView(IconView(host, RoyalIcon.CROWN, Royal.goldLight), FrameLayout.LayoutParams(kit.dp(18), kit.dp(18), Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        }
    }, LinearLayout.LayoutParams(kit.dp(60), kit.dp(60)))
    addView(kit.text(side.name, TextStyle.BODY_BOLD, Royal.ivory, Gravity.CENTER, 1))
    addView(kit.text(total, TextStyle.NUMBER_XL, accent, Gravity.CENTER, 1))
    if (caption != null) {
        val alignment = if (progress == null) Gravity.CENTER else Gravity.LEFT or Gravity.CENTER_VERTICAL
        addView(kit.text(caption, TextStyle.CAPTION, Royal.muted, alignment, 2), kit.fill().apply {
            if (progress != null) setMargins(kit.dp(7), 0, kit.dp(7), 0)
        })
    }
    if (progress != null) {
        addView(View(host).apply {
            background = ScoreTrackDrawable(kit.density, progress, if (leader) Royal.turquoise else Royal.gold)
            contentDescription = "پیشرفت تا امتیاز پایان، ${kit.n((progress.coerceIn(0f, 1f) * 100).toInt())} درصد"
        }, LinearLayout.LayoutParams(-1, kit.dp(22)).apply {
            setMargins(kit.dp(7), kit.dp(5), kit.dp(7), kit.dp(3))
        })
    }
}

/** One recorded hand in a board list; tapping opens edit/delete actions. */
fun Screen.roundRow(
    index: Int,
    scores: List<String>,
    scoreColors: List<Int>,
    detail: String,
    handLabel: String = "",
    onClick: (() -> Unit)?
): View = kit.horizontal().apply {
    background = PanelDrawable(kit.density, PanelStyle.FLAT, 14f)
    setPadding(kit.dp(9), kit.dp(7), kit.dp(9), kit.dp(10))
    layoutParams = kit.spaced(5)
    addView(kit.text(kit.n(index + 1), TextStyle.LABEL_BOLD, Royal.night, Gravity.CENTER, 1).apply {
        background = ButtonDrawable(kit.density, ButtonKind.CHIP_GOLD, 10f)
        setPadding(0, 0, 0, kit.dp(2))
    }, LinearLayout.LayoutParams(kit.dp(28), kit.dp(28)))
    addView(kit.hgap(8))
    addView(kit.vertical().apply {
        if (handLabel.isNotBlank()) addView(kit.text(handLabel, TextStyle.BODY_BOLD, Royal.goldLight))
        addView(kit.horizontal().apply {
            scores.forEachIndexed { i, s ->
                if (i > 0) addView(kit.text("|", TextStyle.LABEL, Royal.dim, Gravity.CENTER).apply { setPadding(kit.dp(6), 0, kit.dp(6), 0) })
                addView(kit.text(s, TextStyle.BODY_BOLD, scoreColors.getOrElse(i) { Royal.ivory }, Gravity.CENTER, 1))
            }
        })
        if (detail.isNotBlank()) addView(kit.text(detail, TextStyle.CAPTION, Royal.muted, maxLines = 2))
    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    if (onClick != null) {
        addView(kit.icon(RoyalIcon.MENU, Royal.dim, 18))
        isClickable = true
        setOnClickListener { kit.tap(it); onClick() }
    }
}

fun Screen.scoreColor(value: Int): Int = when {
    value > 0 -> Royal.turquoiseLight
    value < 0 -> Royal.crimsonLight
    else -> Royal.muted
}

fun Screen.emptyState(icon: RoyalIcon, title: String, message: String): View = kit.panel(PanelStyle.FLAT, 18).apply {
    gravity = Gravity.CENTER_HORIZONTAL
    addView(kit.icon(icon, Royal.gold, 34))
    addView(kit.gap(6))
    addView(kit.text(title, TextStyle.BODY_BOLD, Royal.goldLight, Gravity.CENTER))
    addView(kit.text(message, TextStyle.LABEL, Royal.muted, Gravity.CENTER))
}

/** Action sheet for one hand: edit, delete, cancel. */
fun Screen.roundActions(title: String, onEdit: (() -> Unit)?, share: (() -> Unit)? = null, onDelete: () -> Unit) {
    val actions = mutableListOf<DialogAction>()
    if (onEdit != null) actions += DialogAction("ویرایش", ButtonKind.PRIMARY, onClick = onEdit)
    if (share != null) actions += DialogAction("اشتراک تصویر این دست", ButtonKind.SECONDARY, onClick = share)
    actions += DialogAction("حذف", ButtonKind.DANGER) {
        kit.confirm("حذف دست", "این دست حذف و جمع امتیازها دوباره محاسبه شود؟", "حذف", true, onDelete)
    }
    actions += DialogAction("انصراف")
    kit.dialog(title, null, null, actions).show()
}

fun Screen.sessionSubtitle(session: GameSession): String {
    val parts = mutableListOf<String>()
    when (session.game) {
        GameType.SHALAM -> {
            parts += if (session.rules.shalam.joker) "با جوکر" else "بدون جوکر"
            parts += "تا ${kit.n(session.rules.shalam.endPoint)}"
        }
        GameType.MENFI -> parts += "${menfiHandsText(session.rules.menfi)} دست"
        GameType.HEZARTAII -> {
            parts += "${kit.n(session.sides.size)} بازیکن"
            parts += "تا ${kit.n(session.rules.hezar.target)}"
            if (session.rules.hezar.rounds > 0) parts += "${kit.n(session.rules.hezar.rounds)} دور"
        }
        GameType.DOLO -> {
            val st = DoloEngine.state(session)
            parts += "${kit.n(st.active.size)} از ${kit.n(session.sides.size)} بازیکن"
        }
    }
    if (session.label.isNotBlank()) parts += session.label
    return parts.joinToString("  •  ")
}

/** Rename sides and change their emblems for a running game. */
fun Screen.editSidesDialog(session: GameSession, onSaved: () -> Unit) {
    val fields = session.sides.map { kit.field("نام", it.name) }
    val avatars = session.sides.map { host.repo.currentAvatar(it, session.game.isTeamGame) }.toMutableList()
    val avatarViews = mutableListOf<EmblemAvatarView>()
    val body = kit.vertical().apply {
        session.sides.forEachIndexed { i, _ ->
            addView(kit.horizontal().apply {
                layoutParams = kit.spaced(8)
                val av = kit.avatar(avatars[i], 48)
                avatarViews += av
                av.setOnClickListener {
                    avatarPicker(avatars[i]) { picked ->
                        avatars[i] = picked
                        avatarViews[i].avatar = picked
                    }
                }
                addView(av)
                addView(kit.hgap(8))
                addView(kit.weight(fields[i]))
            })
        }
    }
    kit.dialog("ویرایش نام و نشان", null, body, listOf(
        DialogAction("ذخیره", ButtonKind.PRIMARY) {
            session.sides.indices.forEach { i ->
                val name = fields[i].text.toString().trim().ifBlank { session.sides[i].name }
                val side = session.sides[i]
                val changed = host.repo.currentAvatar(side,session.game.isTeamGame) != avatars[i]
                session.sides[i] = side.copy(name = name, localAvatar = if(changed) avatars[i] else side.localAvatar)
            }
            SessionOps.commit(host, session)
            onSaved()
        },
        DialogAction("انصراف")
    )).show()
}

/** Manual penalty («تقلب») for one side, as in the reference app. */
fun Screen.penaltyDialog(session: GameSession, onSaved: () -> Unit) {
    var side = 0
    var positive = false
    val amount = kit.field("مقدار امتیاز", "", numeric = true)
    val note = kit.field("توضیح (اختیاری)")
    val sideChips = kit.vertical()
    val signChips = kit.vertical()
    fun redraw() {
        sideChips.removeAllViews()
        sideChips.addView(kit.flow(session.sides.mapIndexed { i, s -> kit.chip(s.name, i == side) { side = i; redraw() }.apply { setPadding(kit.dp(12), kit.dp(6), kit.dp(12), kit.dp(8)) } }))
        signChips.removeAllViews()
        signChips.addView(kit.flow(listOf(
            kit.chip("منفی (جریمه)", !positive, ButtonKind.CHIP_SELECTED) { positive = false; redraw() }.apply { setPadding(kit.dp(12), kit.dp(6), kit.dp(12), kit.dp(8)) },
            kit.chip("مثبت", positive, ButtonKind.CHIP_SELECTED) { positive = true; redraw() }.apply { setPadding(kit.dp(12), kit.dp(6), kit.dp(12), kit.dp(8)) }
        )))
    }
    redraw()
    val error = kit.text("", TextStyle.CAPTION, Royal.crimsonLight, Gravity.CENTER)
    lateinit var dialog: Dialog
    dialog = kit.dialog("ثبت تقلب / جریمه", null, kit.vertical().apply {
        addView(kit.text(if (session.game.isTeamGame) "برای تیم" else "برای بازیکن", TextStyle.LABEL_BOLD, Royal.goldLight))
        addView(sideChips)
        addView(kit.gap(8))
        addView(kit.text("نوع امتیاز", TextStyle.LABEL_BOLD, Royal.goldLight))
        addView(signChips)
        addView(kit.gap(8))
        addView(amount, kit.spaced(8))
        addView(note, kit.fill())
        addView(error)
    }, listOf(
        DialogAction("ثبت", ButtonKind.PRIMARY, dismiss = false) {
            val value = PersianText.parseInt(amount.text.toString())
            if (value == null || value <= 0) {
                error.text = "مقدار مثبت وارد کنید"
            } else {
                dialog.dismiss()
                val raw = MutableList(session.sides.size) { 0 }
                raw[side] = if (positive) value else -value
                val text = note.text.toString().trim().ifBlank { if (positive) "امتیاز مثبت دستی" else "جریمهٔ تقلب" }
                session.rounds += Round(RoundKind.PENALTY, raw, note = text, raw = raw)
                onSaved()
            }
        },
        DialogAction("انصراف")
    ))
    dialog.show()
}

/** Sets new totals directly; stored as a correction row so history stays traceable. */
fun Screen.adjustTotalsDialog(session: GameSession, onSaved: () -> Unit) {
    val totals = GameEngine.totals(session)
    val fields = session.sides.mapIndexed { i, s -> kit.field(s.name, totals[i].toString(), numeric = true, signed = true) }
    val error = kit.text("", TextStyle.CAPTION, Royal.crimsonLight, Gravity.CENTER)
    lateinit var dialog: Dialog
    dialog = kit.dialog("ویرایش جمع امتیازها", "جمع جدید هر طرف را وارد کنید؛ اختلاف به‌صورت یک ردیف اصلاحی ثبت می‌شود.", kit.vertical().apply {
        session.sides.forEachIndexed { i, s ->
            addView(kit.text(s.name, TextStyle.LABEL_BOLD, Royal.goldLight))
            addView(fields[i], kit.spaced(8))
        }
        addView(error)
    }, listOf(
        DialogAction("ذخیره", ButtonKind.PRIMARY, dismiss = false) {
            val values = fields.map { PersianText.parseInt(it.text.toString()) }
            if (values.any { it == null }) {
                error.text = "همهٔ جمع‌ها را وارد کنید"
            } else {
                dialog.dismiss()
                val raw = values.mapIndexed { i, v -> v!! - totals[i] }
                if (raw.any { it != 0 }) {
                    session.rounds += Round(RoundKind.ADJUST, raw, note = "ویرایش جمع امتیازها", raw = raw)
                    onSaved()
                }
            }
        },
        DialogAction("انصراف")
    ))
    dialog.show()
}

fun Screen.timerText(session: GameSession, extraMs: Long = 0L): String =
    PersianText.duration(session.elapsedMs + extraMs, settings.general.persianDigits)

/**
 * Referee's manual entry: every side gets a value and an explicit + / − sign.
 * Used beside the outcome buttons of every game.
 */
fun Screen.manualScoresDialog(
    title: String,
    names: List<String>,
    initial: List<Int>,
    note: String? = null,
    onSave: (List<Int>) -> Unit
) {
    val signs = initial.map { it >= 0 }.toMutableList()
    val fields = initial.mapIndexed { i, v -> kit.field(names[i], if (v == 0) "" else kotlin.math.abs(v).toString(), numeric = true) }
    val design=ledgerGame?.let { host.skin(it) }
    val echoes=if(design!=null && design!=ScoreDesign.CLASSIC)names.indices.map { MotionNumber(this,design) } else emptyList()
    fun read(i:Int,play:Boolean){
        val number=PersianText.parseInt(fields[i].text.toString())?.let{ if(signs[i])kotlin.math.abs(it) else -kotlin.math.abs(it) }
        echoes.getOrNull(i)?.display(number,play,180)
    }
    val signViews = mutableListOf<LinearLayout>()
    fun drawSign(i: Int) {
        val box = signViews[i]
        box.removeAllViews()
        box.addView(kit.chip("+", signs[i], ButtonKind.CHIP_SELECTED) { signs[i] = true; drawSign(i);read(i,true) }, LinearLayout.LayoutParams(kit.dp(40), kit.dp(40)))
        box.addView(kit.hgap(4))
        box.addView(kit.chip("−", !signs[i], ButtonKind.DANGER) { signs[i] = false; drawSign(i);read(i,true) }, LinearLayout.LayoutParams(kit.dp(40), kit.dp(40)))
    }
    val body = kit.vertical().apply {
        if (note != null) addView(kit.text(note, TextStyle.CAPTION, Royal.muted, Gravity.CENTER), kit.spaced(6))
        names.forEachIndexed { i, name ->
            addView(kit.horizontal().apply {
                layoutParams = kit.spaced(6)
                addView(kit.weight(kit.text(name, TextStyle.LABEL_BOLD, Royal.goldLight, maxLines = 1)))
                val sign = kit.horizontal()
                signViews += sign
                addView(sign)
                addView(kit.hgap(6))
                addView(fields[i], LinearLayout.LayoutParams(kit.dp(92), ViewGroup.LayoutParams.WRAP_CONTENT))
            })
            drawSign(i)
            echoes.getOrNull(i)?.let { echo ->
                addView(echo,-1,kit.dp(30))
                read(i,false)
                fields[i].addTextChangedListener(object:android.text.TextWatcher {
                    override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int)=Unit
                    override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int)=Unit
                    override fun afterTextChanged(s:android.text.Editable?){read(i,true)}
                })
            }
        }
    }
    kit.dialog(title, null, body, listOf(
        DialogAction("ثبت", ButtonKind.PRIMARY) {
            val values = fields.mapIndexed { i, f ->
                val v = kotlin.math.abs(PersianText.parseInt(f.text.toString()) ?: 0)
                if (signs[i]) v else -v
            }
            onSave(values)
        },
        DialogAction("انصراف")
    )).show()
}

/** Adds a player to a running individual game; earlier rounds count as zero for them. */
fun Screen.addPlayerDialog(session: GameSession, onSaved: () -> Unit) {
    kit.textPrompt("افزودن بازیکن", "بازیکن ${kit.n(session.sides.size + 1)}") { name ->
        session.sides += Side(name, (session.sides.size * 5) % Emblems.COUNT)
        SessionOps.rosterAdd(host, listOf(session.sides.last()), false)
        onSaved()
    }
}
