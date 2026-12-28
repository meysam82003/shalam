package com.meysam.divanemtiaz

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/** Metadata contains no cards, private estimates or future shuffle. Save and index update atomically. */
internal class LocalTables(private val host: MainActivity) {
    private val prefs = host.getSharedPreferences("divan_tables_v1", Context.MODE_PRIVATE)
    fun save(m: TableMatch, confirmEnd:Boolean=true) {
        // Keep the winning trick reversible until the referee confirms the final result.
        val finished=m.complete && (!m.manual || confirmEnd)
        val now=System.currentTimeMillis()
        if(finished && !m.practice) CourtBook(host.repo.store).finish(m,now)
        val edit = prefs.edit()
        if (finished) edit.remove("play_" + m.id) else edit.putString("play_" + m.id, m.encode())
        if (!m.practice || !finished) {
            val label = when {
                m.practice -> "تمرین"
                m.manual -> "داوری"
                m.network -> "چند گوشی"
                m.bots.any { it } -> "با ربات"
                else -> "نوبتی"
            }
            val item = JSONObject().put("time", now).put("end", finished)
                .put("title", m.rules.game.title + " • " + label).put("type", m.rules.game.name.lowercase())
                .put("score", (0..1).joinToString("\n") { if(m.concealed)m.team(it) else "${m.team(it)}   ${m.totals[it]}" })
            edit.putString("info_" + m.id, item.toString())
        } else edit.remove("info_" + m.id)
        edit.apply()
    }

    class Item(val id: String, val data: JSONObject) {
        val end = data.getBoolean("end")
        val time = data.getLong("time")
        val type = data.getString("type")
        val title = data.getString("title")
        val score = data.getString("score")
    }
    fun load(id:String)=prefs.getString("play_"+id,null)?.let { TableMatch.decode(it) }
    fun removeSingle(id:String){
        require(!id.startsWith("hk_"))
        CourtBook(host.repo.store).removeSingle(id)
        prefs.edit().remove("play_"+id).remove("info_"+id).apply()
    }
    fun entries() = prefs.all.mapNotNull { (key, value) ->
        if (!key.startsWith("info_")) null else runCatching { Item(key.drop(5), JSONObject(value as String)) }.getOrNull()
    }.sortedByDescending { it.time }

    fun row(screen: Screen, item: Item):View {
        if(item.end){
            val review=runCatching{CourtBook(host.repo.store).read(item.id)}.getOrNull()
            if(review!=null)return screen.reviewCard(review,item.title)
        }
        val m=if(item.end)null else runCatching{load(item.id)}.getOrNull()
        val lines=if(m==null)emptyList() else screen.courtLines(m.id,m.names,m.avatars,m.totals,null,
            m.rules.game==TableGame.MENFI && m.rules.menfi.hidden)
        return screen.matchCard(item.type,item.title,item.time,item.end,lines,
            if(m==null)item.score else "دور "+m.round+if(item.id.startsWith("hk_"))" • لیگ" else "",
            if(item.id.startsWith("hk_") || m?.network==true)null else ({removeSingle(item.id)})){
            when {
                item.end->screen.kit.dialog(item.title,screen.kit.n(item.score),null,listOf(DialogAction("بستن"))).show()
                m==null->screen.kit.toast("ذخیره خوانده نشد. نسخهٔ قبلی محفوظ است.")
                m.network->BoardNetwork.hostTable(host,m)
                m.manual->host.push(HokmRefereeScreen(host,m))
                else->host.push(TableScreen(host,m,restored=true))
            }
        }
    }
}

abstract class PlayScreen(host: MainActivity) : Screen(host) {
    final override val idleAdEligible get() = false
    override val compactHeader get() = true
}

internal fun Screen.browserConnectNotice(): View = kit.vertical().apply {
    addView(kit.text("دیوان کانکت ویژهٔ اپ اندروید است", TextStyle.LABEL_BOLD))
    addView(kit.text("اتصال چندگوشی و ساخت هات‌اسپات در مرورگر در دسترس نیست.", TextStyle.CAPTION, Royal.muted))
}


class TableSetup(host: MainActivity, private val game: TableGame, private val manual: Boolean = false) : PlayScreen(host) {
    private val avatars = MutableList(4) { 10001+it }
    private val names = MutableList(4) { "بازیکن ${kit.n(it + 1)}" }
    private val bots = MutableList(4) { !manual && it != 0 }
    private var rules = TableRules(game,
        shalam=if(game==TableGame.SHALAM) settings.shalam.let {
            ShalamTable(minimum=100,limitEnabled=it.highLimitEnabled,limit=it.highLimit,allowFailed=it.loserPointsAboveLimit,contractOnly=it.contractOnly)
        } else ShalamTable(),menfi=if(game==TableGame.MENFI) settings.menfi.rules() else MenfiRules())
    private var fixtureId:String?=null
    internal fun forLeague(id:String,players:List<String>,preset:TableRules):TableSetup {
        require(manual && game==TableGame.HOKM && players.size==4)
        fixtureId=id
        val roster=host.repo.roster()
        players.forEachIndexed { i,name ->
            roster.firstOrNull{!it.isTeam && it.name==name}?.let{avatars[i]=it.avatar}
        }
        rules=preset
        players.forEachIndexed { i,name -> names[i]=name }
        return this
    }
    private var leader = 0
    private var practice = false
    private var advanced = false
    private var skill=Skill.NORMAL

    private fun startMatch(network:Boolean=false) {
        if(network && (practice || bots[0] || bots.count { !it }<2)) {
            kit.toast("تمرین را خاموش کنید و صندلی اول و حداقل یک صندلی دیگر را انسانی انتخاب کنید.",true)
            return
        }
        val key = if (manual) "referee.hokm" else "play." + game.name.lowercase()
        Gate.open(this@TableSetup,key) {
            fun begin() {
                if(host.current!==this@TableSetup)return
                val draw=if(!manual && game==TableGame.HOKM)FirstAce.turn(FirstAce.shuffle()) else emptyList()
                val match = TableMatch(rules, names.toList(), bots.toList(), practice, manual,
                    id=fixtureId?:java.util.UUID.randomUUID().toString(),first=if(draw.isEmpty())leader else FirstAce.owner(draw,rules.step),
                    opening=draw,initialDeck=if(draw.isEmpty())rules.deck.shuffled() else FirstAce.shuffle(),avatars=avatars.toList(), skill = if(network && bots.none { it }) Skill.NORMAL else skill, network=network)
                LocalTables(host).save(match)
                if(network) BoardNetwork.hostTable(host,match)
                else if(manual) host.replace(HokmRefereeScreen(host,match))
                else host.replace(TableScreen(host, match))
            }
            if (bots.any { it }) Gate.open(this@TableSetup,skill.key) { begin() } else begin()
        }
    }

    private var arranging=false
    override val fitCourt get()=manual
    override val adTarget get()=game.name.lowercase()
    override fun onBack():Boolean {
        if(!arranging)return false
        arranging=false
        host.refresh()
        return true
    }

    private fun refereeSetup():View {
        if(arranging) {
            val labels=fixtureId?.let{courtTeams(it,names)}.orEmpty()
            val teams=List(2){ i-> Side(labels.getOrElse(i){kit.n("تیم ${i+1}")},avatars[i],listOf(names[i],names[i+2])) }
            return scaffold("چیدمان میز حکم","۲ از ۲",
                bottom=kit.button("تأیید و شروع داوری",ButtonKind.PRIMARY,RoyalIcon.CHECK){startMatch()}) {
                addView(seatPicker(teams,rules.rulerPlan(leader),avatars) { plan->
                    leader=hokmIndex(plan.order.first())
                    rules=rules.applyPlan(plan)
                })
            }
        }
        return scaffold("داوری حکم","۱ از ۲",
            bottom=kit.button("چیدمان و انتخاب حاکم",ButtonKind.PRIMARY,RoyalIcon.NEXT) {
                arranging=true
                host.refresh()
            }) {
            val labels=fixtureId?.let{courtTeams(it,names)}.orEmpty()
            for(team in 0..1) {
                addView(kit.panel(PanelStyle.FLAT,9).apply {
                    addView(kit.text(labels.getOrElse(team){if(team==0)"تیم یک" else "تیم دو"},TextStyle.HEADING,Royal.goldLight))
                    for(i in listOf(team,team+2))addView(playerRow(i),kit.spaced(3))
                },kit.spaced(6))
            }
            if(fixtureId==null) {
                addView(kit.text("یار "+names[0],TextStyle.LABEL_BOLD,Royal.muted),kit.spaced(6))
                addView(partnerButtons(),kit.spaced(4))
            }
            val desc=kit.n("هدف ${rules.hokmTarget}  •  کوت ${rules.sweep}  •  پرکوت ${rules.reverseSweep}")+
                if(rules.exactHokm)"  •  هدف دقیق" else ""
            if(fixtureId==null) {
                addView(kit.listRow(kit.iconChip(RoyalIcon.SLIDERS),"قوانین داوری",desc){
                    var pending=rules
                    kit.dialog("قوانین داوری حکم",body=hokmSettings(rules){pending=it},
                        actions=listOf(DialogAction("تأیید",ButtonKind.PRIMARY){rules=pending;host.refresh()},DialogAction("لغو"))).show()
                },kit.spaced(8))
                addView(kit.switchRow("تمرین","نتیجه در تاریخچه نمی‌ماند",practice){ practice=it })
            } else addView(kit.listRow(kit.iconChip(RoyalIcon.LEAGUE),"قوانین لیگ",desc),kit.spaced(8))
        }
    }

    private fun playerRow(i:Int):View=kit.horizontal().apply {
        addView(kit.avatar(avatars[i], 42).apply {
            contentDescription = "تغییر تصویر " + names[i]
            setOnClickListener { avatarPicker(avatars[i]) { avatars[i]=it; host.refresh() }.show() }
        })
        if(fixtureId!=null) {
            addView(kit.weight(kit.text(names[i],TextStyle.BODY_BOLD)))
        } else addView(kit.weight(kit.button("${names[i]} • تیم ${kit.n(i % 2 + 1)}", ButtonKind.GHOST) {
            kit.textPrompt("نام بازیکن", names[i]) { raw ->
                val name = raw.trim().take(40)
                if (name.isBlank() || names.indices.any { it!=i && names[it]==name }) kit.toast("نام را خالی یا تکراری نگذارید")
                else { names[i] = name; host.refresh() }
            }
        }))
        if(!bots[i] && fixtureId==null)addView(pickSeat(i,4,names,avatars))
        if (!manual) addView(kit.chip(if (bots[i]) "ربات" else "انسان", bots[i]) {
            if (!bots[i] && bots.count { !it } == 1) kit.toast("حداقل یک نفر باید بازی کند")
            else { bots[i] = !bots[i]; resetSeat(i,bots[i],names,avatars);host.refresh() }
        })
    }

    private fun partnerButtons():View=kit.grid(3,(1..3).map { seat ->
        kit.button(names[seat],if(seat==2) ButtonKind.PRIMARY else ButtonKind.SECONDARY) {
            if(seat!=2) {
                names[seat]=names[2].also { names[2]=names[seat] }
                avatars[seat]=avatars[2].also { avatars[2]=avatars[seat] }
                bots[seat]=bots[2].also { bots[2]=bots[seat] }
                leader=when(leader) { seat -> 2; 2 -> seat; else -> leader }
                host.refresh()
            }
        }
    })

    override fun build(): View = if(manual)refereeSetup() else scaffold(
        if(game==TableGame.HOKM)"بازی حکم" else game.title, "جایگاه‌های روبه‌رو با هم یارند",
        bottom = kit.button("شروع",ButtonKind.PRIMARY,RoyalIcon.PLAY) { startMatch() }) {
        if (!BoardNetwork.available()) addView(browserConnectNotice(), kit.spaced())
        else addView(BoardNetwork.panel(this@TableSetup,{
            practice=false;bots[0]=false
            if(bots.count{!it}<2)bots[1]=false
            startMatch(true)
        },{BoardNetwork.joinTable(host,game)}),kit.spaced())
        for(i in 0..3)addView(playerRow(i),kit.spaced(5))
        addView(kit.text("برای تغییر یار، بازیکن روبه‌روی خود را انتخاب کنید."))
        addView(partnerButtons())
        if(game==TableGame.HOKM)addView(kit.text("پیش از پخش، اولین تک حاکم را مشخص می‌کند.",TextStyle.BODY_BOLD,Royal.goldLight))
        else addView(kit.choiceRow("آغازگر", null,
            names.mapIndexed { i, _ -> i to kit.n(i + 1) }, leader) { leader = it })
        addView(kit.switchRow("پادساعتگرد", null, rules.step == 1) { rules = rules.copy(step = if (it) 1 else -1) })
        when (game) {
            TableGame.HOKM -> {
                addView(kit.text("حاکم از روی پنج ورق اول، خال حکم را انتخاب می‌کند.",TextStyle.LABEL,Royal.goldLight))
                addView(kit.stepperRow("امتیاز پایان", null, rules.hokmTarget, 1, 21, 1) { rules = rules.copy(hokmTarget = it) })
                addView(kit.stepperRow("کوت", "برد هفت بر صفر حاکم", rules.sweep, 1, 7, 1) { rules = rules.copy(sweep = it) })
                addView(kit.stepperRow("پرکوت", "شکست هفت بر صفر حاکم", rules.reverseSweep, 1, 7, 1) { rules = rules.copy(reverseSweep = it) })
            }
            TableGame.MENFI -> {
                addView(kit.section("هماهنگی خصوصی • حکم اسپیک"))
                addView(kit.switchRow("پنهان بودن جمع امتیاز","جمع و اختلاف تا پایان پنهان می‌ماند. حرکت تیم‌ها نتیجهٔ همین دست را نشان می‌دهد.",rules.menfi.hidden){
                    rules=rules.copy(menfi=rules.menfi.copy(hidden=it))
                })
                addView(kit.horizontal().apply {
                    addView(kit.weight(kit.text("تعداد دور",TextStyle.BODY_BOLD,Royal.ivory)))
                    for(n in listOf(1,4,8,settings.menfi.hands).distinct().sorted()) {
                        addView(kit.hgap(5))
                        addView(kit.chip(kit.n(n),n==rules.menfi.hands) {
                            rules=rules.copy(menfi=rules.menfi.copy(hands=n))
                            host.refresh()
                        })
                    }
                },kit.spaced(6))
                addView(kit.grid(2, BidMode.values().map { mode ->
                    kit.chip(mode.title, rules.mode == mode) { rules = rules.copy(mode = mode); host.refresh() }
                }))
                val hint = "شاید ۱ معادل ${Estimate(rules.maybeHalf).label()}  •  گرد کردن ${rules.halfRule.title}  •  ${rules.timeout} ثانیه"
                addView(kit.text(kit.n(hint),TextStyle.LABEL,Royal.goldLight,Gravity.CENTER),kit.spaced(5))
                addView(kit.button(if(advanced) "بستن تنظیمات" else "تنظیمات توافق",ButtonKind.SECONDARY,height=44) {
                    advanced=!advanced; host.refresh()
                },kit.spaced(6))
                if (advanced) {
                    addView(kit.text("«شاید ۱» در جمع تخمین‌ها نیم‌دست حساب می‌شود. تعهد نهایی تیم عدد صحیح است.",TextStyle.LABEL,Royal.goldLight))
                    addView(kit.stepperRow("مهلت توافق به ثانیه", null, rules.timeout, 5, 120, 5) { rules = rules.copy(timeout = it) })
                    addView(kit.choiceRow("اگر مجموع نیم‌دست داشت", "نمونهٔ ۴٫۵ با گرد کردن پایین ۴ و با گرد کردن بالا ۵ می‌شود.",
                        HalfRule.values().map { it.ordinal to it.title },rules.halfRule.ordinal) {
                        rules=rules.copy(halfRule=HalfRule.values()[it])
                    })
                    addView(kit.stepperRow("حداکثر پیشنهاد", "اگر آخرین پیشنهاد را نپذیرید یا وقت تمام شود، عدد خودکار ثبت می‌شود.",
                        rules.maxProposals,1,8,1) { rules=rules.copy(maxProposals=it) })
                }
                val tie=if(rules.menfi.tieBreak) "تساوی با ${rules.menfi.tieExtraHands} دور اضافه" else "پایان با تساوی"
                addView(kit.text(kit.n("حداقل تعهد ۳ • ${rules.menfi.hands} دور • $tie"),TextStyle.LABEL,Royal.muted))
                addView(kit.text("جدول امتیاز و قاعدهٔ تساوی از تنظیمات منفی خوانده می‌شود.",TextStyle.LABEL,Royal.muted))
            }
            TableGame.SHALAM -> {
                val s=rules.shalam
                fun change(next:ShalamTable,refresh:Boolean=false) {
                    rules=rules.copy(shalam=next)
                    if(refresh) host.refresh()
                }
                addView(kit.choiceRow("دستهٔ بازی","۱۲ ورق برای هر نفر و ۴ ورق زمین. برندهٔ مزایده چهار ورق کنار می‌گذارد و حکم را انتخاب می‌کند.",
                    listOf(0 to "بدون جوکر",1 to "با جوکر"),if(s.joker) 1 else 0) {
                    if ((it==1)!=s.joker) change(rules.shalam.copy(joker=it==1,target=if(it==1) 1200 else 1165,minimum=if(it==1) ShalamTable(joker=true).minimum else 100),true)
                })
                if(s.joker) addView(kit.choiceRow("دو ورق کنارگذاشته‌شده","جوکر قرمز ۲۰ و مشکی ۱۵ امتیاز دارد. هر دو از خال حکم‌اند و از آس حکم قوی‌ترند. قرمز بالاتر است.",
                    listOf(0 to "دوهای سیاه",1 to "دوهای قرمز"),if(s.blackTwos) 0 else 1) { change(rules.shalam.copy(blackTwos=it==0)) })
                addView(kit.choiceRow("پخش در هر نوبت",null,listOf(1 to "تکی",4 to "۴ برگ",6 to "۶ برگ",12 to "۱۲ برگ"),s.packet) {
                    change(rules.shalam.copy(packet=it))
                })
                addView(kit.switchRow("بدون منفی","در صورت شکست، امتیاز تعهد صفر می‌شود.",s.positiveOnly) {
                    change(rules.shalam.copy(positiveOnly=it),true)
                })
                if(!s.positiveOnly) addView(kit.choiceRow("دوبل",null,listOf(DoubleType.NEGATIVE to "منفی",DoubleType.POSITIVE to "مثبت",DoubleType.DISABLED to "خاموش"),s.doubles) {
                    change(rules.shalam.copy(doubles=it))
                })
                if(!s.positiveOnly) addView(kit.switchRow("ثبت عدد مزایده به‌جای امتیاز واقعی حاکم",null,s.contractOnly) {
                    change(rules.shalam.copy(contractOnly=it),true)
                })
                addView(kit.switchRow("محدودیت امتیاز حریف","از آستانه به بعد امتیاز تیم غیرحاکم محدود می‌شود.",s.limitEnabled) {
                    change(rules.shalam.copy(limitEnabled=it),true)
                })
                if(s.limitEnabled) {
                    addView(kit.stepperRow("آستانهٔ امتیاز",null,s.limit,0,5000,5) { change(rules.shalam.copy(limit=it)) })
                    addView(kit.switchRow("امتیاز حریف هنگام شکست حاکم",null,s.allowFailed) {
                        change(rules.shalam.copy(allowFailed=it))
                    })
                }
                addView(kit.stepperRow("آغاز مزایده",null,s.minimum,50,s.maximum,5) { change(rules.shalam.copy(minimum=it)) })
                addView(kit.stepperRow("امتیاز پایان",null,s.target,400,2800,5) { change(rules.shalam.copy(target=it)) })
                addView(kit.text(kit.n("جمع امتیاز ${s.maximum}   •   هر دست ۵، پنج‌ها ۵، ده و آس ۱۰"),TextStyle.LABEL,Royal.goldLight))
            }
        }
        if(bots.any { it }) addView(skillControl(skill) { skill=it },kit.spaced())
        if(fixtureId==null)addView(kit.switchRow("تمرین", "نتیجه در تاریخچه نمی‌ماند", practice) { practice = it })


    }
}

class TableScreen(host: MainActivity, private val match: TableMatch, restored: Boolean = false) : PlayScreen(host) {
    override val adTarget get()=match.rules.game.name.lowercase()
    override val fitCourt get() = !match.manual
    override val rotateTable get() = !match.manual
    private val store = LocalTables(host)
    private val look = TableLook(this)
    private var dealing = !match.manual && !restored && match.table.revision == 0
    private val motion = CourtMotion().apply { dealAt=0L }
    private var openingPending=dealing && match.round==1 && match.opening.isNotEmpty()
    private var pauseUntil=0L
    private val arranged = mutableMapOf<Int,List<Int>>()
    private var handView: View?=null
    private val playBoard by lazy { android.widget.FrameLayout(host) }
    private val chooseButton by lazy {
        kit.button("انتخاب ورق",ButtonKind.SUCCESS,height=48) {
            val t=match.table
            val seat=t.turn
            val view=t.view(seat)
            if(host.current!==this || view.phase!=Phase.PLAY || match.bots[seat] ||
                (shared && revealed!=seat) || motion.remaining(look.duration)>0) return@button
            val pick=selected
            if(pick!=null && pick in view.legal) play(view,pick)
            else {
                // Offer a legal starting selection. A separate confirmation always plays it.
                selected=TableDesign.tableOrder(view.hand,view.trump,look.byRank,arranged[seat].orEmpty())
                    .firstOrNull{it in view.legal}
                host.refresh()
            }
        }.apply { tag="choose-card" }
    }
    private val playPage by lazy {
        kit.vertical().apply {
            addView(playBoard,LinearLayout.LayoutParams(-1,0,1f))
            addView(chooseButton,LinearLayout.LayoutParams(-1,kit.dp(50)).apply {
                setMargins(kit.dp(12),kit.dp(4),kit.dp(12),kit.dp(9))
            })
        }
    }
    private val settled=Runnable { if(host.current===this) host.refresh() }
    private var announce=false
    private var viewer = match.bots.indexOf(false)
    private val handler = Handler(Looper.getMainLooper())
    private var revealed = -1
    private var selected: Int? = null
    private var countdown: TextView? = null
    private val discards=linkedSetOf<Int>()
    private var editing=false
    private var lastPane:Pair<CardTable,Int>?=null
    private var announcement:String?=null
    private val finishCall=Runnable {
        if(host.current===this && host.adForeground) {
            announcement=null
            host.refresh()
            schedule()
        }
    }

    private fun summary(seat:Int):String {
        val table=match.table
        if(match.rules.game==TableGame.SHALAM) {
            val calls=table.auctionCalls
            return calls.filterIndexed { i,c -> calls.indexOfLast { it.first==c.first }==i }
                .joinToString("   •   "){ (id,n)->match.names[id].take(12)+" "+bidLabel(n) }
        }
        if(match.rules.game!=TableGame.MENFI)return ""
        val bids=match.estimatesFor(seat)
        return bids.indices.mapNotNull { i ->
            bids[i]?.let { match.names[i].take(12)+" "+kit.n(it.label()) }
        }.joinToString("   •   ")
    }

    private fun describe(v:SeatView,n:Int):String? {
        val name=match.names[v.turn]
        return when(v.phase) {
            Phase.AUCTION -> name+"  •  "+bidLabel(n)
            Phase.ESTIMATE,Phase.AGREE -> {
                val value=if(n==-1)"شاید ۱" else kit.n(Estimate(n).label())
                val final=match.table.view(viewer).commitments[v.turn%2]
                when {
                    final!=null -> match.team(v.turn%2)+"  •  "+kit.n(final)+" دست"
                    shared -> null
                    v.phase==Phase.ESTIMATE -> "$name  •  $value دست"
                    else -> name+" پیشنهاد داد "+kit.n(n)+" دست"
                }
            }
            else -> null
        }
    }
    private val shared = match.bots.count { !it } > 1
    private val botTurn = BotTurn()
    private val beat = object : Runnable {
        override fun run() {
            if (host.current !== this@TableScreen || !host.adForeground) return
            val table = match.table
            val v = table.view(table.turn)
            if (match.manual || v.phase == Phase.END) return
            if (match.bots[v.turn]) {
                botTurn.think(TableBot.choose(v), { ms,stop -> SeatStrategy.choose(v,match.skill,ms,stop) }) { move ->
                    if (host.adForeground && match.table===table) play(v, move)
                }
                return
            }
            if (v.phase == Phase.AGREE && (!shared || revealed == v.turn)) {
                match.second()
                if (table.revision != v.revision) { editing=false; kit.dismissDialogs(); changed(); return }
                countdown?.text = timeLeft()
                handler.postDelayed(this, 1000)
            }
        }
    }

    private fun timeLeft() = "مهلت توافق   ${kit.n(match.remaining)} ثانیه"
    private fun schedule() {
        handler.removeCallbacks(beat)
        handler.removeCallbacks(finishCall)
        if (dealing) return
        if (announcement!=null) {
            handler.postDelayed(finishCall,look.speed.toLong())
            return
        }
        val drawing = motion.remaining(look.duration)
        val normal=if(match.bots[match.table.turn])maxOf(look.speed.toLong(),drawing+32) else 1000L
        handler.postDelayed(beat,maxOf(normal,pauseUntil-android.os.SystemClock.elapsedRealtime()))
    }
    override fun onShow() {
        if (shared && !match.manual) { revealed = -1; selected = null }
        if (dealing || shared && !match.manual || match.table.view(0).phase==Phase.END) host.refresh()
        if(match.table.view(0).phase==Phase.END && motion.pending()>0)
            handler.postDelayed(settled,motion.pending()+40)
        schedule()
    }
    override fun onHide() {
        handler.removeCallbacks(settled)
        handler.removeCallbacks(finishCall)
        announce=false
        editing=false
        if(shared) discards.clear()
        botTurn.cancel()
        handler.removeCallbacks(beat)
        if (shared && !match.manual) kit.dismissDialogs()
        if (!match.complete) store.save(match)
        revealed = -1
        selected = null
    }

    private fun play(v: SeatView, n: Int) {
        if (host.current !== this || match.table.revision != v.revision || n !in v.legal) return
        if(motion.pending()>0 || v.phase==Phase.PLAY && motion.remaining(look.duration)>0) return
        val start=if(!match.bots[v.turn]) (handView as? CourtFan)?.onScreen(n) else null
        if (v.phase==Phase.DISCARD && match.bots[v.turn]) {
            // Use each bot's usual discard policy on the progressively smaller hand.
            while(match.table.view(v.turn).phase==Phase.DISCARD) {
                val current=match.table.view(v.turn)
                match.move(v.turn,current.revision,SeatStrategy.choose(current,match.skill))
            }
        } else match.move(v.turn,v.revision,n,announce && v.phase==Phase.ESTIMATE && !match.bots[v.turn])
        announcement=describe(v,n)
        val state=match.table.view(v.turn)
        if(v.phase==Phase.AUCTION && state.phase==Phase.PICKUP && motionAllowed()){
            motion.moment=TableMoment(android.os.SystemClock.uptimeMillis(),state.caller,bid=bidLabel(state.contract))
            pauseUntil=android.os.SystemClock.elapsedRealtime()+motion.pending()+220L
            announcement=null
        }
        if (v.phase==Phase.PLAY) {
            val after=match.table.view(v.turn)
            motion.played(if (after.trick.isEmpty()) after.last else emptyList(),start)
            if(match.rules.game==TableGame.MENFI && after.phase==Phase.END && motionAllowed()){
                val outcome=menfiDuel(after.scores)
                if(outcome!=null)
                    motion.moment=TableMoment(android.os.SystemClock.uptimeMillis()+motion.remaining(look.duration),outcome=outcome)
            }
            handler.removeCallbacks(settled)
            if((look.duration>0 || motion.pending()>0) && (!match.bots[after.turn] || after.phase==Phase.END || shared))
                handler.postDelayed(settled,maxOf(motion.remaining(look.duration),motion.pending())+40)
            if (look.sound) host.gameAudio.play("court","tick")
            if (!match.bots[v.turn] && look.vibration)
                handView?.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        }
        if(v.phase==Phase.PICKUP) motion.pickup(v.turn)
        if(v.phase==Phase.TRUMP) {
            arranged.clear()
            if(match.rules.game==TableGame.HOKM) {
                motion.next()
                dealing=true
            }
        }
        if (match.table.turn != v.turn) revealed = -1
        changed()
    }
    private fun changed() {
        selected = null
        store.save(match)
        host.refresh()
        schedule()
    }

    override fun build(): View {
        countdown = null
        val t = match.table
        val v = t.view(t.turn)
        val r = match.rules
        val totals=match.totals
        val concealed=match.concealed
        val subtitle="دور ${kit.n(match.round)}  •  ${if (match.manual) "داوری" else if (match.practice) "تمرین" else "بازی آفلاین"}"
        fun LinearLayout.scoreHeader(teamOrder:List<Int>) {
            addView(kit.grid(2,teamOrder.map { team ->
                kit.panel(if (!dealing && v.turn % 2 == team) PanelStyle.SELECTED else PanelStyle.FLAT, 5).apply {
                    val title = if (shared || match.manual) match.team(team) else if (team==viewer%2) "تیم ما" else "حریف"
                    addView(kit.text(title+"   "+(if(concealed)"•••" else kit.signed(totals[team])),TextStyle.BODY_BOLD,Royal.ivory,Gravity.CENTER,1))
                    if (!match.manual) {
                        val wins = "دست " + kit.n(v.wins[team]) + (v.commitments[team]?.let { " از " + kit.n(it) } ?: "")
                        val bid = if (v.contract>0 && v.caller%2==team) "  •  "+bidLabel(v.contract) else ""
                        addView(kit.text(wins+bid,TextStyle.CAPTION,Royal.goldLight,Gravity.CENTER,1))
                    }
                }
            }),kit.spaced(4))
        }
        // Keep the same header, totals, seats and felt when dealing, awaiting a bid or playing it.
        fun onCourt(table:TrickTableView,below:LinearLayout.()->Unit={}):View =
            scaffold(r.game.title,subtitle){
                addView(table,kit.spaced(3))
                scoreHeader(listOf(viewer%2,1-viewer%2))
                below()
            }.also {
                (table.parent.parent as? CourtViewport)?.pinTableTop=true
            }
        if(openingPending && motionAllowed() && look.duration>0)
            motion.startLottery(match.opening,t.leader,r.step)
        openingPending=false
        // Both the bot scheduler and human controls wait for the same rendered deal.
        if (dealing && look.duration > 0) {
            if (motion.dealAt == 0L) motion.next()
            val table = TrickTableView(host,look.art,viewer,v.turn,match.names,match.bots,v.counts,v.trick,v.trump,
                look,motion,(t.leader-r.step+4)%4,t.leader,-1,match.avatars,v.bySeat,v.phase,r.shalam.packet)
            table.onDealFinished = {
                if (host.current === this && host.adForeground && match.table === t && dealing) {
                    dealing = false
                    motion.dealAt = 0L
                    host.refresh()
                    schedule()
                }
            }
            return onCourt(table) {
                if(r.game==TableGame.MENFI){
                    val dealer=(t.leader-r.step+4)%4
                    addView(dealBadge(match.names[dealer],match.names[t.leader],match.avatars[dealer],match.round,match.avatars[t.leader]))
                }
                if (!shared) {
                    val cards = TableDesign.tableOrder(t.view(viewer).hand,v.trump,look.byRank,emptyList())
                    addView(CourtFan(host,look,cards,null,null,motion.dealAt,v.trump,{},{})
                        .apply { setOnTouchListener { _,_ -> true } })
                }
            }
        }
        dealing = false
        val awaitingCall=match.bots[v.turn] && v.phase in listOf(Phase.AUCTION,Phase.ESTIMATE,Phase.AGREE,Phase.TRUMP)
        val callText=announcement ?: if(awaitingCall) "نوبت "+match.names[v.turn] else null
        callText?.let { text ->
            val table=TrickTableView(host,look.art,viewer,v.turn,match.names,match.bots,v.counts,v.trick,v.trump,
                look,motion,(t.leader-r.step+4)%4,t.leader,if(v.contract>0)v.caller else -1,
                match.avatars,v.bySeat,v.phase,r.shalam.packet)
            return onCourt(table) {
                addView(kit.panel(PanelStyle.SELECTED,10).apply {
                    addView(kit.text(text,TextStyle.HEADING,Royal.goldLight,Gravity.CENTER,2))
                    if(look.duration>0) {
                        alpha=0f
                        animate().alpha(1f).setDuration(240).start()
                    }
                },kit.spaced(5))
                if(!shared) {
                    val cards=TableDesign.tableOrder(t.view(viewer).hand,v.trump,look.byRank,arranged[viewer].orEmpty())
                    addView(CourtFan(host,look,cards,null,null,0L,v.trump,{look.zoom(it)},{ }))
                }
            }
        }
        val animating=motion.remaining(look.duration)>0 || (v.phase==Phase.END && motion.pending()>0)
        if(!match.manual && !match.bots[v.turn] && (!shared || revealed==v.turn) &&
            v.phase in listOf(Phase.AUCTION,Phase.ESTIMATE,Phase.TRUMP,Phase.AGREE)) {
            viewer=v.turn
            val table=TrickTableView(host,look.art,viewer,v.turn,match.names,match.bots,v.counts,v.trick,v.trump,
                look,motion,(t.leader-r.step+4)%4,t.leader,if(r.game==TableGame.MENFI)-1 else v.caller,
                match.avatars,v.bySeat,v.phase,r.shalam.packet)
            val ids=TableDesign.tableOrder(v.hand,v.trump,look.byRank,arranged[viewer].orEmpty())
            val fan=CourtFan(host,look,ids,null,null,0L,v.trump,{look.zoom(it)}) { sorted ->
                if(host.current===this && t===match.table && v.revision==t.revision) {
                    arranged[viewer]=sorted
                    host.refresh()
                }
            }
            val negotiation=v.bid
            val mate=negotiation?.teammate(v.turn)
            val agree=v.phase==Phase.AGREE
            val correction=agree && editing
            val proposal=negotiation?.proposal
            val lastOffer=agree && proposal!=null && negotiation.proposals>=r.maxProposals
            val prompt=when(v.phase) {
                Phase.AUCTION -> if(v.contract>0)"بالاتر از "+bidLabel(v.contract)+" یا پاس" else "عدد بالاتر یا پاس"
                Phase.TRUMP -> "حاکم، خال حکم را انتخاب کن"
                Phase.AGREE -> {
                    val a=requireNotNull(negotiation)
                    if(correction)"تخمین خودت را اصلاح کن"
                    else kit.n("مجموع ${Estimate(a.total).label()}   •   خودکار ${a.fallback}")+
                        if(a.total<6)"   •   حداقل ۳" else ""
                }
                else -> mate?.let { "یارت ${kit.n(it.label())} گفت. تو چند دست می‌گیری؟" }
                    ?: "چند دست می‌گیری؟"
            }
            val values=when {
                correction -> estimateChoices(26-requireNotNull(mate).halves,r.maybeHalf)
                lastOffer -> listOf(v.legal.first { it!=proposal })
                agree -> v.legal.filterNot { it==proposal }
                else -> v.legal
            }
            val keys=values.map { value ->
                val label=when {
                    v.phase==Phase.AUCTION -> bidLabel(value)
                    v.phase==Phase.TRUMP -> TableDesign.suits[value]
                    agree && lastOffer -> "رد و ثبت خودکار "+kit.n(requireNotNull(negotiation).fallback)
                    agree && !correction -> kit.n(value)
                    else -> if(value==-1)"شاید ۱" else kit.n(Estimate(value).label())
                }
                kit.button(label,if(value==0 && v.phase==Phase.AUCTION)ButtonKind.GHOST else ButtonKind.SECONDARY) {
                    if(t===match.table && v.revision==t.revision && host.current===this && (!shared || revealed==v.turn)) {
                        if(correction) {
                            editing=false
                            val revised=if(value==-1)Estimate(r.maybeHalf,true) else Estimate(value)
                            if(revised!=negotiation?.mine(v.turn)) {
                                match.revise(v.turn,v.revision,value)
                                changed()
                            } else host.refresh()
                        } else play(v,value)
                    }
                }
            }
            val extra=when {
                shared && v.phase==Phase.ESTIMATE ->
                    kit.switchRow("اعلام عمومی با رضایت هر دو یار",null,announce){announce=it}
                agree -> kit.vertical().apply {
                    countdown=kit.text(timeLeft(),TextStyle.CAPTION,Royal.goldLight,Gravity.CENTER)
                    addView(countdown)
                    val actions=mutableListOf<View>()
                    if(!correction && proposal!=null) actions.add(kit.button("تأیید یار • "+kit.n(proposal),ButtonKind.SUCCESS,height=42) {
                        if(t===match.table && (!shared || revealed==v.turn))play(v,proposal)
                    })
                    if(!lastOffer && requireNotNull(negotiation).edits<4)
                        actions.add(kit.button(if(correction)"انصراف" else "اصلاح تخمین",ButtonKind.SECONDARY,height=42){
                            editing=!editing
                            host.refresh()
                        })
                    if(actions.isNotEmpty())addView(kit.grid(actions.size,actions))
                }
                else -> null
            }
            val key=t to v.revision
            val open=lastPane!=key
            lastPane=key
            val title=if(agree)"تعهد تیم" else r.game.title
            val history=if(v.phase==Phase.TRUMP)"" else summary(v.turn)
            return bidFrame(onCourt(table),title+"  •  نوبت "+match.names[v.turn],prompt,fan,keys,extra,
                history,open && look.duration>0)
        }
        val display=host.resources.displayMetrics
        val wide=display.widthPixels>display.heightPixels && display.widthPixels>=kit.dp(560) && v.phase!=Phase.END && !match.manual
        var flight:View?=null
        val content=scaffold(r.game.title, subtitle) {
            if(!animating) viewer = TableDesign.viewer(match.bots,v.turn,viewer)
            val teamOrder = listOf(viewer%2, 1-viewer%2)
            val tableColumn=if (wide) kit.vertical() else this
            val controls=if (wide) kit.vertical() else this
            if(wide) addView(kit.horizontal(Gravity.TOP).apply {
                addView(kit.weight(tableColumn,1f)); addView(kit.hgap(12)); addView(kit.weight(controls,1.12f))
            })
            if(v.phase!=Phase.END || animating) tableColumn.scoreHeader(teamOrder)
            if(r.game==TableGame.MENFI && v.phase==Phase.PLAY && !shared)
                tableColumn.addView(kit.text(summary(viewer),TextStyle.LABEL_BOLD,Royal.goldLight,Gravity.CENTER,2))
            if (v.phase == Phase.END && !animating) {
                if(r.game==TableGame.MENFI && !match.complete && match.round>=match.target)
                    addView(kit.text(kit.n("تساوی • ${r.menfi.tieExtraHands} دور اضافه"),TextStyle.HEADING,Royal.goldLight,Gravity.CENTER))
                val winner = totals[0].compareTo(totals[1]) * (if(match.highWins) 1 else -1)
                addView(kit.text(if (!match.complete) "پایان دور" else if (winner == 0) "مساوی"
                    else "برنده • " + match.team(if (winner > 0) 0 else 1), TextStyle.TITLE, Royal.goldLight, Gravity.CENTER), kit.spaced())
                val scores=match.ledger().lastOrNull()
                val columns=when {
                    v.points.sum()>0 -> listOf("ورق","دور","مجموع")
                    r.game==TableGame.MENFI -> listOf("دست","دور","مجموع")
                    else -> listOf("دور","مجموع")
                }
                addView(scoreSheet(teamOrder.map(match::team),teamOrder.map {match.avatars[it]},listOf(false,false),columns,"تیم") { i->
                    val team=teamOrder[i]
                    val points=when {
                        r.game==TableGame.MENFI -> listOf(kit.n("${v.wins[team]} از ${v.commitments[team]}"))
                        columns.size==3 -> listOf(kit.n(v.points[team]))
                        else -> emptyList()
                    }
                    points+if(concealed)listOf("•••","•••")else listOf(scores?.let{kit.signed(it[team])}?:"—",kit.signed(totals[team]))
                },kit.spaced(4))
                addView(kit.button(if (match.complete) "بازگشت به فهرست" else "دور بعد") {
                    if (match.complete) host.pop() else {
                        match.nextDeal()
                        arranged.clear()
                        motion.next()
                        dealing = !match.manual
                        motion.dealAt = 0L
                        revealed = -1
                        changed()
                    }
                })
                addView(kit.button("تحلیل دورها و مرور دست‌ها",ButtonKind.SECONDARY,RoyalIcon.HISTORY) {
                    host.push(CourtReviewScreen(host,match.review()))
                },kit.spaced())
                v.archive.lastOrNull()?.let { last ->
                    addView(kit.button("دور قبلی",ButtonKind.SECONDARY){trickReview(last.cards,last.winner,match.names,look.art)})
                }
                return@scaffold
            }
            val bot = match.bots[v.turn]
            val first=v.trick.firstOrNull()?.seat ?: if (v.phase==Phase.PLAY) v.turn else t.leader
            val ruler = if (r.game==TableGame.HOKM || r.game==TableGame.SHALAM && v.contract>0) v.caller else -1
            val take:(()->Unit)?=if(v.phase==Phase.PICKUP && !bot && (!shared || revealed==v.turn))
                ({ if(t===match.table) play(v,TAKE_KITTY) }) else null
            val tableArt=TrickTableView(host,look.art,viewer,v.turn,match.names,match.bots,v.counts,v.trick,v.trump,
                look,motion,(t.leader-r.step+4)%4,first,ruler,match.avatars,v.bySeat,v.phase,r.shalam.packet,take)
            tableColumn.addView(tableArt,kit.spaced(3))
            if(animating) {
                flight=tableArt.flight()
                if(shared || v.phase==Phase.END) {
                    val text=if(v.trick.isEmpty()) "برندهٔ دست • "+match.names[v.turn] else "نوبت "+match.names[v.turn]
                    controls.addView(kit.text(text,TextStyle.HEADING,Royal.goldLight,Gravity.CENTER))
                    return@scaffold
                }
            }
            with(controls) {
            if (bot && shared) {
                addView(kit.text("ربات در حال بازی است…",TextStyle.BODY,Royal.muted,Gravity.CENTER))
                return@scaffold
            }
            if (shared && revealed != v.turn) {
                addView(kit.panel(PanelStyle.RAISED).apply {
                    addView(kit.text("گوشی را به ${match.names[v.turn]} بدهید", TextStyle.TITLE, Royal.goldLight, Gravity.CENTER), kit.spaced())
                    addView(kit.button("آماده‌ام • نمایش ورق‌های من") { revealed = v.turn; host.refresh(); schedule() })
                })
                return@scaffold
            }
            val hand = if (bot) t.view(viewer).hand else v.hand
            val cardAction = v.phase == Phase.PLAY || (!bot && v.phase == Phase.DISCARD)
            val trump = TableDesign.suits.getOrNull(v.trump)
            val mine=viewer
            val ordered=TableDesign.tableOrder(hand,v.trump,look.byRank,arranged[mine].orEmpty())
            fun toolbar()=kit.grid(3,listOf(
                kit.button("ورق و میز",ButtonKind.SECONDARY,height=42) {
                    look.options(ordered,v.trump,pictures={tablePictures(match)}) { list ->
                        if(host.current===this@TableScreen && t===match.table && v.revision==t.revision) {
                            arranged[mine]=list
                            host.refresh()
                        }
                    }
                },
                kit.button(if (look.byRank) "چینش عددی" else "چینش خال", ButtonKind.SECONDARY,height=42) { arranged.remove(viewer); look.sort() },
                kit.button(if (v.last.isNotEmpty()) "دور قبلی" else if (trump!=null) "حکم $trump" else "راهنما",
                    ButtonKind.SECONDARY,height=42) {
                    if (v.last.isNotEmpty()) trickReview(v.last,v.archive.last().winner,match.names,look.art) else kit.dialog("راهنمای میز",
                        "جای شما پایین و یارتان روبه‌رو است. نقطهٔ طلایی ربات و سبز بازیکن محلی است. برای مرتب کردن، ورق را روی دست بکشید. ورق‌های مجاز حاشیهٔ فیروزه‌ای دارند. ورق را نگه دارید تا بزرگ شود. برای بازی، ورق را انتخاب و سپس تأیید کنید." +
                        (trump?.let { " حکم این دور $it است." } ?: ""),null,listOf(DialogAction("بستن"))).show()
                }
            ),4)
            val toolsBelow=(wide || display.heightPixels<=maxOf(640f*display.density,kit.dp(600).toFloat())) && cardAction && !look.large
            if(!toolsBelow) addView(toolbar(),kit.spaced(5))
            val caption = when (v.phase) {
                Phase.PLAY -> "یک ورق را انتخاب و تأیید کنید"
                Phase.PICKUP -> "روی چهار برگ وسط میز بزنید"
                Phase.DISCARD -> "۴ برگ انتخاب کن • برای لغو دوباره بزن"
                Phase.TRUMP -> "خال حکم را انتخاب کنید"
                Phase.AUCTION -> "مزایده • عدد بالاتر یا پاس"
                Phase.ESTIMATE -> v.bid?.let { "یارت گفته ${kit.n(it.first.label())} دست. تو چند دست می‌گیری؟" } ?: "چند دست می‌گیری؟"
                Phase.AGREE -> "تعهد نهایی تیم"
                Phase.END -> ""
            }
            val instruction = when {
                animating && v.trick.isEmpty() -> "برندهٔ دست • "+match.names[v.turn]
                bot -> "نوبت ${match.names[v.turn]}…"
                else -> caption
            }
            val hint = if (trump!=null && (wide || v.last.isNotEmpty())) "  •  حکم $trump" else ""
            addView(kit.text(instruction+hint, TextStyle.BODY_BOLD, Royal.turquoiseLight, Gravity.CENTER,1),kit.spaced(2))
            fun choose(card: Int) {
                if (bot || host.current!==this@TableScreen || t.revision!=v.revision) return
                if(animating) return
                if(v.phase==Phase.DISCARD && !bot && card in v.legal) {
                    if(!discards.remove(card)) {
                        if(discards.size>=v.hand.size-12) { kit.toast("اول یکی از ورق‌های انتخاب‌شده را بردار"); return }
                        discards.add(card)
                    }
                    host.refresh()
                } else if (!cardAction) look.zoom(card)
                else if (card !in v.legal) kit.toast("اگر از خال اول دارید، باید همان خال را بازی کنید.")
                else { selected=card.takeUnless { it==selected }; host.refresh() }
            }
            val handUi = if (!look.large) CourtFan(host,look,ordered,selected,if(cardAction && !bot) v.legal else null,
                motion.dealAt,v.trump,::choose) { list ->
                    if (!bot && t.revision==v.revision && host.current===this@TableScreen) {
                        arranged[mine]=list; host.refresh()
                    }
                }
            else kit.grid(4,ordered.map { card ->
                val valid=cardAction && !bot && card in v.legal
                CourtCardView(host,card,look.art,selected==card || card in discards,valid).apply {
                    isFocusable=true
                    isHapticFeedbackEnabled=look.vibration
                    setOnLongClickListener { look.zoom(card); true }
                    if(cardAction && !bot && !valid) {
                        alpha=.54f
                        contentDescription=TableDesign.spoken(card)+"، غیرمجاز"
                    }
                    if(!bot) setOnClickListener { choose(card) }
                }
            }, 1).apply { layoutDirection=View.LAYOUT_DIRECTION_LTR }
            if(handUi is CourtFan) handUi.marked=discards.toSet()
            handView=handUi
            addView(handUi,kit.spaced(5))
            if ((bot && v.phase!=Phase.PLAY) || v.phase==Phase.PICKUP) return@scaffold
            if(v.phase==Phase.DISCARD) {
                val required=v.hand.size-12
                val ready=discards.size==required
                val label=if(ready) "کنار گذاشتن ${kit.n(required)} برگ" else "انتخاب ${kit.n(discards.size)} از ${kit.n(required)}"
                addView(kit.button(label,ButtonKind.SUCCESS,height=46) {
                    if(host.current===this@TableScreen && t===match.table && v.revision==t.revision &&
                        (!shared || revealed==v.turn) && discards.size==required) {
                        match.discard(v.turn,v.revision,discards.toList())
                        discards.clear()
                        arranged.clear()
                        changed()
                    }
                }.apply { isEnabled=ready; tag="discard" })
                if(toolsBelow)addView(toolbar(),kit.spaced(4))
                return@scaffold
            }
            if (cardAction) {
                fun practiceTip()=kit.button("پیشنهاد تمرینی",ButtonKind.GHOST,height=42) {
                    val hint=SeatStrategy.choose(v,Skill.STRONG)
                    val why=when {
                        v.legal.size==1 -> "فقط همین ورق مجاز است."
                        v.phase==Phase.DISCARD -> "برای نگه داشتن ورق‌های قوی‌تر، ورق کم‌هزینه‌تر را کنار بگذارید."
                        v.trick.isEmpty() -> "برای آغاز، ورق‌های بالاتری را که هنوز دیده نشده‌اند در نظر بگیرید."
                        else -> "خال آغاز و قدرت ورق یار را در نظر بگیرید و اگر ممکن است با ورق ضعیف‌تر ببرید."
                    }
                    kit.dialog(TableDesign.spoken(hint),why,CourtCardView(host,hint,look.art,limit=128),
                        listOf(DialogAction("بستن"))).show()
                }
                if(match.practice && !shared && !wide) addView(practiceTip().apply{isEnabled=!bot;alpha=if(bot).4f else 1f})
                if(match.practice && !shared && wide) addView(practiceTip().apply{isEnabled=!bot;alpha=if(bot).4f else 1f})
                if(toolsBelow) addView(toolbar(),kit.spaced(5))
                return@scaffold
            }
            }
        }
        if(v.phase!=Phase.PLAY && !(animating && v.phase==Phase.END))return content
        val page=playPage
        playBoard.removeAllViews()
        playBoard.addView(content)
        flight?.let { playBoard.addView(it) }
        val ready=v.phase==Phase.PLAY && !animating && !match.bots[v.turn] && (!shared || revealed==v.turn)
        val label=selected?.takeIf{ready}?.let { "تأیید  "+TableDesign.spoken(it) } ?: "انتخاب ورق"
        chooseButton.apply {
            (getChildAt(0) as TextView).apply {
                text=label
                setTextColor(if(ready) ButtonDrawable.textColor(ButtonKind.SUCCESS) else android.graphics.Color.WHITE)
            }
            contentDescription=label
            if(isEnabled!=ready || !isAttachedToWindow) {
                isEnabled=ready
                animate().cancel()
                scaleX=1f
                scaleY=1f
                val opacity=if(ready)1f else .48f
                if(isAttachedToWindow && settings.general.animations)
                    animate().alpha(opacity).setDuration(220).start()
                else alpha=opacity
            }
        }
        return page
    }
    private fun bidLabel(n: Int) = when (n) { 0 -> "پاس"; match.rules.shalam.maximum+5 -> "شلم"; match.rules.shalam.maximum+10 -> "دبل‌شلم"; else -> kit.n(n) }
}
