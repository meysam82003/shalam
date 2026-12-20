package com.meysam.divanemtiaz.rummy

import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import com.meysam.divanemtiaz.*
import java.util.UUID

/** Connects private seat projections to the existing Divan Connect links. */
internal abstract class CardPackSeatRoom(
    host: MainActivity, private val title: String, private val rulesId: String,
    private val seatTopic: (Int) -> String, private val matchId: String?,
    private val guests: List<Int>, private val invite: Invite?
) : ConnectGameScreen(host) {
    protected val isHost = matchId != null
    protected val mine = invite?.topic?.substringAfterLast('.')?.toInt() ?: 0
    protected var live = false
        private set
    protected var roomId = matchId
        private set
    private var attempted = false
    private var joining: Int? = null
    private var ticket: String? = null
    private var admitted = false
    private var status = "برای صندلی‌های انسانی دعوت بسازید."
    private val links = mutableMapOf<Int, LocalLink>()
    private val accepted = mutableSetOf<Int>()
    private val ready = mutableSetOf<Int>()
    init {
        require(isHost != (invite != null))
        require(if (isHost) guests.isNotEmpty() && guests.all { it > 0 } && guests.distinct() == guests else mine > 0 && invite?.topic == seatTopic(mine))
    }

    protected abstract fun stateFor(seat: Int): String
    protected abstract fun localMessage(raw: String)
    protected abstract fun guestMessage(seat: Int, raw: String)
    protected abstract fun drawBoard(area: LinearLayout)
    protected abstract fun finished(): Boolean
    protected open fun liveChanged() {}

    override val ongoingRoom get() = live && !finished()
    override fun onShow() {
        if (!isHost && !attempted) {
            attempted = true
            connect(mine, invite)
        }
    }

    override fun onHide() {
        links.values.forEach(LocalLink::close)
        links.clear()
        accepted.clear()
        ready.clear()
        joining = null
        ticket = null
        admitted = false
        setLive(false)
    }

    private fun connect(seat: Int, invitation: Invite? = null) {
        if (joining != null || seat in links || live || host.current !== this) return
        joining = seat
        status = "در انتظار اتصال محلی…"
        val link = LocalLink(host, seatTopic(seat), invitation, matchId, rulesId) { raw ->
            if (host.current === this && seat in links) {
                try { receive(seat, raw) } catch (_: Exception) { lose(seat) }
                host.refresh()
            }
        }
        links[seat] = link
        link.start()
        host.refresh()
    }

    private fun receive(seat: Int, raw: String) {
        when {
            raw == "lost" -> lose(seat)
            isHost && raw.startsWith("qr:") && joining == seat -> { ticket = raw.removePrefix("qr:"); status = "دعوت خصوصی • ۹۰ ثانیه" }
            raw == "ready" && joining == seat -> {
                ticket = null
                if (isHost) links.getValue(seat).send("state:offer:$matchId:$seat")
                status = if (isHost) "منتظر اعلام آمادگی مهمان" else "در حال دریافت صندلی…"
            }
            !isHost && raw.startsWith("state:offer:") && joining == mine && roomId == null -> {
                val fields = raw.split(':')
                require(fields.size == 4 && fields[3] == mine.toString())
                val id = fields[2]
                require(UUID.fromString(id).toString() == id && links.getValue(mine).matchesMatch(id))
                roomId = id
                status = kit.n("شما نفر ${mine + 1} هستید.")
            }
            isHost && raw == "move:ready" && joining == seat -> { ready.add(seat); status = kit.n("نفر ${seat + 1} آماده است.") }
            !isHost && raw == "state:accepted" && roomId != null && joining == mine -> {
                admitted = true
                joining = null
                status = "در انتظار آغاز میزبان"
            }
            !isHost && raw == "state:pause" && admitted -> pause("بازی تا بازگشت بازیکن متوقف شد.")
            !isHost && raw.startsWith("state:") && admitted -> { localMessage(raw); setLive(true) }
            isHost && raw.startsWith("move:") && seat in accepted -> if (live) guestMessage(seat, raw)
            else -> error("Invalid seat message")
        }
    }

    private fun lose(seat: Int) {
        links.remove(seat)?.close()
        accepted.remove(seat)
        ready.remove(seat)
        if (joining == seat) { joining = null; ticket = null }
        if (isHost) pause("اتصال قطع شد. برای همان صندلی دعوت تازه بسازید.")
        else { admitted = false; pause("اتصال قطع شد. با دعوت تازه به همین صندلی برگردید.") }
    }

    protected fun pause(reason: String) {
        setLive(false)
        status = reason
        if (isHost) accepted.forEach { links[it]?.send("state:pause") }
        host.refresh()
    }

    private fun setLive(next: Boolean) {
        if (live != next) {
            live = next
            liveChanged()
        }
    }

    protected fun publish() {
        check(isHost && live)
        for (seat in guests) sendState(seat)
    }

    protected fun sendState(seat: Int) { links.getValue(seat).send(stateFor(seat)) }
    protected fun moveToHost(raw: String) {
        check(!isHost && live && raw.startsWith("move:"))
        links.getValue(mine).send(raw)
    }

    override fun build(): View = scaffold(title, "میز محلی") {
        if (live) {
            drawBoard(this)
            return@scaffold
        }
        addView(kit.text(status, TextStyle.HEADING, Royal.goldLight), kit.spaced())
        ticket?.let { code ->
            val size = kit.dp(260)
            addView(ImageView(host).apply { contentDescription = "کد دعوت $title"; setImageBitmap(TransferPlatform.bitmap(code)) },
                LinearLayout.LayoutParams(size, size).apply { gravity = Gravity.CENTER_HORIZONTAL })
            addView(connectCode(code), kit.spaced())
        }
        val active = joining
        if (isHost) {
            for (seat in guests) if (seat !in links && active == null) addView(kit.button(kit.n("دعوت نفر ${seat + 1}")) { connect(seat) }, kit.spaced())
            if (active != null && active in ready) addView(kit.button(kit.n("پذیرش نفر ${active + 1}")) {
                if (active == joining) {
                    links.getValue(active).approve()
                    accepted.add(active)
                    ready.remove(active)
                    joining = null
                    status = kit.n("نفر ${active + 1} پذیرفته شد.")
                    links.getValue(active).send("state:accepted")
                    host.refresh()
                }
            }, kit.spaced())
            if (active == null && accepted.containsAll(guests)) addView(kit.button("شروع یا ادامهٔ میز") {
                setLive(true)
                publish()
                host.refresh()
            }, kit.spaced())
        } else if (roomId != null && active == mine && mine !in ready) {
            addView(kit.button("اعلام آمادگی") {
                ready.add(mine)
                links.getValue(mine).send("move:ready")
                status = "منتظر پذیرش میزبان…"
                host.refresh()
            })
        }
    }
}
