package com.meysam.divanemtiaz

import android.Manifest
import android.annotation.TargetApi
import android.app.Dialog
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import java.lang.ref.WeakReference

/** The invite is independent of the OS Wi-Fi password. Neither is logged or saved here. */
internal object ConnectHotspot {
    private const val REQUEST = 7042
    private const val HOW = "همه به یک وای‌فای وصل شوید یا میزبان هات‌اسپات گوشی را روشن کند و بقیه به آن وصل شوند. اینترنت لازم نیست. سپس میزبان بازی را بسازد و هر نفر دعوت خودش را بگیرد."
    private val ui by lazy { Handler(Looper.getMainLooper()) }
    private var request: AccessPoint? = null
    @Volatile var running = false
        private set

    fun panel(screen: Screen): View {
        val host = screen.host
        val kit = host.kit
        return kit.button(if(running)"نمایش QR هات‌اسپات" else "ساخت هات‌اسپات و نمایش QR", ButtonKind.SECONDARY) {
            val current = request
            if (current != null) {
                current.details()
            } else {
                val actions = mutableListOf<DialogAction>()
                val guide = if (Build.VERSION.SDK_INT >= 26 && host.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)) {
                    actions.add(DialogAction("ساخت شبکه", ButtonKind.PRIMARY) { authorize(host) })
                    val permission = if (Build.VERSION.SDK_INT >= 33) "دستگاه‌های نزدیک" else "مکان دقیق"
                    HOW + "\n\nساخت شبکه روی گوشی میزبان ممکن است وای‌فای فعلی را قطع کند. اندروید برای این کار مجوز «$permission» می‌خواهد. دیوان موقعیت شما را نمی‌خواند."
                } else HOW
                actions.add(DialogAction("تنظیمات وای‌فای") { RoomWifi.settings(host) })
                actions.add(DialogAction("بستن"))
                kit.dialog("ارتباط بدون اینترنت", guide, actions = actions).show()
            }
        }
    }

    internal fun permissions(sdk: Int) = when {
        sdk >= 33 -> arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        sdk >= 31 -> arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
        sdk >= 26 -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        else -> emptyArray()
    }

    @TargetApi(26)
    private fun granted(host: MainActivity) = permissions(Build.VERSION.SDK_INT).all {
        host.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    @TargetApi(26)
    private fun authorize(host: MainActivity) {
        if (granted(host)) start(host)
        else host.requestPermissions(permissions(Build.VERSION.SDK_INT), REQUEST)
    }

    fun permissionResult(host: MainActivity, code: Int) {
        if (code != REQUEST || Build.VERSION.SDK_INT < 26) return
        ui.post {
            if (!host.isDestroyed && !host.isFinishing) {
                if (granted(host)) start(host)
                else host.kit.toast("مجوز صادر نشد. از وای‌فای مشترک یا هات‌اسپات دستی استفاده کنید.", true)
            }
        }
    }

    @TargetApi(26)
    private fun start(host: MainActivity) {
        if (request != null) return
        val point = AccessPoint(host)
        request = point
        point.open()
    }

    fun resume(host: MainActivity) {
        if (Build.VERSION.SDK_INT >= 26) request?.takeIf { it.owner.get() === host && it.pendingDetails }?.let {
            it.pendingDetails=false
            host.refresh()
            it.details()
        }
    }

    fun hide(host: MainActivity) {
        if (Build.VERSION.SDK_INT >= 26) request?.takeIf { it.owner.get() === host }?.hide()
    }

    fun stop(host: MainActivity) {
        if (Build.VERSION.SDK_INT >= 26) request?.takeIf { it.owner.get() === host }?.release()
    }

    fun active(host: MainActivity, open: Boolean) {
        if (Build.VERSION.SDK_INT >= 26) ui.post {
            request?.takeIf { it.owner.get() === host }?.link(open)
        }
    }

    /** Keeps Android 8 types out of the Android 5–7 network path. Runs on the UI thread. */
    @TargetApi(26)
    private class AccessPoint(host: MainActivity) : WifiManager.LocalOnlyHotspotCallback() {
        val owner = WeakReference(host)
        private var reservation: WifiManager.LocalOnlyHotspotReservation? = null
        private var dialog: Dialog? = null
        private var links = 0
        var pendingDetails=false
        private val expire = Runnable { release("مهلت انتظار هات‌اسپات پایان یافت.") }

        fun link(open: Boolean) {
            links = (links + if (open) 1 else -1).coerceAtLeast(0)
            ui.removeCallbacks(expire)
            if (links == 0) ui.postDelayed(expire, 180_000L)
        }

        fun open() {
            val app = owner.get()?.applicationContext ?: return release()
            try {
                val wifi = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
                ui.postDelayed(expire, 30_000L)
                wifi.startLocalOnlyHotspot(this, ui)
            } catch (_: Exception) {
                onFailed(ERROR_GENERIC)
            }
        }

        override fun onStarted(result: WifiManager.LocalOnlyHotspotReservation) {
            if (request !== this) {
                runCatching { result.close() }
                return
            }
            reservation = result
            running = true
            ui.removeCallbacks(expire)
            if (links == 0) ui.postDelayed(expire, 180_000L)
            val host=owner.get()
            when {
                host==null || host.isDestroyed || host.isFinishing -> release()
                host.adForeground -> {
                    host.refresh()
                    details()
                }
                else -> pendingDetails=true
            }
        }

        override fun onFailed(reason: Int) = release(
            if (Build.VERSION.SDK_INT < 33) "روشن بودن مکان و مجوز مکان را بررسی کنید یا از هات‌اسپات دستی استفاده کنید."
            else "ساخت شبکه ممکن نشد. از وای‌فای مشترک یا هات‌اسپات دستی استفاده کنید."
        )

        override fun onStopped() = release("هات‌اسپات متوقف شد. پس از برقراری شبکه دوباره دعوت بفرستید.")

        fun hide() {
            dialog?.dismiss()
            dialog = null
        }

        fun release(message: String? = null) {
            if (request !== this) return
            request = null
            running = false
            hide()
            ui.removeCallbacks(expire)
            runCatching { reservation?.close() }
            reservation = null
            owner.get()?.takeIf { it.adForeground && !it.isDestroyed && !it.isFinishing }?.let {
                it.refresh()
                if(message!=null)it.kit.toast(message,true)
            }
        }

        @Suppress("DEPRECATION")
        fun details() {
            val host = owner.get() ?: return release()
            val kit = host.kit
            val point = reservation ?: return kit.toast("در حال ساخت شبکه…")
            val (ssid, password) = runCatching {
                if (Build.VERSION.SDK_INT >= 30) {
                    point.softApConfiguration.let { it.ssid to it.passphrase }
                } else {
                    val config = point.wifiConfiguration
                    config?.SSID?.removeSurrounding("\"") to config?.preSharedKey?.removeSurrounding("\"")
                }
            }.getOrNull() ?: return onFailed(ERROR_GENERIC)
            if (ssid.isNullOrBlank() || password.isNullOrBlank()) return onFailed(ERROR_GENERIC)
            hide()
            val sae=Build.VERSION.SDK_INT>=30 && point.softApConfiguration.securityType==
                android.net.wifi.SoftApConfiguration.SECURITY_TYPE_WPA3_SAE
            val body = kit.vertical().apply {
                addView(kit.text("۱. مهمان این کد را در «پیوستن» اسکن کند و اتصال به شبکه را تأیید کند."))
                addView(RoomQr.image(host,RoomWifi(ssid,password,sae).qr(),"کد شبکهٔ هات‌اسپات"))
                for ((title, value) in listOf("نام وای‌فای" to ssid, "رمز وای‌فای" to password)) {
                    addView(kit.text(title, gravity = Gravity.CENTER))
                    addView(kit.text(value, TextStyle.BODY_BOLD, Royal.goldLight, Gravity.CENTER).apply {
                        typeface=android.graphics.Typeface.MONOSPACE
                        setTextIsSelectable(true)
                        textDirection = View.TEXT_DIRECTION_LTR
                    }, kit.spaced())
                }
                addView(kit.text("۲. در اتاق، دعوت هر صندلی را جداگانه اسکن کنید. شبکه پس از سه دقیقه بدون اتصال بازی خاموش می‌شود. عکس این صفحه شامل رمز شبکه است."))
            }
            dialog = kit.dialog("شبکهٔ محلی میزبان", body = body, actions = listOf(
                DialogAction("ادامه", ButtonKind.PRIMARY),
                DialogAction("خاموش کردن") { release() }
            )).apply {
                show()
            }
        }
    }
}
