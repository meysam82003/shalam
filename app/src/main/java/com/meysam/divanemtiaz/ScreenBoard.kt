package com.meysam.divanemtiaz

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

internal fun PlayScreen.boardView(board: LineBoard, active: Boolean, play: (Int) -> Unit): View {
    val kind = board.kind
    val options = board.legal()
    val seq = board.revision
    return kit.panel(PanelStyle.RAISED, 5).apply {
        val message = when (board.result) {
            0 -> "مساوی"
            null -> if (board.turn == 1) "نوبت دایره" else "نوبت ضربدر"
            1 -> "دایره برنده شد"
            else -> "ضربدر برنده شد"
        }
        addView(kit.text(message, TextStyle.HEADING, Royal.goldLight, Gravity.CENTER), kit.spaced())
        addView(kit.grid(kind.width, List(kind.width * kind.height) { p ->
            val to = if (kind == BoardKind.FOUR) options.firstOrNull { it % kind.width == p % kind.width }
                else p.takeIf { it in options }
            val player = board.cell(p)
            val label = when (player) { 1 -> "●"; 2 -> "×"; else -> if (p in options) "·" else "" }
            val tint = when (player) { 1 -> Royal.turquoiseLight; 2 -> Royal.goldLight; else -> Royal.muted }
            kit.text(label, if (kind == BoardKind.THREE) TextStyle.DISPLAY else TextStyle.NUMBER_L, tint, Gravity.CENTER).apply {
                background = PanelDrawable(kit.density, if (player == 0) PanelStyle.FLAT else PanelStyle.SELECTED, 8f)
                minimumHeight = kit.dp(when (kind) { BoardKind.THREE -> 76; BoardKind.FOUR -> 42; else -> 36 })
                contentDescription = "ردیف ${kit.n(p / kind.width + 1)} ستون ${kit.n(p % kind.width + 1)} " +
                    when (player) { 1 -> "دایره"; 2 -> "ضربدر"; else -> "خالی" }
                if (active && to != null) setOnClickListener {
                    if (board.revision == seq && host.current === this@boardView) play(to)
                }
            }
        }, 3))
        if (kind == BoardKind.FLIP) addView(kit.text("●  ${kit.n(board.count(1))}      ×  ${kit.n(board.count(2))}", TextStyle.HEADING, Royal.ivory, Gravity.CENTER))
    }
}

private val BoardKind.startKey get() = "board." + name.lowercase()

class BoardSetup(host: MainActivity, private val kind: BoardKind) : PlayScreen(host) {
    private var skill=Skill.NORMAL
    override fun build(): View = scaffold(kind.title, kind.guide) {
        addView(skillControl(skill) { skill=it },kit.spaced())
        for (bot in listOf(true, false)) {
            val label = if (bot) "بازی با ربات" else "دو نفر روی یک گوشی"
            val key = kind.name + if (bot) "_bot" else "_pair"
            val prefs = host.getSharedPreferences("divan_board_v1", Context.MODE_PRIVATE)
            val snapshot = prefs.getString(key, null)
            val old = snapshot?.let { runCatching { LineBoard.restore(it) }.getOrNull() }
            if (old != null && old.kind == kind && old.result == null) {
                addView(kit.button("ادامه • $label", ButtonKind.SUCCESS) { val saved=prefs.getString(key+"_level",null)
                    val previous=Skill.values().find { it.name==saved } ?: Skill.NORMAL
                    host.push(LineGameScreen(host,old,bot,key,previous)) }, kit.spaced())
            }
            addView(kit.button(label) {
                fun start() = Gate.open(this@BoardSetup,kind.startKey) {
                    fun begin() = host.push(LineGameScreen(host, LineBoard(kind), bot, key,skill))
                    if(bot) Gate.open(this@BoardSetup,skill.key) { begin() } else begin()
                }
                if (snapshot != null && old?.result == null) kit.confirm("بازی تازه", "بازی ناتمام همین حالت جایگزین شود؟") { start() }
                else start()
            }, kit.spaced())
            addView(kit.text("برد دایره ${kit.n(prefs.getInt(key + "_1", 0))}  •  برد ضربدر ${kit.n(prefs.getInt(key + "_2", 0))}  •  مساوی ${kit.n(prefs.getInt(key + "_0", 0))}", TextStyle.LABEL, Royal.muted), kit.spaced())
        }
        addView(kit.section("دو گوشی • وای‌فای مشترک"))
        if (BoardNetwork.available()) {
            addView(kit.button("میزبانی", ButtonKind.SECONDARY) { Gate.open(this@BoardSetup,kind.startKey) { BoardNetwork.create(host, kind) } }, kit.spaced())
            addView(kit.button("اسکن کد میزبان", ButtonKind.SECONDARY) { BoardNetwork.join(host, kind) })
        } else addView(kit.text("اتصال دو گوشی به سوکت محلی اندروید نیاز دارد. در مرورگر بازی نوبتی و ربات در دسترس‌اند."))
    }
}

private class LineGameScreen(host: MainActivity, private val board: LineBoard, private val bot: Boolean, private val key: String, private val skill:Skill) : PlayScreen(host) {
    private val handler = Handler(Looper.getMainLooper())
    private val prefs = host.getSharedPreferences("divan_board_v1", Context.MODE_PRIVATE)
    private val botTurn=BotTurn()
    private val reply = Runnable {
        if (host.current === this && bot && board.turn == 2 && board.result == null) {
            val position=board.copyPosition()
            botTurn.think(position.pick(), { ms,stop -> BoardStrategy.choose(position,skill,ms,stop) }) {
                if(host.current===this && host.adForeground && board.revision==position.revision) move(it)
            }
        }
    }
    private fun schedule() {
        handler.removeCallbacks(reply)
        if (bot && board.turn == 2 && board.result == null) handler.postDelayed(reply, 360)
    }
    override fun onShow() = schedule()
    override fun onHide() { botTurn.cancel(); handler.removeCallbacks(reply) }
    private fun move(p: Int) {
        board.place(board.turn, board.revision, p)
        val edit = prefs.edit()
        val result = board.result
        if (result == null) edit.putString(key, board.snapshot()).putString(key+"_level",skill.name)
        else {
            val stat = key + "_" + result
            edit.remove(key).remove(key+"_level").putInt(stat, prefs.getInt(stat, 0) + 1)
        }
        edit.apply()
        host.refresh()
        schedule()
    }
    override fun build(): View = scaffold(board.kind.title, board.kind.guide) {
        addView(boardView(board, !bot || board.turn == 1, ::move), kit.spaced())
        if (board.result != null) addView(kit.button("بازی دوباره") {
            Gate.open(this@LineGameScreen,board.kind.startKey) {
                fun again()=host.replace(LineGameScreen(host,LineBoard(board.kind),bot,key,skill))
                if(bot) Gate.open(this@LineGameScreen,skill.key) { again() } else again()
            }
        })
    }
}
