package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

class MenfiBoardScreen(host: MainActivity, session: GameSession) : BoardScreen(host, session) {
    private val rules get() = session.rules.menfi
    private var announcedHand=-1
    private var revealed = false
    private var revealPending = false

    private val hiddenNow: Boolean get() = rules.hidden && !revealed

    private fun finishGame() {
        session.finished = true
        session.endedAt = System.currentTimeMillis()
        SessionOps.commit(host, session)
        host.replace(ResultScreen(host, session))
    }

    override fun build(): View {
        val wipe=revealPending && motionAllowed() && session.rounds.isNotEmpty()
        revealPending=false
        val totals = GameEngine.totals(session)
        val played = GameEngine.playedHands(session)
        val leader = if (hiddenNow) null else GameEngine.winners(session).singleOrNull()
        val actions = mutableListOf<View>()
        if (rules.hidden) {
            actions += kit.iconButton(if (revealed) RoyalIcon.EYE_OFF else RoyalIcon.EYE, if (revealed) "پنهان کردن جمع" else "نمایش جمع", ButtonKind.SECONDARY, 46) {
                if (revealed) {
                    revealed = false
                    host.refresh()
                } else kit.confirm("نمایش جمع امتیازها", "جمع امتیازها و امتیاز هر دست برای همه نمایش داده شود؟", "نمایش") {
                    revealed = true
                    revealPending = true
                    host.refresh()
                }
            }
        }
        actions += menuButton(listOf("ترتیب دست‌دهنده" to {
            chooseMenfiDeal(session.sides, session.menfiDeal) { deal ->
                session.menfiDeal = deal
                SessionOps.commit(host, session)
                host.refresh()
            }
            Unit
        }) + commonMenu())
        return scaffold(
            title = "داوری منفی",
            subtitle = sessionSubtitle(session),
            actions = actions,
            bottom = kit.horizontal().apply {
                val tied = MenfiEngine.tiedAtEnd(played, totals, rules)
                val complete = MenfiEngine.isComplete(played, totals, rules)
                when {
                    // All hands are played and there is a winner: the game is over, no hand ${'$'}{played + 1}.
                    complete -> addView(kit.weight(kit.button("پایان بازی و نتیجه", ButtonKind.SUCCESS, RoyalIcon.TROPHY) { finishGame() }))
                    tied -> addView(kit.weight(kit.button("تساوی: انتخاب دست اضافه", ButtonKind.PRIMARY, RoyalIcon.PLUS) { menfiTieDialog(session) { afterChange() } }))
                    else -> addView(kit.weight(kit.button("ثبت دست ${kit.n(played + 1)}", ButtonKind.PRIMARY, RoyalIcon.PLUS) { beginHand() }))
                }
                addView(kit.hgap(8))
                addView(kit.iconButton(RoyalIcon.UNDO, "حذف دست آخر", ButtonKind.SECONDARY, 52) {
                    if (session.rounds.isEmpty()) kit.toast("هنوز دستی ثبت نشده است")
                    else kit.confirm("حذف دست آخر", "آیا از حذف دست آخر مطمئن هستید؟", "حذف", true) {
                        session.rounds.removeAt(session.rounds.lastIndex)
                        afterChange()
                    }
                })
            }
        ) {
            val appended=played>announcedHand && announcedHand>=0 && newEntry==session.rounds.lastIndex
            announcedHand=played
            val standing=kit.vertical()
            val banner=if(played<rules.totalHands){
                val deal=session.menfiDeal ?: MenfiDeal.default
                val lead=session.sides[deal.biddingOrder(played).first()]
                val dealer=deal.dealerName(session.sides,played)
                val picture=host.repo.roster().singleOrNull{!it.isTeam && it.name==dealer}?.avatar
                    ?:host.repo.currentAvatar(session.sides[deal.dealer(played)/2])
                standing.addView(dealBadge(dealer,lead.name,picture,played+1,host.repo.currentAvatar(lead),referee=true))
                session.rounds.lastOrNull()?.duelOutcome()?.let { outcome ->
                    RoundBanner(this@MenfiBoardScreen,session.sides,outcome,standing,appended)
                }
            }else finalMenfiBanner(session,null,appended)
            addView(kit.vertical().apply {
                tag="round-info"
                if (!hiddenNow) {
                    addView(kit.text(menfiScoreGap(totals[0], totals[1], leader?.let { session.sides[it].name }),
                        TextStyle.BODY_BOLD, Royal.turquoiseLight, Gravity.CENTER).apply{if(wipe)afterWipe(1700L)})
                }
                addView(statusRow("دست ${kit.n(played)} از ${menfiHandsText(rules)}"))
                if(banner!=null) addView(banner,kit.fill())
                else if(played<rules.totalHands) addView(standing,kit.fill())
            })
            val summary=standing.takeIf{played<rules.totalHands}
            val custom=designedScore(this,hiddenNow,summary=summary,afterScene=banner?.delay?:0L,reveal=wipe)
            if (!custom) (summary?:this).addView(kit.horizontal(Gravity.TOP).apply {
                layoutParams = kit.spaced(8)
                session.sides.forEachIndexed { i, side ->
                    if (i > 0) addView(kit.hgap(10))
                    val total = if (hiddenNow) "•••" else kit.signed(totals[i])
                    addView(kit.weight(sideScoreCard(side, total, if (hiddenNow) "جمع پنهان است" else null, leader == i, null)))
                }
            })
            if (MenfiEngine.isComplete(played, totals, rules)) {
                addView(kit.panel(PanelStyle.SUCCESS, 12).apply {
                    layoutParams = kit.spaced(8)
                    gravity = Gravity.CENTER_HORIZONTAL
                    addView(kit.text("همهٔ ${menfiHandsText(rules)} دست بازی شد", TextStyle.HEADING, Royal.turquoiseLight, Gravity.CENTER))
                    addView(kit.text("بازی تمام است و دست دیگری ثبت نمی‌شود؛ دست‌ها هنوز قابل ویرایش‌اند.", TextStyle.LABEL, Royal.ivory, Gravity.CENTER))
                })
            }
            if (MenfiEngine.tiedAtEnd(played, totals, rules)) {
                addView(kit.panel(PanelStyle.RAISED, 12).apply {
                    layoutParams = kit.spaced(8)
                    gravity = Gravity.CENTER_HORIZONTAL
                    addView(kit.text("بازی مساوی شد", TextStyle.HEADING, Royal.goldLight, Gravity.CENTER))
                    addView(kit.text("جمع دو تیم برابر است؛ داور تعداد دست اضافه را انتخاب کند.", TextStyle.LABEL, Royal.ivory, Gravity.CENTER))
                    addView(kit.gap(6))
                    addView(kit.button("انتخاب دست اضافه", ButtonKind.PRIMARY, RoyalIcon.PLUS, 40) { menfiTieDialog(session) { afterChange() } })
                })
            }
            addView(kit.progress(played.toFloat() / rules.totalHands.coerceAtLeast(1), Royal.turquoise, 8).apply {
                layoutParams = kit.spaced(10).apply { height = kit.dp(8) }
            })
            addView(kit.text(if (rules.highWins) "برنده: بیشترین جمع امتیاز" else "برنده: کمترین جمع امتیاز", TextStyle.CAPTION, Royal.muted, Gravity.CENTER))
            if(custom)return@scaffold
            addView(kit.section("دست‌های ثبت‌شده", RoyalIcon.HISTORY))
            if (session.rounds.isEmpty()) {
                addView(emptyState(RoyalIcon.EYE_OFF, "هنوز دستی ثبت نشده", "هر تیم عدد خود را از ۳ تا ۱۳ ثبت می‌کند. سپس نتیجهٔ دست را انتخاب کنید."))
            }
            session.rounds.indices.reversed().forEach { index ->
                val round = session.rounds[index]
                val isHand = round.kind != RoundKind.PENALTY && round.kind != RoundKind.ADJUST
                val number = if (isHand) session.rounds.take(index).count { it.kind != RoundKind.PENALTY && it.kind != RoundKind.ADJUST } else index
                addView(handRow(number, round) {
                    roundActions("دست ${kit.n(index + 1)}", editAction(index), share = { shareRound(session, index) }) {
                        session.rounds.removeAt(index)
                        afterChange()
                    }
                })
            }
        }
    }

    private fun beginHand() {
        if (session.menfiDeal != null) {
            host.push(MenfiHandScreen(host, session, null))
            return
        }
        chooseMenfiDeal(session.sides, null) { deal ->
            session.menfiDeal = deal
            SessionOps.commit(host, session)
            host.push(MenfiHandScreen(host, session, null))
        }
    }

    private fun editAction(index: Int): (() -> Unit)? {
        val round = session.rounds[index]
        return when {
            round.kind == RoundKind.MENFI_HAND || (round.numbers.size == 2 && round.kind == RoundKind.FIXED) -> { { host.push(MenfiHandScreen(host, session, index)) } }
            else -> { { editScoresDialog(index) } }
        }
    }

    private fun handRow(number: Int, round: Round, actions: () -> Unit): View =
        kit.panel(PanelStyle.NORMAL, 12).apply {
            layoutParams = kit.spaced(6)
            addView(kit.horizontal().apply {
                val label = round.dealerLabel()
                addView(kit.weight(kit.text(listOf("دست ${kit.n(number + 1)}", label).filter(String::isNotBlank).joinToString(" • "),
                    TextStyle.BODY_BOLD, Royal.ivory)))
                addView(kit.iconButton(RoyalIcon.MENU, "گزینه‌های دست", ButtonKind.GHOST, 36, actions))
            })
            if (hiddenNow) {
                addView(kit.text("امتیاز این دست پنهان است", TextStyle.CAPTION, Royal.muted))
            } else {
                addView(kit.grid(2, session.sides.mapIndexed { index, side ->
                    kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
                        addView(kit.text(side.name, TextStyle.LABEL, Royal.muted, Gravity.CENTER, 2))
                        addView(kit.text(kit.signed(round.score(index)), TextStyle.HEADING, scoreColor(round.score(index)), Gravity.CENTER))
                        round.numbers.getOrNull(index)?.let {
                            addView(kit.text("عدد ${kit.n(it)}", TextStyle.CAPTION, Royal.muted, Gravity.CENTER))
                        }
                    }
                }, 8), kit.spaced(4))
                addView(kit.text(menfiScoreGap(round.score(0), round.score(1)), TextStyle.LABEL, Royal.turquoiseLight, Gravity.CENTER))
                val outcome = menfiOutcomeTitle(session, round.outcome).ifBlank { round.note }
                if (outcome.isNotBlank()) addView(kit.text(outcome, TextStyle.CAPTION, Royal.muted, Gravity.CENTER))
            }
        }

}

fun Screen.menfiScoreGap(a: Int, b: Int, leader: String? = null): String {
    val difference = kotlin.math.abs(a.toLong() - b.toLong())
    val label = "اختلاف امتیاز · ${kit.n(difference)}"
    return if (difference > 0 && leader != null) "$label • $leader جلوتر است" else label
}

fun Round.dealerLabel(): String = dealerName.takeIf { it.isNotBlank() }?.let { "$it دست داد" }.orEmpty()

fun menfiOutcomeTitle(session: GameSession, outcome: Int): String {
    val a = session.sides.getOrNull(0)?.name ?: "تیم اول"
    val b = session.sides.getOrNull(1)?.name ?: "تیم دوم"
    return when (outcome) {
        MenfiEngine.BOTH -> "هر دو تیم گرفتند"
        MenfiEngine.A_ONLY -> "$a گرفت؛ $b نگرفت"
        MenfiEngine.B_ONLY -> "$a نگرفت؛ $b گرفت"
        MenfiEngine.NONE -> "هیچ‌کدام نگرفتند؛ هر دو منفی"
        MenfiEngine.MANUAL -> "ثبت دستی داور"
        else -> ""
    }
}

class MenfiHandScreen(host: MainActivity, private val session: GameSession, private val editIndex: Int?) : Screen(host) {
    internal override val ledgerGame get()=session.game.key
    override val idleAdSection get() = "score_entry"
    override val idleAdGame get() = session.game.key
    override val adTarget get() = session.game.key
    private val rules get() = session.rules.menfi
    private val editing = editIndex?.let { session.rounds.getOrNull(it) }
    private val numbers = arrayOf(editing?.numbers?.getOrNull(0), editing?.numbers?.getOrNull(1))
    private val handIndex = editIndex?.let { index ->
        session.rounds.take(index).count { it.kind != RoundKind.PENALTY && it.kind != RoundKind.ADJUST }
    } ?: GameEngine.playedHands(session)
    private val deal = session.menfiDeal ?: MenfiDeal.default
    private val dealerName = editing?.dealerName ?: deal.dealerName(session.sides, handIndex)
    private val dealerTeam = editing?.dealerTeam ?: deal.dealer(handIndex) / 2
    private val bidOrder = if (dealerTeam in 0..1) listOf(1 - dealerTeam, dealerTeam) else deal.biddingOrder(handIndex)
    private var picking = bidOrder.firstOrNull { numbers[it] == null } ?: -1
    private val lastHand = handIndex + 1 == rules.totalHands
    private var showProjection = !rules.hidden
    private var outcome = editing?.outcome?.takeIf { it in 0..3 }
    private var manual: List<Int>? = if (editing?.outcome == MenfiEngine.MANUAL) editing.raw else null

    override val sessionId: Long get() = session.id
    override val featureKey: String? get() = if (session.leagueId != 0L && !GameTransfer.importedLeague(host.repo.store, session.leagueId)) "leagues" else null

    override fun build(): View {
        val ready = numbers.all { it != null }
        return scaffold(
            title = if (editing != null) "ویرایش دست ${kit.n(editIndex!! + 1)}" else "دست ${kit.n(GameEngine.playedHands(session) + 1)} از ${menfiHandsText(rules)}",
            subtitle = if (rules.hidden) "جمع امتیازها پنهان است" else "ثبت عدد هر دو تیم",
            bottom = kit.button(if (editing != null) "ذخیرهٔ تغییرات" else "ثبت این دست", ButtonKind.PRIMARY, RoyalIcon.CHECK) { save() }
        ) {
            val teamNames = session.sides.map { it.name }
            val first = teamNames[bidOrder.first()]
            val gap = if (!rules.hidden && editing == null && session.rounds.isNotEmpty()) {
                val totals = GameEngine.totals(session)
                menfiScoreGap(totals[0], totals[1], GameEngine.winners(session).singleOrNull()?.let { teamNames[it] })
            } else null
            addView(kit.vertical().apply {
                tag = "round-info"
                if (gap != null) addView(kit.text(gap, TextStyle.LABEL_BOLD, Royal.turquoiseLight, Gravity.CENTER))
                if (dealerName.isNotBlank()) {
                    val portrait=host.repo.roster().singleOrNull{!it.isTeam && it.name==dealerName}?.avatar
                        ?:session.sides.getOrNull(dealerTeam)?.avatar ?:0
                    addView(dealBadge(dealerName,first,portrait,handIndex+1,host.repo.currentAvatar(session.sides[bidOrder.first()]),referee=true))
                }
            }, kit.spaced(4))
            bidOrder.forEach { index -> addView(numberPanel(index, session.sides[index])) }
            if (lastHand && (ready || manual != null) && !showProjection) {
                addView(kit.button("نمایش جمع احتمالی دست آخر", ButtonKind.SECONDARY, RoyalIcon.EYE, 42) {
                    showProjection = true
                    host.refresh()
                }, kit.spaced(6))
            }
            if (ready && picking == -1) {
                val a = numbers[0]!!
                val b = numbers[1]!!

                val sum = a + b
                val hint = when {
                    rules.scoring == MenfiScoring.LEGACY -> "روش امتیاز قدیمی این بازی"
                    sum <= MenfiScoring.TRICKS -> "جمع ${kit.n(sum)}: هر دو تیم می‌توانند بگیرند"
                    sum == MenfiScoring.TRICKS + 1 -> "جمع ${kit.n(sum)}: حتماً یک تیم منفی می‌شود"
                    else -> "جمع ${kit.n(sum)}: ممکن است هر دو تیم منفی شوند"
                }
                addView(kit.text(hint, TextStyle.LABEL, Royal.muted, Gravity.CENTER), kit.spaced(6))
                addView(kit.horizontal(Gravity.CENTER).apply {
                    fun label(value:String, weight:Float) {
                        addView(kit.weight(kit.text(value, TextStyle.LABEL_BOLD, Royal.goldLight, Gravity.CENTER, 1), weight))
                    }
                    label(teamNames[0], 1f)
                    label("انتخاب نتیجه", 1.65f)
                    label(teamNames[1], 1f)
                }, kit.spaced(4))
                val showChoices=changed("options",listOf(a,b))
                MenfiEngine.outcomes(a, b, rules).forEachIndexed { order,o ->
                    val title = menfiOutcomeTitle(session, o.index)
                    val selected = manual == null && outcome == o.index
                    addView(kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
                        background = PanelDrawable(kit.density, if (selected) PanelStyle.SELECTED else PanelStyle.NORMAL, 16f)
                        tag = "outcome-$order"
                        setPadding(kit.dp(4), kit.dp(4), kit.dp(4), kit.dp(7))
                        layoutParams = kit.spaced(5)
                        addView(kit.horizontal(Gravity.CENTER).apply {
                            fun scoreCell(index:Int, score:Int) {
                                if(rules.hidden && !showProjection) {
                                    addView(kit.weight(kit.horizontal(Gravity.CENTER).apply {
                                        addView(kit.avatar(session.sides[index],34))
                                    },1f,kit.dp(42)))
                                    return
                                }
                                val animated = showChoices || (selected && changed("verdict-$index",listOf(a,b,o.index)))
                                val delay = if (showChoices) 950L + order * 930L + index * 385L else index * 420L
                                val cell = MotionNumber(this@MenfiHandScreen,host.design(session.game)).display(score,animated,delay)
                                addView(kit.weight(cell, 1f, kit.dp(42)))
                            }
                            scoreCell(0,o.teamAScore)
                            addView(kit.weight(kit.text(title, TextStyle.LABEL,
                                if (selected) Royal.turquoiseLight else Royal.ivory, Gravity.CENTER), 1.65f))
                            scoreCell(1,o.teamBScore)
                        }, kit.fill())
                        if (lastHand && showProjection) addView(projection(Round(RoundKind.MENFI_HAND, emptyList(), numbers = listOf(a, b), outcome = o.index)))
                        isClickable = true
                        contentDescription = title
                        if(showChoices)slide(this,660L+order*930L)
                        setOnClickListener { kit.tap(it); outcome = o.index; manual = null; host.refresh() }
                    })
                }
            }
            val m = manual
            if (m != null) {
                addView(kit.panel(PanelStyle.SELECTED, 12).apply {
                    layoutParams = kit.spaced(6)
                    gravity = Gravity.CENTER_HORIZONTAL
                    addView(scorePairs(session.sides,m,"menfi-manual"))
                    addView(kit.text("امتیاز این دست دستی ثبت می‌شود", TextStyle.CAPTION, Royal.muted, Gravity.CENTER))
                    if (lastHand && showProjection) addView(projection(Round(RoundKind.MENFI_HAND, emptyList(), outcome = MenfiEngine.MANUAL, raw = m)))
                })
            }
            addView(kit.button(if (m == null) "ثبت دستی داور (+ / −)" else "ویرایش امتیاز دستی", ButtonKind.SECONDARY, RoyalIcon.SLIDERS, 42) {
                val initial = m ?: outcome?.let { o -> if (ready) MenfiEngine.outcome(numbers[0]!!, numbers[1]!!, o, rules).let { listOf(it.teamAScore, it.teamBScore) } else null } ?: listOf(0, 0)
                manualScoresDialog("ثبت دستی امتیاز", session.sides.map { it.name }, initial, "داور امتیاز هر تیم را با علامت + یا − وارد می‌کند؛ عددها اختیاری‌اند.") { values ->
                    manual = values
                    host.refresh()
                }
            })
        }
    }

    private fun numberPanel(index: Int, side: Side): View = kit.panel(if (numbers[index] != null && picking != index) PanelStyle.SUCCESS else PanelStyle.NORMAL, 12).apply {
        layoutParams = kit.spaced(5)
        setPadding(kit.dp(8),kit.dp(4),kit.dp(8),kit.dp(7))
        addView(kit.horizontal().apply {
            addView(kit.avatar(side, 34))
            addView(kit.hgap(8))
            addView(kit.weight(kit.text("عدد ${side.name}", TextStyle.BODY_BOLD, Royal.goldLight)))
            if (numbers[index] != null && picking != index) {
                addView(liveNumber(numbers[index],"call-$index",false),kit.dp(68),kit.dp(40))
                addView(kit.button("تغییر", ButtonKind.GHOST, height = 34) {
                    picking = index
                    motionKeys.remove("options")
                    outcome = null
                    host.refresh()
                },kit.dp(60),kit.dp(40))
            }
        })
        if (picking == index) {
            addView(kit.gap(6))
            val choices=kit.grid(6, MenfiEngine.readyNumbers.map { value ->
                kit.chip(kit.n(value), numbers[index] == value, ButtonKind.CHIP_GOLD) {
                    numbers[index] = value
                    outcome = null
                    picking = bidOrder.firstOrNull { numbers[it] == null } ?: -1
                    host.refresh()
                }
            }, 5)
            addView(choices)
            steps(choices,"pick",index,if(numbers.any{it!=null})460 else 40)
        } else if (numbers[index] == null) {
            addView(kit.text("پس از اعلام تیم دیگر", TextStyle.CAPTION, Royal.muted, Gravity.CENTER))
        }
    }

    private fun projection(round: Round): View {
        val result = MenfiEngine.project(session, round, editIndex)
        val totals = session.sides.indices.joinToString("  |  ") { i ->
            "${session.sides[i].name}: ${kit.signed(result.totals[i])}"
        }
        val verdict = when {
            result.extraHands -> "مساوی، نیاز به دست اضافه"
            result.winners.size == 1 -> "برنده: ${session.sides[result.winners.first()].name}"
            else -> "مساوی"
        }
        return kit.vertical(Gravity.CENTER_HORIZONTAL).apply {
            addView(kit.text("جمع احتمالی  •  $totals", TextStyle.LABEL_BOLD, Royal.ivory, Gravity.CENTER))
            val gap = menfiScoreGap(result.totals[0], result.totals[1])
            addView(kit.text("$gap  •  $verdict", TextStyle.CAPTION, Royal.turquoiseLight, Gravity.CENTER))
        }
    }

    private fun save() {
        val a = numbers[0]
        val b = numbers[1]
        val m = manual
        val round = if (m != null) {
            Round(RoundKind.MENFI_HAND, emptyList(), numbers = if (a != null && b != null) listOf(a, b) else emptyList(), outcome = MenfiEngine.MANUAL, raw = m)
        } else {
            if (a == null || b == null) {
                kit.toast("ابتدا عدد هر دو تیم را ثبت کنید یا امتیاز را دستی وارد کنید")
                return
            }
            val chosen = outcome?.takeIf { it in MenfiEngine.possible(a, b, rules) }
            if (chosen == null) {
                kit.toast("حالت رخ‌داده را انتخاب کنید")
                return
            }
            Round(RoundKind.MENFI_HAND, emptyList(), numbers = listOf(a, b), outcome = chosen)
        }
        val withDealer = round.copy(dealerName = dealerName, dealerTeam = dealerTeam)
        if (editIndex != null) session.rounds[editIndex] = withDealer else session.rounds += withDealer
        val ended=commitEntry(session,editIndex)
        if (!ended && MenfiEngine.tiedAtEnd(GameEngine.playedHands(session), GameEngine.totals(session), rules)) {
            val board=host.current
            val lastAtTie=session.rounds.lastOrNull()
            val wait=if(editIndex==null && lastAtTie?.duelOutcome()!=null && motionAllowed())DuelArt.LENGTH+450L else 0L
            host.post(wait) {
                if(board!=null && board===host.current && session.rounds.lastOrNull()===lastAtTie &&
                    MenfiEngine.tiedAtEnd(GameEngine.playedHands(session),GameEngine.totals(session),rules))
                    board.menfiTieDialog(session){host.refresh()}
            }
        }
    }
}

fun Screen.menfiHandsText(rules: MenfiRules): String =
    if (rules.extraHands > 0) "${kit.n(rules.hands)} + ${kit.n(rules.extraHands)}" else kit.n(rules.hands)

/**
 * Last hand played and the totals are equal: the referee picks how many extra hands to play
 * (the default comes from the rules), or ends the game as a draw.
 */
fun Screen.menfiTieDialog(session: GameSession, onDone: () -> Unit) {
    val rules = session.rules.menfi
    fun extend(n: Int) {
        session.rules = session.rules.copy(menfi = rules.copy(extraHands = rules.extraHands + n.coerceIn(1, 40)))
        SessionOps.commit(host, session)
        kit.toast("${kit.n(n)} دست اضافه شد؛ بازی ${kit.n(session.rules.menfi.totalHands)} دستی شد")
        onDone()
    }
    val options = (listOf(rules.tieExtraHands.coerceIn(1, 40)) + listOf(2, 3)).distinct()
    val actions = options.map { n -> DialogAction("${kit.n(n)} دست اضافه", if (n == rules.tieExtraHands) ButtonKind.PRIMARY else ButtonKind.SECONDARY) { extend(n) } } +
        listOf(
            DialogAction("تعداد دیگر…") {
                kit.numberPrompt("تعداد دست اضافه", rules.tieExtraHands, false, "از ${kit.n(1)} تا ${kit.n(40)}") { extend(it) }
            },
            DialogAction("پایان بازی با تساوی", ButtonKind.GHOST) {
                session.finished = true
                session.endedAt = System.currentTimeMillis()
                SessionOps.commit(host, session)
                host.replace(ResultScreen(host, session))
            }
        )
    kit.dialog("بازی مساوی شد", "پس از ${kit.n(GameEngine.playedHands(session))} دست جمع دو تیم برابر است. چند دست دیگر بازی شود؟", null, actions).show()
}

class HezarBoardScreen(host: MainActivity, session: GameSession) : BoardScreen(host, session) {
    private val rules get() = session.rules.hezar

    override fun build(): View {
        val totals = GameEngine.totals(session)
        val ranking = GameEngine.ranking(session)
        val played = GameEngine.playedHands(session)
        val roundsText = if (rules.rounds > 0) "دور ${kit.n(played)} از ${kit.n(rules.rounds)}" else "دور ${kit.n(played)}"
        return scaffold(
            title = "داوری هزارتایی",
            subtitle = sessionSubtitle(session),
            actions = listOf(menuButton(listOf(
                "افزودن بازیکن" to { addPlayerDialog(session) { afterChange() } },
                "ماشین‌حساب ورق و پخش" to { host.push(DeckCalcScreen(host, GameType.HEZARTAII, session.sides.size)) }
            ) + commonMenu())),
            bottom = kit.horizontal().apply {
                addView(kit.weight(kit.button("ثبت دور ${kit.n(played + 1)}", ButtonKind.PRIMARY, RoyalIcon.PLUS) {
                    host.push(HezarRoundScreen(host, session, null))
                }))
                addView(kit.hgap(8))
                addView(kit.iconButton(RoyalIcon.UNDO, "حذف دور آخر", ButtonKind.SECONDARY, 52) {
                    if (session.rounds.isEmpty()) kit.toast("هنوز دوری ثبت نشده است")
                    else kit.confirm("حذف دور آخر", "آیا از حذف دور آخر مطمئن هستید؟", "حذف", true) {
                        session.rounds.removeAt(session.rounds.lastIndex)
                        afterChange()
                    }
                })
            }
        ) {
            val custom=designedScore(this)
            if (!custom) {
                addView(kit.section("رتبه‌بندی", RoyalIcon.TROPHY))
                ranking.forEachIndexed { place, side ->
                    addView(rankRow(place, session.sides[side], totals[side], place == 0 && totals.distinct().size > 1))
                }
            }
            addView(statusRow("$roundsText  •  هدف ${kit.n(rules.target)}").apply {tag="round-info"})
            if(custom)return@scaffold
            addView(kit.section("دورهای ثبت‌شده", RoyalIcon.HISTORY))
            if (session.rounds.isEmpty()) {
                addView(emptyState(RoyalIcon.STAR, "هنوز دوری ثبت نشده", "امتیاز هر بازیکن را در هر دور وارد کنید؛ صفر با جریمهٔ ${kit.signed(rules.zeroPenalty)} ثبت می‌شود."))
            }
            session.rounds.indices.reversed().forEach { index ->
                val round = session.rounds[index]
                addView(kit.vertical().apply {
                    background = PanelDrawable(kit.density, PanelStyle.FLAT, 14f)
                    setPadding(kit.dp(10), kit.dp(9), kit.dp(10), kit.dp(12))
                    layoutParams = kit.spaced(6)
                    addView(kit.horizontal().apply {
                        addView(kit.weight(kit.text(if (round.kind == RoundKind.HEZAR_ROUND) "دور ${kit.n(index + 1)}" else round.note.ifBlank { "ردیف ${kit.n(index + 1)}" }, TextStyle.LABEL_BOLD, Royal.goldLight, maxLines = 1)))
                        addView(kit.icon(RoyalIcon.MENU, Royal.dim, 16))
                    })
                    addView(kit.gap(6))
                    addView(kit.flow(session.sides.mapIndexed { i, s ->
                        val penalty = round.kind == RoundKind.HEZAR_ROUND && round.raw.getOrNull(i) == 0
                        kit.badge("${s.name} ${kit.signed(round.score(i))}${if (penalty) " (صفر)" else ""}", scoreColor(round.score(i)))
                    }, 6))
                    isClickable = true
                    setOnClickListener {
                        kit.tap(it)
                        roundActions("دور ${kit.n(index + 1)}", if (round.kind == RoundKind.HEZAR_ROUND) {
                            { host.push(HezarRoundScreen(host, session, index)) }
                        } else {
                            { editScoresDialog(index) }
                        }, share = { shareRound(session, index) }) {
                            session.rounds.removeAt(index)
                            afterChange()
                        }
                    }
                })
            }
        }
    }

    private fun rankRow(place: Int, side: Side, total: Int, leader: Boolean): View = kit.horizontal().apply {
        background = PanelDrawable(kit.density, if (leader) PanelStyle.RAISED else PanelStyle.NORMAL, 16f)
        setPadding(kit.dp(10), kit.dp(6), kit.dp(10), kit.dp(9))
        layoutParams = kit.spaced(5)
        val medal = when (place) {
            0 -> ButtonKind.CHIP_GOLD
            1 -> ButtonKind.CHIP_SELECTED
            else -> ButtonKind.CHIP
        }
        addView(kit.text(kit.n(place + 1), TextStyle.LABEL_BOLD, ButtonDrawable.textColor(medal), Gravity.CENTER).apply {
            background = ButtonDrawable(kit.density, medal, 14f)
            setPadding(0, 0, 0, kit.dp(2))
        }, LinearLayout.LayoutParams(kit.dp(30), kit.dp(30)))
        addView(kit.hgap(8))
        addView(kit.avatar(side, 36))
        addView(kit.hgap(8))
        addView(kit.vertical().apply {
            addView(kit.horizontal().apply {
                addView(kit.text(side.name, TextStyle.BODY_BOLD, Royal.ivory, maxLines = 1))
                if (leader) {
                    addView(kit.hgap(6))
                    addView(kit.icon(RoyalIcon.CROWN, Royal.goldLight, 16))
                }
            })
            addView(kit.gap(3))
            addView(kit.progress(if (rules.target > 0) total.toFloat() / rules.target else 0f, if (leader) Royal.turquoise else Royal.gold, 5))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(kit.hgap(8))
        addView(kit.text(kit.signed(total), TextStyle.HEADING, if (leader) Royal.goldLight else Royal.ivory, Gravity.CENTER))
    }
}

class HezarRoundScreen(host: MainActivity, private val session: GameSession, private val editIndex: Int?) : Screen(host) {
    internal override val ledgerGame get()=session.game.key
    override val idleAdSection get() = "score_entry"
    override val idleAdGame get() = session.game.key
    private val rules get() = session.rules.hezar
    private val editing = editIndex?.let { session.rounds.getOrNull(it) }
    private val values = MutableList(session.sides.size) { editing?.raw?.getOrNull(it)?.let { v -> kotlin.math.abs(v).toString() } ?: "" }
    private val negative = MutableList(session.sides.size) { (editing?.raw?.getOrNull(it) ?: 0) < 0 }

    override val sessionId: Long get() = session.id

    override fun build(): View = scaffold(
        title = if (editing != null) "ویرایش دور ${kit.n(editIndex!! + 1)}" else "دور ${kit.n(GameEngine.playedHands(session) + 1)}",
        subtitle = "امتیاز مضرب ۵ است. امتیاز خالی یا صفر: ${kit.signed(rules.zeroPenalty)}",
        bottom = kit.button(if (editing != null) "ذخیرهٔ تغییرات" else "ثبت امتیاز این دور", ButtonKind.PRIMARY, RoyalIcon.CHECK) { save() }
    ) {
        session.sides.forEachIndexed { i, side ->
            val preview = kit.text(previewText(i), TextStyle.CAPTION, Royal.muted)
            val readout=liveNumber(parsed(i),"hezar-$i",height=31)
            fun refreshValue(){
                preview.text=previewText(i)
                readout.display(parsed(i),true,180)
            }
            val field = kit.field("امتیاز", values[i], numeric = true).apply {
                addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                    override fun afterTextChanged(s: android.text.Editable?) {
                        val text = s?.toString().orEmpty()
                        if (text.startsWith("-") || text.startsWith("−")) {
                            negative[i] = true
                            values[i] = text.drop(1)
                        } else values[i] = text
                        refreshValue()
                    }
                })
            }
            val sign = kit.chip(if (negative[i]) "−" else "+", negative[i], ButtonKind.DANGER) {}
            sign.setOnClickListener {
                kit.tap(it)
                negative[i] = !negative[i]
                sign.text = if (negative[i]) "−" else "+"
                sign.background = ButtonDrawable(kit.density, if (negative[i]) ButtonKind.DANGER else ButtonKind.CHIP, 12f)
                sign.setTextColor(ButtonDrawable.textColor(if (negative[i]) ButtonKind.DANGER else ButtonKind.CHIP))
                refreshValue()
            }
            addView(kit.horizontal().apply {
                background = PanelDrawable(kit.density, PanelStyle.NORMAL, 16f)
                setPadding(kit.dp(10), kit.dp(6), kit.dp(10), kit.dp(9))
                layoutParams = kit.spaced(5)
                addView(kit.avatar(side, 32))
                addView(kit.hgap(8))
                addView(kit.vertical().apply {
                    addView(kit.text(side.name, TextStyle.LABEL_BOLD, Royal.goldLight, maxLines = 1))
                    addView(preview)
                    addView(readout)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(kit.iconButton(RoyalIcon.CHART, "ماشین‌حساب کارت ${side.name}", ButtonKind.CHIP, 40) {
                    cardCalculator(side.name) { points ->
                        negative[i] = points < 0
                        values[i] = kotlin.math.abs(points).toString()
                        host.refresh()
                    }
                })
                addView(kit.hgap(4))
                addView(sign, LinearLayout.LayoutParams(kit.dp(38), kit.dp(38)))
                addView(kit.hgap(4))
                addView(field, LinearLayout.LayoutParams(kit.dp(86), ViewGroup.LayoutParams.WRAP_CONTENT))
            })
        }
    }

    private fun parsed(i: Int): Int? =
        PersianText.parseInt(values[i])?.takeIf { it >= 0 }?.let { if (negative[i]) -it else it }

    private fun validScore(i: Int, score: Int): Boolean = score % 5 == 0 || editing?.raw?.getOrNull(i) == score

    private fun previewText(i: Int): String {
        if (values[i].isBlank()) return "خالی: ${kit.signed(rules.zeroPenalty)}"
        val v = parsed(i)?.takeIf { validScore(i, it) } ?: return "امتیاز باید مضرب ۵ باشد"
        val score = HezarEngine.roundScore(v, rules)
        return if (v == 0) "ثبت: ${kit.signed(score)} (جریمهٔ صفر)" else "ثبت: ${kit.signed(score)}"
    }

    private fun save() {
        val raw = mutableListOf<Int>()
        session.sides.forEachIndexed { i, side ->
            val v = if (values[i].isBlank()) 0 else parsed(i)?.takeIf { validScore(i, it) }
            if (v == null) {
                kit.toast("امتیاز ${side.name} باید مضرب ۵ باشد")
                return
            }
            raw += v
        }
        val body = kit.vertical().apply {
            session.sides.forEachIndexed { i, side ->
                val score = HezarEngine.roundScore(raw[i], rules)
                addView(kit.panel(if (raw[i] == 0) PanelStyle.DANGER else PanelStyle.NORMAL, 10).apply {
                    addView(kit.horizontal().apply {
                        addView(kit.weight(kit.vertical().apply {
                            addView(kit.text(side.name, TextStyle.BODY_BOLD, Royal.ivory))
                            if (raw[i] == 0) addView(kit.text(if (values[i].isBlank()) "امتیاز خالی بوده" else "جریمهٔ صفر", TextStyle.CAPTION, Royal.muted))
                        }))
                        addView(kit.text(kit.signed(score), TextStyle.HEADING, scoreColor(score)))
                    })
                }, kit.spaced(5))
            }
        }
        kit.dialog("تأیید امتیاز این دور", null, body, listOf(
            DialogAction("تأیید و ثبت", ButtonKind.PRIMARY) { commit(raw) },
            DialogAction("ویرایش", ButtonKind.SECONDARY)
        )).show()
    }

    private fun commit(raw: List<Int>) {
        val round = Round(RoundKind.HEZAR_ROUND, emptyList(), raw = raw)
        if (editIndex != null) session.rounds[editIndex] = round else session.rounds += round
        commitEntry(session,editIndex)
    }
}

/** Counts cards by value (2–9, 10–K, ace, joker) and returns their points, positive or negative. */
fun Screen.cardCalculator(name: String, onResult: (Int) -> Unit) {
    val values = settings.hezar.cards
    val counts = intArrayOf(0, 0, 0, 0)
    var minus = false
    val total = kit.text("", TextStyle.NUMBER_L, Royal.goldLight, Gravity.CENTER)
    fun points() = CardCalc.points(CardCount(counts[0], counts[1], counts[2], counts[3]), values).let { if (minus) -it else it }
    val live=ledgerGame?.let{ MotionNumber(this,host.skin(it)) }
    fun update() { total.text = kit.signed(points());live?.display(points()) }
    val labels = listOf(
        "۲ تا ۹ (هر کدام ${kit.n(values.low)})",
        "۱۰ تا شاه (هر کدام ${kit.n(values.high)})",
        "تک / آس (هر کدام ${kit.n(values.ace)})",
        "جوکر (هر کدام ${kit.n(values.joker)})"
    )
    val signBox = kit.vertical()
    fun drawSign() {
        signBox.removeAllViews()
        signBox.addView(kit.grid(2, listOf(
            kit.chip("امتیاز مثبت", !minus) { minus = false; drawSign(); update() },
            kit.chip("امتیاز منفی (کارت‌های مانده)", minus, ButtonKind.DANGER) { minus = true; drawSign(); update() }
        ), 6))
    }
    drawSign()
    val body = kit.vertical().apply {
        labels.forEachIndexed { i, label ->
            val count = kit.text(kit.n(0), TextStyle.HEADING, Royal.ivory, Gravity.CENTER)
            addView(kit.horizontal().apply {
                layoutParams = kit.spaced(6)
                addView(kit.weight(kit.text(label, TextStyle.LABEL, Royal.ivory)))
                addView(kit.iconButton(RoyalIcon.PLUS, "افزایش", ButtonKind.CHIP, 38) { counts[i]++; count.text = kit.n(counts[i]); update() })
                addView(count, LinearLayout.LayoutParams(kit.dp(40), ViewGroup.LayoutParams.WRAP_CONTENT))
                addView(kit.iconButton(RoyalIcon.MINUS, "کاهش", ButtonKind.CHIP, 38) {
                    if (counts[i] > 0) counts[i]--
                    count.text = kit.n(counts[i])
                    update()
                })
            })
        }
        addView(signBox, kit.spaced(6))
        if(live==null)addView(total) else addView(live,-1,kit.dp(44))
    }
    update()
    kit.dialog("شمارش کارت‌های $name", null, body, listOf(
        DialogAction("ثبت امتیاز", ButtonKind.PRIMARY) { onResult(points()) },
        DialogAction("انصراف")
    )).show()
}
