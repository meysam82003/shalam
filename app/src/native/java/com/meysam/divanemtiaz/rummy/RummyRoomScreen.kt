package com.meysam.divanemtiaz.rummy

import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import com.meysam.divanemtiaz.*

internal class RummyRoomScreen(host: MainActivity, private val book: RummySave?, initial: RummyTable?, invite: Invite?) :
    CardPackSeatRoom(host, RUMMY_TITLE, RummyRules.ID, RummyWire::topic, initial?.id,
        initial?.bots?.indices?.filter { it > 0 && !initial.bots[it] }.orEmpty(), invite) {
    private var table = initial
    private var view: RummySeat? = null
    private var pending: Int? = null
    private val selection = linkedSetOf<Int>()
    private val guestHistory = RummySave(host, "guest")
    private val ui = Handler(Looper.getMainLooper())
    private val robot = Runnable {
        val current = table
        val match = current?.match
        if (current != null && match != null && live && host.current === this && match.hand.result == null && current.bots[match.hand.turn]) {
            val seat = match.view(match.hand.turn)
            execute(seat, RummyBot.choose(seat, current.skill))
        }
    }

    override fun finished() = table?.match?.complete ?: (view?.complete == true)
    override fun stateFor(seat: Int) = RummyWire.state(checkNotNull(table).match.view(seat))

    override fun localMessage(raw: String) {
        val next = RummyWire.readState(raw, mine)
        require(next.revision >= (view?.revision ?: 0))
        if (next.revision != view?.revision) selection.clear()
        if (next.revision > (pending ?: Int.MAX_VALUE)) pending = null
        if (next.complete) guestHistory.record(RummyResult(checkNotNull(roomId), next.dealLimit, next.totals))
        view = next
    }

    override fun guestMessage(seat: Int, raw: String) {
        val current = checkNotNull(table).match
        val next = RummyWire.apply(current, seat, raw)
        if (next === current) sendState(seat) else commit(next)
    }

    override fun liveChanged() {
        selection.clear()
        pending = null
        schedule()
    }

    private fun schedule() {
        ui.removeCallbacks(robot)
        val current = table ?: return
        if (live && current.match.hand.result == null && current.bots[current.match.hand.turn]) ui.postDelayed(robot, 360)
    }

    private fun execute(current: RummySeat, move: RummyMove) {
        if (!live || pending != null) return
        val match = table?.match
        if (match != null) {
            if (current.revision != match.revision) return
            val next = runCatching { match.play(current.revision, move) }.getOrNull()
            if (next != null) commit(next) else kit.toast("حرکت مجاز نیست.")
        } else if (view === current) {
            pending = current.revision
            selection.clear()
            moveToHost(RummyWire.move(current.revision, move))
            host.refresh()
        }
    }

    private fun commit(next: RummyMatch) {
        val record = checkNotNull(table).copy(match = next)
        if (runCatching { checkNotNull(book).write(record) }.isFailure) {
            pause("ذخیرهٔ میز انجام نشد. دوباره ادامه دهید.")
            return
        }
        table = record
        selection.clear()
        publish()
        host.refresh()
        schedule()
    }

    override fun drawBoard(area: LinearLayout) = with(area) {
        val current = table?.match?.view(0) ?: checkNotNull(view)
        if (pending != null) addView(kit.text("در انتظار ثبت روی میزبان…"), kit.spaced())
        addRummyBoard(this, current, true, selection, onCard = { card ->
            if (pending == null) { if (!selection.remove(card)) selection.add(card); host.refresh() }
        }) { execute(current, it) }
        if (current.result != null) {
            if (current.complete) addView(kit.button("پایان و بازگشت") { host.pop() })
            else if (isHost) addView(kit.button("دست بعد") {
                val match = table?.match
                if (live && match?.revision == current.revision) commit(match.advance())
            }) else addView(kit.text("منتظر شروع دست بعد روی میزبان"))
        }
        Unit
    }
}
