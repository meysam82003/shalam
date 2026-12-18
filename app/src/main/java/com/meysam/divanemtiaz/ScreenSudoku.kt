package com.meysam.divanemtiaz

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.TextView
import kotlin.random.Random

private fun Screen.durationPuzzle(ms:Long)=kit.n("${ms/60000}:"+(ms/1000%60).toString().padStart(2,'0'))
internal fun Screen.sudokuRow(m:SudokuRun)=kit.listRow(kit.iconChip(if(m.done) RoyalIcon.TROPHY else RoyalIcon.PLAY),
    "سودوکو • "+m.grid.tier.title+if(m.done) " • حل شد" else " • ادامه",
    durationPuzzle(m.elapsed)+kit.n("   •   ${m.empty} خانه خالی   •   ${m.hints} راهنما")) { host.push(SudokuScreen(host,m)) }

internal class SudokuSetup(host:MainActivity):PlayScreen(host) {
    private val book=SudokuBook(host.repo.store)
    override fun build():View=scaffold("سودوکو","ردیف، ستون و بخش بدون تکرار") {
        val games=book.ids.mapNotNull { runCatching { book.read(it) }.getOrNull() }
        games.filterNot { it.done }.take(3).forEach { addView(sudokuRow(it),kit.spaced()) }
        addView(kit.section("معمای تازه",RoyalIcon.STAR))
        for(tier in PuzzleTier.values()) {
            val best=games.filter { it.done && it.hints==0 && it.checks==0 && it.grid.tier==tier }.minOfOrNull { it.elapsed }
            val detail=when(tier) {
                PuzzleTier.MINI -> "۴ × ۴   •   شروع با اعداد ۱ تا ۴"
                PuzzleTier.EASY -> "۹ × ۹   •   خانه‌های تک‌گزینه‌ای"
                PuzzleTier.STANDARD -> "۹ × ۹   •   یافتن جای یکتای عدد"
                PuzzleTier.HARD -> "۹ × ۹   •   استدلال چندمرحله‌ای"
            }
            addView(kit.listRow(kit.iconChip(RoyalIcon.PLAY),tier.title,detail+if(best==null) "" else "\nبهترین زمان بدون کمک   "+durationPuzzle(best)) {
                Gate.open(this@SudokuSetup,"puzzle.sudoku") {
                    val m=SudokuRun(SudokuGrid(tier,Random.nextInt()))
                    book.save(m)
                    host.push(SudokuScreen(host,m))
                }
            },kit.spaced())
        }
        addView(kit.text("هر عدد در هر سطر، ستون و بخش پررنگ فقط یک‌بار مجاز است. برای ثبت حدس‌ها، یادداشت را روشن کنید. همهٔ بازی‌ها از تاریخچه در دسترس‌اند.",TextStyle.LABEL,Royal.muted))
        games.filter { it.done }.take(3).forEach { addView(sudokuRow(it)) }
    }
}

internal class SudokuScreen(host:MainActivity,private val m:SudokuRun):PlayScreen(host) {
    private val book=SudokuBook(host.repo.store)
    private val g=m.grid
    private var pencil=false
    private var errors=emptyList<Int>()
    private var note=""
    private var start=-1L
    private var clock:TextView?=null
    private val timer=Handler(Looper.getMainLooper())
    private fun delta()=if(start<0) 0L else maxOf(0L,SystemClock.elapsedRealtime()-start)
    private val beat=object:Runnable {
        override fun run() {
            if(start<0) return
            clock?.text=durationPuzzle(m.elapsed+delta())
            timer.postDelayed(this,1000L)
        }
    }
    override fun onShow() {
        if(!m.done && start<0) { start=SystemClock.elapsedRealtime();timer.post(beat) }
    }
    override fun onHide() {
        if(start>=0) { m.tick(delta());start=-1;timer.removeCallbacks(beat);book.save(m) }
    }
    private fun commit() {
        if(start>=0) {
            m.tick(delta())
            start=if(m.done) -1L else SystemClock.elapsedRealtime()
        }
        if(m.done) timer.removeCallbacks(beat)
        book.save(m)
        host.refresh()
    }
    private fun enter(v:Int) {
        if(m.done) return
        if(g.clues[m.selected]!=0) { kit.toast("خانهٔ ثابت قابل تغییر نیست");return }
        if(pencil && v>0 && (m.value(m.selected)!=0 || g.mask(g.clues.indices.map { m.value(it) },m.selected) and (1 shl v)==0)) {
            kit.toast("این یادداشت در خانهٔ انتخاب‌شده مجاز نیست");return
        }
        m.put(v,pencil)
        errors=emptyList()
        note=""
        commit()
    }
    private fun cell(i:Int):View {
        val v=m.value(i)
        val fixed=g.clues[i]!=0
        val danger=m.conflict(i) || i in errors
        val chosen=i==m.selected && !m.done
        val match=v!=0 && m.value(m.selected)==v && !m.done
        val marks=m.marks(i)
        val label=if(v!=0) kit.n(v) else if(marks.isEmpty()) "" else marks.chunked(3).joinToString("\n") { kit.n(it.joinToString("")) }
        val ink=when { danger -> Royal.alert; fixed -> Royal.ivory; v==0 -> Royal.muted; else -> Royal.turquoiseLight }
        val style=when {
            danger -> PanelStyle.DANGER
            chosen -> PanelStyle.SELECTED
            match -> PanelStyle.SUCCESS
            !m.done && g.near(i,m.selected) -> PanelStyle.RAISED
            else -> PanelStyle.FLAT
        }
        return kit.text(label,if(v==0) TextStyle.CAPTION else if(fixed) TextStyle.HEADING else TextStyle.TITLE,ink,Gravity.CENTER).apply {
            if(v==0) { setTextSize(9f) }
            minimumHeight=kit.dp(if(g.n==4) 60 else 36)
            background=PanelDrawable(kit.density,style,4f)
            contentDescription=kit.n("ردیف ${i/g.n+1} ستون ${i%g.n+1} ")+(if(fixed) "ثابت " else if(v==0) "یادداشت " else "")+label
            if(!m.done) setOnClickListener {
                m.select(i)
                note=""
                host.refresh()
            }
        }
    }
    override fun build():View=scaffold("سودوکو",g.tier.title) {
        addView(kit.horizontal(Gravity.CENTER_VERTICAL).apply {
            clock=kit.text(durationPuzzle(m.elapsed+delta()),TextStyle.HEADING,Royal.goldLight,Gravity.CENTER)
            addView(kit.weight(requireNotNull(clock),.3f))
            addView(kit.weight(kit.text(kit.n("${m.empty} خالی   •   ${m.hints} راهنما   •   ${m.checks} بررسی"),TextStyle.LABEL),.7f))
        },kit.spaced(6))
        addView(kit.panel(PanelStyle.RAISED,4).apply {
            addView(kit.grid(g.box,List(g.n) { region ->
                kit.grid(g.box,List(g.n) { within ->
                    val row=(region/g.box)*g.box+within/g.box
                    val col=(region%g.box)*g.box+within%g.box
                    cell(row*g.n+col)
                },1)
            },5))
        },kit.spaced(6))
        if(m.done) {
            addView(kit.listRow(kit.iconChip(RoyalIcon.TROPHY),"معما حل شد",if(m.hints+m.checks==0) "بدون کمک" else "با کمک"),kit.spaced())
            addView(kit.button("بازگشت") { host.pop() })
        } else {
            addView(kit.text(note.ifBlank { kit.n("ردیف ${m.selected/g.n+1}    •    ستون ${m.selected%g.n+1}    •    ")+(if(pencil) "یادداشت" else "ثبت عدد") },
                TextStyle.LABEL_BOLD,Royal.goldLight,Gravity.CENTER),kit.spaced(6))
            addView(kit.grid(g.n,(1..g.n).map { v ->
                kit.text(kit.n(v),TextStyle.HEADING,Royal.ivory,Gravity.CENTER).apply {
                    minimumHeight=kit.dp(46)
                    background=PanelDrawable(kit.density,if(pencil && v in m.marks(m.selected)) PanelStyle.SELECTED else PanelStyle.RAISED,8f)
                    setOnClickListener { enter(v) }
                }
            },3),kit.spaced(6))
            addView(kit.grid(3,listOf(
                kit.chip("یادداشت",pencil) { pencil=!pencil;note="";host.refresh() },
                kit.chip("پاک کردن",false) { enter(0) },
                kit.chip("واگرد",false) { if(m.canUndo) { m.back();errors=emptyList();note="";commit() } else kit.toast("حرکتی برای بازگرداندن نیست") }
            )),kit.spaced(6))
            addView(kit.grid(2,listOf(
                kit.button("بررسی",ButtonKind.SECONDARY) {
                    errors=m.check()
                    note=if(errors.isEmpty()) "عددهای ثبت‌شده درست‌اند" else kit.n("${errors.size} خانه نیاز به بازبینی دارد")
                    commit()
                },
                kit.button("راهنما",ButtonKind.SECONDARY) {
                    kit.confirm("راهنما","یک خانه حل یا یک خطا مشخص شود؟ زمان در رکورد بدون کمک حساب نمی‌شود.") {
                        errors=emptyList();note=m.hint();pencil=false;commit()
                    }
                }
            )))
        }
    }
}
