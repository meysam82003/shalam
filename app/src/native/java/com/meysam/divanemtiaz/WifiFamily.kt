package com.meysam.divanemtiaz

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

/** Each guest gets a different authenticated LocalLink. Never broadcast a draft or an invitation key. */
internal class WifiFamily(host:MainActivity,private val match:FamilyMatch?,private val invite:Invite?):ConnectGameScreen(host) {
    private val kv=host.repo.store
    private val mine=invite?.topic?.substringAfterLast('.')?.toInt()?:0
    private val peers=mutableMapOf<Int,LocalLink>()
    private val accepted=mutableSetOf<Int>()
    private val handler=Handler(Looper.getMainLooper())
    private var waiting=0
    private var qr=""
    private var connected=false
    private var tried=false
    private var offered=false
    private var readySent=false
    private var joined=false
    private var damaged=false
    private var receipts=FamilyReceipts()
    private var stage="lobby"
    private var status="به یک وای‌فای مشترک وصل شوید"
    private var rules=match?.rules
    private val r get()=requireNotNull(rules)
    private var tag=""
    private var letter='ا'
    private var round=1
    private var ends=0L
    private var left=0L
    private var clock:TextView?=null
    private var answers=mutableListOf<String>()
    private var sheets=JSONArray()
    private var capture:FamilyCapture?=null
    private var judge:FamilyJudge?=null
    private var cell=0
    private var review:JSONObject?=null
    private var summary=""
    override val ongoingRoom get() = stage in listOf("write", "wait", "judge")
    private val savedKey="family_live_"+match?.id
    private val draftKey get()="family_draft_"+tag+"_"+mine
    private fun now()=SystemClock.elapsedRealtime()
    private fun remaining()=if(ends>0) maxOf(0L,ends-now()) else left
    init {
        if(match!=null) {
            round=match.round
            kv.get(savedKey)?.let { raw ->
                try {
                    val data=JSONObject(raw)
                    if(data.getInt("round")==round && !match.complete) {
                        val c=FamilyCapture.restore(r,data.getJSONObject("capture"))
                        val ms=data.getLong("left")
                        require(ms in 0L..r.seconds*1000L && c.letter in match.available())
                        require(c.tag.length in 20..24)
                        if(data.has("judge")) {
                            val j=c.judge()
                            cell=j.restore(data.getJSONObject("judge"))
                            judge=j
                        }
                        capture=c;tag=c.tag;letter=c.letter;left=ms
                    }
                } catch(_:Exception) {
                    damaged=true
                    status="ذخیرهٔ این دور معتبر نیست. برای حفظ داده‌ها بازی متوقف شد."
                }
            }
        }
    }
    private var lastCheckpoint=0L
    private fun checkpoint() {
        lastCheckpoint=now()
        if(match==null || damaged) return
        kv.write(mapOf(savedKey to capture?.let {
            JSONObject().put("round",round).put("left",remaining()).put("capture",it.checkpoint())
                .apply { judge?.let { j -> put("judge",j.checkpoint(cell)) } }.toString()
        }))
    }
    private fun send(seat:Int,o:JSONObject) {
        val text=(if(match==null) "move:" else "state:")+o.toString()
        require(text.toByteArray().size<=2048)
        peers[seat]?.send(text)
    }
    private fun packet(op:String)=JSONObject().put("op",op).put("t",tag)
    private fun publish(o:JSONObject) { accepted.toList().forEach { send(it,o) } }
    private fun pause() {
        handler.removeCallbacksAndMessages(null)
        left=remaining();ends=0
        if(stage=="write") saveDraft()
        if(match!=null && waiting!=0) peers.remove(waiting)?.close()
        stage="lobby";waiting=0;connected=false;qr=""
        if(match!=null) { checkpoint();publish(packet("pause")) }
    }
    private fun lose(seat:Int) {
        peers.remove(seat)?.close()
        accepted.remove(seat)
        pause()
        status=if(match!=null) "دور متوقف شد. برای همان بازیکن دعوت تازه بسازید." else "برای بازگشت، کد تازهٔ صندلی قبلی را اسکن کنید."
        host.refresh()
    }
    override fun onShow() {
        if(invite!=null && !tried) { tried=true;connect(mine,invite) }
    }
    override fun onHide() {
        pause()
        peers.values.forEach { it.close() }
        peers.clear();accepted.clear()
        if(match==null) status="دوباره کد صندلی خود را اسکن کنید"
    }
    private fun connect(seat:Int,token:Invite?) {
        if(seat in peers || waiting!=0) return
        waiting=seat
        offered=false;readySent=false
        peers[seat]=LocalLink(host,FamilySeal.topic(seat),token,match?.id,match?.rules?.encode()?.toString()) { msg ->
            if(host.current===this) try {
                when {
                    msg=="lost" -> lose(seat)
                    msg.startsWith("qr:") && match!=null -> { qr=msg.drop(3);host.refresh() }
                    msg=="ready" -> {
                        connected=true;qr=""
                        status=if(match==null) "در انتظار تأیید میزبان" else "هویت بازیکن را حضوری بررسی کنید"
                        host.refresh()
                    }
                    match!=null && seat in accepted -> incoming(seat,JSONObject(msg.removePrefix("move:")))
                    match!=null && offered && seat==waiting -> {
                        val notice=JSONObject(msg.removePrefix("move:"))
                        require(notice.getString("op")=="ready" && notice.getInt("seat")==seat)
                        peers[waiting]?.approve()
                        accepted.add(waiting)
                        waiting=0;connected=false;offered=false
                        send(seat,JSONObject().put("op","joined"))
                        status="دعوت پذیرفته شد"
                        host.refresh()
                    }
                    match==null -> state(JSONObject(msg.removePrefix("state:")))
                    else -> error("seat")
                }
            } catch(_:Exception) { lose(seat) }
        }.also { it.start() }
        host.refresh()
    }
    private fun begin(ch:Char) {
        val m=match?:return
        if(accepted.size!=r.names.size-1 || m.complete || stage!="lobby") return
        round=m.round
        if(capture==null) {
            require(ch in m.available())
            letter=ch;tag=FamilySeal.nonce();left=r.seconds*1000L
            capture=FamilyCapture(r,tag,letter)
        }
        val c=capture!!
        publish(packet("begin").put("r",r.encode()).put("n",round).put("l",letter.toString()).put("ms",left).put("locked",c.locked))
        loadDraft()
        if(c.locked) collect() else startWriting()
    }
    private fun loadDraft() {
        val o=kv.get(draftKey)?.let { JSONObject(it) }
        answers=o?.getJSONArray("a")?.words()?.toMutableList()?:MutableList(r.categories.size) { "" }
        sheets=o?.getJSONArray("s")?:JSONArray()
    }
    private fun saveDraft() {
        kv.write(mapOf(draftKey to JSONObject().put("a",JSONArray(answers)).put("s",sheets).toString()))
    }
    private fun startWriting() {
        receipts=FamilyReceipts()
        stage="write";ends=now()+left
        if(match!=null) checkpoint()
        if(answers.any { it.isNotBlank() }) seal(false)
        host.refresh()
        handler.removeCallbacks(beat);handler.post(beat)
    }
    private var lastSync=0L
    private val beat=object:Runnable {
        override fun run() {
            if(stage!="write") return
            val ms=remaining()
            if(match!=null && now()-lastCheckpoint>=2000L) checkpoint()
            if(match!=null && ms>0 && now()-lastSync>=2000L) {
                lastSync=now()
                publish(packet("clock").put("ms",ms))
            }
            clock?.text=kit.n("حرف $letter  •  ${(ms+999)/1000} ثانیه")
            if(ms==0L) {
                if(match!=null) lock() else { stage="wait";host.refresh() }
            } else handler.postDelayed(this,150)
        }
    }
    private val flush=Runnable { seal(false) }
    private fun seal(stop:Boolean) {
        if(stage!="write" || remaining()<=0) return
        val count=answers.count { FamilyLexicon.key(it,r.merge).isNotBlank() }
        if(stop && count<r.minimum) { kit.toast(kit.n("حداقل ${r.minimum} پاسخ لازم است"));return }
        handler.removeCallbacks(flush)
        if(match==null && !receipts.offer(stop)) return
        val salt=FamilySeal.nonce()
        val hash=FamilySeal.digest(tag,mine,salt,answers)
        sheets.put(JSONObject().put("h",hash).put("k",salt).put("a",JSONArray(answers)))
        while(sheets.length()>16) sheets.remove(0)
        saveDraft()
        if(match==null) {
            receipts.sent(hash)
            send(mine,packet("commit").put("h",hash).put("stop",stop))
            if(stop && stage=="write") { stage="wait";host.refresh() }
        } else {
            capture!!.commit(0,tag,hash)
            if(stop) lock() else checkpoint()
        }
    }
    private fun lock() {
        if(stage!="write") return
        capture!!.lock()
        collect()
    }
    private fun collect() {
        handler.removeCallbacksAndMessages(null)
        stage="wait";left=if(capture?.pendingStop!=null) remaining() else 0L;ends=0;checkpoint()
        val c=capture!!
        if(c.pendingStop!=null) {
            val seat=requireNotNull(c.pendingStop)
            send(seat,packet("locked").put("hash",c.request(seat)))
            host.refresh()
            return
        }
        val own=c.request(0)
        if(own.isNotEmpty()) reveal(own)
        accepted.toList().forEach { send(it,packet("locked").put("hash",c.request(it))) }
        adjudicate()
    }
    private fun reveal(hash:String) {
        if(hash.isEmpty()) return
        val snap=(0 until sheets.length()).map { sheets.getJSONObject(it) }.first { it.getString("h")==hash }
        if(match==null) send(mine,packet("open").put("k",snap.getString("k")).put("a",snap.getJSONArray("a")))
        else capture!!.reveal(0,tag,snap.getString("k"),snap.getJSONArray("a").words())
    }
    private fun adjudicate() {
        val c=capture!!
        checkpoint()
        if(c.complete) {
            if(judge==null) { judge=c.judge();cell=0 }
            broadcast()
        } else host.refresh()
    }
    private fun incoming(seat:Int,o:JSONObject) {
        if(o.getString("t")!=tag) return
        val c=capture?:return
        when(o.getString("op")) {
            "commit" -> {
                if(stage!="write") return
                if(remaining()==0L) { lock();return }
                c.commit(seat,tag,o.getString("h"))
                if(o.getBoolean("stop")) {
                    // Freeze all receipts before asking the caller to prove eligibility.
                    c.lock(seat)
                    collect()
                } else {
                    checkpoint()
                    send(seat,packet("receipt").put("h",o.getString("h")))
                }
            }
            "open" -> {
                if(stage!="wait" || !c.locked || c.request(seat).isEmpty()) return
                val proof=c.pendingStop!=null
                c.reveal(seat,tag,o.getString("k"),o.getJSONArray("a").words())
                if(proof) collect() else adjudicate()
            }
            "vote","object" -> if(stage=="judge" && o.getInt("cell")==cell) decide(seat,o.getString("op"),o.optBoolean("yes"))
            else -> error("unexpected")
        }
    }
    private fun state(o:JSONObject) {
        val op=o.getString("op")
        if(op=="offer") {
            require(connected && !offered && !joined)
            rules=FamilyRules.read(o.getJSONObject("r"))
            require(mine in r.names.indices)
            offered=true
            status="پیش از ورود، صندلی و قوانین بازی را بررسی کنید"
            host.refresh()
            return
        }
        if(op=="joined") {
            require(readySent && !joined)
            joined=true
            status="آماده‌اید. منتظر شروع میزبان بمانید"
            host.refresh()
            return
        }
        require(joined)
        if(op=="pause") { pause();status="منتظر میزبان بمانید";host.refresh();return }
        if(op=="begin") {
            require(stage=="lobby" || stage=="result")
            require(r==FamilyRules.read(o.getJSONObject("r")))
            round=o.getInt("n");letter=o.getString("l").single();tag=o.getString("t")
            require(round in 1..r.rounds && tag.length==22 && B64.encode(B64.decode(tag),true)==tag && letter in r.alphabet)
            left=o.getLong("ms").coerceIn(0L,r.seconds*1000L)
            loadDraft()
            if(o.getBoolean("locked")) { stage="wait";host.refresh() } else startWriting()
            return
        }
        require(o.getString("t")==tag)
        when(op) {
            "receipt" -> {
                if(stage=="write" && receipts.acknowledge(o.getString("h"))) seal(false)
                return
            }
            "clock" -> {
                if(stage=="write") {
                    val ms=o.getLong("ms")
                    require(ms in 0L..r.seconds*1000L)
                    ends=minOf(ends,now()+ms)
                }
                return
            }
            "locked" -> {
                handler.removeCallbacksAndMessages(null)
                stage="wait";ends=0
                reveal(o.getString("hash"))
            }
            "review" -> { stage="judge";review=o;cell=o.getInt("cell") }
            "result" -> { summary=o.getString("text");stage="result";kv.write(mapOf(draftKey to null)) }
            else -> error("unknown")
        }
        host.refresh()
    }
    private fun broadcast() {
        val j=judge!!
        stage="judge"
        checkpoint()
        review=packet("review").put("cell",cell).put("w",j.word(cell)).put("reason",j.reason(cell))
            .put("challenge",j.disputed(cell)).put("pending",j.accepted(cell)==null)
        for(i in accepted.toList()) {
            val item=JSONObject(review!!.toString()).put("voted",j.voted(cell,i))
            send(i,item)
        }
        review!!.put("voted",j.voted(cell,mine))
        host.refresh()
    }
    private fun decide(seat:Int,action:String,yes:Boolean) {
        if(match==null) send(mine,packet(action).put("cell",cell).put("yes",yes))
        else {
            val j=judge!!
            if(action=="object") {
                if(j.disputed(cell) || j.notes[cell]=="خالی") return
                j.challenge(cell)
            } else {
                if(!j.disputed(cell) || j.accepted(cell)!=null || seat==cell/j.size || j.voted(cell,seat)) return
                j.vote(cell,seat,yes)
            }
            broadcast()
        }
    }
    private fun finish() {
        val m=match?:return
        val j=judge?:return
        val pending=j.cells.firstOrNull { j.accepted(it)==null }
        if(pending!=null) { cell=pending;kit.toast("ابتدا داوری این پاسخ را تمام کنید");broadcast();return }
        if(j.closed || m.round!=round) return
        val score=j.finish()
        m.record(round,letter,score,j.cells.map { j.reason(it) })
        FamilyBook(kv).save(m)
        summary=r.names.indices.joinToString("\n") { r.names[it]+"   •   "+kit.n(m.totals[it]) }
        if(r.teams) summary+=kit.n("\nتیم ۱   ${m.teamScores[0]}    •    تیم ۲   ${m.teamScores[1]}")
        publish(packet("result").put("text",summary))
        kv.write(mapOf(draftKey to null,savedKey to null))
        stage="result";capture=null;judge=null;review=null
        host.refresh()
    }
    private fun lobby(p:LinearLayout)=with(p) {
        addView(kit.text(status,TextStyle.LABEL_BOLD))
        if(damaged) {
            addView(kit.button("بازگشت") { host.pop() })
            return@with
        }
        if(match==null) {
            if(connected && offered && !readySent) {
                addView(kit.listRow(kit.avatar(r.avatars[mine],42),r.names[mine],kit.n("صندلی ${mine+1}")))
                addView(kit.text(r.names.joinToString(" • ")))
                addView(kit.text(r.categories.joinToString("، ")))
                addView(kit.text(kit.n("${r.rounds} دور • ${r.seconds} ثانیه • استپ با ${r.minimum} پاسخ")))
                addView(kit.text((if(r.teams) "تیمی" else "انفرادی")+" • امتیازها "+kit.n(r.scores.joinToString(" / "))))
                addView(kit.button("صندلی درست است، آماده‌ام") {
                    if(!readySent && connected) {
                        readySent=true
                        send(mine,JSONObject().put("op","ready").put("seat",mine))
                        status="در انتظار ورود به اتاق"
                        host.refresh()
                    }
                })
            }
            if(!connected || !joined) addView(kit.button("بازگشت") { host.pop() })
            return@with
        }
        if(match.complete) { familyTable(this,match);return@with }
        for(i in 1 until r.names.size) {
            addView(kit.listRow(kit.avatar(r.avatars[i],34),r.names[i],if(i in accepted) "آماده • "+peers[i]?.quality().orEmpty() else "صندلی "+kit.n(i+1)))
            if(i !in accepted && waiting==0) addView(kit.button("دعوت "+r.names[i],ButtonKind.SECONDARY) { connect(i,null) })
        }
        if(qr.isNotEmpty()) {
            addView(connectCode(qr))
            val size=minOf(host.resources.displayMetrics.widthPixels-kit.dp(52),kit.dp(260))
            addView(ImageView(host).apply { setImageBitmap(TransferPlatform.bitmap(qr)) },LinearLayout.LayoutParams(size,size).apply { gravity=Gravity.CENTER_HORIZONTAL })
        }
        if(waiting!=0) {
            if(connected && !offered) addView(kit.button("تأیید ورود "+r.names[waiting]) {
                if(connected && !offered && waiting!=0) {
                    offered=true
                    send(waiting,JSONObject().put("op","offer").put("r",r.encode()))
                    status="منتظر اعلام آمادگی "+r.names[waiting]
                    host.refresh()
                }
            })
            addView(kit.button("لغو دعوت",ButtonKind.GHOST) { lose(waiting) })
        }
        if(accepted.size==r.names.size-1) {
            addView(kit.text("مهلت با ساعت میزبان است. تغییرات پاسخ روی گوشی شما ثبت می‌شود. آخرین ثبت رسیده تا لحظهٔ استپ ملاک است."))
            if(capture==null) {
                addView(kit.button("شروع با حرف تصادفی") { begin(match.draw()) })
                addView(kit.chipRail(match.available().map { ch ->kit.chip(ch.toString(),false) { begin(ch) } }))
            } else addView(kit.button("ادامهٔ دور") { begin(letter) })
        }
    }
    override fun build():View=scaffold("اسم فامیل",kit.n("اتاق محلی • صندلی ${mine+1} • دور $round"),
        bottom=if(stage=="write") kit.button("استپ") { seal(true) } else null) {
        when(stage) {
            "lobby" -> lobby(this)
            "write" -> {
                clock=kit.text(kit.n("حرف $letter • ${remaining()/1000} ثانیه"),TextStyle.TITLE,Royal.goldLight,Gravity.CENTER)
                addView(clock)
                addView(kit.text(r.names[mine]+kit.n("  •  حداقل ${r.minimum} پاسخ   •   امتیازها ")+kit.n(r.scores.joinToString(" / ")),TextStyle.LABEL))
                familyFields(this,r,answers,{ stage=="write" && remaining()>0 }) {
                    if(stage=="write" && remaining()>0) {
                        saveDraft()
                        this@WifiFamily.handler.removeCallbacks(flush);this@WifiFamily.handler.postDelayed(flush,80)
                    }
                }
            }
            "wait" -> addView(kit.text("پاسخ‌ها قفل شدند. در انتظار تطبیق برگه‌ها…"))
            "result" -> {
                addView(kit.text("جدول امتیاز",TextStyle.TITLE))
                addView(kit.text(summary,TextStyle.HEADING))
                if(match!=null && !match.complete) addView(kit.button("دور بعد") { stage="lobby";round=match.round;host.refresh() })
            }
            "judge" -> {
                val o=requireNotNull(review)
                val who=cell/r.categories.size
                addView(kit.section(kit.n("داوری ${cell+1} از ${r.categories.size*r.names.size}"),RoyalIcon.FLAG))
                addView(kit.listRow(kit.avatar(r.avatars[who],42),r.names[who],r.categories[cell%r.categories.size]))
                addView(kit.text(o.getString("w").ifBlank { "—" },TextStyle.TITLE,Royal.goldLight,Gravity.CENTER))
                addView(kit.text(o.getString("reason"),TextStyle.LABEL_BOLD))
                if(o.getString("w").isNotBlank()) {
                    if(!o.getBoolean("challenge")) addView(kit.button("اعتراض",ButtonKind.SECONDARY) { decide(mine,"object",false) })
                    else if(o.optBoolean("voted")) addView(kit.text("رأی شما ثبت شد"))
                    else if(mine!=who && o.getBoolean("pending")) addView(kit.grid(2,listOf(true,false).map { v ->
                        kit.button(if(v) "رأی موافق" else "رأی مخالف",ButtonKind.SECONDARY) { decide(mine,"vote",v) }
                    }))
                    if(match!=null) addView(kit.grid(2,listOf(true,false).map { v ->
                        kit.button(if(v) "تأیید داور" else "رد داور",ButtonKind.GHOST) {
                            val current=cell
                            kit.textPrompt("دلیل داوری","") { reason ->
                                if(reason.isNotBlank() && stage=="judge" && cell==current) {
                                    judge!!.rule(cell,v,(if(v) "تأیید • " else "رد • ")+reason.take(68));broadcast()
                                }
                            }
                        }
                    }))
                }
                if(match!=null) {
                    addView(kit.grid(2,listOf(-1,1).map { d ->
                        kit.button(if(d<0) "قبلی" else "بعدی",ButtonKind.SECONDARY) { cell=(cell+d).coerceIn(judge!!.cells);broadcast() }
                    }))
                    if(cell==judge!!.cells.last) addView(kit.button("ثبت قطعی دور") { finish() })
                }
            }
        }
    }
}
