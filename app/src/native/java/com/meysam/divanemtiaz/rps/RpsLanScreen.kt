package com.meysam.divanemtiaz.rps

import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import com.meysam.divanemtiaz.*
import java.util.UUID

internal class RpsLanScreen(host: MainActivity, private val limit: Int, private val invite: Invite?) : ConnectGameScreen(host) {
    private enum class Phase { IDLE, CONNECTING, OFFER, ACCEPT, APPROVE, SYNC, PLAY }
    private val isHost = invite == null
    private val store = RpsSave(host, if (isHost) RpsMode.HOST else RpsMode.GUEST)
    private var peer = store.peer()
    private var phase = Phase.IDLE
    private var link: LocalLink? = null
    private var status = ""
    private var qr: String? = null
    private var firstShow = true
    private var proposal: Pair<String, Int>? = null
    private var offeredLog: List<RpsProof>? = null
    private var lastLock = -1
    private var lastReveal = -1
    override val ongoingRoom get() = phase == Phase.PLAY && peer?.match?.result == null

    override fun onShow() {
        if (!firstShow) return
        firstShow = false
        if (!isHost) connect()
    }

    override fun onHide() { disconnect("اتصال بسته شد.") }

    private fun connect() {
        if (phase != Phase.IDLE || host.current !== this) return
        if (isHost && peer == null) return
        lastLock = -1
        lastReveal = -1
        phase = Phase.CONNECTING
        status = "در انتظار اتصال در وای‌فای مشترک…"
        link = LocalLink(host, RPS_TOPIC, invite, if (isHost) peer?.room else null, RPS_TOPIC, ::receive)
        link!!.start()
        host.refresh()
    }

    private fun startHost() {
        if (phase != Phase.IDLE || host.current !== this) return
        val next = runCatching { store.newHost(limit) }.getOrNull()
        if (next == null) kit.toast("میز تازه ذخیره نشد.")
        else { peer = next; connect() }
    }

    private fun disconnect(message: String) {
        link?.close()
        link = null
        qr = null
        phase = Phase.IDLE
        status = message
        proposal = null
        offeredLog = null
    }

    private fun guarded(action: () -> Unit) {
        if (host.current !== this || link == null) return
        try { action() } catch (_: Exception) {
            disconnect("همگام‌سازی متوقف شد. می‌توانید با همان ذخیره و دعوت تازه ادامه دهید.")
        }
        host.refresh()
    }

    private fun send(payload: String) = checkNotNull(link).send((if (isHost) "state:" else "move:") + payload)

    private fun save(next: RpsPeer) {
        val current = peer
        if (next === current) return
        store.save(next, if (current?.room == next.room && current.match.result == null) next.match.result else null)
        peer = next
    }

    private fun announce() {
        val current = checkNotNull(peer)
        if (current.own != null && current.revision > lastLock) {
            send("lock:${current.revision}:${current.commitment()}")
            lastLock = current.revision
        }
        if (current.readyToReveal && current.revision > lastReveal) {
            send("reveal:${current.revision}:${current.revealed().encode()}")
            lastReveal = current.revision
        }
    }

    private fun receive(message: String) = guarded {
        when {
            message == "lost" -> disconnect("ارتباط قطع شد. برای ادامه دعوت تازه لازم است.")
            message.startsWith("qr:") && isHost && phase == Phase.CONNECTING -> {
                qr = message.removePrefix("qr:")
                status = "کد دعوت خصوصی • اعتبار ۹۰ ثانیه"
            }
            message == "ready" && phase == Phase.CONNECTING -> {
                qr = null
                phase = Phase.OFFER
                if (isHost) {
                    val current = checkNotNull(peer)
                    status = "منتظر اعلام آمادگی مهمان"
                    send("offer:${current.room}:${current.match.limit}")
                } else status = "در حال دریافت مشخصات میز…"
            }
            message.startsWith("state:offer:") && !isHost && phase == Phase.OFFER -> {
                val fields = message.split(':')
                require(fields.size == 4)
                val id = fields[2]
                val rounds = fields[3].toInt()
                require(UUID.fromString(id).toString() == id && link!!.matchesMatch(id) && rounds in listOf(1, 3, 5, 7))
                proposal = id to rounds
                phase = Phase.ACCEPT
                status = if (store.hasSave && peer?.room != id) "پذیرش این میز ذخیرهٔ میز قبلی را جایگزین می‌کند."
                else kit.n("مسابقهٔ $rounds دوری • شما نفر دوم هستید.")
            }
            message.startsWith("move:sync:") && isHost && phase == Phase.OFFER -> {
                offeredLog = RpsPeer.publicLog(message.removePrefix("move:sync:"))
                status = "مهمان آماده است."
                phase = Phase.APPROVE
            }
            message.startsWith("state:sync:") && !isHost && phase == Phase.SYNC -> {
                val next = checkNotNull(peer).sync(RpsPeer.publicLog(message.removePrefix("state:sync:")))
                save(next)
                phase = Phase.PLAY
                announce()
            }
            phase == Phase.PLAY -> exchange(message.removePrefix(if (isHost) "move:" else "state:"))
            else -> error("Unexpected RPS room message")
        }
    }

    private fun exchange(message: String) {
        require(message.length <= 78)
        val fields = message.split(':')
        require(fields.size == 3)
        val revision = fields[1].toInt()
        require(fields[1] == revision.toString())
        val current = checkNotNull(peer)
        when (fields[0]) {
            "lock" -> { save(current.acceptLock(revision, fields[2])); announce() }
            "reveal" -> {
                require(revision < current.revision || current.readyToReveal)
                announce()
                save(current.acceptReveal(revision, RpsChoice.decode(fields[2])))
            }
            else -> error("Unexpected RPS turn message")
        }
    }

    override fun build(): View = scaffold(RPS_TITLE, "دو گوشی • انتخاب محرمانه") {
        val current = peer
        if (phase == Phase.PLAY && current != null) {
            addView(kit.text(kit.n("شما نفر ${current.side} هستید")), kit.spaced())
            addView(rpsScore(current.match), kit.spaced())
            if (current.match.result != null) addView(kit.button("پایان و بازگشت") { host.pop() })
            else if (current.own != null) addView(kit.text("انتخاب ثبت شد. تا ثبت انتخاب هر دو نفر پنهان می‌ماند."))
            else {
                if (current.remoteLock != null) addView(kit.text("حریف انتخابش را ثبت کرده است."), kit.spaced())
                addView(rpsChoices { choice ->
                    if (current === peer && phase == Phase.PLAY) guarded {
                        save(current.pick(RpsChoice.new(choice)))
                        announce()
                    }
                })
            }
            return@scaffold
        }
        if (status.isNotEmpty()) addView(kit.text(status, TextStyle.HEADING, Royal.goldLight), kit.spaced())
        qr?.let { code ->
            val width = (host.resources.displayMetrics.widthPixels - kit.dp(64)).coerceIn(kit.dp(180), kit.dp(320))
            addView(ImageView(host).apply { contentDescription = "کد دعوت خصوصی سنگ‌کاغذقیچی"; setImageBitmap(TransferPlatform.bitmap(code)) },
                LinearLayout.LayoutParams(width, width).apply { gravity = Gravity.CENTER_HORIZONTAL })
            addView(connectCode(code), kit.spaced())
        }
        if (phase == Phase.ACCEPT && !isHost) addView(kit.button("پذیرش و اعلام آمادگی") {
            if (phase == Phase.ACCEPT) guarded {
                val (id, rounds) = checkNotNull(proposal)
                val next = peer?.takeIf { it.room == id && it.match.limit == rounds } ?: RpsPeer.new(id, 2, rounds)
                save(next)
                phase = Phase.SYNC
                status = "در انتظار پذیرش میزبان…"
                send("sync:${next.publicLog()}")
            }
        }, kit.spaced())
        if (phase == Phase.APPROVE && current != null) {
            addView(kit.button("پذیرش مهمان") {
                if (phase == Phase.APPROVE) guarded {
                    val next = current.sync(checkNotNull(offeredLog))
                    link!!.approve()
                    save(next)
                    phase = Phase.PLAY
                    send("sync:${next.publicLog()}")
                    announce()
                }
            }, kit.spaced())
            addView(kit.button("رد درخواست", ButtonKind.SECONDARY) {
                if (phase == Phase.APPROVE) guarded { disconnect("دعوت رد شد.") }
            })
        }
        if (phase == Phase.IDLE && isHost) {
            if (current != null) addView(kit.button("دعوت و ادامهٔ میز قبلی") { connect() }, kit.spaced())
            addView(kit.button("میز تازه", ButtonKind.SECONDARY) {
                if (store.hasSave) kit.confirm("میز تازه", "ذخیرهٔ میز قبلی جایگزین شود؟") { startHost() }
                else startHost()
            })
        } else if (phase == Phase.IDLE) addView(kit.button("بازگشت به سنگ‌کاغذقیچی") { host.pop() })
    }
}
