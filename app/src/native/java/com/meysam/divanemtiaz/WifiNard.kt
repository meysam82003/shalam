package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout

/** Host commits and saves each event before broadcasting. A disconnected guest is read-only. */
internal class WifiNard(host:MainActivity,private val source:NardGame?,private val invite:Invite?):ConnectGameScreen(host) {
    override val rotateTable get()=true
    private val seat=if(source==null) -1 else 1
    private val book=NardBook(host.repo.store)
    private var game=source
    private var link:LocalLink?=null
    private var qr:String?=null
    private var stage="idle"
    private var pending=false
    private var attempted=false
    private var flight:CheckerFlight?=null
    private var motion:PlayMotion?=null
    private var sent=0
    private val style=NardFinish(host.repo.store)
    override val ongoingRoom get() = stage == "live" && game?.complete == false
    override fun onShow() {
        if(invite!=null && !attempted) connect()
    }
    override fun onHide() { stop() }
    private fun stop() {
        link?.close()
        link=null
        qr=null
        pending=false
        stage="paused"
    }
    private fun connect() {
        if(link!=null) return
        attempted=true
        stage="connecting"
        link=LocalLink(host,NardRoom.TOPIC,invite,source?.id,source?.rules?.toString()) { msg ->
            if(host.current===this) {
                try { receive(msg) } catch(_:Exception) { stop() }
                host.refresh()
            }
        }.also { it.start() }
        host.refresh()
    }
    private fun send(m:String)=requireNotNull(link).send(m)
    private fun receive(m:String) {
        when {
            m=="lost" -> stop()
            m.startsWith("qr:") && source!=null && stage=="connecting" -> qr=m.drop(3)
            m=="ready" && stage=="connecting" -> { qr=null; stage="ready" }
            source!=null && m=="move:join" && stage=="ready" -> stage="approve"
            source==null && stage=="waiting" && m.startsWith("state:begin:") -> {
                val g=NardGame.decode(m.removePrefix("state:begin:"))
                require(g.rules.mode==NardMode.PAIR && g.revision==0)
                game=g
                stage="sync"
                send("move:ack:0")
            }
            source!=null && stage=="sync" && m=="move:ack:$sent" -> {
                if(sent==source.revision) {
                    stage="live"
                    send("state:play:$sent")
                } else {
                    val chunk=NardRoom.chunk(source,sent)
                    sent+=source.segment(sent).size
                    send(chunk)
                }
            }
            source==null && stage=="sync" && m=="state:play:${game?.revision}" -> stage="live"
            source==null && stage in listOf("sync","live") && m.startsWith("state:data:") -> {
                val g=requireNotNull(game)
                val old=g.board
                val side=g.turn
                val dice=g.lastRoll
                val n=g.revision
                val move=NardRoom.receive(g,m)
                if(stage=="sync") send("move:ack:${g.revision}")
                else {
                    require(g.revision==n+1)
                    animate(old,side,move,dice!==g.lastRoll && g.lastRoll.isNotEmpty())
                    pending=false
                }
            }
            source!=null && stage=="live" && m.startsWith("move:") -> advance(-1,m.drop(5))
            else -> error("invalid room transition")
        }
    }
    private fun animate(before:NardPosition,s:Int,move:NardMove?,roll:Boolean) {
        flight=move?.let { CheckerFlight(before,s,it) }
        motion=if(!settings.general.animations) null else when {
            roll -> PlayMotion(style.speed*4)
            move!=null -> PlayMotion(style.speed*2)
            else -> null
        }
    }
    private fun advance(s:Int,cmd:String) {
        val g=requireNotNull(source)
        val old=g.board
        val actor=g.turn
        val rev=g.revision
        val move=g.moves.firstOrNull { NardRoom.code(it)==cmd.substringAfter(':') }
        NardRoom.request(g,s,cmd)
        book.save(g)
        animate(old,actor,move,cmd.endsWith(":roll"))
        send(NardRoom.chunk(g,rev))
    }
    private fun request(rev:Int,action:String) {
        val g=game?:return
        if(stage!="live" || pending || g.revision!=rev || motion?.running==true || NardRoom.seat(g)!=seat) return
        val cmd="$rev:$action"
        if(source==null) { pending=true; send("move:$cmd") } else advance(1,cmd)
        host.refresh()
    }
    override fun build():View=scaffold("تخته نرد",if(stage=="live") "متصل • دو گوشی" else "وای‌فای محلی • بدون اینترنت") {
        if(stage!="live") {
            val text=when(stage) {
                "idle" -> "هر دو گوشی را به یک وای‌فای وصل کنید. دعوت فقط برای نفر دوم است."
                "paused" -> if(source==null) "بازی متوقف شد. از میزبان کد تازه بگیرید." else "برای ادامه از همین نوبت کد تازه بسازید."
                "ready" -> "اتصال برقرار شد"
                "approve" -> "ورود بازیکن دوم را تأیید کنید"
                "waiting" -> "منتظر تأیید میزبان"
                "sync" -> "بازیابی مسابقه"
                else -> if(qr!=null) "کد را با گوشی دوم اسکن کنید • ۹۰ ثانیه" else "در حال اتصال"
            }
            addView(kit.text(text))
            qr?.let { ticket ->
                addView(connectCode(ticket))
                val d=minOf(host.resources.displayMetrics.widthPixels-kit.dp(64),kit.dp(285))
                addView(ImageView(host).apply { setImageBitmap(TransferPlatform.bitmap(ticket)) },
                    LinearLayout.LayoutParams(d,d).apply { gravity=Gravity.CENTER_HORIZONTAL })
            }
            if(source!=null && link==null) addView(kit.button("ساخت کد میز") { connect() })
            if(source==null && stage=="ready") addView(kit.button("آماده‌ام") {
                stage="waiting"; send("move:join"); host.refresh()
            })
            if(stage=="approve" && source!=null) addView(kit.button("پذیرش بازیکن دوم") {
                link?.approve(); stage="sync"; sent=0; send("state:begin:"+source.replay(0).encode()); host.refresh()
            })
            if(link!=null) addView(kit.button("لغو اتصال",ButtonKind.SECONDARY) { stop(); host.refresh() })
            return@scaffold
        }
        val g=requireNotNull(game)
        val rev=g.revision
        val mine=seat==NardRoom.seat(g) && !pending
        val moves=if(mine) g.moves else emptyList()
        addView(kit.grid(2,listOf(1,-1).map { s ->
            val name=if(s==1) g.rules.first else g.rules.second
            kit.panel(if(g.actor==s) PanelStyle.SELECTED else PanelStyle.FLAT,5).apply {
                addView(kit.text(name+"  "+kit.n(g.score(s))+if(s==seat) " • شما" else ""))
                addView(kit.text(kit.n("پیپ ${g.board.pip(s)} • بار ${g.board.bar(s)} • خروج ${g.board.off(s)}"),TextStyle.CAPTION))
            }
        }))
        addView(NardBoard(host,g,style,moves,motion,flight) { m,_ -> request(rev,NardRoom.code(m)) })
        addView(kit.text(kit.n("دور ${g.round} • داو ×${g.cube} • تا ${g.rules.target}")))
        if(g.winner!=0) addView(kit.text("برنده • "+if(g.winner==1) g.rules.first else g.rules.second))
        fun action(label:String,value:String) { addView(kit.button(label) { request(rev,value) }) }
        when {
            g.complete -> addView(kit.text("پایان مسابقه"))
            !mine -> addView(kit.text(if(pending) "در انتظار ثبت" else "نوبت حریف"))
            g.winner!=0 -> action("دست بعد","next")
            g.offered -> { action("پذیرش داو","accept"); action("واگذاری دست","drop") }
            g.canRoll -> { action("ریختن تاس","roll"); if(g.canOffer) action("داو","offer") }
            else -> addView(kit.text("نوبت شما • مبدأ و مقصد را لمس کنید"))
        }
    }
}
