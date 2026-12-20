package com.meysam.divanemtiaz.seabattle

import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import com.meysam.divanemtiaz.*
import java.util.UUID

internal class SeaLanScreen(host: MainActivity, private val invite: Invite?) : ConnectGameScreen(host) {
    private enum class Phase { IDLE, CONNECTING, OFFER, REPLACE, DEPLOY, WAIT, APPROVE, PLAY }
    private val isHost = invite == null
    private val store = SeaSave(host, if (isHost) SeaMode.HOST else SeaMode.GUEST)
    private var room = store.room()
    private val peer get() = room?.peer
    private var phase = Phase.IDLE
    private var link: LocalLink? = null
    private var qr: String? = null
    private var status = ""
    private var firstShow = true
    private var vertical = false
    private var offeredRoom: String? = null
    private var offeredLog: SeaHistory? = null
    override val ongoingRoom get() = phase == Phase.PLAY && peer?.history?.winner == null

    override fun onShow() {
        if (!firstShow) return
        firstShow = false
        if (!isHost) connect()
    }

    override fun onHide() { disconnect("اتصال بسته شد.") }

    private fun connect() {
        if (phase != Phase.IDLE || host.current !== this) return
        if (isHost && peer?.fleet?.ready != true) return
        phase = Phase.CONNECTING
        status = "در انتظار اتصال در وای‌فای مشترک…"
        link = LocalLink(host, SeaWire.TOPIC, invite, if (isHost) room?.id else null, SeaRules.ID, ::receive)
        link!!.start()
        host.refresh()
    }

    private fun newRoom() {
        if (phase != Phase.IDLE || host.current !== this) return
        val new = runCatching { store.newRoom() }.getOrNull()
        if (new == null) kit.toast("میز تازه ذخیره نشد.")
        else { room = new; host.refresh() }
    }

    private fun disconnect(message: String) {
        link?.close()
        link = null
        qr = null
        phase = Phase.IDLE
        status = message
        offeredLog = null
        offeredRoom = null
    }

    private fun guarded(action: () -> Unit) {
        if (host.current !== this || link == null) return
        try { action() } catch (_: Exception) {
            disconnect("همگام‌سازی متوقف شد. می‌توانید با همان ذخیره و دعوت تازه ادامه دهید.")
        }
        host.refresh()
    }

    private fun send(payload: String) = checkNotNull(link).send((if (isHost) "state:" else "move:") + payload)

    private fun savePeer(next: SeaPeer) {
        val current = checkNotNull(room)
        if (next === current.peer) return
        val update = current.copy(peer = next)
        store.save(update, if (current.peer.history.winner == null) next.history.winner else null)
        room = update
    }

    private fun guestDeploy(id: String) {
        val current = room
        if (current?.id != id) {
            room = SeaSave.Room(id, SeaPeer.new(2)).also { store.save(it) }
        }
        phase = Phase.DEPLOY
        status = "ناوهای فیروزه‌ای روی گوشی شما می‌مانند."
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
                    status = "منتظر آمادگی مهمان"
                    send("offer:${checkNotNull(room).id}")
                } else status = "در حال دریافت شناسهٔ میز…"
            }
            message.startsWith("state:offer:") && !isHost && phase == Phase.OFFER -> {
                val id = message.removePrefix("state:offer:")
                require(UUID.fromString(id).toString() == id && link!!.matchesMatch(id))
                if (store.hasSave && room?.id != id) {
                    offeredRoom = id
                    phase = Phase.REPLACE
                    status = "این دعوت برای میز دیگری است. پذیرفتن آن ذخیرهٔ مهمان را جایگزین می‌کند."
                } else guestDeploy(id)
            }
            message.startsWith("move:sync:") && isHost && phase == Phase.OFFER -> {
                offeredLog = SeaHistory.decode(message.removePrefix("move:sync:"))
                phase = Phase.APPROVE
                status = "مهمان آماده است."
            }
            message.startsWith("state:sync:") && !isHost && phase == Phase.WAIT -> {
                val next = checkNotNull(peer).sync(SeaHistory.decode(message.removePrefix("state:sync:")))
                savePeer(next)
                phase = Phase.PLAY
                if (next.pending != null) send(SeaWire.fire(next))
            }
            phase == Phase.PLAY -> exchange(message.removePrefix(if (isHost) "move:" else "state:"))
            else -> error("Unexpected Sea Battle room message")
        }
    }

    private fun exchange(payload: String) {
        val current = checkNotNull(peer)
        when {
            payload.startsWith("fire:") -> {
                val (revision, cell) = SeaWire.readFire(payload)
                val (next, answer) = current.defend(revision, cell)
                savePeer(next)
                send(SeaWire.answer(revision, answer))
            }
            payload.startsWith("answer:") -> {
                val (revision, answer) = SeaWire.readAnswer(payload)
                savePeer(current.accept(revision, answer))
            }
            else -> error("Unexpected Sea Battle play message")
        }
    }

    override fun build(): View = scaffold(SEA_TITLE, "دو گوشی • ناوهای محرمانه") {
        val current = peer
        if (phase == Phase.PLAY && current != null) {
            val winner = current.history.winner
            val active = winner == null && current.history.turn == current.side && current.pending == null
            addView(kit.text(if (winner != null) "${seaSide(winner)} برنده شد" else "نوبت ${seaSide(current.history.turn)}",
                TextStyle.HEADING, Royal.goldLight), kit.spaced())
            addView(kit.text(kit.n("شما ${seaSide(current.side)} هستید • ناوهای غرق‌شدهٔ حریف ${current.history.sunk(current.side)}")), kit.spaced())
            addView(kit.section("صفحهٔ هدف"))
            addView(seaGrid(null, current.history.shots(current.side), active, tap = { cell ->
                if (active && current === peer && phase == Phase.PLAY) guarded {
                    val next = current.prepare(cell)
                    savePeer(next)
                    send(SeaWire.fire(next))
                }
            }), kit.spaced())
            if (current.pending != null) addView(kit.text("در انتظار پاسخ شلیک…"), kit.spaced())
            addView(kit.section("ناوهای خودتان"))
            addView(seaGrid(current.fleet, current.history.shots(3 - current.side), false), kit.spaced())
            if (winner != null) addView(kit.button("پایان و بازگشت") { host.pop() })
            return@scaffold
        }
        if (status.isNotEmpty()) addView(kit.text(status, TextStyle.HEADING, Royal.goldLight), kit.spaced())
        qr?.let { code ->
            val width = (host.resources.displayMetrics.widthPixels - kit.dp(64)).coerceIn(kit.dp(180), kit.dp(320))
            addView(ImageView(host).apply {
                contentDescription = "کد دعوت خصوصی نبرد دریایی"
                setImageBitmap(TransferPlatform.bitmap(code))
            }, LinearLayout.LayoutParams(width, width).apply { gravity = Gravity.CENTER_HORIZONTAL })
            addView(connectCode(code), kit.spaced())
        }
        if (phase == Phase.REPLACE) addView(kit.button("پذیرش میز تازه") {
            if (phase == Phase.REPLACE) guarded { guestDeploy(checkNotNull(offeredRoom)) }
        }, kit.spaced())
        if (phase == Phase.IDLE && isHost) {
            if (current != null) {
                if (current.history.revision == 0 && current.pending == null && !current.fleet.ready) {
                    addDeployment(this, current.fleet, vertical, { vertical = !vertical; host.refresh() }) { next ->
                        changeFleet(current, next)
                    }
                }
                if (current.fleet.ready) addView(kit.button("دعوت و ادامهٔ میز ذخیره‌شده") { connect() }, kit.spaced())
            }
            addView(kit.button("میز تازه", ButtonKind.SECONDARY) {
                if (store.hasSave) kit.confirm("میز تازه", "ذخیرهٔ میز قبلی جایگزین شود؟") { newRoom() }
                else newRoom()
            })
        } else if (phase == Phase.IDLE) addView(kit.button("بازگشت به نبرد دریایی") { host.pop() })
        if (phase == Phase.DEPLOY && current != null) {
            if (!current.fleet.ready) addDeployment(this, current.fleet, vertical, { vertical = !vertical; host.refresh() }) { next ->
                changeFleet(current, next)
            }
            else addView(kit.button("آماده‌ام • ورود به نبرد") {
                if (current === peer && phase == Phase.DEPLOY) guarded {
                    phase = Phase.WAIT
                    status = "در انتظار پذیرش میزبان…"
                    send(SeaWire.sync(current))
                }
            }, kit.spaced())
        }
        if (phase == Phase.APPROVE && current != null) {
            addView(kit.button("پذیرش مهمان") {
                if (phase == Phase.APPROVE) guarded {
                    val next = current.sync(checkNotNull(offeredLog))
                    link!!.approve()
                    savePeer(next)
                    phase = Phase.PLAY
                    send(SeaWire.sync(next))
                    if (next.pending != null) send(SeaWire.fire(next))
                }
            }, kit.spaced())
            addView(kit.button("رد درخواست", ButtonKind.SECONDARY) {
                if (phase == Phase.APPROVE) guarded { disconnect("دعوت رد شد.") }
            })
        }
    }

    private fun changeFleet(before: SeaPeer, after: SeaFleet) {
        if (host.current !== this || before !== peer) return
        if (runCatching { savePeer(before.deploy(after)) }.isFailure) kit.toast("چینش ذخیره نشد.")
        host.refresh()
    }
}
