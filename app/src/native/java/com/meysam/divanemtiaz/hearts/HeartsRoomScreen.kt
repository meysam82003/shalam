package com.meysam.divanemtiaz.hearts

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import com.meysam.divanemtiaz.*
import java.util.UUID

/** Owns per-seat transports. The private checkpoint is opened only on the host. */
internal class HeartsRoomScreen(host: MainActivity, private val book: HeartsSave?, initial: HeartsTable?,
                               private val invitation: Invite?) : ConnectGameScreen(host) {
    private var table = initial
    private val isHost = initial != null
    private val mine = invitation?.topic?.substringAfterLast('.')?.toInt() ?: 0
    private val guests = initial?.bots?.indices?.filter { it > 0 && !initial.bots[it] }.orEmpty()
    private val links = mutableMapOf<Int, LocalLink>()
    private val approved = mutableSetOf<Int>()
    private val ready = mutableSetOf<Int>()
    private val ui = Handler(Looper.getMainLooper())
    private val guestHistory = HeartsSave(host, "guest")
    private var joining: Int? = null
    private var ticket: String? = null
    private var roomId: String? = null
    private var admitted = false
    private var live = false
    private var attempted = false
    private var status = "برای صندلی‌های انسانی دعوت بسازید."
    private var guestView: HeartsSeat? = null
    private var pending: HeartMove? = null
    private val selection = linkedSetOf<Int>()
    private val robot = Runnable {
        val current = table
        val seat = nextBot()
        if (host.current === this && current != null && seat != null && live) {
            safely(seat) { commit(current.match.play(current.match.revision, HeartsBot.choose(current.match.view(seat), current.skill))) }
        }
    }

    init {
        require(isHost == (book != null) && isHost != (invitation != null))
        if (isHost) require(guests.isNotEmpty() && initial?.bots?.get(0) == false)
        else require(mine in 1..3 && invitation?.topic == HeartsWire.topic(mine))
    }

    override val ongoingRoom get() = live && (table?.match?.complete == false || guestView?.winners?.isEmpty() == true)

    override fun onShow() {
        if (!isHost && !attempted) {
            attempted = true
            connect(mine, invitation)
        }
    }

    override fun onHide() {
        ui.removeCallbacks(robot)
        links.values.forEach(LocalLink::close)
        links.clear()
        approved.clear()
        ready.clear()
        joining = null
        ticket = null
        live = false
        admitted = false
        guestView = null
        pending = null
        selection.clear()
    }

    private fun connect(seat: Int, invite: Invite? = null) {
        if (joining != null || seat in links || live || host.current !== this) return
        require(if (isHost) seat in guests && invite == null else seat == mine && invite != null)
        joining = seat
        status = "در انتظار اتصال محلی…"
        val active = table
        val link = LocalLink(host, HeartsWire.topic(seat), invite, active?.id, HeartsRules.ID) { message ->
            if (host.current === this && seat in links) safely(seat) { receive(seat, message) }
        }
        links[seat] = link
        link.start()
        host.refresh()
    }

    private fun safely(seat: Int, work: () -> Unit) {
        try { work() } catch (_: Exception) {
            if (seat in links) lose(seat)
            else {
                live = false
                ui.removeCallbacks(robot)
                status = "ثبت یا همگام‌سازی حرکت ممکن نشد. از ذخیرهٔ میز دوباره وارد شوید."
                approved.forEach { links[it]?.send("state:pause") }
            }
        }
        if (host.current === this) host.refresh()
    }

    private fun lose(seat: Int) {
        links.remove(seat)?.close()
        approved.remove(seat)
        ready.remove(seat)
        if (joining == seat) { joining = null; ticket = null }
        live = false
        pending = null
        selection.clear()
        ui.removeCallbacks(robot)
        if (isHost) approved.forEach { links[it]?.send("state:pause") }
        else { admitted = false; guestView = null }
        status = "اتصال قطع شد. برای همان صندلی دعوت تازه بگیرید."
    }

    private fun receive(seat: Int, raw: String) {
        when {
            raw == "lost" -> lose(seat)
            isHost && raw.startsWith("qr:") && joining == seat -> {
                ticket = raw.removePrefix("qr:")
                status = kit.n("دعوت خصوصی ${heartsName(seat)} • اعتبار ۹۰ ثانیه")
            }
            raw == "ready" && joining == seat -> {
                ticket = null
                if (isHost) {
                    links[seat]!!.send("state:offer:${checkNotNull(table).id}:$seat")
                    status = "منتظر اعلام آمادگی مهمان"
                } else status = "در حال دریافت صندلی…"
            }
            !isHost && raw.startsWith("state:offer:") && joining == mine && roomId == null -> {
                val fields = raw.split(':')
                require(fields.size == 4 && fields[3] == mine.toString())
                val id = fields[2]
                require(UUID.fromString(id).toString() == id && links[mine]?.matchesMatch(id) == true)
                roomId = id
                status = kit.n("شما ${heartsName(mine)} هستید.")
            }
            isHost && raw == "move:ready" && joining == seat -> {
                ready.add(seat)
                status = kit.n("${heartsName(seat)} آماده است.")
            }
            !isHost && raw == "state:accepted" && roomId != null -> {
                admitted = true
                joining = null
                status = "در انتظار آغاز میزبان"
            }
            !isHost && raw == "state:pause" && admitted -> {
                live = false
                pending = null
                selection.clear()
                status = "بازی تا بازگشت بازیکن متوقف شد."
            }
            !isHost && raw.startsWith("state:hand:") && admitted -> {
                val next = HeartsWire.readState(raw, mine)
                val before = guestView
                require(before == null || next.revision >= before.revision)
                if (before?.round != next.round) selection.clear()
                when (val sent = pending) {
                    is HeartMove.Pass -> if (mine in next.passed || next.round != before?.round) pending = null
                    is HeartMove.Play -> if (HeartPlay(mine, sent.card) in next.exposed || next.round != before?.round) pending = null
                    null -> Unit
                }
                guestView = next
                live = true
                if (next.winners.isNotEmpty()) guestHistory.record(HeartsResult(checkNotNull(roomId), next.round + 1, next.totals))
            }
            isHost && raw.startsWith("move:hand:") && seat in approved && !live -> Unit
            isHost && raw.startsWith("move:hand:") && seat in approved && live -> {
                val current = checkNotNull(table).match
                val next = HeartsWire.apply(current, seat, raw)
                if (next !== current) commit(next) else links[seat]?.send(HeartsWire.state(current.view(seat)))
            }
            else -> error("Unexpected Hearts room message")
        }
    }

    private fun nextBot(): Int? {
        val current = table ?: return null
        return when (current.match.hand.phase) {
            HeartsPhase.PASS -> (0..3).firstOrNull { current.bots[it] && it !in current.match.hand.passed() }
            HeartsPhase.PLAY -> current.match.hand.turn.takeIf { current.bots[it] }
            HeartsPhase.SCORE -> null
        }
    }

    private fun publish() {
        val match = checkNotNull(table).match
        check(approved.containsAll(guests))
        for (seat in guests) links[seat]!!.send(HeartsWire.state(match.view(seat)))
        ui.removeCallbacks(robot)
        if (nextBot() != null) ui.postDelayed(robot, 340)
    }

    private fun commit(next: HeartsMatch) {
        val record = checkNotNull(table).copy(match = next)
        checkNotNull(book).write(record)
        table = record
        if (next.hand.phase != HeartsPhase.PASS || 0 in next.hand.passed()) selection.clear()
        publish()
    }

    private fun move(view: HeartsSeat, action: HeartMove) {
        if (!live || pending != null) return
        safely(mine) {
            val current = table?.match
            if (current != null) {
                if (view.revision == current.revision) commit(current.play(view.revision, action))
            } else if (guestView === view) {
                pending = action
                selection.clear()
                links[mine]!!.send(HeartsWire.move(view.revision, action))
            }
        }
    }

    override fun build(): View = scaffold(HEARTS_TITLE, "میز محلی • امتیاز کمتر بهتر است") {
        val view = table?.match?.view(0) ?: guestView
        if (live && view != null) {
            if (pending != null) addView(kit.text("در انتظار ثبت روی میزبان…"), kit.spaced())
            addHeartsBoard(this, view, true, selection, onCard = { card ->
                if (pending == null) {
                    if (view.phase == HeartsPhase.PASS) {
                        if (!selection.remove(card) && selection.size < 3) selection.add(card)
                        host.refresh()
                    } else move(view, HeartMove.Play(mine, card))
                }
            }, onPass = { move(view, HeartMove.Pass(mine, selection.sorted())) })
            if (view.phase == HeartsPhase.SCORE) {
                if (view.winners.isNotEmpty()) addView(kit.button("پایان و بازگشت") { host.pop() })
                else if (isHost) addView(kit.button("دست بعد") {
                    val match = table?.match
                    if (live && match?.revision == view.revision) safely(0) { commit(match.advance()) }
                }) else addView(kit.text("منتظر دست بعد روی میزبان"))
            }
            return@scaffold
        }
        addView(kit.text(status, TextStyle.HEADING, Royal.goldLight), kit.spaced())
        ticket?.let { code ->
            val size = kit.dp(260)
            addView(ImageView(host).apply { contentDescription = "کد دعوت خصوصی بی‌دل"; setImageBitmap(TransferPlatform.bitmap(code)) },
                LinearLayout.LayoutParams(size, size).apply { gravity = Gravity.CENTER_HORIZONTAL })
            addView(connectCode(code), kit.spaced())
        }
        val active = joining
        if (isHost) {
            for (seat in guests) if (seat !in links && active == null) addView(kit.button(kit.n("دعوت ${heartsName(seat)}")) { connect(seat) }, kit.spaced())
            if (active != null && active in ready) addView(kit.button(kit.n("پذیرش ${heartsName(active)}")) {
                if (active == joining) safely(active) {
                    links[active]!!.approve()
                    approved.add(active)
                    ready.remove(active)
                    joining = null
                    status = kit.n("${heartsName(active)} پذیرفته شد.")
                    links[active]!!.send("state:accepted")
                }
            }, kit.spaced())
            if (active == null && approved.containsAll(guests)) addView(kit.button("شروع یا ادامهٔ میز") {
                safely(0) { live = true; publish() }
            }, kit.spaced())
        } else if (roomId != null && active == mine && !admitted && mine !in ready) {
            addView(kit.button("اعلام آمادگی") {
                if (mine !in ready) safely(mine) {
                    ready.add(mine)
                    links[mine]!!.send("move:ready")
                    status = "منتظر پذیرش میزبان…"
                }
            })
        }
    }
}
