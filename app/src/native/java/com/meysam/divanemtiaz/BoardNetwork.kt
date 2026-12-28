package com.meysam.divanemtiaz

import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import java.net.Inet4Address

/** A temporary interruption keeps the room alive. Leaving the page or destroying its activity closes it. */
internal abstract class ConnectGameScreen(host: MainActivity) : PlayScreen(host) {
    protected open val ongoingRoom get() = false

    final override fun onActivityPause() {}
    final override fun onActivityDestroy() = onHide()

    final override fun onBack(): Boolean {
        if (!ongoingRoom) return false
        kit.dialog(
            "خروج از اتاق",
            "با خروج شما بازی متوقف می‌شود. میزبان می‌تواند همان مسابقه را پس از دعوت دوباره ادامه دهد.",
            actions = listOf(
                DialogAction("ماندن در اتاق", ButtonKind.PRIMARY),
                DialogAction("خروج از اتاق", ButtonKind.SECONDARY) {
                    if (host.current === this) host.pop()
                }
            )
        ).show()
        return true
    }
}

object BoardNetwork {
    fun available() = true
    fun panel(screen:Screen,start:()->Unit,join:()->Unit)=RoomAccess.panel(screen,start,join)
    fun hotspotPanel(screen:Screen):View = ConnectHotspot.panel(screen)
    fun hotspotPermission(host:MainActivity,code:Int) { RoomAccess.result(host,code);ConnectHotspot.permissionResult(host,code) }
    fun resumeHotspot(host:MainActivity) = ConnectHotspot.resume(host)
    fun hideHotspot(host:MainActivity) = ConnectHotspot.hide(host)
    fun stopHotspot(host:MainActivity) = ConnectHotspot.stop(host)
    internal fun dolo(host:MainActivity,m:DoloMatch?) {
        if(m!=null) host.push(WifiDolo(host,m,null))
        else joinRoom(host,"دو لو گشنیز",(1..11).map(::doloTopic)){WifiDolo(host,null,it)}
    }
    internal fun hezar(host:MainActivity,m:HezarMatch?) {
        if(m!=null) host.push(WifiHezar(host,m,null))
        else joinRoom(host,"هزارتایی",(1..11).map(::hezarTopic)){WifiHezar(host,null,it)}
    }
    fun hostTable(host:MainActivity,match:TableMatch) = host.push(WifiTable(host,match.rules.game,match,null))
    fun joinTable(host:MainActivity,game:TableGame) = joinRoom(host,game.title,(1..3).map { tableTopic(game,it) }) {
        WifiTable(host,game,null,it)
    }
    internal fun rejoinTable(host:MainActivity,game:TableGame,seat:Int) {
        host.replace(ConnectBrowser(host,game.title,listOf(tableTopic(game,seat))) { WifiTable(host,game,null,it) })
    }
    internal fun joinRoom(host:MainActivity,title:String,topics:List<String>,enter:(Invite)->Screen) {
        host.push(ConnectBrowser(host,title,topics,enter))
    }
}

internal fun Screen.connectCode(raw:String):View {
    val invite=Invite.parse(raw,raw.split('|')[1])
    return kit.button("اتاق ${kit.n(invite.label)} • نمایش کد خصوصی",ButtonKind.SECONDARY) {
        val fields=kit.vertical().apply {
            for(value in listOf(invite.manualAddress(),invite.code())) addView(kit.text(value).apply {
                setTextIsSelectable(true)
                typeface=android.graphics.Typeface.MONOSPACE
                textDirection=View.TEXT_DIRECTION_LTR
            })
        }
        kit.dialog("ورود بدون دوربین",if(invite.radio)"فقط به صاحب صندلی نشان دهید. در ورود دستی هر دو سطر را وارد و سپس گوشی میزبان را انتخاب کنید." else "فقط به صاحب صندلی نشان دهید. در فهرست اتاق‌ها شماره را تطبیق دهید و کد سطر دوم را وارد کنید. برای ورود دستی سطر اول هم لازم است.",
            fields,listOf(DialogAction("بستن"))).show()
    }
}

internal class ConnectBrowser(host:MainActivity,private val title:String,private val topics:List<String>,
    private val enter:(Invite)->Screen):PlayScreen(host) {
    private data class Room(val label:String,val topic:String,val ip:Inet4Address,val port:Int)
    private val rooms=linkedSetOf<Room>()
    private val ui=Handler(Looper.getMainLooper())
    private var scanning=false
    private var token=0
    private var stop:(()->Unit)?=null
    private val finish=Runnable { endScan(); if(host.current===this) host.refresh() }

    private val radio=RoomAccess.mode(host)==RoomPath.BT
    override fun onShow() { if(!radio && !scanning)scan() }
    override fun onHide() { endScan(); kit.dismissDialogs() }
    private fun endScan() {
        token++
        ui.removeCallbacks(finish)
        scanning=false
        stop?.invoke()
        stop=null
    }
    private fun scan() {
        endScan()
        rooms.clear()
        scanning=true
        val run=token
        ui.postDelayed(finish,15500)
        stop=ConnectDiscovery.discover(host,topics.toSet(),{ label,topic,ip,port ->
            if(run==token && host.current===this && topic in topics && rooms.size<24 &&
                rooms.add(Room(label,topic,ip,port))) host.refresh()
        },{ label,topic ->
            if(run==token && host.current===this && rooms.removeAll { it.label==label && it.topic==topic }) host.refresh()
        },{ if(run==token) ui.post(finish) })
        ui.post { if(run==token && host.current===this) host.refresh() }
    }
    fun open(ticket:Invite) {
        if(host.current!==this || ticket.topic !in topics)return
        if(ticket.radio)RoomAccess.select(this,ticket){if(host.current===this)host.replace(enter(it))}
        else host.replace(enter(ticket))
    }
    private fun scanned(raw:String) {
        if (host.current !== this) return
        if (raw.startsWith("WIFI:")) {
            val wifi=RoomWifi.parse(raw)
            if(radio || wifi==null)kit.toast("این کد را با اسکنر تنظیمات وای‌فای بخوانید.")
            else wifi.propose(host)
            return
        }
        val version = Invite.unsupportedQrVersion(raw)
        if (version != null) {
            kit.dialog("نسخهٔ اتصال متفاوت است", kit.n(
                "دعوت از نسخهٔ اتصال $version استفاده می‌کند. نسخهٔ $APP_VERSION_NAME روی این گوشی، " +
                    "نسخهٔ اتصال ${Invite.QR_VERSION} را می‌پذیرد. از میزبان بخواهید با نسخه‌ای سازگار دعوت تازه بسازد. " +
                    "برای دریافت برنامه از مسیر رسمی، اینترنت لازم است."
            ), actions = listOf(
                DialogAction(AppUpdates.downloadLabel, ButtonKind.SECONDARY) { AppUpdates.download(host) },
                DialogAction("بستن", ButtonKind.PRIMARY)
            )).show()
            return
        }
        val ticket=runCatching {
            require(raw.length<=Invite.MAX_QR_LENGTH)
            Invite.parse(raw,raw.split('|')[1].also { require(it in topics) })
        }.getOrNull()
        if(ticket==null) kit.toast("دعوت این بازی معتبر نیست") else open(ticket)
    }
    private fun manual(room:Room?=null) {
        fun input(hint:String)=kit.field(hint).apply {
            inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            textDirection=View.TEXT_DIRECTION_LTR
            isSingleLine=true
            isSaveEnabled=false
        }
        val address=input("نشانی کامل میز")
        val key=input("کد خصوصی")
        val body=kit.vertical().apply {
            if(room==null) addView(address)
            addView(key,kit.spaced())
        }
        lateinit var form:android.app.Dialog
        form=kit.dialog(room?.let { "اتاق "+kit.n(it.label) } ?: "ورود دستی",
            "حروف کوچک و بزرگ کد را دقیقاً مانند گوشی میزبان بنویسید.",body,listOf(
                DialogAction("اتصال",ButtonKind.PRIMARY,dismiss=false) {
                    val secret=key.text.toString().trim()
                    val ticket=runCatching {
                        if(room==null) Invite.fromAddress(address.text.toString().trim(),secret,topics)
                        else {
                            require(room in rooms)
                            Invite.manual(requireNotNull(room.ip.hostAddress),room.port,secret,room.topic)
                                .also { require(it.label==room.label) }
                        }
                    }.getOrNull()
                    if(ticket==null) kit.toast("نشانی، بازی یا کد خصوصی درست نیست")
                    else { form.dismiss(); open(ticket) }
                },DialogAction("انصراف")
            ))
        form.show()
    }
    override fun build():View=scaffold(title,"دیوان کانکت • ورود به اتاق") {
        addView(kit.text(if(radio)"دعوت بلوتوثی صندلی خود را اسکن کنید و از فهرست گوشی‌های جفت‌شده، میزبان را انتخاب کنید." else "هر دو گوشی را به یک وای‌فای یا نقطهٔ اتصال محلی وصل کنید. اینترنت لازم نیست."))
        addView(kit.button(if(radio)"اسکن دعوت بلوتوث" else "اسکن QR شبکه یا صندلی") { host.scanTransfer { raw -> if(raw!=null) scanned(raw) } },kit.spaced())
        addView(kit.button("خواندن QR از عکس",ButtonKind.SECONDARY) {
            host.pickFile(arrayOf("image/*")) { uri ->
                if(uri!=null && host.current===this@ConnectBrowser)RoomQr.photo(this@ConnectBrowser,uri,::scanned)
            }
        },kit.spaced())
        addView(kit.button("ورود با نشانی و کد",ButtonKind.SECONDARY) { manual() },kit.spaced())
        if(radio)return@scaffold
        addView(kit.button("تنظیمات وای‌فای",ButtonKind.GHOST){RoomWifi.settings(host)})
        addView(kit.section(if(scanning) "جست‌وجو در شبکهٔ محلی…" else "اتاق‌های نزدیک"))
        for(room in rooms) {
            val seat=if(topics.size>1) " • صندلی "+kit.n(room.topic.substringAfterLast('.').toInt()+1) else ""
            addView(kit.listRow(kit.iconChip(RoyalIcon.PLAYERS),"اتاق "+kit.n(room.label)+seat,
                "شماره را با میزبان تطبیق دهید") { manual(room) })
        }
        if(!scanning) {
            if(rooms.isEmpty()) addView(kit.text("اتاقی پیدا نشد. می‌توانید کد میزبان را اسکن کنید."))
            addView(kit.button("جست‌وجوی دوباره",ButtonKind.SECONDARY) { scan() })
        }
    }
}
