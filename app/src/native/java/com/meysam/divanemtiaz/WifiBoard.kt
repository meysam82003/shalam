package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import java.util.UUID

/** One active local table per game. Its ID pins the guest seat across invitation rotations.
 * The log contains no network credentials. Result counters and the terminal move commit together. */
internal class BoardCheckpoint(private val store: KeyValueStore, val kind: BoardKind) {
    private val key = "connect_board_v1_" + kind.name
    private var raw = store.get(key)
    val hasSave get() = raw != null
    var id = ""
        private set
    var board = LineBoard(kind)
        private set

    init {
        raw?.let { record ->
            runCatching {
                require(record.length <= 293)
                val uuid = record.substringBefore('|')
                require(UUID.fromString(uuid).toString() == uuid)
                val restored = LineBoard.restore(record.substringAfter('|'))
                require(restored.kind == kind && record == "$uuid|${restored.snapshot()}")
                board = restored
                id = uuid
            }
        }
    }

    val valid get() = id.isNotEmpty()
    fun wins(side: Int) = store.get("${key}_$side")?.toLongOrNull() ?: 0L

    fun startNew() = save(UUID.randomUUID().toString(), LineBoard(kind))

    fun place(side: Int, rev: Int, at: Int) {
        check(valid)
        val next = board.copyPosition()
        next.place(side, rev, at)
        save(id, next)
    }

    /** Ignore only an exact retransmission. An out-of-turn or altered move never reaches storage. */
    fun receiveMove(message: String) {
        val fields = message.split(':')
        require(fields.size == 3)
        val rev = fields[1].toInt()
        val at = fields[2].toInt()
        require(message == "move:$rev:$at")
        if (rev < board.revision) {
            require(rev >= 0 && board.moves[rev] == at)
            val then = LineBoard.restore(kind.name + ":" + board.moves.take(rev).joinToString(","))
            require(then.turn == 2)
        } else place(2, rev, at)
    }

    private fun save(uuid: String, next: LineBoard) = synchronized(store) {
        check(store.get(key) == raw) { "Board replaced" }
        val record = "$uuid|${next.snapshot()}"
        val edits = mutableMapOf<String, String?>(key to record)
        next.result?.let { edits["${key}_$it"] = (wins(it) + 1L).toString() }
        store.write(edits)
        raw = record
        id = uuid
        board = next
    }
}

/** First snapshot restores the room. Afterwards only a single legal move can advance it. */
internal class BoardGuest(kind: BoardKind) {
    var board = LineBoard(kind)
        private set
    private var requested: Int? = null
    val pending get() = requested != null
    private var initialized = false

    fun propose(at: Int): String {
        require(initialized && !pending && board.turn == 2 && at in board.legal())
        requested = at
        return "move:${board.revision}:$at"
    }

    fun accept(raw: String, openingRevision: Int) {
        val next = LineBoard.restore(raw)
        require(next.kind == board.kind && next.snapshot() == raw)
        if (!initialized) {
            require(next.revision == openingRevision)
            initialized = true
        } else {
            if (next.moves == board.moves) return
            require(next.revision == board.revision + 1 && next.moves.dropLast(1) == board.moves)
            if (board.turn == 2) require(next.moves.last() == requested)
        }
        board = next
        requested = null
    }
}

internal class WifiBoard(host: MainActivity, private val kind: BoardKind, private val invite: Invite?) : ConnectGameScreen(host) {
    private enum class Phase { IDLE, CONNECTING, REQUEST, OFFER, WAIT, APPROVE, PLAY }
    private val save = if (invite == null) BoardCheckpoint(host.repo.store, kind) else null
    private val guest = BoardGuest(kind)
    private val board get() = save?.board ?: guest.board
    private var room: LocalLink? = null
    private var qr: String? = null
    private var phase = Phase.IDLE
    private var started = false
    private var revision = 0
    private var status = ""
    override val ongoingRoom get() = phase == Phase.PLAY && board.result == null

    override fun onShow() {
        if (!started) {
            started = true
            if (save == null || !save.hasSave) {
                if (save == null) connect() else fresh()
                return
            }
        }
        host.refresh()
    }

    override fun onHide() {
        if (room != null) stop("ارتباط بسته شد. برای ادامه از کد تازه استفاده کنید.")
    }

    private fun stop(reason: String) {
        room?.close()
        room = null
        phase = Phase.IDLE
        qr = null
        status = reason
    }

    private fun fresh() {
        if (phase != Phase.IDLE || host.current !== this) return
        try {
            save!!.startNew()
            connect()
        } catch (_: Exception) {
            stop("ذخیرهٔ بازی ممکن نشد. صفحهٔ میزبانی را دوباره باز کنید.")
            host.refresh()
        }
    }

    private fun connect() {
        if (phase != Phase.IDLE || host.current !== this) return
        phase = Phase.CONNECTING
        status = "در انتظار اتصال محلی…"
        room = LocalLink(host, kind.name, invite, save?.id, if (save != null) kind.name else null, ::receive)
        room!!.start()
        host.refresh()
    }

    private fun publish() { room?.send("state:" + board.snapshot()) }

    private fun update(action: () -> Unit) {
        if (host.current !== this || room == null) return
        try {
            action()
        } catch (_: Exception) {
            stop("بازی متوقف شد. برای ادامه، میزبان از آخرین حرکت ذخیره‌شده دعوت تازه بسازد.")
        }
        host.refresh()
    }

    private fun receive(msg: String) = update {
        when {
            msg.startsWith("qr:") && save != null && phase == Phase.CONNECTING -> {
                qr = msg.drop(3)
                status = "فقط هم‌بازی‌تان کد را اسکن کند. اعتبار ۹۰ ثانیه"
            }
            msg == "ready" && phase == Phase.CONNECTING -> {
                qr = null
                if (save != null) {
                    revision = board.revision
                    phase = Phase.REQUEST
                    status = "منتظر اعلام آمادگی هم‌بازی"
                    room?.send("state:offer:${kind.name}:$revision")
                } else {
                    phase = Phase.OFFER
                    status = "دریافت مشخصات میز…"
                }
            }
            msg.startsWith("state:offer:") && save == null && phase == Phase.OFFER -> {
                revision = msg.substringAfterLast(':').toInt()
                require(revision in 0..kind.width * kind.height && msg == "state:offer:${kind.name}:$revision")
                phase = Phase.REQUEST
                status = "شما ضربدر هستید • ${kit.n(revision)} حرکت ثبت شده"
            }
            msg == "move:ready:$revision" && save != null && phase == Phase.REQUEST -> {
                phase = Phase.APPROVE
                status = "هم‌بازی آماده است"
            }
            msg.startsWith("move:") && save != null && phase == Phase.PLAY -> {
                save.receiveMove(msg)
                publish()
            }
            msg.startsWith("state:") && save == null && (phase == Phase.WAIT || phase == Phase.PLAY) -> {
                guest.accept(msg.drop(6), revision)
                phase = Phase.PLAY
            }
            else -> error("protocol")
        }
    }

    override fun build(): View = scaffold(kind.title, "دو گوشی • بدون اینترنت") {
        if (phase == Phase.PLAY) {
            val seat = if (save != null) 1 else 2
            val side = if (save != null) "شما دایره هستید" else "شما ضربدر هستید"
            addView(kit.text(side + "  " + room?.quality().orEmpty(), TextStyle.BODY_BOLD, Royal.goldLight, Gravity.CENTER))
            val current = board
            addView(boardView(current, !guest.pending && seat == current.turn) { p ->
                if (phase != Phase.PLAY || guest.pending || current !== board || current.turn != seat) return@boardView
                update {
                    if (save != null) {
                        save.place(1, board.revision, p)
                        publish()
                    } else room?.send(guest.propose(p))
                }
            })
            if (guest.pending) addView(kit.text("منتظر تأیید حرکت…"))
            return@scaffold
        }
        if (status.isNotEmpty()) addView(kit.text(status, TextStyle.HEADING, Royal.goldLight, Gravity.CENTER), kit.spaced())
        qr?.let { code ->
            val size = minOf(host.resources.displayMetrics.widthPixels - kit.dp(64), kit.dp(330))
            addView(ImageView(host).apply { setImageBitmap(TransferPlatform.bitmap(code)) },
                LinearLayout.LayoutParams(size, size).apply { gravity = Gravity.CENTER_HORIZONTAL })
            addView(connectCode(code))
        }
        if (phase == Phase.REQUEST && save == null) addView(kit.button("آماده‌ام") {
            if (phase == Phase.REQUEST) update {
                phase = Phase.WAIT
                status = "منتظر تأیید میزبان"
                room?.send("move:ready:$revision")
            }
        })
        if (phase == Phase.APPROVE) {
            addView(kit.button("پذیرش هم‌بازی") {
                if (phase == Phase.APPROVE) update {
                    room!!.approve()
                    phase = Phase.PLAY
                    publish()
                }
            })
            addView(kit.button("رد درخواست", ButtonKind.SECONDARY) {
                if (phase == Phase.APPROVE) update { stop("درخواست رد شد.") }
            })
        }
        if (phase == Phase.IDLE) {
            if (save == null) {
                if (board.result != null) addView(boardView(board, false) {})
                addView(kit.button("بازگشت به اتاق‌ها") { host.pop() })
            } else {
                if (save.valid) {
                    addView(kit.section("آخرین میز • ${kit.n(board.revision)} حرکت"))
                    val label = if (board.result == null) "دعوت هم‌بازی و ادامه" else "ارسال دوبارهٔ نتیجه به هم‌بازی"
                    addView(kit.button(label) { connect() }, kit.spaced())
                } else if (save.hasSave) addView(kit.text("ذخیرهٔ قبلی معتبر نیست. تا تأیید شما جایگزین نمی‌شود."))
                addView(kit.button("میز تازه", ButtonKind.SECONDARY) {
                    if (save.hasSave) kit.confirm("میز تازه", "ذخیرهٔ این میز و امکان اتصال مجدد به آن جایگزین شود؟") { fresh() }
                    else fresh()
                }, kit.spaced())
                if (save.valid) {
                    addView(kit.text("برد میزبان ${kit.n(save.wins(1))}  •  برد مهمان ${kit.n(save.wins(2))}  •  مساوی ${kit.n(save.wins(0))}"))
                    addView(boardView(board, false) {})
                }
            }
        }
        addView(kit.text("با ترک صفحه اتصال بسته می‌شود. بازی در گوشی میزبان ذخیره می‌شود. برای ادامه، همان هم‌بازی باید با کد تازه وصل شود.", TextStyle.LABEL, Royal.muted))
    }
}
