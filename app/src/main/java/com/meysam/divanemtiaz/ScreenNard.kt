package com.meysam.divanemtiaz

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View

private fun player(s:Int)=when(s) { 1 -> "سفید"; -1 -> "سیاه"; else -> "قرعهٔ شروع" }
private fun NardGame.label()=when {
    manual -> "داوری"
    rules.practice -> "تمرین"
    rules.mode==NardMode.BOT -> rules.level.title
    else -> "دو نفره"
}
internal fun Screen.nardRow(id:String,game:NardGame):View=kit.listRow(
    kit.iconChip(if(game.complete) RoyalIcon.TROPHY else RoyalIcon.PLAY),
    "تخته نرد • "+game.label()+if(game.complete) " • پایان" else " • ادامه",
    kit.n("سفید ${game.score(1)}   سیاه ${game.score(-1)}   تا ${game.rules.target}")) {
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
        val last=book.ids.asSequence().mapNotNull { runCatching { book.read(it) }.getOrNull() }.firstOrNull { !it.complete }
        if(last!=null) addView(nardRow(last.id,last),kit.spaced())
        addView(kit.grid(2,listOf(
            kit.button("بازی با ربات",icon=RoyalIcon.USER) { begin(NardMode.BOT) },
            kit.button("دو نفره",ButtonKind.SECONDARY,RoyalIcon.PLAYERS) { begin(NardMode.PAIR) }
        )),kit.spaced())
        addView(kit.button("داوری تختهٔ واقعی",ButtonKind.SECONDARY,RoyalIcon.TROPHY) { begin(NardMode.REFEREE) },kit.spaced())
        addView(skillControl(rule.level) { rule=rule.copy(level=it) })
        addView(kit.section("قوانین میز",RoyalIcon.SLIDERS))
        addView(kit.stepperRow("امتیاز پایان",null,rule.target,1,99,1) { rule=rule.copy(target=it) })
        addView(kit.switchRow("داو","دو برابر شدن ارزش دست با پذیرش حریف",rule.doubling) {
            rule=rule.copy(doubling=it); host.refresh()
        })
        if(rule.doubling) addView(kit.switchRow("کرافورد","وقتی یک امتیاز تا برد مانده، فقط یک دست بدون داو است.",rule.crawford) {
            rule=rule.copy(crawford=it)
        })
        addView(kit.switchRow("تمرین","پیشنهاد حرکت در بازی دیجیتال",rule.practice) { rule=rule.copy(practice=it) })
        addView(kit.section("راهنمای بازی",RoyalIcon.RULES))
        addView(kit.text("تاس بزرگ‌تر شروع می‌کند و هر دو عدد را بازی می‌کند. مهره را بکشید یا ابتدا مبدأ و سپس مقصد را لمس کنید. مهرهٔ روی بار اول وارد می‌شود. اگر هر دو تاس قابل بازی باشند باید هر دو را مصرف کنید. اگر فقط یکی قابل استفاده باشد، تاس بزرگ‌تر اولویت دارد. برای خروج، همهٔ مهره‌ها را به شش خانهٔ آخر برسانید."))
        addView(kit.text("اگر حریف هنوز مهره‌ای خارج نکرده، برد مارس است. اگر علاوه بر آن در زمین خانگی برنده یا روی بار مهره داشته باشد، برد مارس اکبر است.",TextStyle.LABEL,Royal.goldLight))
    }
}

private class NardPlay(host:MainActivity,private val game:NardGame):PlayScreen(host) {
    override val rotateTable get() = !game.manual
    private val prefs=host.repo.store
    private val book=NardBook(prefs)
    private var blue=prefs.get("nard_blue")=="1"
    private var sound=prefs.get("nard_sound")=="1"
    private var vibrate=prefs.get("nard_vibrate")=="1"
    private var ruby=prefs.get("nard_dice")=="1"
    private var tray:View?=null
    private val impact=Runnable {
        if(host.current===this && host.adForeground) {
            audio.tick()
            if(vibrate) tray?.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }
    private val audio=GameSounds { sound }
    private val bot=BotTurn()
    private val handler=Handler(Looper.getMainLooper())
    private var hint:String?=null
    private var stake=1
    private val auto get()=game.rules.mode==NardMode.BOT && game.actor== -1 && game.winner==0
    private var motion:PlayMotion?=null
    private var path:CheckerFlight?=null
    private val tempo get()=if(settings.general.animations) TableLook(this).duration else 0
    private fun update(seq:Int,move:NardMove?=null,roll:Boolean=false,action:()->Unit) {
        if(host.current!==this || seq!=game.revision || motion?.running==true) return
        val old=game.board
        val actor=game.turn
        action()
        path=move?.let { CheckerFlight(old,actor,it) }
        motion=when {
            roll -> PlayMotion(4*tempo)
            move!=null -> PlayMotion(if(path?.hit==true) 2*tempo else tempo*3/2)
            else -> null
        }
        hint=null
        book.save(game)
        handler.removeCallbacks(impact)
        host.refresh()
        if(roll && (motion?.duration?:0)>0) {
            val ms=requireNotNull(motion).duration.toLong()
            handler.postDelayed(impact,ms/3)
            handler.postDelayed(impact,2*ms/3)
            handler.postDelayed(impact,ms)
        } else audio.tick()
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
            when {
                game.offered -> update(seq) { game.reply(seq,b.pip(-1)<b.pip(1)*1.35+6) }
                game.canOffer && b.pip(-1)+20<b.pip(1) -> update(seq) { game.offer(seq) }
                game.canRoll -> update(seq,roll=true) { game.roll(seq) }
                else -> suggest(true)
            }
        }
    }
    private fun schedule() {
        handler.removeCallbacks(reply)
        if(auto) handler.postDelayed(reply,550L+(motion?.duration?:0))
    }
    override fun onShow()=schedule()
    override fun onForeground()=schedule()
    override fun onHide() { handler.removeCallbacks(impact); handler.removeCallbacks(reply); bot.cancel(); audio.release() }
    private fun describe(m:NardMove):String {
        val src=if(m.from==25) "بار" else kit.n(m.from)
        val dest=if(m.to==0) "خروج" else kit.n(m.to)
        return "$src به $dest • تاس ${kit.n(m.die)}"
    }

    override fun build():View {
        val g=game
        val seq=g.revision
        val caption=if(g.protectedGame) "کرافورد • بدون داو" else g.label()+" • تا "+kit.n(g.rules.target)
        return scaffold("تخته نرد",caption) {
            val metrics=host.resources.displayMetrics
            val wide=!g.manual && metrics.widthPixels>metrics.heightPixels && metrics.widthPixels>=kit.dp(560)
            val controls=if(wide) kit.vertical() else this
            val board=if(wide) kit.vertical() else this
            if(wide) addView(kit.horizontal(Gravity.TOP).apply {
                val boardWidth=minOf((metrics.heightPixels-kit.dp(86))*390/318,
                    (metrics.widthPixels-kit.dp(44))*55/100)
                addView(board,android.widget.LinearLayout.LayoutParams(maxOf(kit.dp(245),boardWidth),-2))
                addView(kit.hgap(12))
                addView(kit.weight(controls))
            })
            controls.addView(kit.grid(2,listOf(1,-1).map { s ->
                kit.panel(if(g.actor==s && g.winner==0 || g.winner==s) PanelStyle.SELECTED else PanelStyle.FLAT,7).apply {
                    addView(kit.text(player(s)+"   "+kit.n(g.score(s)),TextStyle.HEADING,Royal.goldLight,Gravity.CENTER))
                    if(!g.manual) addView(kit.text("پیپ "+kit.n(g.board.pip(s))+" • بار "+kit.n(g.board.bar(s)),TextStyle.LABEL,Royal.ivory,Gravity.CENTER))
                }
            }),kit.spaced(6))
            val moves=if(auto) emptyList() else g.moves
            if(!g.manual) board.addView(NardBoard(host,g,blue,moves,motion,path) { move -> update(seq,move) { g.play(seq,move) } },kit.spaced(6))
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
                        addView(kit.grid(3,listOf("عادی","مارس","مارس اکبر").mapIndexed { i,title ->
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
                        g.passed -> "حرکت دیگری ممکن نبود • نوبت "+player(g.turn)
                        else -> "نوبت "+player(g.turn)
                    }
                    addView(kit.text(msg,TextStyle.BODY_BOLD,Royal.goldLight,Gravity.CENTER))
                    if(g.lastRoll.isNotEmpty()) addView(NardDice(host,g.lastRoll,g.dice,
                        if(path==null) motion else null,ruby).also { tray=it },kit.spaced(5))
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
                            if(g.rules.practice) addView(kit.button(hint?:"پیشنهاد حرکت",ButtonKind.SECONDARY) { suggest(false) })
                            addView(kit.grid(2,moves.map { move ->
                                kit.button(describe(move),ButtonKind.SECONDARY,height=44) { update(seq,move) { g.play(seq,move) } }
                            }))
                        }
                    }
                }
            }
            if(!g.manual) addView(kit.grid(2,listOf(
                kit.button(if(blue) "میز سبز" else "میز لاجوردی",ButtonKind.GHOST) {
                    blue=!blue; prefs.write(mapOf("nard_blue" to if(blue) "1" else "0")); host.refresh()
                },
                kit.button(if(sound) "قطع صدا" else "پخش صدا",ButtonKind.GHOST) {
                    sound=!sound; prefs.write(mapOf("nard_sound" to if(sound) "1" else "0")); host.refresh()
                },
                kit.button(if(ruby) "تاس عاجی" else "تاس یاقوتی",ButtonKind.GHOST) {
                    ruby=!ruby; prefs.write(mapOf("nard_dice" to if(ruby) "1" else "0")); host.refresh()
                },
                kit.button(if(vibrate) "قطع لرزش" else "لرزش تاس",ButtonKind.GHOST) {
                    vibrate=!vibrate; prefs.write(mapOf("nard_vibrate" to if(vibrate) "1" else "0")); host.refresh()
                }
            )))
            }
        }
    }
}
