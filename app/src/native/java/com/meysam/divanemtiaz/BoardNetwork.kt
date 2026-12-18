package com.meysam.divanemtiaz

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.ArrayBlockingQueue

object BoardNetwork {
    internal fun family(host:MainActivity,m:FamilyMatch?) {
        if(m!=null) host.push(WifiFamily(host,m,null))
        else host.scanTransfer { raw ->
            if(raw!=null) {
                val invite=runCatching {
                    val seat=raw.split('|')[1].substringAfterLast('.').toInt()
                    require(seat in 1..7)
                    Invite.parse(raw,FamilySeal.topic(seat))
                }.getOrNull()
                if(invite!=null) host.push(WifiFamily(host,null,invite)) else host.kit.toast("دعوت اسم فامیل معتبر نیست")
            }
        }
    }
    fun available() = true
    fun hostNard(host:MainActivity,game:NardGame)=host.push(WifiNard(host,game,null))
    fun joinNard(host:MainActivity) {
        host.scanTransfer { raw ->
            if(raw!=null) {
                val ticket=runCatching { Invite.parse(raw,NardRoom.TOPIC) }.getOrNull()
                if(ticket==null) host.kit.toast("کد میز تخته نرد معتبر نیست")
                else host.push(WifiNard(host,null,ticket))
            }
        }
    }
    fun hostTable(host:MainActivity,match:TableMatch) = host.push(WifiTable(host,match.rules.game,match,null))
    fun joinTable(host:MainActivity,game:TableGame) {
        host.scanTransfer { raw ->
            if(raw!=null) {
                val ticket=runCatching {
                    val seat=raw.split('|')[1].substringAfterLast('.').toInt()
                    require(seat in 1..3)
                    Invite.parse(raw,tableTopic(game,seat))
                }.getOrNull()
                if(ticket==null) host.kit.toast("کد مخصوص صندلی همین بازی را اسکن کنید")
                else host.push(WifiTable(host,game,null,ticket))
            }
        }
    }
    fun create(host: MainActivity, kind: BoardKind) = host.push(WifiBoard(host, kind, null))
    fun join(host: MainActivity, kind: BoardKind) {
        host.scanTransfer { raw ->
            if (raw != null) {
                val invite = runCatching { Invite.parse(raw, kind) }.getOrNull()
                if (invite == null) host.kit.toast("کد نامعتبر است. بازی و نسخهٔ هر دو گوشی باید یکسان باشد.")
                else host.push(WifiBoard(host, kind, invite))
            }
        }
    }
}

internal class Invite(val address: InetAddress, val port: Int, val key: ByteArray, val topic:String) {
    constructor(address:InetAddress, port:Int, key:ByteArray, kind:BoardKind):this(address,port,key,kind.name)
    fun qr() = "DIVAN-LAN-1|${topic}|${B64.encode(address.address, true)}|$port|${B64.encode(key, true)}"
    companion object {
        fun parse(qr:String,kind:BoardKind)=parse(qr,kind.name)
        fun parse(qr: String, topic:String): Invite {
            require(qr.length <= 160)
            val fields = qr.split('|')
            require(fields.size == 5 && fields[0] == "DIVAN-LAN-1" && fields[1] == topic)
            val ip = InetAddress.getByAddress(B64.decode(fields[2]))
            require(ip is Inet4Address && ip.isSiteLocalAddress)
            val port = fields[3].toInt().also { require(it in 1024..65535) }
            val key = B64.decode(fields[4]).also { require(it.size == 32) }
            return Invite(ip, port, key, topic)
        }
    }
}

private class WifiRoute(val net: Network, val ip: Inet4Address, val prefix: Int) {
    fun includes(peer: InetAddress): Boolean = peer is Inet4Address && peer.isSiteLocalAddress && peer != ip &&
        (0 until prefix).all { bit ->
            (ip.address[bit / 8].toInt() xor peer.address[bit / 8].toInt()) and (128 shr (bit % 8)) == 0
        }

    companion object {
        @Suppress("DEPRECATION")
        fun find(ctx: Context): WifiRoute {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            for (net in cm.allNetworks) {
                val caps = cm.getNetworkCapabilities(net) ?: continue
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) continue
                for (link in cm.getLinkProperties(net)?.linkAddresses.orEmpty()) {
                    val ip = link.address
                    if (ip is Inet4Address && ip.isSiteLocalAddress && link.prefixLength in 8..30)
                        return WifiRoute(net, ip, link.prefixLength)
                }
            }
            error("Wi-Fi")
        }
    }
}

/** No listener survives a hidden screen. A rejoin requires a new invitation and explicit approval. */
internal class LocalLink(private val host: MainActivity, private val topic:String, private val invite: Invite?,
                        private val event: (String) -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val outgoing = ArrayBlockingQueue<String>(8)
    @Volatile private var closed = false
    @Volatile private var connection: Socket? = null
    @Volatile private var listener: ServerSocket? = null
    private fun post(s: String) { ui.post { if (!closed) event(s) } }
    fun close() {
        closed = true
        runCatching { listener?.close() }
        runCatching { connection?.close() }
    }
    fun send(text: String) {
        if (!outgoing.offer(text)) { close(); event("lost") }
    }
    fun start() = Thread {
        try {
            val route = WifiRoute.find(host)
            val secret: ByteArray
            val socket: Socket
            if (invite == null) {
                val server = ServerSocket()
                listener = server
                if (closed) { server.close(); return@Thread }
                server.bind(InetSocketAddress(route.ip, 0), 1)
                server.soTimeout = 90000
                secret = ByteArray(32).also { SecureRandom().nextBytes(it) }
                post("qr:" + Invite(route.ip, server.localPort, secret, topic).qr())
                socket = server.accept()
                connection = socket
                server.close()
                require(route.includes(socket.inetAddress))
            } else {
                require(route.includes(invite.address))
                secret = invite.key
                socket = route.net.socketFactory.createSocket()
                connection = socket
                if (closed) { socket.close(); return@Thread }
                socket.connect(InetSocketAddress(invite.address, invite.port), 6000)
            }
            socket.use {
                if (closed) return@Thread
                socket.soTimeout = 8000
                socket.tcpNoDelay = true
                val pipe = LanPipe(socket, secret, invite == null)
                pipe.send(topic)
                require(pipe.read() == topic)
                post("ready")
                val writer = Thread {
                    try {
                        while (!closed && !socket.isClosed) {
                            pipe.send(outgoing.poll(2, java.util.concurrent.TimeUnit.SECONDS) ?: "ping")
                        }
                    } catch (_: Exception) { runCatching { socket.close() } }
                }
                writer.start()
                var window = SystemClock.elapsedRealtime()
                var count = 0
                try {
                    while (!closed) {
                        val msg = pipe.read()
                        val now = SystemClock.elapsedRealtime()
                        if (now - window >= 1000) { count = 0; window = now }
                        require(++count <= 12)
                        if (msg != "ping") {
                            require(msg.startsWith(if (invite == null) "move:" else "state:"))
                            post(msg)
                        }
                    }
                } finally { writer.interrupt() }
            }
        } catch (_: Exception) {
            post("lost")
        } finally {
            runCatching { listener?.close() }
            runCatching { connection?.close() }
        }
    }.start()
}

private class WifiBoard(host: MainActivity, private val kind: BoardKind, private val invite: Invite?) : PlayScreen(host) {
    private val owner = invite == null
    private var room: LocalLink? = null
    private var board = LineBoard(kind)
    private var qr: String? = null
    private var approve = false
    private var live = false
    private var pending = false
    private var status = "اتصال به وای‌فای محلی…"

    override fun onShow() {
        if (room == null && board.result == null) connect()
    }
    override fun onHide() {
        room?.close()
        room = null
        live = false
        qr = null
        approve = false
        pending = false
    }
    private fun connect() {
        status = "در انتظار اتصال محلی…"
        room = LocalLink(host, kind.name, invite, ::receive).also { it.start() }
        host.refresh()
    }
    private fun publish() { room?.send("state:" + board.snapshot()) }
    private fun receive(msg: String) {
        if (host.current !== this) return
        try {
            when {
                msg.startsWith("qr:") && owner && !live && !approve -> {
                    qr = msg.drop(3)
                    status = "فقط هم‌بازی‌تان کد را اسکن کند. اعتبار ۹۰ ثانیه"
                }
                msg == "ready" && !live -> {
                    qr = null
                    approve = owner
                    status = if (owner) "درخواست ورود هم‌بازی" else "منتظر تأیید میزبان"
                }
                msg.startsWith("move:") && owner && live -> {
                    val parts = msg.split(':')
                    require(parts.size == 3)
                    val rev = parts[1].toInt()
                    if (rev == board.revision) board.place(2, rev, parts[2].toInt())
                    publish()
                }
                msg.startsWith("state:") && !owner -> {
                    val next = LineBoard.restore(msg.drop(6))
                    require(next.kind == kind && next.moves.take(board.revision) == board.moves)
                    board = next
                    pending = false
                    live = true
                }
                else -> error("protocol")
            }
        } catch (_: Exception) {
            onHide()
            status = "اتصال متوقف شد. هر دو گوشی به یک وای‌فای وصل باشند. میزبان کد تازه بسازد."
        }
        host.refresh()
    }
    override fun build(): View = scaffold(kind.title, "دو گوشی • بدون اینترنت") {
        if (live || board.result != null) {
            val seat = if (owner) 1 else 2
            addView(kit.text(if (owner) "شما دایره هستید" else "شما ضربدر هستید", TextStyle.BODY_BOLD, Royal.goldLight, Gravity.CENTER))
            addView(boardView(board, live && !pending && seat == board.turn) { p ->
                if (!live || pending || board.turn != seat) return@boardView
                if (owner) { board.place(1, board.revision, p); publish() }
                else { pending = true; room?.send("move:${board.revision}:$p") }
                host.refresh()
            })
        } else {
            addView(kit.text(status, TextStyle.HEADING, Royal.goldLight, Gravity.CENTER), kit.spaced())
            qr?.let { code ->
                val size = minOf(host.resources.displayMetrics.widthPixels - kit.dp(64), kit.dp(330))
                addView(ImageView(host).apply { setImageBitmap(TransferPlatform.bitmap(code)) },
                    LinearLayout.LayoutParams(size, size).apply { gravity = Gravity.CENTER_HORIZONTAL })
            }
            if (approve) addView(kit.button("پذیرش و شروع") {
                approve = false; live = true; publish(); host.refresh()
            })
            if (room == null) addView(kit.button(if (owner) "ساخت کد تازه" else "بازگشت برای اسکن دوباره") {
                if (owner) connect() else host.pop()
            })
            addView(kit.text("با ترک صفحه اتصال بسته می‌شود. در صورت قطع، میزبان از همین صفحه کد تازه می‌سازد و بازی از آخرین حرکت میزبان ادامه پیدا می‌کند.", TextStyle.LABEL, Royal.muted))
        }
    }
}
