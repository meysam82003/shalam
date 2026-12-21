package com.meysam.divanemtiaz.klondike

import android.content.ClipData
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.meysam.divanemtiaz.*

private const val TITLE = "سالیتر"
private val suits = listOf("پیک", "دل", "خشت", "گشنیز")
private val suitIcons = listOf("♠", "♥", "♦", "♣")
private fun formatTime(ms: Long): String {
    val total = ms / 1_000
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}

internal class KlondikeSetup(host: MainActivity) : PlayScreen(host) {
    override fun build(): View = scaffold(TITLE, "کلوندایک") {
        addView(kit.text("همهٔ کارت‌ها را در چهار مقصد، از آس تا شاهِ همان خال، بچینید. در ستون‌ها رنگ‌ها یکی‌درمیان و رتبه‌ها نزولی‌اند. فقط شاه یا دنبالهٔ آغازشده با شاه وارد ستون خالی می‌شود. برای حرکت، کارت و سپس مقصد را لمس کنید یا کارت را نگه دارید و بکشید."), kit.spaced())
        for (preset in KlondikeDraw.entries) {
            val save = KlondikeSave(host, preset)
            val match = save.read()
            addView(kit.panel().apply {
                addView(kit.text(kit.n("برداشت ${preset.cards} کارت"), TextStyle.HEADING, Royal.goldLight), kit.spaced())
                save.best()?.let { best -> addView(kit.text(kit.n("رکورد • ${formatTime(best.elapsedMs)} • ${best.score} امتیاز")), kit.spaced()) }
                if (match != null && !match.game.won) addView(kit.button("ادامه", ButtonKind.SUCCESS) { host.push(KlondikeScreen(host, save, match)) }, kit.spaced())
                addView(kit.button("دست تازه") {
                    val start = {
                        val fresh = KlondikeMatch.new(preset)
                        if (runCatching { save.write(fresh) }.isSuccess) host.push(KlondikeScreen(host, save, fresh))
                        else kit.toast("ذخیرهٔ دست انجام نشد.")
                    }
                    if (save.exists && match?.game?.won != true) kit.confirm("دست تازه", "ذخیرهٔ قبلی جایگزین شود؟", onConfirm = start) else start()
                })
            }, kit.spaced())
        }
        val history = KlondikeDraw.entries.flatMap { KlondikeSave(host, it).history() }
        if (history.isNotEmpty()) addView(kit.button("تاریخچهٔ بردها", ButtonKind.SECONDARY) {
            host.push(object : PlayScreen(host) {
                override fun build(): View = scaffold("تاریخچهٔ سالیتر") {
                    for (result in history) addView(kit.text(kit.n("برداشت ${result.preset.cards} • ${formatTime(result.elapsedMs)} • ${result.score} امتیاز • ${result.moves} حرکت")), kit.spaced())
                }
            })
        })
    }
}

private data class SolitaireDrag(val game: KlondikeGame, val source: KlondikeSource)

/** Keeps a rank strip visible on each overlapped face-up card. */
private class SolitaireStack(context: Context, private val step: Int) : ViewGroup(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        var cardHeight = 0
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            child.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            cardHeight = maxOf(cardHeight, child.measuredHeight)
        }
        setMeasuredDimension(width, cardHeight + step * (childCount - 1).coerceAtLeast(0))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            val y = index * step
            child.layout(0, y, width, y + child.measuredHeight)
        }
    }

    override fun generateDefaultLayoutParams() = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
}

private class KlondikeScreen(host: MainActivity, private val save: KlondikeSave, private var match: KlondikeMatch) : PlayScreen(host) {
    override val fitCourt get() = true
    private var started: Long? = null
    private var selected: KlondikeSource? = null
    private var suggested: KlondikeMove? = null
    private var clockView: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            if (host.current !== this@KlondikeScreen || started == null) return
            clockView?.text = timeLabel()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onShow() { startClock() }
    override fun onForeground() { startClock() }
    override fun onActivityPause() {
        if (started == null) return
        val next = match.copy(elapsedMs = elapsed())
        if (runCatching { save.write(next) }.isSuccess) match = next
        started = null
        handler.removeCallbacks(ticker)
    }
    override fun onHide() {
        onActivityPause()
        clockView = null
    }

    private fun startClock() {
        if (started == null && !match.game.won) {
            started = SystemClock.elapsedRealtime()
            clockView?.text = timeLabel()
            handler.postDelayed(ticker, 1000)
        }
    }

    private fun elapsed() = match.elapsedMs + (started?.let { SystemClock.elapsedRealtime() - it } ?: 0L)
    private fun timeLabel() = kit.n("زمان • ${formatTime(elapsed())}")

    private fun commit(game: KlondikeGame) {
        val now = SystemClock.elapsedRealtime()
        val next = match.copy(game = game, elapsedMs = match.elapsedMs + (started?.let { now - it } ?: 0L))
        if (runCatching { save.write(next) }.isFailure) {
            kit.toast("ذخیره انجام نشد.")
            return
        }
        match = next
        started = if (game.won) null else now
        if (game.won) handler.removeCallbacks(ticker)
        selected = null
        suggested = null
        host.refresh()
    }

    private fun tryMove(game: KlondikeGame, source: KlondikeSource, target: KlondikeTarget): Boolean {
        if (game !== match.game) return false
        val move = KlondikeMove.Transfer(source, target)
        if (!game.view().permits(move)) return false
        commit(game.play(move))
        return true
    }

    private fun choose(game: KlondikeGame, source: KlondikeSource, target: KlondikeTarget? = null) {
        if (game !== match.game || game.won) return
        val current = selected
        if (current != null && target != null && tryMove(game, current, target)) return
        selected = if (current == source) null else source
        suggested = null
        host.refresh()
    }

    private fun View.drop(game: KlondikeGame, target: KlondikeTarget) {
        setOnDragListener { _, event ->
            val drag = event.localState as? SolitaireDrag
            if (drag == null || drag.game !== game) return@setOnDragListener false
            when (event.action) {
                DragEvent.ACTION_DRAG_STARTED -> true
                DragEvent.ACTION_DROP -> tryMove(game, drag.source, target)
                else -> true
            }
        }
        if (this is LinearLayout) setOnClickListener {
            val source = selected
            if (source != null && !tryMove(game, source, target)) kit.toast("این حرکت مجاز نیست.")
        }
    }

    @Suppress("DEPRECATION")
    private fun View.source(game: KlondikeGame, source: KlondikeSource, target: KlondikeTarget? = null) {
        if (game.won) return
        isFocusable = true
        setOnClickListener { choose(game, source, target) }
        setOnLongClickListener {
            if (game !== match.game) return@setOnLongClickListener false
            val data = ClipData.newPlainText("", "")
            val shadow = View.DragShadowBuilder(this)
            val item = SolitaireDrag(game, source)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) startDragAndDrop(data, shadow, item, 0)
            else startDrag(data, shadow, item, 0)
        }
    }

    override fun build(): View = scaffold(TITLE, kit.n("کلوندایک • برداشت ${match.game.preset.cards} کارت")) {
        val game = match.game
        val view = game.view()
        val hint = suggested as? KlondikeMove.Transfer
        clockView = kit.text(timeLabel(), TextStyle.LABEL_BOLD).also { addView(it) }
        addView(kit.text(kit.n("${view.score} امتیاز • ${view.moves} حرکت • ${view.foundations.sum()} از ۵۲ کارت در مقصد")), kit.spaced())
        val rack = suits.indices.map { suit ->
            val target = KlondikeTarget.Foundation(suit)
            val source = KlondikeSource.Foundation(suit)
            kit.panel(padding = 3, radius = 11f).apply {
                minimumHeight = kit.dp(93)
                contentDescription = "مقصد ${suits[suit]}"
                val available = selected?.let { view.permits(KlondikeMove.Transfer(it, target)) } == true || hint?.target == target
                addView(kit.text(suitIcons[suit], TextStyle.LABEL_BOLD, if (available) Royal.goldLight else Royal.ivory, Gravity.CENTER))
                view.foundationTop(suit)?.let { card ->
                    addView(CourtCardView(host, card, DeckArt.QAJAR, chosen = selected == source, legal = available, limit = 54).apply {
                        source(game, source, target)
                    })
                }
                drop(game, target)
            }
        }
        val stockLabel = if (view.stock == 0) "مرور دوبارهٔ دسته" else kit.n("برداشت • ${view.stock} کارت")
        val canDraw = view.permits(KlondikeMove.Draw)
        val stock = kit.panel(style = if (suggested == KlondikeMove.Draw) PanelStyle.SELECTED else PanelStyle.RAISED,
            padding = 3, radius = 11f).apply {
            minimumHeight = kit.dp(93)
            contentDescription = if (canDraw) stockLabel else "دسته خالی است"
            addView(kit.text(if (view.stock == 0) "↻" else "▣", TextStyle.HEADING, Royal.goldLight, Gravity.CENTER))
            addView(kit.text(if (view.stock == 0 && canDraw) "مرور" else "دسته", TextStyle.CAPTION, Royal.ivory, Gravity.CENTER))
            addView(kit.text(kit.n(view.stock), TextStyle.LABEL_BOLD, Royal.muted, Gravity.CENTER))
            if (canDraw) {
                isFocusable = true
                setOnClickListener { if (game === match.game) commit(game.play(KlondikeMove.Draw)) }
            }
        }
        val waste = kit.panel(padding = 3, radius = 11f).apply {
            minimumHeight = kit.dp(93)
            addView(kit.text("دورریز", TextStyle.CAPTION, Royal.ivory, Gravity.CENTER))
            view.wasteTop?.let { card ->
                addView(CourtCardView(host, card, DeckArt.QAJAR, chosen = selected == KlondikeSource.Waste,
                    legal = hint?.source == KlondikeSource.Waste, limit = 54).apply { source(game, KlondikeSource.Waste) })
            }
        }
        addView(kit.grid(6, rack + listOf(stock, waste), gap = 3), kit.spaced())
        addView(kit.divider())
        addView(kit.grid(7, view.columns.mapIndexed { index, column ->
            val target = KlondikeTarget.Column(index)
            val available = selected?.let { view.permits(KlondikeMove.Transfer(it, target)) } == true || hint?.target == target
            LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                contentDescription = kit.n("ستون ${index + 1}")
                addView(kit.text(kit.n(index + 1), TextStyle.LABEL_BOLD, if (available) Royal.goldLight else Royal.ivory, Gravity.CENTER))
                addView(kit.text(if (column.hidden > 0) kit.n("${column.hidden} پشت") else " ", TextStyle.CAPTION, Royal.muted, Gravity.CENTER)
                    .apply { minHeight = kit.dp(20) })
                if (column.faceUp.isEmpty()) addView(kit.text("خالی", TextStyle.CAPTION, Royal.muted, Gravity.CENTER).apply { minHeight = kit.dp(54) })
                else addView(SolitaireStack(host, kit.dp(19)).apply {
                    for ((offset, card) in column.faceUp.withIndex()) {
                        val from = KlondikeSource.Column(index, offset)
                        addView(CourtCardView(host, card, DeckArt.QAJAR, chosen = selected == from, legal = available || hint?.source == from).apply {
                            source(game, from, target)
                        })
                    }
                })
                drop(game, target)
            }
        }, gap = 2), kit.spaced())
        if (view.won) {
            addView(kit.text("هر ۵۲ کارت به مقصد رسید.", TextStyle.HEADING, Royal.goldLight), kit.spaced())
            addView(kit.button("پایان") { host.pop() })
        } else {
            val buttons = buildList {
                if (game.canUndo) add(kit.button("بازگشت حرکت", ButtonKind.SECONDARY) { if (game === match.game) commit(game.undo()) })
                add(kit.button("راهنما", ButtonKind.SECONDARY) {
                    if (game !== match.game) return@button
                    suggested = view.hint()
                    selected = (suggested as? KlondikeMove.Transfer)?.source
                    if (suggested == null) kit.toast("راهنما حرکتی برای پیشنهاد پیدا نکرد.")
                    host.refresh()
                })
            }
            addView(kit.grid(2, buttons), kit.spaced())
        }
    }
}
