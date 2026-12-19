package com.meysam.divanemtiaz

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View


private fun NardGame.label()=when {
    manual -> "داوری"
    rules.practice -> "تمرین"
    rules.mode==NardMode.BOT -> rules.level.title
    else -> "دو نفره"
}
internal fun Screen.nardRow(id:String,game:NardGame):View=kit.listRow(
    kit.iconChip(if(game.complete) RoyalIcon.TROPHY else RoyalIcon.PLAY),
    "تخته نرد • "+game.label()+if(game.complete) " • پایان" else " • ادامه",
    kit.n("${game.rules.first} ${game.score(1)}   ${game.rules.second} ${game.score(-1)}   تا ${game.rules.target}")) {
    val data=runCatching { NardBook(host.repo.store).read(id) }.getOrNull()
    if(data!=null) host.push(NardPlay(host,data)) else kit.toast("امکان خواندن مسابقه نبود")
}

class NardSetup(host:MainActivity):PlayScreen(host) {
    private var rule=NardRules()
    private val book=NardBook(host.repo.store)
    private fun begin(mode:NardMode) {
        val r=rule.copy(mode=mode,practice=mode!=NardMode.REFEREE && rule.practice)
        fun start() {
            val game=NardGame(r)
            book.save(game)
            host.push(NardPlay(host,game))
        }
        Gate.open(this,if(mode==NardMode.REFEREE) "referee.nard" else "play.nard") {
            if(mode==NardMode.BOT) Gate.open(this,r.level.key) { start() } else start()
        }
    }
    override fun build():View=scaffold("تخته نرد","مسابقهٔ امتیازی • سفید از ۲۴ به ۱") {
        if (!BoardNetwork.available()) addView(browserConnectNotice(), kit.spaced())
        val last=book.ids.asSequence().mapNotNull { runCatching { book.read(it) }.getOrNull() }.firstOrNull { !it.complete }
        if(last!=null) addView(nardRow(last.id,last),kit.spaced())
        addView(kit.grid(2,listOf(
            kit.button("بازی با ربات",icon=RoyalIcon.USER) { begin(NardMode.BOT) },
            kit.button("دو نفره",ButtonKind.SECONDARY,RoyalIcon.PLAYERS) { begin(NardMode.PAIR) }
        )),kit.spaced())
        addView(kit.button("داوری تختهٔ واقعی",ButtonKind.SECONDARY,RoyalIcon.TROPHY) { begin(NardMode.REFEREE) },kit.spaced())
        addView(kit.button("جام تخته نرد",ButtonKind.SECONDARY,RoyalIcon.LEAGUE) { host.push(NardCupList(host,rule)) },kit.spaced())
        addView(kit.button("تمرین گام‌به‌گام",ButtonKind.GHOST,RoyalIcon.RULES) { host.push(NardTraining(host)) })
        addView(skillControl(rule.level) { rule=rule.copy(level=it) })
        addView(kit.button("طراحی میز",ButtonKind.SECONDARY,RoyalIcon.SLIDERS) { host.push(NardStudio(host)) })
        addView(kit.grid(2,listOf(true,false).map { first ->
            val name=if(first) rule.first else rule.second
            val avatar=if(first) rule.avatar1 else rule.avatar2
            kit.horizontal().apply {
                addView(kit.avatar(avatar,39).apply { setOnClickListener {
                    avatarPicker(avatar) {
                        rule=if(first) rule.copy(avatar1=it) else rule.copy(avatar2=it)
                        host.refresh()
                    }
                } })
                addView(kit.weight(kit.button(name,ButtonKind.GHOST) {
                    kit.textPrompt("نام بازیکن",name) {
                        val value=it.trim().take(22)
                        if(value.isNotEmpty()) {
                            rule=if(first) rule.copy(first=value) else rule.copy(second=value)
                            host.refresh()
                        }
                    }
                }))
            }
        }))
        addView(kit.section("قوانین میز",RoyalIcon.SLIDERS))
        addView(kit.grid(2,listOf(false,true).map { local ->
            kit.button(if(local) "ایرانی" else "بین‌المللی",
                if(local==rule.holdHomeHits) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                rule=rule.copy(holdHomeHits=local,triple=!local,doubling=false,traditional=local)
                host.refresh()
            }
        }))
        if(rule.holdHomeHits) addView(kit.text("برندهٔ قرعه دوباره تاس می‌ریزد. مهره‌ای که در خانهٔ خودی می‌زند تا پایان نوبت می‌ماند. اگر تاس بزرگ مهرهٔ تنها را خارج می‌کند، با تاس کوچک آن را جلو نبرید.",TextStyle.LABEL))
        addView(kit.switchRow("مارس اکبر سه‌امتیازی","در حالت خاموش، مارس و مارس اکبر هر دو دو امتیاز دارند.",rule.triple) {
            rule=rule.copy(triple=it)
        })
        addView(kit.stepperRow("امتیاز پایان",null,rule.target,1,99,1) { rule=rule.copy(target=it) })
        addView(kit.switchRow("داو","دو برابر شدن ارزش دست با پذیرش حریف",rule.doubling) {
            rule=rule.copy(doubling=it); host.refresh()
        })
        if(rule.doubling) addView(kit.switchRow("کرافورد","وقتی یک امتیاز تا برد مانده، فقط یک دست بدون داو است.",rule.crawford) {
            rule=rule.copy(crawford=it)
        })
        addView(kit.switchRow("تمرین","پیشنهاد حرکت در بازی دیجیتال",rule.practice) { rule=rule.copy(practice=it) })
        if(BoardNetwork.available()) {
            addView(kit.section("دو گوشی • وای‌فای محلی",RoyalIcon.PLAYERS))
            addView(kit.grid(2,listOf(
                kit.button("ساخت میز") { Gate.open(this@NardSetup,"play.nard") {
                    val game=NardGame(rule.copy(mode=NardMode.PAIR,practice=false))
                    book.save(game); BoardNetwork.hostNard(host,game)
                } },
                kit.button("اسکن کد میز",ButtonKind.SECONDARY) { Gate.open(this@NardSetup,"play.nard") { BoardNetwork.joinNard(host) } }
            )))
        }
        addView(kit.section("راهنمای بازی",RoyalIcon.RULES))
        addView(kit.text((if(rule.traditional) "برندهٔ قرعه دوباره تاس می‌ریزد. " else "تاس بزرگ‌تر شروع می‌کند و هر دو عدد را بازی می‌کند. ")+"مهره را بکشید یا ابتدا مبدأ و سپس مقصد را لمس کنید. مهرهٔ روی بار اول وارد می‌شود. اگر هر دو تاس قابل بازی باشند باید هر دو را مصرف کنید. اگر فقط یکی قابل استفاده باشد، تاس بزرگ‌تر اولویت دارد. برای خروج، همهٔ مهره‌ها را به شش خانهٔ آخر برسانید."))
        addView(kit.text("اگر حریف هنوز مهره‌ای خارج نکرده، برد مارس است. اگر علاوه بر آن در زمین خانگی برنده یا روی بار مهره داشته باشد، برد مارس اکبر است.",TextStyle.LABEL,Royal.goldLight))
    }
}

internal class NardPlay(host:MainActivity,private val game:NardGame):PlayScreen(host) {
    override val rotateTable get() = !game.manual
    private val prefs=host.repo.store
    private val book=NardBook(prefs)
    private fun player(s:Int)=if(s==1) game.rules.first else game.rules.second
    private var finish=NardFinish(prefs)
    private var focus=false
    private var tray:View?=null
    private val audio=NardAudio(host)
    private var cue=""
    private val impact=Runnable {
        if(host.current===this && host.adForeground) {
            if(finish.get("vibrate")==1) tray?.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            if(cue.isNotEmpty()) audio.play(cue)
        }
    }
    private val bot=BotTurn()
    private val handler=Handler(Looper.getMainLooper())
    private var hint:String?=null
    private var stake=1
    private val auto get()=game.rules.mode==NardMode.BOT && game.actor== -1 && game.winner==0
    private var motion:PlayMotion?=null
    private var path:CheckerFlight?=null
    private val tempo get()=if(settings.general.animations) finish.speed else 0
    private val shake=NardShake(host) {
        if(host.current===this && host.adForeground && !auto && game.canRoll && !kit.hasOpenDialogs()) {
            val rev=game.revision
            update(rev,roll=true) { game.roll(rev) }
        }
    }
    private fun update(seq:Int,move:NardMove?=null,roll:Boolean=false,release:Pair<Float,Float>?=null,action:()->Unit) {
        if(host.current!==this || seq!=game.revision || motion?.running==true) return
        val old=game.board
        val actor=game.turn
        action()
        path=move?.let { CheckerFlight(old,actor,it,release) }
        motion=when {
            roll -> PlayMotion(4*tempo)
            move!=null -> PlayMotion(if(path?.hit==true) 2*tempo else tempo*3/2)
            else -> null
        }
        hint=null
        book.save(game)
        handler.removeCallbacks(impact)
        host.refresh()
        val ms=motion?.duration?.toLong()?:0L
        val sounds=finish.get("sound")==1
        if(roll && finish.get("rollSound",finish.get("sound"))==1) audio.play("roll")
        cue=when {
            !sounds -> ""
            game.winner!=0 -> "win"
            path?.hit==true -> "hit"
            move?.to==0 -> "off"
            move!=null && actor!=game.turn -> "turn"
            move!=null -> "land"
            else -> ""
        }
        if(move!=null || roll || cue.isNotEmpty()) handler.postDelayed(impact,
            if(roll) ms*2/5 else if(path?.hit==true) ms/2 else ms)
        schedule()
    }
    private fun suggest(apply:Boolean) {
        val seq=game.revision
        val p=game.board
        val s=game.turn
        val dice=game.dice
        val moves=game.moves
        if(moves.isEmpty()) return
        bot.think(0,{ time,stop ->
            moves.indexOf(NardStrategy.choose(p,s,dice,if(apply) game.rules.level else Skill.STRONG,time,stop))
        }) { index ->
            if(host.current===this && game.revision==seq && host.adForeground) {
                val move=moves[index.coerceIn(moves.indices)]
                if(apply) update(seq,move) { game.play(seq,move) }
                else { hint=describe(move); host.refresh() }
            }
        }
    }
    private val reply=Runnable {
        if(host.current===this && host.adForeground && auto) {
            val seq=game.revision
            val b=game.board
            val away=game.rules.target-game.score(-1)
            when {
                game.offered -> update(seq) { game.reply(seq,NardStrategy.cubeAction(b,-1,true,away,game.cube)) }
                game.canOffer && NardStrategy.cubeAction(b,-1,false,away,game.cube) -> update(seq) { game.offer(seq) }
                game.canRoll -> update(seq,roll=true) { game.roll(seq) }
                else -> suggest(true)
            }
        }
    }
    private fun schedule() {
        handler.removeCallbacks(reply)
        if(auto) handler.postDelayed(reply,550L+(motion?.duration?:0))
    }
    override fun onShow() {
        finish=NardFinish(prefs)
        if(!game.manual && finish.get("shake")==1) shake.start()
        schedule()
    }
    override fun onBack():Boolean {
        if(!focus) return false
        focus=false
        host.refresh()
        return true
    }
    override fun onForeground()=schedule()
    override fun onHide() { shake.stop(); handler.removeCallbacks(impact); handler.removeCallbacks(reply); bot.cancel(); audio.release() }
    private fun describe(m:NardMove):String {
        val src=if(m.from==25) "بار" else kit.n(m.from)
        val dest=if(m.to==0) "خروج" else kit.n(m.to)
        return "$src به $dest • تاس ${kit.n(m.die)}"
    }

    override fun build():View {
        val g=game
        val seq=g.revision
        val caption=if(g.protectedGame) "کرافورد • بدون داو" else g.label()+" • تا "+kit.n(g.rules.target)
        finish=NardFinish(prefs)
        val info=caption+" • دور "+kit.n(g.round)+if(g.rules.doubling) " • داو ×"+kit.n(g.cube) else ""
        val actions=if(g.manual) emptyList() else listOf(
            kit.iconButton(RoyalIcon.SLIDERS,"طراحی میز") { host.push(NardStudio(host)) },
            kit.chip("تمام‌صفحه",false) { focus=true; host.refresh() })
        fun layout(body:android.widget.LinearLayout.()->Unit):View {
            if(!focus) return scaffold("تخته نرد",info,actions=actions,content=body)
            return kit.vertical().apply { setPadding(kit.dp(3),kit.dp(3),kit.dp(3),kit.dp(3)); body() }
        }
        return layout {
            if(finish.background!=0) setBackgroundColor(finish.background)
            val metrics=host.resources.displayMetrics
            val wide=!g.manual && metrics.widthPixels>metrics.heightPixels && metrics.widthPixels>=kit.dp(560)
            val controls=if(wide) kit.vertical() else this
            val board=if(wide) kit.vertical() else this
            if(wide) addView(kit.horizontal(Gravity.TOP).apply {
                val boardWidth=minOf((metrics.heightPixels-kit.dp(if(focus) 14 else 105))*448/(if(finish.depth) 304 else 320),
                    metrics.widthPixels-kit.dp(if(focus) 234 else 270))
                addView(board,android.widget.LinearLayout.LayoutParams(maxOf(kit.dp(245),boardWidth),-2))
                addView(kit.hgap(12))
                addView(kit.weight(controls))
            })
            controls.addView(kit.grid(2,listOf(1,-1).map { s ->
                kit.panel(if(g.actor==s && g.winner==0 || g.winner==s) PanelStyle.SELECTED else PanelStyle.FLAT,7).apply {
                    addView(kit.horizontal(Gravity.CENTER).apply {
                        if(!wide || metrics.widthPixels>kit.dp(820)) addView(kit.avatar(if(s==1) g.rules.avatar1 else g.rules.avatar2,if(wide) 22 else 30))
                        addView(kit.text(" "+player(s)+"   "+kit.n(g.score(s)),TextStyle.HEADING,Royal.goldLight,Gravity.CENTER,1))
                    })
                    if(!g.manual) addView(kit.text("پیپ "+kit.n(g.board.pip(s))+" • بار "+kit.n(g.board.bar(s)),TextStyle.LABEL,Royal.ivory,Gravity.CENTER))
                    if(!g.manual) addView(kit.text("خروج "+kit.n(g.board.off(s)),TextStyle.CAPTION,Royal.muted,Gravity.CENTER))
                }
            }),kit.spaced(6))
            val moves=if(auto) emptyList() else g.moves
            if(!g.manual) board.addView(NardBoard(host,g,finish,moves,motion,path) { move,release ->
                update(seq,move,release=release) { g.play(seq,move) }
            }.also { tray=it },kit.spaced(6))
            with(controls) {
            when {
                g.winner!=0 -> {
                    val result=if(g.complete) "قهرمان" else "برندهٔ دست"
                    addView(kit.text(result+" • "+player(g.winner)+" • "+kit.n(g.points)+" امتیاز",TextStyle.TITLE,Royal.goldLight,Gravity.CENTER),kit.spaced())
                    if(!g.complete) addView(kit.button("دست بعد") { update(seq) { stake=1; g.next(seq) } })
                }
                g.manual -> {
                    if(g.rules.doubling && !g.protectedGame) addView(kit.chipRail(NardGame.cubes.map { n ->
                        kit.chip("×"+kit.n(n),n==stake) { stake=n; host.refresh() }
                    },NardGame.cubes.indexOf(stake)))
                    for(s in listOf(1,-1)) {
                        addView(kit.section("برد "+player(s),RoyalIcon.TROPHY))
                        addView(kit.grid(if(g.rules.triple) 3 else 2,listOf("عادی","مارس","مارس اکبر").take(if(g.rules.triple) 3 else 2).mapIndexed { i,title ->
                            kit.button(title,ButtonKind.SECONDARY) {
                                kit.confirm("ثبت نتیجه",player(s)+" • "+title+" • "+kit.n(stake*(i+1))+" امتیاز") {
                                    update(seq) { g.referee(seq,s,i+1,stake) }
                                }
                            }
                        }))
                    }
                }
                else -> {
                    val msg=when {
                        g.offered -> "پیشنهاد داو برای "+player(g.actor)
                        g.turn==0 -> "هر بازیکن یک تاس می‌اندازد"
                        g.openingDecided -> "برندهٔ قرعه • "+player(g.turn)
                        g.passed -> "حرکت دیگری ممکن نبود • نوبت "+player(g.turn)
                        else -> "نوبت "+player(g.turn)
                    }
                    addView(kit.text(msg,TextStyle.BODY_BOLD,Royal.goldLight,Gravity.CENTER))
                    if(g.lastRoll.isNotEmpty() && !focus) addView(kit.text(
                        if(g.openingDecided) "برای شروع، دوباره تاس بریزید" else if(g.dice.isEmpty()) "تاس‌های نوبت قبل" else "باقی‌مانده   "+g.dice.joinToString("  •  ") { kit.n(it) },
                        TextStyle.LABEL,Royal.ivory,Gravity.CENTER))
                    when {
                        auto -> addView(kit.text("نوبت ربات",TextStyle.LABEL,Royal.muted,Gravity.CENTER))
                        g.offered -> addView(kit.grid(2,listOf(
                            kit.button("پذیرش") { update(seq) { g.reply(seq,true) } },
                            kit.button("واگذاری دست",ButtonKind.SECONDARY) { update(seq) { g.reply(seq,false) } }
                        )))
                        g.canRoll -> {
                            addView(kit.button(if(g.turn==0) "تاس آغاز" else "ریختن تاس") { update(seq,roll=true) { g.roll(seq) } })
                            if(g.canOffer) addView(kit.button("پیشنهاد داو",ButtonKind.SECONDARY) { update(seq) { g.offer(seq) } })
                        }
                        else -> {
                            if(g.rules.practice && hint!=null) {
                                val chosen=moves.firstOrNull { describe(it)==hint }
                                if(chosen!=null) addView(kit.text(kit.n(NardCoach.explain(g.board,g.turn,chosen)),TextStyle.LABEL))
                            }
                            if(g.rules.practice) addView(kit.button(hint?:"پیشنهاد حرکت",ButtonKind.SECONDARY) { suggest(false) })
                            if(!focus) addView(kit.grid(2,moves.map { move ->
                                kit.button(describe(move),ButtonKind.SECONDARY,height=44) { update(seq,move) { g.play(seq,move) } }
                            }))
                        }
                    }
                }
            }
            if(focus) addView(kit.text(info,TextStyle.LABEL,Royal.ivory,Gravity.CENTER))
            if(focus) addView(kit.button("بازگشت به نمای عادی",ButtonKind.GHOST,height=40) {
                focus=false; host.refresh()
            }) else if(!g.manual) {
                addView(kit.button("طراحی میز",ButtonKind.GHOST,RoyalIcon.SLIDERS) { host.push(NardStudio(host)) })
                if(BoardNetwork.available() && g.rules.mode==NardMode.PAIR && !g.complete)
                    addView(kit.button("ادامه روی دو گوشی",ButtonKind.SECONDARY) { BoardNetwork.hostNard(host,g) })
                if(g.revision>0) addView(kit.button("مرور حرکت‌ها",ButtonKind.SECONDARY) { host.push(NardReplay(host,g)) })
            }
            }
        }
    }
}

private class NardReplay(host:MainActivity,private val source:NardGame):PlayScreen(host) {
    private var frame=source.revision
    override fun build():View {
        val g=source.replay(frame)
        return scaffold("مرور حرکت‌ها","دور "+kit.n(g.round)+" • "+kit.n(frame)+" از "+kit.n(source.revision)) {
            addView(NardBoard(host,g,NardFinish(host.repo.store),emptyList(),null,null) { _,_ -> })
            addView(kit.grid(2,listOf(-1,1).map { d ->
                kit.button(if(d<0) "قبلی" else "بعدی",ButtonKind.SECONDARY) {
                    frame=(frame+d).coerceIn(0,source.revision); host.refresh()
                }
            }))
            if((source.complete || source.rules.practice) && frame<source.revision && g.dice.isNotEmpty()) {
                val event=source.segment(frame).first()
                val move=g.moves.firstOrNull { 1000+it.from*10+it.die==event }
                if(move!=null) {
                    val best=NardStrategy.choose(g.board,g.turn,g.dice,Skill.STRONG,15)
                    fun line(label:String,m:NardMove) {
                        val src=if(m.from==25) "بار" else kit.n(m.from)
                        val dest=if(m.to==0) "خروج" else kit.n(m.to)
                        addView(kit.text("$label • $src به $dest",TextStyle.LABEL_BOLD,Royal.goldLight))
                        addView(kit.text(kit.n(NardCoach.explain(g.board,g.turn,m)),TextStyle.LABEL))
                    }
                    line("حرکت ثبت‌شده",move)
                    if(move!=best) line("پیشنهاد ربات حرفه‌ای",best)
                }
            }
            addView(kit.button("شروع مسابقه",ButtonKind.GHOST) { frame=0; host.refresh() })
        }
    }
}

private class NardStudio(host:MainActivity):PlayScreen(host) {
    override fun build():View=scaffold("طراحی میز","پیش‌نمایش زنده • ذخیرهٔ خودکار") {
        val f=NardFinish(host.repo.store)
        if(f.background!=0) setBackgroundColor(f.background)
        addView(NardBoard(host,NardGame(NardRules()),f,emptyList(),null,null,true) { _,_ -> },kit.spaced(4))
        fun strip(title:String,k:String,values:List<String>,now:Int) {
            addView(kit.text(title,TextStyle.LABEL,Royal.goldLight))
            addView(kit.chipRail(values.mapIndexed { i,name ->
                val key=NardFinish.key(k,i)
                val locked=key!=null && !ProState.access(key).allowed
                kit.chip(name+if(locked) " • Pro" else "",i==now) {
                    fun choose() {
                        if(k=="light" && i==f.dark || k=="dark" && i==f.light) kit.toast("دو طرح متفاوت انتخاب کنید")
                        else { f.set(k,i); host.refresh() }
                    }
                    if(key!=null) Gate.open(this@NardStudio,key) { choose() } else choose()
                }
            },now),kit.spaced(4))
        }
        strip("تخته","board",NardFinish.boards,f.board)
        strip("مهرهٔ اول","light",NardFinish.pieces,f.light)
        strip("مهرهٔ دوم","dark",NardFinish.pieces,f.dark)
        strip("تاس","dice",NardFinish.dice,f.die)
        strip("کیفیت","quality",listOf("اقتصادی","متعادل","خیره‌کننده"),f.quality)
        strip("سرعت","speed",listOf("بدون حرکت","سریع","طبیعی","آهسته"),f.get("speed",2))
        strip("سایه","shadow",listOf("خاموش","کم","متوسط","زیاد"),f.shadow)
        strip("نور راهنما","glow",listOf("فیروزه‌ای","طلایی","سبز","آبی"),f.get("glow"))
        strip("زمینه","bg",listOf("پوسته","شب","جنگل","آلبالو"),f.get("bg"))
        fun toggle(k:String,title:String,v:Boolean) {
            addView(kit.switchRow(title,null,v) { f.set(k,if(it) 1 else 0); host.refresh() })
        }
        toggle("mirror","خانهٔ یک سمت چپ",f.mirror)
        toggle("depth","نمای عمق‌دار",f.depth)
        toggle("guides","مسیر حرکت",f.guides)
        toggle("rollSound","صدای تاس",f.get("rollSound",f.get("sound"))==1)
        toggle("sound","صدای مهره و نوبت",f.get("sound")==1)
        toggle("vibrate","لرزش",f.get("vibrate")==1)
        if(NardShake(host) {}.available) toggle("shake","پرتاب با دو تکان در بازی تک‌گوشی",f.get("shake")==1)
    }
}

private class NardTraining(host:MainActivity):PlayScreen(host) {
    private var index=0
    private var lesson=NardLesson.openings.first().reset()
    private var note=""
    private var motion:PlayMotion?=null
    private var flight:CheckerFlight?=null
    private fun start(at:Int) {
        index=at
        lesson=NardLesson.openings[index].reset()
        note=""
        motion=null
        flight=null
        host.refresh()
    }
    override fun build():View=scaffold("تمرین گام‌به‌گام",kit.n("درس ${index+1} از ${NardLesson.openings.size} • تاس آموزشی ثابت")) {
        val l=lesson
        val style=NardFinish(host.repo.store)
        addView(kit.text(if(l.solved) "خانه بسته شد" else l.clue,TextStyle.HEADING,Royal.goldLight,Gravity.CENTER))
        addView(NardBoard(host,l.g,style,l.choices,motion,flight) { m,release ->
            val old=l.g.board
            if(l.tryMove(m)) {
                note=if(l.solved) l.reason else "حالا با تاس باقی‌مانده مهرهٔ دوم را به همان خانه برسانید."
                motion=PlayMotion(if(settings.general.animations) style.speed else 0)
                flight=CheckerFlight(old,1,m,release)
            } else note="این حرکت مجاز است، ولی هدف این درس بستن خانهٔ "+kit.n(l.target)+" است."
            host.refresh()
        },kit.spaced())
        addView(kit.text(note.ifEmpty { "سفید هستید. خانهٔ یک پایین و کنار سینی خروج سفید است. ابتدا مهره و سپس خانهٔ مقصد را لمس کنید." }))
        if(!l.solved) addView(kit.button("راهنمای این حرکت",ButtonKind.SECONDARY) {
            val m=l.choices.first { it.to==l.target }
            note=kit.n("خانهٔ ${m.from} را با تاس ${m.die} به خانهٔ ${m.to} برسانید.")
            host.refresh()
        }) else addView(kit.button(if(index+1<NardLesson.openings.size) "درس بعدی" else "پایان آموزش") {
            if(index+1<NardLesson.openings.size) start(index+1) else host.pop()
        })
        addView(kit.button("تکرار درس",ButtonKind.GHOST) { start(index) })
    }
}
