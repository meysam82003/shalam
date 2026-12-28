package com.meysam.divanemtiaz

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Owned by one visible game screen. Neither credentials nor pending commands
 * are copied into a room's public snapshot, file export or device backup. */
internal class LocalLink(private val host:MainActivity, private val topic:String, private val invite:Invite?,
    private val matchId:String?, private val rules:String?, private val event:(String)->Unit) {
    private val mode=RoomAccess.mode(host)
    private val bluetooth=invite?.radio ?: (mode==RoomPath.BT)
    private val radio=if(bluetooth)RadioSeat(host) else null
    private val ui=Handler(Looper.getMainLooper())
    private val outgoing=ArrayBlockingQueue<String>(32)
    private val pending=AtomicInteger()
    private val finished=AtomicBoolean()
    private val identity=PrefsKeyValueStore(host.getSharedPreferences("divan_connect_identity",Context.MODE_PRIVATE))
    @Volatile private var closed=false
    @Volatile private var connection:Socket?=null
    @Volatile private var listener:ServerSocket?=null
    @Volatile private var session:ConnectSession?=null
    @Volatile private var wire:ConnectWire?=null

    private fun post(s:String) {
        check(pending.incrementAndGet()<=64)
        ui.post { pending.decrementAndGet(); if(!closed) event(s) }
    }
    fun quality():String = wire?.delayMs?.takeIf { it>=0 }?.let { host.kit.n("$it میلی‌ثانیه") } ?: "در حال سنجش"
    fun approve() = checkNotNull(session).approve()
    fun matchesMatch(id:String)=session?.matchesMatch(topic,id)==true
    private fun shutdown() {
        radio?.close()
        runCatching { listener?.close() }
        runCatching { connection?.close() }
    }
    fun close() { closed=true; shutdown() }
    private fun lost() {
        if(finished.compareAndSet(false,true)) {
            shutdown()
            ui.post { if(!closed) event("lost") }
        }
    }
    fun send(text:String) {
        if(!closed && !finished.get() && !outgoing.offer(text)) lost()
    }

    private fun authenticate(pipe:LanPipe){
        session=if(invite==null) ConnectSession.accept(pipe,identity,topic,requireNotNull(matchId),requireNotNull(rules))
            else ConnectSession.join(pipe,identity,topic)
    }
    private fun handshake(socket:Socket,ticket:Invite,timeout:Int):LanPipe {
        connection=socket
        check(!closed)
        socket.soTimeout=timeout
        socket.tcpNoDelay=true
        val pipe=LanPipe(socket,ticket.key,invite==null)
        authenticate(pipe)
        socket.soTimeout=14000
        return pipe
    }
    private fun listen(route:WifiRoute):LanPipe = ServerSocket().use { server ->
        listener=server
        check(!closed)
        server.bind(InetSocketAddress(route.ip,0),2)
        val ticket=Invite.issue(route.ip,server.localPort,topic)
        // The socket and private QR are usable even when the vendor has disabled NSD.
        val stop=runCatching { ConnectDiscovery.advertise(host,ticket.label,topic,ticket.port,route.ip) }.getOrNull()
        val deadline=SystemClock.elapsedRealtime()+90000
        fun remaining():Int=(deadline-SystemClock.elapsedRealtime()).toInt().also { check(it>0 && !closed) }
        val expire=Runnable { shutdown() }
        ui.postDelayed(expire,90000)
        try {
            post("qr:"+ticket.qr())
            repeat(8) {
                server.soTimeout=remaining()
                val socket=server.accept()
                try {
                    require(route.includes(socket.inetAddress))
                    val pipe=handshake(socket,ticket,minOf(12000,remaining()))
                    remaining()
                    return@use pipe
                } catch(_:Exception) {
                    runCatching { socket.close() }
                    connection=null
                }
            }
            error("invite exhausted")
        } finally {
            ui.removeCallbacks(expire)
            stop?.invoke()
        }
    }
    fun start() = Thread({
        var stage=if(bluetooth)"radio" else "network"
        try {
            if(!bluetooth)ConnectHotspot.active(host,true)
            val pipe=radio?.open(topic,invite,::post,::authenticate) ?: run {
            val route=WifiRoute.find(host,invite?.address,hotspotOnly=invite==null && ConnectHotspot.running,
                allowAp=true,preferWifi=mode==RoomPath.WIFI)
            stage=if(invite==null)"invite" else "dial"
            if(invite==null) listen(route) else {
                require(invite.topic==topic && route.includes(invite.address))
                val socket=route.socket(allowAp=true)
                connection=socket
                check(!closed)
                socket.connect(InetSocketAddress(invite.address,invite.port),8000)
                stage="verify"
                handshake(socket,invite,12000)
            }
            }
            val link=ConnectWire(pipe,invite==null,checkNotNull(session).channel,::shutdown)
            wire=link
            post("ready")
            link.run(outgoing,::post)
        } catch(_:Exception) {
            if(!closed && session==null)ui.post{
                if(!closed)host.kit.toast(when(stage) {
                    "radio" -> "بلوتوث هر دو گوشی را روشن کنید، دستگاه‌ها را جفت کنید و دعوت تازه بگیرید."
                    "network" -> if(invite==null)"شبکه آماده نیست. پس از اتصال به وای‌فای یا روشن شدن هات‌اسپات، دعوت را دوباره بسازید."
                        else "ابتدا به همان شبکهٔ میزبان وصل شوید و سپس کد صندلی خود را اسکن کنید."
                    "invite" -> "مهلت دعوت تمام شد یا شبکه تغییر کرد. کد تازه بسازید."
                    "dial" -> "میزبان در دسترس نیست. کد تازه بگیرید یا به‌جای شبکهٔ مهمان از هات‌اسپات استفاده کنید."
                    else -> "صندلی تأیید نشد. نسخهٔ برنامه، گوشی قبلی و دعوت این صندلی را بررسی کنید."
                },true)
            }
        } finally {
            lost()
            if(!bluetooth)ConnectHotspot.active(host,false)
        }
    },"DivanConnect").start()
}
