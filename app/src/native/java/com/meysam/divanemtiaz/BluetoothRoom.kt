package com.meysam.divanemtiaz

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import java.util.WeakHashMap

internal enum class RoomPath(val label:String){WIFI("وای‌فای"),AP("هات‌اسپات"),BT("بلوتوث")}

@SuppressLint("MissingPermission")
internal object RoomAccess {
    private const val REQUEST=7144
    private val choices=WeakHashMap<MainActivity,RoomPath>()
    fun mode(h:MainActivity)=choices[h]?:RoomPath.WIFI
    private fun granted(h:MainActivity)=Build.VERSION.SDK_INT<31 ||
        h.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED
    private val pending=WeakHashMap<MainActivity,Invite>()
    fun result(h:MainActivity,code:Int){
        if(code!=REQUEST)return
        val retry=pending.remove(h)
        if(granted(h)){
            choices[h]=RoomPath.BT
            if(retry!=null && h.current is ConnectBrowser){
                (h.current as ConnectBrowser).open(retry)
                return
            }
        } else h.kit.toast("برای بازی بلوتوثی دسترسی دستگاه‌های نزدیک را فعال کنید.",true)
        h.refresh()
    }
    fun adapter(h:MainActivity):BluetoothAdapter?=if(!granted(h))null else
        runCatching { (h.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter }.getOrNull()
    private fun settings(screen:Screen){
        runCatching{screen.host.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))}
            .onFailure{screen.kit.toast("از تنظیمات گوشی بلوتوث را باز کنید.")}
    }
    fun ready(screen:Screen):Boolean{
        val h=screen.host
        if(Build.VERSION.SDK_INT>=31 && !granted(h)){
            h.requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT),REQUEST)
            return false
        }
        val a=adapter(h)
        if(a==null){h.kit.toast("بلوتوث در دسترس نیست");return false}
        if(!runCatching { a.isEnabled && a.bondedDevices.isNotEmpty() }.getOrDefault(false)){
            h.kit.dialog("جفت کردن گوشی‌ها","بلوتوث را روشن کنید و گوشی هر مهمان را با میزبان جفت کنید. سپس به بازی برگردید.",
                actions=listOf(DialogAction("تنظیمات",ButtonKind.PRIMARY){settings(screen)},DialogAction("بستن"))).show()
            return false
        }
        return true
    }
    fun select(screen:Screen,t:Invite,finish:(Invite)->Unit){
        if(!granted(screen.host)){
            pending[screen.host]=t
            ready(screen)
            return
        }
        if(!ready(screen))return
        val peers=runCatching { adapter(screen.host)?.bondedDevices?.map {
            it.address to ((it.name?:"دستگاه")+"  "+it.address.takeLast(5))
        } }.getOrNull().orEmpty()
        if(peers.isEmpty())return screen.kit.toast("بلوتوث یا مجوز دستگاه‌های نزدیک در دسترس نیست.")
        screen.pick("گوشی میزبان",peers.map{it.second}){i->
            choices[screen.host]=RoomPath.BT
            t.peer=peers[i].first
            finish(t)
        }
    }
    fun panel(screen:Screen,start:()->Unit,join:()->Unit):View=with(screen){
        val path=mode(host)
        fun checkReady(action:()->Unit){if(path!=RoomPath.BT || ready(screen))action()}
        kit.panel(PanelStyle.RAISED,10).apply{
            addView(kit.section("دیوان کانکت",RoyalIcon.PLAYERS))
            addView(kit.grid(3,RoomPath.values().map{p->kit.chip(p.label,p==path){
                if(p==RoomPath.BT && Build.VERSION.SDK_INT>=31 && !granted(host)){ready(screen)}
                else{choices[host]=p;host.refresh()}
            }}))
            addView(kit.text(when(path){
                RoomPath.BT->"ابتدا گوشی‌ها را با میزبان جفت کنید. سپس دعوت خصوصی صندلی را اسکن کنید."
                RoomPath.AP->"به یک هات‌اسپات وصل شوید. صاحب آن هم می‌تواند میزبان یا مهمان باشد. اگر جست‌وجو جواب نداد دعوت را اسکن کنید."
                RoomPath.WIFI->"روی یک وای‌فای، بدون اینترنت. میزبان هم بازی می‌کند. برای هر مهمان یک جایگاه انسانی بگذارید."
            },TextStyle.LABEL,Royal.muted),kit.spaced(5))
            if(path==RoomPath.AP)addView(ConnectHotspot.panel(screen),kit.spaced(4))
            if(path==RoomPath.BT)addView(kit.button("تنظیمات بلوتوث",ButtonKind.GHOST,height=40){settings(screen)})
            addView(kit.grid(2,listOf(
                kit.button("ساخت اتاق",ButtonKind.SUCCESS){checkReady(start)},
                kit.button("پیوستن",ButtonKind.SECONDARY){checkReady(join)}
            )),kit.spaced(6))
        }
    }
}

/** One secure RFCOMM service per invitation. Never discover devices or publish seat secrets. */
@SuppressLint("MissingPermission")
internal class RadioSeat(private val h:MainActivity){
    @Volatile private var client:BluetoothSocket?=null
    @Volatile private var server:BluetoothServerSocket?=null
    @Volatile private var closed=false
    fun close(){
        closed=true
        runCatching{server?.close()}
        runCatching{client?.close()}
    }
    fun open(topic:String,invite:Invite?,signal:(String)->Unit,auth:(LanPipe)->Unit):LanPipe{
        val adapter=requireNotNull(RoomAccess.adapter(h))
        check(adapter.isEnabled)
        val ui=Handler(Looper.getMainLooper())
        val expire=Runnable{close()}
        val ticket=invite?:Invite.bluetooth(topic)
        require(ticket.radio && ticket.topic==topic)
        try{
            if(invite==null){
                val listener=adapter.listenUsingRfcommWithServiceRecord("Divan",ticket.service())
                server=listener
                check(!closed)
                signal("qr:"+ticket.qr())
                // Ignore unrelated RFCOMM clients without consuming the player's invitation.
                val end=android.os.SystemClock.elapsedRealtime()+90000L
                while(!closed) {
                    val left=end-android.os.SystemClock.elapsedRealtime()
                    check(left>0)
                    val candidate=listener.accept(left.toInt())
                    if(runCatching { adapter.bondedDevices.contains(candidate.remoteDevice) }.getOrDefault(false)) {
                        client=candidate
                        break
                    }
                    runCatching { candidate.close() }
                }
                listener.close()
                server=null
            }else{
                val peer=adapter.bondedDevices.single{it.address==ticket.peer}
                client=peer.createRfcommSocketToServiceRecord(ticket.service())
            }
            val socket=requireNotNull(client)
            check(!closed)
            ui.postDelayed(expire,18000)
            if(invite!=null)socket.connect()
            check(adapter.bondedDevices.contains(socket.remoteDevice))
            val pipe=LanPipe(socket.inputStream,socket.outputStream,ticket.key,invite==null)
            auth(pipe)
            check(!closed)
            return pipe
        }finally{
            ui.removeCallbacks(expire)
            if(closed)close()
        }
    }
}
