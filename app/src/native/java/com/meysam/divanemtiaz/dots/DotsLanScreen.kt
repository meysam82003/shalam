package com.meysam.divanemtiaz.dots

import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import com.meysam.divanemtiaz.*

internal class DotsLanScreen(host: MainActivity, private val size: Int, private val invite: Invite?) : ConnectGameScreen(host) {
    private enum class Phase { IDLE, CONNECTING, OFFER, ACCEPT, SYNC, PLAY }
    private val saved = if (invite == null) DotsSave(host, DotsMode.LAN) else null
    private var room = saved?.room()
    private var guest: DotsLan.Guest? = null
    private val match get() = room?.match ?: guest?.match
    private var phase = Phase.IDLE
    private var link: LocalLink? = null
    private var status = ""
    private var qr: String? = null
    private var firstShow = true
    override val ongoingRoom get() = phase == Phase.PLAY && match?.result == null

    override fun onShow() {
        if (!firstShow) return
        firstShow = false
        if (saved == null) connect()
    }

    override fun onHide() { disconnect("اتصال بسته شد.") }

    private fun connect() {
        if (phase != Phase.IDLE || host.current !== this) return
        guest = null
        phase = Phase.CONNECTING
        status = "در انتظار اتصال در وای‌فای مشترک…"
        link = LocalLink(host, DotsLan.TOPIC, invite, room?.id, DotsLan.TOPIC, ::receive)
        link!!.start()
        host.refresh()
    }

    private fun newRoom() {
        if (phase != Phase.IDLE || host.current !== this) return
        val next = runCatching { checkNotNull(saved).newRoom(size) }.getOrNull()
        if (next == null) kit.toast("میز تازه ذخیره نشد.")
        else { room = next; connect() }
    }

    private fun disconnect(message: String) {
        link?.close()
        link = null
        phase = Phase.IDLE
        qr = null
        status = message
    }

    private fun guarded(action: () -> Unit) {
        if (host.current !== this || link == null) return
        try { action() } catch (_: Exception) {
            disconnect("همگام‌سازی متوقف شد. برای ادامه، میزبان از ذخیره دعوت کند.")
        }
        host.refresh()
    }

    private fun receive(message: String) = guarded {
        when {
            message == "lost" -> disconnect("ارتباط قطع شد. برای ادامه دعوت تازه لازم است.")
            message.startsWith("qr:") && saved != null && phase == Phase.CONNECTING -> {
                qr = message.removePrefix("qr:")
                status = "کد دعوت خصوصی • اعتبار ۹۰ ثانیه"
            }
            message == "ready" && phase == Phase.CONNECTING -> {
                qr = null
                phase = Phase.OFFER
                if (saved == null) status = "در حال دریافت اندازهٔ میز…"
                else {
                    status = "منتظر اعلام آمادگی مهمان"
                    link!!.send(DotsLan.offer(checkNotNull(match).board.size))
                }
            }
            message.startsWith("state:offer:") && saved == null && phase == Phase.OFFER -> {
                val offeredSize = message.removePrefix("state:offer:").toInt()
                require(offeredSize in 2..5 && message == DotsLan.offer(offeredSize))
                guest = DotsLan.Guest(offeredSize)
                phase = Phase.ACCEPT
                status = kit.n("صفحهٔ $offeredSize×$offeredSize • مهرهٔ شما فیروزه‌ای است")
            }
            message == "move:ready" && saved != null && phase == Phase.OFFER -> {
                phase = Phase.ACCEPT
                status = "مهمان آماده است."
            }
            message.startsWith("state:board:") && saved == null && (phase == Phase.SYNC || phase == Phase.PLAY) -> {
                checkNotNull(guest).receive(message)
                phase = Phase.PLAY
            }
            message.startsWith("move:edge:") && saved != null && phase == Phase.PLAY -> commit(DotsLan.applyGuest(checkNotNull(match), message))
            else -> error("Unexpected Dots room message")
        }
    }

    private fun commit(next: DotsMatch) {
        val update = checkNotNull(room).copy(match = next)
        checkNotNull(saved).save(update, next.result != null)
        room = update
        link!!.send(DotsLan.board(next))
    }

    override fun build(): View = scaffold(DOTS_TITLE, "دو گوشی") {
        val current = match
        if (phase == Phase.PLAY && current != null) {
            val side = if (saved != null) 1 else 2
            val enabled = current.result == null && current.turn == side && guest?.pending == null
            addView(kit.text("شما ${dotsSide(side)} هستید • ${link?.quality().orEmpty()}"), kit.spaced())
            addView(dotsBoard(current, enabled) { edge ->
                if (phase == Phase.PLAY && match === current && current.turn == side && guest?.pending == null) guarded {
                    if (saved != null) commit(current.play(edge))
                    else link!!.send(checkNotNull(guest).propose(edge))
                }
            }, kit.spaced())
            if (guest?.pending != null) addView(kit.text("در انتظار ثبت حرکت روی میز میزبان…"))
            if (current.result != null) addView(kit.button("پایان و بازگشت") { host.pop() })
            return@scaffold
        }
        if (status.isNotEmpty()) addView(kit.text(status, TextStyle.HEADING, Royal.goldLight, Gravity.CENTER), kit.spaced())
        qr?.let { code ->
            val width = (host.resources.displayMetrics.widthPixels - kit.dp(64)).coerceIn(kit.dp(180), kit.dp(320))
            addView(ImageView(host).apply {
                contentDescription = "کد دعوت خصوصی نقطه‌بازی"
                setImageBitmap(TransferPlatform.bitmap(code))
            }, LinearLayout.LayoutParams(width, width).apply { gravity = Gravity.CENTER_HORIZONTAL })
            addView(connectCode(code), kit.spaced())
        }
        if (phase == Phase.ACCEPT) {
            addView(kit.button(if (saved == null) "آماده‌ام" else "پذیرش مهمان") {
                if (phase == Phase.ACCEPT) guarded {
                    if (saved == null) {
                        phase = Phase.SYNC
                        status = "در انتظار پذیرش میزبان…"
                        link!!.send("move:ready")
                    } else {
                        link!!.approve()
                        phase = Phase.PLAY
                        link!!.send(DotsLan.board(checkNotNull(match)))
                    }
                }
            }, kit.spaced())
            if (saved != null) addView(kit.button("رد درخواست", ButtonKind.SECONDARY) {
                if (phase == Phase.ACCEPT) guarded { disconnect("درخواست رد شد.") }
            })
        }
        if (phase == Phase.IDLE && saved != null) {
            if (current != null) {
                addView(kit.button(if (current.result == null) "دعوت و ادامهٔ میز قبلی" else "دعوت و نمایش نتیجهٔ میز قبلی") {
                    connect()
                }, kit.spaced())
                addView(dotsBoard(current, false) {}, kit.spaced())
            }
            addView(kit.button(kit.n("میز تازه • $size×$size"), ButtonKind.SECONDARY) {
                if (saved.hasSave) kit.confirm("میز تازه", "ذخیرهٔ میز قبلی جایگزین شود؟") { newRoom() }
                else newRoom()
            })
        } else if (phase == Phase.IDLE) addView(kit.button("بازگشت به نقطه‌بازی") { host.pop() })
    }
}
