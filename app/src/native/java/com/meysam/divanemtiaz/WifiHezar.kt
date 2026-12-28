package com.meysam.divanemtiaz

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/** The host owns the only full checkpoint. Humans get separately authenticated
 * channels. A failed channel stops the whole table; a new invitation to the
 * pinned seat resumes from the host's checkpoint, not a local guest guess. */
internal class WifiHezar(host:MainActivity,private val match:HezarMatch?,private val invite:Invite?):ConnectGameScreen(host) {
    private val mine=invite?.topic?.substringAfterLast('.')?.toInt()?:0
    private val kv=host.repo.store
    private val book=HezarBook(kv)
    private val look=TableLook(this)
    private val ui=Handler(Looper.getMainLooper())
    private val bot=BotTurn()
    private val links=mutableMapOf<Int,LocalLink>()
    private val approved=mutableSetOf<Int>()
    private val connected=mutableSetOf<Int>()
    private val ready=mutableSetOf<Int>()
    private val offers=mutableMapOf<Int,HezarOffer>()
    private val missingSince=mutableMapOf<Int,Long>()
    private val guests get()=match?.let { m -> (1 until m.controllers.size).filter { !m.controllers[it] } }.orEmpty()
    private val lockKey="hezar_room_locked_"+match?.id
    private var started=match?.let { kv.get(lockKey)=="1" || it.rosterLocked || it.rev>0 }?:false
    private var tried=false
    private var live=false
    private var damaged=false
    private var joining= -1
    private var swapFrom= -1
    private var ticket:String?=null
    private var offer:HezarOffer?=null
    private var requested=false
    private var admitted=false
    private var pending=false
    private var packet:HezarSeatState?=null
    private var resultFrames:List<String>?=null
    private val resultAt=mutableMapOf<Int,Int>()
    private var resultReceiver:HezarResultWire.Receiver?=null
    private var guestResultSaved=false
    private fun allResultsSaved()=if(match!=null)
        guests.isEmpty() || resultFrames?.let { frames -> guests.all { resultAt[it]==frames.size } }==true
        else guestResultSaved
    private var vote:HezarCoverVote?=null
    private var ballot:HezarCoverVote?=null
    private var status="دعوت هر صندلی را فقط به همان بازیکن بدهید"
    override val ongoingRoom get() = started && (!(match?.complete?:packet?.view?.complete?:false) || !allResultsSaved())

    init {
        require((match==null)!=(invite==null))
        if(match!=null) {
            require(match.roster.mode=="network" && !match.roster.bots[0])
            if(started) guests.forEach { missingSince[it]=now() }
        }
        if(invite!=null) require(invite.topic==hezarTopic(mine))
    }

    private fun now()=SystemClock.elapsedRealtime()
    private fun checkpoint():Boolean {
        val m=match?:return true
        if(damaged) return false
        if(runCatching { book.save(m) }.isSuccess) return true
        damaged=true
        live=false
        bot.cancel()
        ui.removeCallbacksAndMessages(null)
        links.values.forEach { it.close() }
        links.clear();approved.clear();connected.clear();ready.clear();offers.clear()
        vote=null;ballot=null;ticket=null;joining= -1
        status="ثبت ذخیره ممکن نشد. برای حفظ داده‌ها بازی متوقف شد. مسابقه را از آخرین ذخیره باز کنید."
        if(host.current===this) host.refresh()
        return false
    }

    override fun onShow() {
        if(invite!=null && !tried) {
            tried=true
            connect(mine,invite)
        } else if(!live && links.isEmpty()) host.refresh()
    }
    override fun onHide() {
        pause()
        links.values.forEach { it.close() }
        links.clear();approved.clear();ready.clear();offers.clear();connected.clear()
        joining= -1;ticket=null;offer=null;requested=false;admitted=false;packet=null;vote=null;ballot=null
        resultReceiver=null;guestResultSaved=false;resultAt.clear()
        ui.removeCallbacksAndMessages(null)
        kit.dismissDialogs()
        if(!damaged) status=if(match!=null) "برای هر بازیکن کد تازه بسازید." else "برای بازگشت کد تازهٔ صندلی قبلی را اسکن کنید."
    }

    private fun pause() {
        live=false;pending=false
        resultAt.clear()
        bot.cancel()
        ui.removeCallbacks(beat)
        if(match!=null && !damaged) checkpoint()
    }
    private fun lose(seat:Int) {
        links.remove(seat)?.close()
        approved.remove(seat);connected.remove(seat);ready.remove(seat);offers.remove(seat)
        if(started) missingSince[seat]=now()
        if(joining==seat) { joining= -1;ticket=null }
        vote=null;ballot=null
        if(match==null) {
            offer=null;requested=false;admitted=false;packet=null
            resultReceiver=null;guestResultSaved=false
        }
        pause()
        if(damaged) return
        if(match!=null) approved.toList().forEach { links[it]?.send("state:pause") }
        status=if(match!=null) "میز متوقف شد. برای همان صندلی کد تازه بسازید."
            else "ارتباط قطع شد. برای صندلی قبلی کد تازه بگیرید."
        if(host.current===this) host.refresh()
    }

    private fun connect(seat:Int,key:Invite?) {
        if(damaged || joining!= -1 || seat in links || live || vote!=null) return
        if(match!=null) require(seat in guests && key==null) else require(seat==mine && key!=null)
        joining=seat
        status="در انتظار اتصال محلی…"
        links[seat]=LocalLink(host,hezarTopic(seat),key,match?.id,match?.roster?.encode()?.toString()) { raw ->
            if(host.current===this && seat in links) {
                try { receive(seat,raw) } catch(_:Exception) { lose(seat) }
            }
        }
        links[seat]!!.start()
        host.refresh()
    }

    private fun receive(seat:Int,raw:String) {
        val m=match
        when {
            raw=="lost" -> { lose(seat);return }
            raw.startsWith("qr:") && m!=null && joining==seat -> {
                ticket=raw.drop(3)
                status="فقط "+m.roster.names[seat]+" این دعوت را اسکن کند"
                host.refreshScore()
                return
            }
            raw=="ready" && joining==seat -> {
                connected.add(seat)
                ticket=null
                status=if(m!=null) "هویت بازیکن را حضوری بررسی کنید" else "صندلی را بررسی کنید و منتظر تأیید میزبان بمانید"
            }
            m!=null && raw.startsWith("move:ready:") && joining==seat && seat !in ready -> {
                requireNotNull(offers[seat]).verify(seat,raw)
                ready.add(seat)
                status="اعلام آمادگی "+m.roster.names[seat]
            }
            m!=null && raw.startsWith("move:vote:") && seat in approved && !live -> {
                val current=vote?:return
                if(raw!=current.reply(true) && raw!=current.reply(false)) return
                current.receive(seat,raw)
                resolveVote()
                return
            }
            m!=null && raw.startsWith("move:result_ack:") && seat in approved -> {
                if(!live || !m.complete) return
                val frames=requireNotNull(resultFrames)
                val index=HezarResultWire.ackIndex(raw)
                val expected=requireNotNull(resultAt[seat])
                if(index<expected) return
                require(index==expected && index in frames.indices)
                resultAt[seat]=index+1
                if(index+1<frames.size) { links[seat]?.send(frames[index+1]);return }
            }
            m!=null && raw.startsWith("move:") && seat in approved -> {
                if(live) {
                    HezarPacket.accept(m,seat,raw)
                    publish()
                }
                return
            }
            m==null && raw.startsWith("state:offer:") && mine in connected && offer==null -> {
                val welcome=HezarOffer.read(raw,mine)
                require(links[mine]?.matchesMatch(welcome.matchId)==true)
                offer=welcome
                resultReceiver=HezarResultWire.Receiver(welcome)
                guestResultSaved=false
                status="نام، صندلی و قوانین را بررسی کنید"
            }
            m==null && raw=="state:accepted" && requested && !admitted -> {
                admitted=true;joining= -1
                status="آماده‌اید. در انتظار شروع میزبان"
            }
            m==null && raw=="state:pause" && admitted -> {
                pause();ballot=null
                status="میزبان مسابقه را موقتاً متوقف کرده است"
            }
            m==null && raw.startsWith("state:vote:") && admitted && !live -> {
                ballot=HezarCoverVote.read(raw,mine,requireNotNull(offer).roster.names.size)
                status="رأی شما برای ادامه لازم است"
            }
            m==null && raw in listOf("state:vote-covered","state:vote-declined") && admitted && !live -> {
                ballot=null
                status=if(raw=="state:vote-covered") "جایگزینی با ربات تصویب شد" else "جایگزینی لغو شد"
            }
            m==null && raw.startsWith("state:result:") && admitted && live -> {
                val (index,result)=requireNotNull(resultReceiver).accept(raw,requireNotNull(packet))
                if(result!=null) {
                    kv.write(book.merge(JSONArray().put(JSONObject().put("at",System.currentTimeMillis())
                        .put("result",result.encode()))))
                    require(book.result(result.id)==result)
                    guestResultSaved=true
                }
                links[mine]?.send(HezarResultWire.ack(index))
                if(result==null) return
            }
            m==null && raw.startsWith("state:view:") && admitted -> {
                val p=HezarPacket.read(raw,requireNotNull(offer),packet)
                if(!live || packet?.view?.rev!=p.view.rev) pending=false
                packet=p;live=true;started=true;ballot=null
            }
            else -> error("protocol")
        }
        if(host.current===this) host.refresh()
    }

    private fun begin() {
        val m=match?:return
        if(live || damaged || vote!=null || joining!= -1 || !guests.all { it in approved } || host.current!==this) return
        // Lock before pinning any identities. A failed approval can leave some
        // credentials pinned, so never allow a partly-committed room to look new.
        try { kv.write(mapOf(lockKey to "1")) } catch(_:Exception) {
            status="ثبت قفل اتاق ممکن نشد."
            host.refresh()
            return
        }
        m.lockRoster()
        started=true
        if(!checkpoint()) return
        for(seat in guests) {
            try { requireNotNull(links[seat]).approve() }
            catch(_:Exception) { lose(seat);return }
        }
        live=true
        publish()
    }
    private fun publish() {
        val m=match?:return
        if(!live || damaged || host.current!==this) return
        if(!checkpoint()) return
        for(seat in guests) {
            val message=runCatching { HezarPacket.state(m,seat) }.getOrNull()
            if(message==null) {
                lose(seat)
                status="بستهٔ وضعیت معتبر نبود. بازی در آخرین ذخیره متوقف شد."
                host.refresh()
                return
            }
            links[seat]?.send(message)
            if(m.complete && seat !in resultAt) {
                val frames=resultFrames?:HezarResultWire.frames(m).also { resultFrames=it }
                resultAt[seat]=0
                links[seat]?.send(frames.first())
            }
        }
        host.refresh()
        schedule()
    }
    private fun schedule() {
        ui.removeCallbacks(beat)
        val m=match?:return
        if(live && !damaged && host.adForeground && !m.ended && m.shortage==null && m.controllers[m.turn]) {
            ui.postDelayed(beat,maxOf(look.speed.toLong(),250L))
        }
    }
    private val beat=Runnable {
        val m=match?:return@Runnable
        if(!live || damaged || host.current!==this || !host.adForeground || m.ended || m.shortage!=null || !m.controllers[m.turn]) return@Runnable
        val v=m.view(m.turn)
        if(v.legal.isEmpty()) return@Runnable
        bot.think(0,{ ms,stop -> v.legal.indexOf(HezarBot.choose(v,m.roster.skill,budgetMs=ms,stop=stop)).coerceAtLeast(0) }) { index ->
            if(live && !damaged && host.current===this && host.adForeground && m.rev==v.rev && m.turn==v.seat) {
                m.move(v.seat,v.rev,v.legal[index])
                publish()
            }
        }
    }
    override fun onForeground() { if(live && match!=null) schedule() }

    private fun send(v:HezarView,action:HezarMove) {
        if(!live || damaged || pending || host.current!==this || v.turn!=mine || action !in v.legal) return
        val m=match
        if(m!=null) {
            if(m.rev!=v.rev || m.round!=v.round || m.turn!=0) return
            m.move(0,v.rev,action)
            publish()
        } else {
            if(packet?.view?.rev!=v.rev || packet?.view?.round!=v.round) return
            pending=true
            links[mine]?.send(HezarPacket.command(v,action))
            host.refresh()
        }
    }

    private fun seconds(seat:Int)=ConnectLobby.waitSeconds(30,missingSince.getOrPut(seat) { now() },now())
    private val countdown=Runnable { if(!live && host.current===this) host.refresh() }
    private fun propose(seat:Int) {
        val m=match?:return
        if(damaged || live || !started || m.complete || vote!=null || joining!= -1 ||
            seat !in guests || seat in links || guests.filter { it!=seat }.toSet()!=approved || seconds(seat)>0) return
        vote=HezarCoverVote(seat,approved)
        for(peer in approved) links[peer]?.send(requireNotNull(vote).query())
        resolveVote()
    }
    private fun resolveVote(cancel:Boolean=false) {
        val m=match?:return
        val proposal=vote?:return
        if(!cancel && !proposal.agreed && !proposal.rejected) {
            status="در انتظار رأی همهٔ بازیکنان حاضر"
        } else {
            val cover=!cancel && proposal.agreed
            vote=null
            if(cover) {
                proposal.apply(m,approved)
                if(!checkpoint()) return
            }
            status=if(cover) "ربات جایگزین شد. اتاق را دوباره آغاز کنید." else "جایگزینی لغو شد."
            for(peer in approved) links[peer]?.send(if(cover) "state:vote-covered" else "state:vote-declined")
        }
        host.refresh()
    }

    private fun LinearLayout.ruleSummary(r:HezarRoster) {
        addView(kit.text(kit.n("${r.rules.decks} دسته + ${r.rules.jokers} جوکر • سهم ${r.rules.packet} برگ • "+if(r.rules.team)"تیمی" else "انفرادی"),TextStyle.BODY))
        addView(kit.text("ابتدا شش برگ؛ دست‌دهنده ثابت، آغازکننده چرخشی. گرفتن همهٔ سری‌های روباز هم‌رتبه. کمبود سهم و تساوی در آستانه نیازمند داور."))
        addView(kit.text("سطح ربات: "+r.skill.title))
    }
    private fun changeRoster(names:List<String>,avatars:List<Int>,bots:List<Boolean>) {
        val m=match?:return
        if(started || live || damaged || host.current!==this || HezarLeagues(kv).linked(m.id)) return
        if(names==m.roster.names && avatars==m.roster.avatars && bots==m.roster.bots) return
        fun apply() {
            if(started || live || damaged || host.current!==this) return
            m.configureLobby(names,avatars,bots,m.roster.teams)
            links.values.forEach { it.close() }
            links.clear();approved.clear();connected.clear();ready.clear();offers.clear()
            missingSince.clear();joining=-1;ticket=null;swapFrom=-1
            status="چیدمان تغییر کرد. دعوت و آمادگی هر مهمان باید دوباره تأیید شود."
            if(checkpoint()) host.refresh()
        }
        if(links.isNotEmpty()) kit.confirm("تغییر چیدمان","همهٔ دعوت‌ها و تأییدهای قبلی لغو می‌شوند. کدهای تازه بسازید.") { apply() }
        else apply()
    }
    private fun LinearLayout.editRoster(m:HezarMatch) {
        val r=m.roster
        addView(kit.text("چینش آزاد پیش از قفل"))
        for(i in r.names.indices) addView(kit.horizontal().apply {
            addView(kit.avatar(r.avatars[i],40).apply {
                contentDescription="تغییر تصویر "+r.names[i]
                setOnClickListener {
                    avatarPicker(r.avatars[i]) { a ->
                        changeRoster(r.names,r.avatars.mapIndexed { seat,v -> if(seat==i) a else v },r.bots)
                    }.show()
                }
            })
            addView(kit.weight(kit.button(r.names[i],ButtonKind.GHOST) {
                kit.textPrompt("نام بازیکن",r.names[i]) { raw ->
                    val name=raw.trim().take(32)
                    if(name.isBlank() || name.any(Char::isISOControl) || r.names.indices.any { it!=i && r.names[it]==name })
                        kit.toast("نام را خالی یا تکراری نگذارید")
                    else changeRoster(r.names.mapIndexed { seat,v -> if(seat==i) name else v },r.avatars,r.bots)
                }
            }))
            if(i!=0) {
                addView(kit.chip(if(r.bots[i]) "ربات" else "انسان",r.bots[i]) {
                    if(!r.bots[i] && r.bots.count { !it }==2) kit.toast("حداقل دو انسان لازم است")
                    else changeRoster(r.names,r.avatars,r.bots.mapIndexed { seat,b -> if(seat==i) !b else b })
                })
                addView(kit.chip("جابه‌جایی",swapFrom==i) {
                    if(swapFrom<1 || swapFrom==i) { swapFrom=if(swapFrom==i) -1 else i;host.refresh() }
                    else {
                        val a=swapFrom
                        fun <T> swap(list:List<T>):List<T> = list.toMutableList().apply { this[a]=list[i];this[i]=list[a] }
                        changeRoster(swap(r.names),swap(r.avatars),swap(r.bots))
                    }
                })
            }
        })
    }

    private fun LinearLayout.lobby() {
        ui.removeCallbacks(countdown)
        addView(kit.text(status,TextStyle.BODY_BOLD,Royal.goldLight,Gravity.CENTER),kit.spaced())
        ticket?.let { qr ->
            addView(RoomQr.image(host,qr,"کد دعوت صندلی"))
            addView(connectCode(qr))
        }
        if(ConnectHotspot.running) addView(ConnectHotspot.panel(this@WifiHezar),kit.spaced(4))
        if(damaged) { addView(kit.button("بازگشت") { host.pop() });return }
        val m=match
        if(m==null) {
            offer?.let { welcome ->
                ruleSummary(welcome.roster)
                for(i in welcome.roster.names.indices) {
                    val role=when { i==mine -> "شما"; i==0 -> "میزبان"; welcome.roster.bots[i] -> "ربات"; else -> "بازیکن" }
                    addView(kit.listRow(kit.avatar(welcome.roster.avatars[i],38),welcome.roster.names[i],kit.n("صندلی ${i+1} • $role"+if(welcome.roster.rules.team) " • تیم ${welcome.roster.teams[i]+1}" else "")))
                }
                if(mine in connected && !requested) addView(kit.button("صندلی درست است، آماده‌ام") {
                    if(!requested && mine in connected) {
                        requested=true
                        links[mine]?.send(welcome.ready())
                        status="منتظر پذیرش میزبان"
                        host.refresh()
                    }
                })
                ballot?.let { proposal ->
                    addView(kit.text("ربات تا پایان مسابقه جای "+welcome.roster.names[proposal.missing]+" بازی کند؟"))
                    fun answer(yes:Boolean) {
                        if(ballot!==proposal) return
                        ballot=null
                        links[mine]?.send(proposal.reply(yes))
                        status="رأی شما ارسال شد"
                        host.refresh()
                    }
                    addView(kit.grid(2,listOf(kit.button("موافقم") { answer(true) },kit.button("مخالفم",ButtonKind.SECONDARY) { answer(false) })))
                }
            }
            if(mine in connected) addView(kit.text("زمان رفت‌وبرگشت • "+links[mine]?.quality().orEmpty()))
            if(links.isEmpty()) addView(kit.button("اتصال دوباره به همین صندلی") {
                BoardNetwork.joinRoom(host,"هزارتایی",listOf(hezarTopic(mine))) { WifiHezar(host,null,it) }
            })
            return
        }
        if(m.complete) addView(hezarNetworkResult(m.view(0)))
        if(joining== -1 && vote==null)for(i in guests) if(i !in approved)
            addView(kit.button("دعوت "+m.roster.names[i]+" با QR",ButtonKind.PRIMARY) { connect(i,null) },kit.spaced(5))
        if(!started && joining== -1 && !HezarLeagues(kv).linked(m.id)) editRoster(m)
        else if(!started && joining== -1) addView(kit.text("چیدمان ثبت‌شدهٔ جام؛ نام و تیم‌ها ثابت است."))
        ruleSummary(m.roster)
        addView(kit.text("پس از قطع ارتباط، میز متوقف می‌شود. پس از ۳۰ ثانیه و فقط با رأی همهٔ افراد حاضر، ربات جایگزین می‌شود."))
        for(i in m.roster.names.indices) {
            val label=when {
                i==0 -> "میزبان"
                m.controllers[i] -> if(m.roster.bots[i]) "ربات" else "ربات جایگزین"
                i in approved -> "آماده • "+links[i]?.quality().orEmpty()
                i in ready -> "منتظر پذیرش"
                i in connected -> "متصل؛ بررسی هویت"
                else -> "منتظر"
            }
            addView(kit.listRow(kit.avatar(m.roster.avatars[i],38),m.roster.names[i],kit.n("صندلی ${i+1} • $label"+if(m.roster.rules.team) " • تیم ${m.roster.teams[i]+1}" else "")))
            if(i in guests && i !in approved && joining== -1 && vote==null) {
                if(started && !m.complete && guests.filter { it!=i }.toSet()==approved) {
                    val left=seconds(i)
                    if(left>0) {
                        addView(kit.text(kit.n("$left ثانیه تا امکان رأی‌گیری")))
                        ui.removeCallbacks(countdown);ui.postDelayed(countdown,1000L)
                    } else addView(kit.button("پیشنهاد جایگزینی با ربات",ButtonKind.SECONDARY) {
                        kit.confirm("جایگزینی تا پایان","پس از موافقت همه، ${m.roster.names[i]} دیگر نمی‌تواند به این مسابقه برگردد.") { propose(i) }
                    })
                }
            }
            if(!started && i in approved && joining== -1) addView(kit.button("حذف از اتاق",ButtonKind.GHOST) { lose(i) })
            if(i==joining && i in connected && i !in offers) addView(kit.button("تأیید هویت و ارسال قوانین") {
                if(joining==i && i in connected && i !in offers) {
                    val welcome=HezarOffer(m.roster,i,m.id)
                    offers[i]=welcome
                    links[i]?.send(welcome.message())
                    status="منتظر اعلام آمادگی "+m.roster.names[i]
                    host.refresh()
                }
            })
            if(i==joining && i in ready) addView(kit.button("پذیرش "+m.roster.names[i]) {
                if(joining==i && i in ready) {
                    approved.add(i);joining= -1;missingSince.remove(i)
                    links[i]?.send("state:accepted")
                    status="صندلی تأیید شد"
                    host.refresh()
                }
            })
        }

        if(joining!= -1) addView(kit.button("لغو دعوت",ButtonKind.GHOST) { lose(joining) })
        if(vote!=null) addView(kit.button("لغو رأی‌گیری",ButtonKind.GHOST) { resolveVote(cancel=true) })
        if(vote==null && joining== -1 && guests.all { it in approved }) {
            addView(kit.button(if(started) "قفل اتاق و ادامهٔ میز" else "قفل اتاق و شروع بازی") { begin() })
        }
    }

    private fun hezarNetworkResult(v:HezarView):View=kit.panel(PanelStyle.RAISED).apply{
        val r=v.roster
        if(r.rules.team)addView(kit.text(kit.n("تیم ۱: "+v.totals.indices.filter{r.teams[it]==0}.sumOf{v.totals[it]}+" • تیم ۲: "+v.totals.indices.filter{r.teams[it]==1}.sumOf{v.totals[it]}),TextStyle.HEADING))
        r.names.forEachIndexed{i,name->addView(kit.text(kit.n("$name • مجموع ${v.totals[i]} • این دور ${v.ledger.lastOrNull()?.get(i)?:0}")))}
        if(v.complete)addView(kit.text("برنده: "+v.winners.joinToString("، "){if(r.rules.team)"تیم "+kit.n(it+1)else r.names[it]},TextStyle.TITLE,Royal.goldLight))
    }
    private fun hezarNetworkTable(v:HezarView,look:TableLook,interactive:Boolean,onMove:(HezarMove)->Unit):View=kit.vertical().apply{
        val r=v.roster
        fun face(c:Int)=if(c>=r.rules.decks*52)52+(c-r.rules.decks*52)%2 else c%52
        addView(kit.panel(PanelStyle.RAISED).apply{
            addView(kit.text("نوبت "+r.names[v.turn],TextStyle.TITLE,Royal.goldLight,Gravity.CENTER))
            addView(kit.text("پخش: "+r.names[r.dealer]+" • آغاز: "+r.names[v.starter],TextStyle.LABEL))
            addView(kit.grid(if(r.names.size>6)3 else 2,r.names.indices.map{i->kit.panel(if(v.turn==i)PanelStyle.SELECTED else PanelStyle.FLAT,5).apply{
                addView(kit.avatar(r.avatars[i],34))
                addView(kit.text(r.names[i]+if(r.rules.team)" • تیم "+kit.n(r.teams[i]+1)else "",TextStyle.LABEL_BOLD))
                addView(kit.text(kit.n("${v.counts[i]} ورق • گرفته ${v.capturedCounts[i]} • امتیاز ${v.totals[i]}"),TextStyle.CAPTION))
                if(v.exposed[i].isNotEmpty())addView(kit.grid(minOf(v.exposed[i].size,4),v.exposed[i].take(4).map{CourtCardView(host,face(it),look.art,limit=46)}))
            }},4),kit.spaced())
            addView(kit.text(kit.n("وسط ${v.middleCount} • دسته ${v.stockCount}"),TextStyle.HEADING,Royal.goldLight,Gravity.CENTER))
            v.middleTop?.let{addView(CourtCardView(host,face(it),look.art,limit=85))}
        },kit.spaced())
        addView(kit.button("ورق و میز",ButtonKind.SECONDARY){look.options(captureGame=true)})
        addView(kit.text("ورق‌های شما",TextStyle.HEADING))
        addView(kit.grid(if(look.large)3 else 5,v.hand.sortedBy{face(it)}.map{c->CourtCardView(host,face(c),look.art,legal=interactive,limit=90).apply{
            setOnClickListener{
                if(!interactive){look.zoom(face(c));return@setOnClickListener}
                val actions=v.legal.filter{it.card==c}
                lateinit var dialog:android.app.Dialog
                val choices=kit.vertical().apply{
                    actions.forEach{action->addView(kit.button(if(action.action==HezarAction.DROP)"انداختن قطعی وسط" else "گرفتن همهٔ هم‌رتبه‌ها"){
                        dialog.dismiss();onMove(action)
                    },kit.spaced())}
                }
                dialog=kit.dialog(TableDesign.spoken(face(c)),"نوع حرکت را انتخاب کنید. انداختن وسط قابل بازگشت نیست.",choices,listOf(DialogAction("لغو")))
                dialog.show()
            }
            setOnLongClickListener{look.zoom(face(c));true}
        }}).apply{layoutDirection=View.LAYOUT_DIRECTION_LTR})
    }
    override fun build():View=scaffold("هزارتایی",kit.n("دیوان کانکت • صندلی ${mine+1}")) {
        val v=if(live) match?.view(0)?:packet?.view else null
        if(v==null) { lobby();return@scaffold }
        val controllers=match?.controllers?:packet?.controllers.orEmpty()
        val replaced=v.roster.names.indices.filter { controllers.getOrNull(it)==true && !v.roster.bots[it] }
        if(replaced.isNotEmpty()) addView(kit.text(replaced.joinToString("، ") { v.roster.names[it] }+" • ربات جایگزین"))
        if(pending) addView(kit.text("در انتظار تأیید حرکت میزبان",TextStyle.LABEL_BOLD))
        if(v.ended) {
            addView(hezarNetworkResult(v))
            if(v.tieRuling) {
                addView(kit.text("تساوی؛ منتظر تصمیم داور"))
                if(match!=null){
                    addView(kit.button("دست اضافه"){kit.confirm("تصمیم داور","دست اضافه؟"){if(live&&match.rev==v.rev){match.resolveTie(v.rev,true);match.next(match.rev);publish()}}})
                    addView(kit.button("برندگان مشترک",ButtonKind.SECONDARY){kit.confirm("تصمیم داور","ثبت برندگان مشترک؟"){if(live&&match.rev==v.rev){match.resolveTie(v.rev,false);publish()}}})
                }
            }else if(!v.complete && match!=null) addView(kit.button("دور بعد") {
                if(live && match.ended && match.rev==v.rev && !match.complete) { match.next(v.rev);publish() }
            })
            if(v.complete) {
                if(allResultsSaved()) addView(kit.button("پایان") { host.pop() })
                else addView(kit.text(if(match==null) "در حال ثبت نتیجهٔ نهایی در تاریخچهٔ شما…" else
                    "در انتظار دریافت و ذخیرهٔ نتیجه توسط مهمانان…",TextStyle.LABEL_BOLD))
            }
        } else {
            if(v.shortage!=null){
                addView(kit.text("پخش متوقف؛ سهم کامل "+v.roster.names[v.shortageSeat]+" ممکن نیست."))
                if(match!=null)addView(kit.grid(3,listOf(2,4,6).map{p->kit.button(kit.n("$p برگ"),ButtonKind.SECONDARY){
                    kit.confirm("تصمیم داور","پخش با سهم "+kit.n(p)+" برگ؟"){if(live&&match.rev==v.rev){
                        runCatching{match.resumeWithPacket(v.rev,p)}.onSuccess{publish()}.onFailure{kit.toast("سهم کامل ممکن نیست")}
                    }}
                }}))
            }
            addView(hezarNetworkTable(v,look,!pending&&v.turn==mine&&v.shortage==null){action->send(v,action)})
        }
    }
}
