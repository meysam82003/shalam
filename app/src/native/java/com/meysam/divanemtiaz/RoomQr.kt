package com.meysam.divanemtiaz

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.ReaderException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlin.concurrent.thread

/** Credentials are transient. Never place either secret in logs, the clipboard or view state. */
internal class RoomWifi(val ssid:String, val password:String, val sae:Boolean) {
    private fun escape(s:String)=buildString {
        for(c in s) {
            if(c in "\\;,:\"") append('\\')
            append(c)
        }
    }
    fun qr()="WIFI:T:${if(sae)"SAE" else "WPA"};S:${escape(ssid)};P:${escape(password)};;"

    companion object {
        const val REQUEST=7145
        fun parse(qr:String):RoomWifi? {
            if(qr.length !in 10..500 || !qr.startsWith("WIFI:") || qr.any { it.isISOControl() })return null
            val fields=mutableMapOf<String,String>()
            val item=StringBuilder()
            var escaped=false
            for(c in qr.drop(5)) {
                if(escaped){item.append(c);escaped=false}
                else if(c=='\\') escaped=true
                else if(c!=';')item.append(c)
                else if(item.isNotEmpty()){
                    val key=item.toString().substringBefore(':')
                    if(':' !in item || key in fields)return null
                    fields[key]=item.toString().substringAfter(':')
                    item.clear()
                }
            }
            if(escaped || item.isNotEmpty() || fields["T"] !in listOf("WPA","WPA2","SAE"))return null
            val name=fields["S"]?:return null
            val pass=fields["P"]?:return null
            if(name.toByteArray().size !in 1..32 || pass.length !in 8..63)return null
            return RoomWifi(name,pass,fields["T"]=="SAE")
        }

        fun settings(h:MainActivity) {
            runCatching { h.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
                .onFailure { h.kit.toast("وای‌فای را از تنظیمات گوشی باز کنید.") }
        }

        fun result(h:MainActivity,code:Int,data:Intent?) {
            val status=data?.getIntegerArrayListExtra(Settings.EXTRA_WIFI_NETWORK_RESULT_LIST)?.firstOrNull()
            val saved=code==Activity.RESULT_OK && (status==Settings.ADD_WIFI_RESULT_SUCCESS ||
                status==Settings.ADD_WIFI_RESULT_ALREADY_EXISTS)
            h.kit.toast(if(saved)"پس از اتصال به شبکه، کد صندلی را اسکن کنید."
                else "شبکه اضافه نشد. از تنظیمات وای‌فای وصل شوید.",true)
        }
    }

    @Suppress("DEPRECATION")
    fun propose(h:MainActivity) {
        if(Build.VERSION.SDK_INT>=30 && runCatching {
            val builder=WifiNetworkSuggestion.Builder().setSsid(ssid)
            if(sae)builder.setWpa3Passphrase(password) else builder.setWpa2Passphrase(password)
            val intent=Intent(Settings.ACTION_WIFI_ADD_NETWORKS)
                .putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST,arrayListOf(builder.build()))
            h.startActivityForResult(intent,REQUEST)
            h.networkResult={code,data->result(h,code,data)}
        }.isSuccess)return
        h.kit.dialog("اتصال به شبکه","کد شبکه را با اسکنر وای‌فای گوشی بخوانید یا نام و رمز را از میزبان بگیرید.",
            actions=listOf(DialogAction("تنظیمات وای‌فای",ButtonKind.PRIMARY){settings(h)},DialogAction("بستن"))).show()
    }
}

internal object RoomQr {
    fun image(h:MainActivity,raw:String,label:String):View {
        val size=minOf(h.resources.displayMetrics.widthPixels-h.kit.dp(96),h.kit.dp(240)).coerceAtLeast(1)
        return runCatching {
            ImageView(h).apply {
                contentDescription=label
                isSaveEnabled=false
                setImageBitmap(TransferPlatform.bitmap(raw))
                layoutParams=LinearLayout.LayoutParams(size,size).apply { gravity=Gravity.CENTER_HORIZONTAL }
            }
        }.getOrNull() ?: h.kit.text("نمایش کد ممکن نشد. از ورود دستی استفاده کنید.")
    }

    fun read(bitmap:Bitmap):String {
        val w=bitmap.width
        val h=bitmap.height
        val pixels=IntArray(w*h)
        bitmap.getPixels(pixels,0,w,0,0,w,h)
        val image=BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w,h,pixels)))
        // Finder-pattern detection can miss an aligned QR even in its original bitmap.
        // Prefer exact module sampling for exports, then handle photos, rotation and perspective.
        val reader=QRCodeReader()
        return try {
            reader.decode(image,mapOf(DecodeHintType.PURE_BARCODE to true)).text
        } catch (_:ReaderException) {
            reader.decode(image,mapOf(DecodeHintType.TRY_HARDER to true)).text
        }
    }

    fun photo(screen:Screen,uri:Uri,done:(String)->Unit) {
        val h=screen.host
        val resolver=h.applicationContext.contentResolver
        thread(name="DivanQR") {
            val raw=runCatching {
                require(uri.scheme=="content")
                val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,opts) }
                val longest=maxOf(opts.outWidth,opts.outHeight)
                require(longest in 1..32768)
                opts.inSampleSize=1
                while(longest/opts.inSampleSize>1600)opts.inSampleSize*=2
                opts.inJustDecodeBounds=false
                val bitmap=requireNotNull(resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,opts) })
                try { read(bitmap) } finally { bitmap.recycle() }
            }.getOrNull()
            h.runOnUiThread {
                if(h.current===screen && !h.isDestroyed && !h.isFinishing) {
                    if(raw!=null)done(raw) else h.kit.toast("کد خوانده نشد. عکس واضح‌تری از یک کد انتخاب کنید.")
                }
            }
        }
    }
}
