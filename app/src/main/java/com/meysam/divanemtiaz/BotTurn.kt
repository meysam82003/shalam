package com.meysam.divanemtiaz

import android.os.Handler
import android.os.Looper
import android.view.View
import java.util.concurrent.Executors

/** Cancel detached screens and deliver a result only to its originating turn. */
internal class BotTurn {
    companion object {
        private val worker by lazy { Executors.newSingleThreadExecutor() }
    }
    @Volatile private var epoch=0
    private val main=Handler(Looper.getMainLooper())
    fun cancel() { epoch++ }
    fun think(fallback:Int, decision:(Long,()->Boolean)->Int, use:(Int)->Unit) {
        val token=++epoch
        val task=Runnable {
            if(token!=epoch) return@Runnable
            val move=runCatching { decision(if(AvatarImages.web) 15L else 85L) { epoch!=token } }.getOrDefault(fallback)
            main.post { if(epoch==token) use(move) }
        }
        if(AvatarImages.web) main.post(task) else worker.execute(task)
    }
}

internal fun PlayScreen.skillControl(selected:Skill, change:(Skill)->Unit):View =
    kit.button("سطح ربات • "+selected.title,ButtonKind.SECONDARY,height=44) {
        val rows=kit.vertical()
        lateinit var popup:android.app.Dialog
        for(s in Skill.values()) {
            val access=ProState.access(s.key)
            if(access.mode=="disabled") continue
            val detail=when(s) {
                Skill.EASY -> "حرکت ساده از میان انتخاب‌های مجاز"
                Skill.NORMAL -> "پاسخ به وضعیت فعلی"
                Skill.STRONG -> "شمارش ورق یا پیش‌بینی پاسخ حریف"
                Skill.MASTER -> "نمونه‌گیری دست‌ها یا جست‌وجوی عمیق‌تر"
                Skill.SULTAN -> "بررسی چند دست پیش رو یا جست‌وجوی گسترده‌تر"
            }
            rows.addView(kit.button(s.title + if(access.allowed) "" else " • Pro",
                if(selected==s) ButtonKind.SUCCESS else ButtonKind.SECONDARY,height=42) {
                popup.dismiss()
                Gate.open(this,s.key) { change(s); host.refresh() }
            })
            rows.addView(kit.text(detail,TextStyle.CAPTION,Royal.muted),kit.spaced(7))
        }
        popup=kit.dialog("انتخاب ربات",body=rows,actions=listOf(DialogAction("بستن")))
        popup.show()
    }
