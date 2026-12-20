package com.meysam.divanemtiaz.checkers

import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import com.meysam.divanemtiaz.*

internal class CheckersLanScreen(host: MainActivity, private val invite: Invite?) : ConnectGameScreen(host) {
    private enum class Phase { IDLE, CONNECTING, OFFER, ACCEPT, SYNC, PLAY }

    private val save = if (invite == null) CheckersSave(host, CheckersMode.LAN) else null
    private var room = save?.room()
    private var guest = CheckersLan.Guest()
    private val match get() = room?.match ?: guest.match
    private val selection = CheckersSelection()
    private var link: LocalLink? = null
    private var phase = Phase.IDLE
    private var qr: String? = null
    private var status = ""
    private var chunks = emptyList<String>()
    private var nextAck = 0
    private var firstShow = true
    override val ongoingRoom get() = phase == Phase.PLAY && match?.position?.result == null

    override fun onShow() {
        if (!firstShow) return
        firstShow = false
        if (save == null) connect()
    }

    override fun onHide() { disconnect("اتصال بسته شد.") }

    private fun connect() {
        if (phase != Phase.IDLE || host.current !== this) return
        guest = CheckersLan.Guest()
        phase = Phase.CONNECTING
        status = "در انتظار اتصال در وای‌فای مشترک…"
        link = LocalLink(host, CheckersLan.TOPIC, invite, room?.id, CheckersVariant.ENGLISH.id, ::receive)
        link!!.start()
        host.refresh()
    }

    private fun disconnect(message: String) {
        link?.close()
        link = null
        qr = null
        selection.reset()
        phase = Phase.IDLE
        status = message
        chunks = emptyList()
    }

    private fun fresh() {
        if (phase != Phase.IDLE || host.current !== this) return
        val next = runCatching { checkNotNull(save).startRoom() }.getOrNull()
        if (next == null) kit.toast("ساخت و ذخیرهٔ میز تازه ممکن نشد.")
        else { room = next; connect() }
    }

    private fun guarded(action: () -> Unit) {
        if (host.current !== this || link == null) return
        try { action() } catch (_: Exception) {
            disconnect("همگام‌سازی متوقف شد. میزبان می‌تواند از آخرین حرکت ذخیره‌شده دوباره دعوت کند.")
        }
        host.refresh()
    }

    private fun receive(message: String) = guarded {
        when {
            message == "lost" -> disconnect("ارتباط قطع شد. برای ادامه، میزبان دعوت تازه بسازد.")
            message.startsWith("qr:") && save != null && phase == Phase.CONNECTING -> {
                qr = message.removePrefix("qr:")
                status = "هم‌بازی کد خصوصی را اسکن کند • اعتبار ۹۰ ثانیه"
            }
            message == "ready" && phase == Phase.CONNECTING -> {
                qr = null
                phase = Phase.OFFER
                if (save != null) {
                    status = "منتظر اعلام آمادگی مهمان"
                    link!!.send("state:offer:${CheckersVariant.ENGLISH.id}")
                } else status = "در حال دریافت مشخصات میز…"
            }
            message == "state:offer:${CheckersVariant.ENGLISH.id}" && save == null && phase == Phase.OFFER -> {
                phase = Phase.ACCEPT
                status = "شما با مهرهٔ سفید بازی می‌کنید."
            }
            message == "move:ready" && save != null && phase == Phase.OFFER -> {
                phase = Phase.ACCEPT
                status = "مهمان آماده است."
            }
            message.startsWith("state:log:") && save == null && phase == Phase.SYNC -> {
                val index = guest.receiveLog(message)
                link!!.send("move:sync:$index")
                if (guest.match != null) phase = Phase.PLAY
            }
            message == "move:sync:$nextAck" && save != null && phase == Phase.SYNC -> {
                nextAck++
                if (nextAck == chunks.size) {
                    phase = Phase.PLAY
                    chunks = emptyList()
                } else link!!.send(chunks[nextAck])
            }
            message.startsWith("move:turn:") && save != null && phase == Phase.PLAY -> {
                val (revision, move) = CheckersLan.readMove(message, "move:turn")
                val current = checkNotNull(match)
                if (revision < current.revision) {
                    require(revision % 2 == 1 && current.history[revision] == move)
                    link!!.send(CheckersLan.command("state:turn", revision, move))
                } else commit(2, revision, move)
            }
            message.startsWith("state:turn:") && save == null && phase == Phase.PLAY -> guest.receiveTurn(message)
            else -> error("Unexpected Dama room message")
        }
    }

    private fun commit(side: Int, revision: Int, move: CheckersMove) {
        val current = checkNotNull(room)
        val next = current.match.play(side, revision, move)
        val checkpoint = current.copy(match = next)
        checkNotNull(save).save(checkpoint, next.position.result != null)
        room = checkpoint
        link!!.send(CheckersLan.command("state:turn", revision, move))
    }

    override fun build(): View = scaffold(CHECKERS_TITLE, "دو گوشی • $CHECKERS_VARIANT") {
        val current = match
        if (phase == Phase.PLAY && current != null) {
            val side = if (save != null) 1 else 2
            addView(kit.text("شما ${checkersSide(side)} هستید • ${link?.quality().orEmpty()}", TextStyle.BODY_BOLD), kit.spaced())
            val enabled = guest.pending == null && current.position.turn == side && current.position.result == null
            addView(checkersBoard(current.position, selection, enabled) { square ->
                if (phase == Phase.PLAY && current === match && guest.pending == null && current.position.turn == side) {
                    val move = selection.tap(square, current.position.legalMoves())
                    if (move == null) host.refresh() else guarded {
                        if (save != null) commit(side, current.revision, move) else link!!.send(guest.propose(move))
                    }
                }
            }, kit.spaced())
            if (guest.pending != null) addView(kit.text("در انتظار ثبت حرکت روی میز میزبان…"))
            if (current.position.result != null) addView(kit.button("پایان و بازگشت") { host.pop() })
            return@scaffold
        }
        if (status.isNotEmpty()) addView(kit.text(status, TextStyle.HEADING, Royal.goldLight, Gravity.CENTER), kit.spaced())
        qr?.let { code ->
            val size = (host.resources.displayMetrics.widthPixels - kit.dp(64)).coerceIn(kit.dp(180), kit.dp(320))
            addView(ImageView(host).apply {
                contentDescription = "کد دعوت خصوصی داما"
                setImageBitmap(TransferPlatform.bitmap(code))
            }, LinearLayout.LayoutParams(size, size).apply { gravity = Gravity.CENTER_HORIZONTAL })
            addView(connectCode(code), kit.spaced())
        }
        if (phase == Phase.ACCEPT && save == null) {
            addView(kit.button("آماده‌ام") {
                if (phase == Phase.ACCEPT) guarded {
                    phase = Phase.SYNC
                    status = "منتظر پذیرش میزبان و دریافت بازی…"
                    link!!.send("move:ready")
                }
            })
        }
        if (phase == Phase.ACCEPT && save != null) {
            addView(kit.button("پذیرش مهمان") {
                if (phase == Phase.ACCEPT) guarded {
                    link!!.approve()
                    chunks = CheckersLan.chunks(checkNotNull(match))
                    nextAck = 0
                    phase = Phase.SYNC
                    status = "در حال ارسال بازی به مهمان…"
                    link!!.send(chunks[0])
                }
            }, kit.spaced())
            addView(kit.button("رد درخواست", ButtonKind.SECONDARY) {
                if (phase == Phase.ACCEPT) guarded { disconnect("درخواست رد شد.") }
            })
        }
        if (phase == Phase.IDLE && save != null) {
            if (current != null) {
                val action = if (current.position.result == null) "دعوت و ادامهٔ میز ذخیره‌شده" else "دعوت و نمایش نتیجهٔ میز قبلی"
                addView(kit.button(action) { connect() }, kit.spaced())
                addView(checkersBoard(current.position, selection, false) {}, kit.spaced())
            } else if (save.hasSave) addView(kit.text("ذخیرهٔ میز پیشین خوانده نشد."), kit.spaced())
            addView(kit.button("میز تازه", ButtonKind.SECONDARY) {
                if (save.hasSave) kit.confirm("میز تازه", "ذخیرهٔ میز پیشین جایگزین شود؟") { fresh() }
                else fresh()
            })
        }
        if (phase == Phase.IDLE && save == null) {
            if (current?.position?.result != null) addView(checkersBoard(current.position, selection, false) {}, kit.spaced())
            addView(kit.button("بازگشت به داما") { host.pop() })
        }
    }
}
