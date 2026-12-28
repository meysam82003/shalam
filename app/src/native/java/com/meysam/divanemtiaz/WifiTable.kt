package com.meysam.divanemtiaz

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

internal fun tableTopic(game:TableGame,seat:Int)="COURT2.${game.name}.$seat"

/** The host alone owns the match. Each remote human has a separate invitation and encrypted link. */
internal class WifiTable(host:MainActivity,private val game:TableGame,private val match:TableMatch?,
    private val invite:Invite?):ConnectGameScreen(host) {
    private val mine=invite?.topic?.substringAfterLast('.')?.toInt()?:0
    private val guests get()=(1..3).filter { match?.controllers?.get(it)==false }
    private val links=mutableMapOf<Int,LocalLink>()
    private val approved=mutableSetOf<Int>()
    private val waiting=mutableSetOf<Int>()
    private val ready=mutableSetOf<Int>()
    private var ticket:String?=null
    private var joining= -1
    private var attempted=false
    private var connected=false
    private var requested=false
    private var live=false
    private var pending=false
    override val ongoingRoom get() = live && packet?.complete == false
    private var selected:Int?=null
    private var announce=false
    private var order=listOf<Int>()
    private var packet:SeatPacket?=null
    private var cueUntil=0L
    private var status="دعوت هر صندلی را فقط به همان بازیکن بدهید"
    private val roomHandler=Handler(Looper.getMainLooper())
    private val store=LocalTables(host)
    private val look=TableLook(this)
    private val motion=CourtMotion()
    private val bot=BotTurn()
    private var tickAt=0L
    private val offers=mutableMapOf<Int,ConnectLobby>()
    private var offer:ConnectLobby?=null
    private val policyKey="connect_grace_"+match?.id
    private val savedPolicy=host.repo.store.get(policyKey)?.toIntOrNull()?.takeIf { it in ConnectLobby.graceOptions }
    private var started=savedPolicy!=null || match?.let { it.rosterLocked || it.round>1 || it.table.revision>0 || it.controllers!=it.bots }==true
    private var grace=savedPolicy?:30
    private var vote:CoverVote?=null
    private var ballot:CoverVote?=null
    private val missingSince=mutableMapOf<Int,Long>()
    private val countdown=Runnable { if(!live && host.current===this) host.refresh() }

    private fun waitForSeat(i:Int):Int {
        val now=SystemClock.elapsedRealtime()
        return ConnectLobby.waitSeconds(grace,missingSince.getOrPut(i) { now },now)
    }
    private fun considerReplacement(i:Int) {
        val m=match?:return
        if(!started || live || vote!=null || joining!=-1 || i in links || i !in guests || waitForSeat(i)>0 ||
            guests.filter { it!=i }.toSet()!=approved || m.complete || host.current!==this) return
        val proposal=CoverVote(i,approved)
        vote=proposal
        for(peer in approved) links[peer]?.send(proposal.query())
        evaluateVote()
    }
    private fun evaluateVote(cancel:Boolean=false) {
        val proposal=vote?:return
        if(!cancel && !proposal.rejected && !proposal.agreed) {
            status="منتظر رأی همهٔ بازیکنان حاضر"
        } else {
            if(!cancel && proposal.agreed) {
                val m=requireNotNull(match)
                proposal.apply(m,approved)
                store.save(m)
                status="جایگزینی با ربات تأیید شد"
            } else status="جایگزینی لغو شد. برای بازیکن کد تازه بسازید."
            vote=null
            for(peer in approved) links[peer]?.send(if(!cancel && proposal.agreed) "state:covered:${proposal.missing}" else "state:declined")
        }
        host.refresh()
    }
    private fun beginPlay() {
        if(live || vote!=null || !guests.all { it in approved } || host.current!==this) return
        // Freeze before pinning any credentials: even a partially failed lock
        // must never assign a pinned identity to a different roster entry.
        val m=match?:return
        val fresh=!started
        m.lockRoster()
        host.repo.store.write(mapOf(policyKey to grace.toString()))
        store.save(m)
        started=true
        // Bind a new guest only at final lock. A kick before this point must allow another device.
        for(seat in guests) {
            try { requireNotNull(links[seat]).approve() }
            catch(_:Exception) { lose(seat); return }
        }
        live=true; tickAt=0; publish(fresh)
    }

    override fun onShow() {
        if(invite!=null && !attempted) {
            attempted=true
            connect(mine,invite)
        } else if(!live && links.isEmpty()) host.refresh()
    }
    override fun onHide() {
        pause()
        links.values.forEach { it.close() }
        roomHandler.removeCallbacks(countdown)
        offers.clear(); offer=null; vote=null; ballot=null; missingSince.clear()
        links.clear(); approved.clear(); waiting.clear(); ready.clear()
        joining= -1; ticket=null; connected=false; requested=false
        status=if(match==null) "کد تازهٔ همین صندلی را از میزبان بگیرید." else "برای هر صندلی انسانی کد تازه بسازید."
        kit.dismissDialogs()
    }
    private fun pause() {
        announce=false; live=false; pending=false; selected=null; packet=null; cueUntil=0L;motion.moment=null
        bot.cancel(); roomHandler.removeCallbacks(beat)
        match?.let { store.save(it) }
    }
    private fun lose(seat:Int) {
        vote=null; ballot=null
        offers.remove(seat)
        if(match==null) offer=null
        if(seat in approved) missingSince[seat]=SystemClock.elapsedRealtime()
        links.remove(seat)?.close()
        approved.remove(seat); waiting.remove(seat); ready.remove(seat)
        if(joining==seat) { ticket=null; joining= -1 }
        connected=false; requested=false
        pause()
        if(match!=null) approved.toList().forEach { links[it]?.send("state:pause") }
        status=if(match==null) "ارتباط قطع شد. کد تازهٔ همان صندلی را اسکن کنید." else "میز متوقف شد. برای صندلی خالی کد تازه بسازید."
        if(host.current===this) host.refresh()
    }
    private fun connect(seat:Int,key:Invite?) {
        if(seat in links || joining!= -1 || vote!=null || live) return
        joining=seat
        status="در انتظار اتصال محلی…"
        val link=LocalLink(host,tableTopic(game,seat),key,match?.id,match?.rules?.toString()) { msg ->
            if(host.current===this) {
                try { receive(seat,msg) } catch(_:Exception) { lose(seat) }
            }
        }
        links[seat]=link
        link.start()
        host.refresh()
    }
    private fun receive(seat:Int,msg:String) {
        val m=match
        when {
            msg=="lost" -> { lose(seat); return }
            msg.startsWith("qr:") && m!=null && joining==seat -> {
                ticket=msg.drop(3)
                status="فقط ${m.names[seat]} اسکن کند • اعتبار ۹۰ ثانیه"
                host.refreshScore()
                return
            }
            msg=="ready" -> {
                ticket=null
                if(m!=null) {
                    waiting.add(seat)
                    status="ورود ${m.names[seat]} را تأیید کنید"
                } else {
                    connected=true
                    status="صندلی ${kit.n(mine+1)} • منتظر تأیید میزبان"
                }
            }
            msg.startsWith("state:lobby:") && m==null && connected && !requested && offer==null -> {
                status="صندلی و قوانین را بررسی کنید"
                offer=ConnectLobby.decode(msg.removePrefix("state:lobby:"),game,mine)
            }
            msg.startsWith("move:ready:") && m!=null && seat in waiting && seat !in ready -> {
                requireNotNull(offers[seat]).verify(seat,msg)
                ready.add(seat)
                status="درخواست ورود ${m.names[seat]}"
            }
            msg.startsWith("state:vote:") && m==null && requested && !live -> {
                ballot=CoverVote.parse(msg,mine)
                status="رأی شما برای ادامه لازم است"
            }
            msg.startsWith("move:vote:") && m!=null && seat in approved -> {
                val current=vote?:return
                if(msg!=current.reply(true) && msg!=current.reply(false)) return
                current.receive(seat,msg)
                evaluateVote()
                return
            }
            (msg.startsWith("state:covered:") || msg=="state:declined") && m==null && !live && requested -> {
                if(msg!="state:declined") {
                    val covered=msg.substringAfterLast(':').toInt()
                    require(covered in 1..3 && covered!=mine)
                    applyCoverToRoster(covered)
                }
                ballot=null
                status=if(msg=="state:declined") "جایگزینی لغو شد" else "ربات جایگزین شد"
            }
            msg=="state:pause" && m==null -> { ballot=null; pause(); status="میزبان بازی را موقتاً متوقف کرد" }
            msg.startsWith("state:") && m==null && requested -> {
                val p=SeatPacket.decode(msg.drop(6),game,mine)
                val old=packet
                if(old!=null) require(p.round>old.round || p.round==old.round && p.view.revision>=old.view.revision)
                acceptView(p)
                live=true
            }
            msg.startsWith("move:") && m!=null && seat in approved -> {
                if(live) {
                    advanceClock()
                    SeatPacket.accept(m,seat,msg)
                    publish()
                }
                return
            }
            else -> error("protocol")
        }
        host.refresh()
    }
    private fun applyCoverToRoster(seat:Int) {
        offer=offer?.let { info -> info.copy(bots=info.bots.mapIndexed { i,b -> b || i==seat }) }
    }
    private fun acceptView(p:SeatPacket) {
        val old=packet
        if(old==null || old.round!=p.round) { order=emptyList(); motion.next() }
        else if(old.view.phase==Phase.PICKUP && p.view.phase==Phase.DISCARD) motion.pickup(p.view.turn)
        else if(old.view.phase==Phase.TRUMP && p.view.phase==Phase.PLAY) {
            order=emptyList()
            if(game==TableGame.HOKM) motion.next()
        }
        else if(old.view.revision!=p.view.revision && old.view.phase==Phase.PLAY)
            motion.played(if(p.view.trick.isEmpty()) p.view.last else emptyList())
        if(old==null || old.round!=p.round || old.view.revision!=p.view.revision) { selected=null; pending=false }
        offer=offer?.copy(bots=p.bots)
        packet=p
        val v=p.view
        if(!motionAllowed())return
        val now=SystemClock.uptimeMillis()
        val dealMenfi=game==TableGame.MENFI && v.revision==0 && old?.round!=p.round &&
            (old!=null || p.showDeal) && look.duration>0
        when{
            dealMenfi -> motion.next()
            old==null && p.opening.isNotEmpty() && look.duration>0 ->
                motion.startLottery(p.opening,p.leader,v.step)
            old?.view?.phase==Phase.AUCTION && v.phase==Phase.PICKUP->{
                val amount=when(v.contract){p.maximum+5->"شلم";p.maximum+10->"دبل‌شلم";else->kit.n(v.contract)}
                motion.moment=TableMoment(now,v.caller,bid=amount)
            }
            game==TableGame.MENFI && v.phase==Phase.END && old?.view?.phase==Phase.PLAY &&
                v.commitments.none{it==null}->{
                val outcome=menfiDuel(v.scores) ?: return
                motion.moment=TableMoment(now+motion.remaining(look.duration),outcome=outcome)
            }
            else->return
        }
        val delay=motion.pending()+if(dealMenfi || p.opening.isNotEmpty())(4.8*look.duration).toLong() else 0L
        cueUntil=SystemClock.elapsedRealtime()+delay
        val until=cueUntil
        roomHandler.postDelayed({
            if(live && cueUntil==until && host.current===this && host.adForeground)host.refresh()
        },delay+40L)
    }
    private fun publish(opening:Boolean=false) {
        val m=match?:return
        if(!live || host.current!==this) return
        store.save(m)
        acceptView(SeatPacket.forSeat(m,0,opening))
        for(seat in guests) {
            if(!live) return
            links[seat]?.send("state:"+SeatPacket.forSeat(m,seat,opening).encode())
        }
        host.refresh()
        schedule()
    }
    private fun advanceClock() {
        val m=match?:return
        val now=SystemClock.elapsedRealtime()
        val revision=m.table.revision
        while(tickAt>0 && now>=tickAt && m.table.revision==revision && m.table.view(0).phase==Phase.AGREE) {
            m.second()
            tickAt+=1000
        }
    }
    private fun schedule() {
        roomHandler.removeCallbacks(beat)
        val m=match?:return
        if(!live) return
        val v=m.table.view(0)
        if(v.phase==Phase.AGREE) {
            if(tickAt==0L) tickAt=SystemClock.elapsedRealtime()+1000
        } else tickAt=0
        if(v.phase==Phase.END) return
        if(m.controllers[v.turn]) roomHandler.postDelayed(beat,maxOf(look.speed.toLong(),motion.remaining(look.duration)+32,cueUntil-SystemClock.elapsedRealtime()))
        else if(tickAt>0) roomHandler.postDelayed(beat,maxOf(1L,tickAt-SystemClock.elapsedRealtime()))
    }
    private val beat=Runnable {
        val m=match?:return@Runnable
        if(!live || host.current!==this || !host.adForeground) return@Runnable
        advanceClock()
        val v=m.table.view(m.table.turn)
        if(m.controllers[v.turn] && v.phase!=Phase.END) {
            bot.think(TableBot.choose(v),{ ms,stop -> SeatStrategy.choose(v,m.skill,ms,stop) }) { move ->
                if(live && host.current===this && host.adForeground) {
                    advanceClock()
                    if(m.table.revision==v.revision) m.move(v.turn,v.revision,move)
                    publish()
                }
            }
        } else publish()
    }
    override fun onForeground() {
        if(live && match!=null){advanceClock();publish()}
        else if(live)host.refresh()
    }

    private fun send(p:SeatPacket,value:Int,edit:Boolean=false) {
        if(!live || pending || p!==packet || p.view.turn!=mine || host.current!==this) return
        if(p.view.phase==Phase.PLAY && motion.remaining(look.duration)>0L) {
            kit.toast("صبر کنید تا ورق‌ها روی میز قرار بگیرند")
            return
        }
        val command=p.command(value,edit,announce && p.view.phase==Phase.ESTIMATE)
        announce=false
        if(match!=null) {
            advanceClock()
            SeatPacket.accept(match,mine,command)
            publish()
        } else {
            pending=true
            links[mine]?.send(command)
            host.refresh()
        }
    }

    private fun changeRoster(names:List<String>, avatars:List<Int>, bots:List<Boolean>) {
        val m=match?:return
        if(started || live || host.current!==this) return
        fun apply() {
            if(started || live || host.current!==this) return
            m.configureLobby(names,avatars,bots)
            links.values.forEach { it.close() }
            links.clear(); offers.clear(); approved.clear(); waiting.clear(); ready.clear()
            missingSince.clear(); joining=-1; ticket=null; connected=false; requested=false
            status="چیدمان تغییر کرد. دعوت و آمادگی هر مهمان باید دوباره تأیید شود."
            store.save(m)
            host.refresh()
        }
        if(links.isNotEmpty()) kit.confirm("تغییر چیدمان","همهٔ دعوت‌ها و تأییدهای قبلی لغو می‌شوند. بازیکنان باید با کدهای تازه وارد شوند.") { apply() }
        else apply()
    }
    private fun LinearLayout.editRoster(m:TableMatch) {
        addView(kit.text("چینش آزاد پیش از قفل اتاق"))
        for(i in 0..3) {
            addView(kit.horizontal().apply {
                addView(kit.avatar(m.avatars[i],42).apply {
                    contentDescription="تغییر تصویر "+m.names[i]
                    setOnClickListener {
                        avatarPicker(m.avatars[i]) { avatar ->
                            changeRoster(m.names,m.avatars.mapIndexed { seat,a -> if(seat==i) avatar else a },m.bots)
                        }.show()
                    }
                })
                addView(kit.weight(kit.button(m.names[i],ButtonKind.GHOST) {
                    kit.textPrompt("نام بازیکن",m.names[i]) { raw ->
                        val name=raw.trim().take(40)
                        if(name.isBlank() || m.names.indices.any { it!=i && m.names[it]==name }) kit.toast("نام را خالی یا تکراری نگذارید")
                        else changeRoster(m.names.mapIndexed { seat,n -> if(seat==i) name else n },m.avatars,m.bots)
                    }
                }))
                if(i!=0) addView(kit.chip(if(m.bots[i]) "ربات" else "انسان",m.bots[i]) {
                    if(!m.bots[i] && m.bots.count { !it }==2) kit.toast("حداقل دو بازیکن انسانی لازم است")
                    else changeRoster(m.names,m.avatars,m.bots.mapIndexed { seat,b -> if(seat==i) !b else b })
                })
            })
        }
        for((a,b) in listOf(1 to 2,2 to 3,1 to 3)) {
            addView(kit.button("جابه‌جایی "+m.names[a]+" و "+m.names[b],ButtonKind.SECONDARY) {
                fun <T> swap(list:List<T>):List<T> = list.toMutableList().apply {
                    this[a]=list[b]; this[b]=list[a]
                }
                changeRoster(swap(m.names),swap(m.avatars),swap(m.bots))
            })
        }
    }

    private fun LinearLayout.lobby() {
        val m=match
        addView(kit.text(status,TextStyle.BODY_BOLD,Royal.goldLight,Gravity.CENTER),kit.spaced())
        ticket?.let { qr ->
            addView(RoomQr.image(host,qr,"کد دعوت صندلی"))
            addView(connectCode(qr))
        }
        if(ConnectHotspot.running) addView(ConnectHotspot.panel(this@WifiTable),kit.spaced(4))
        if(m==null) {
            offer?.let { info ->
                addView(kit.text(kit.n(info.rules)))
                addView(kit.text(kit.n("پس از ${info.grace} ثانیه قطع ارتباط، فقط با رأی همهٔ افراد حاضر ربات جایگزین می‌شود.")))
                for(i in 0..3) {
                    val role=when { i==mine -> "شما"; info.bots[i] -> "ربات"; i==0 -> "میزبان"; else -> "بازیکن" }
                    addView(kit.listRow(kit.avatar(info.avatars[i],38),info.names[i],kit.n("تیم ${i%2+1} • $role")))
                }
                ballot?.let { proposal ->
                    addView(kit.text("ربات تا پایان مسابقه جای ${info.names[proposal.missing]} بازی کند؟"))
                    fun answer(yes:Boolean) {
                        if(ballot!==proposal) return
                        ballot=null
                        links[mine]?.send(proposal.reply(yes))
                        status="رأی ارسال شد"
                        host.refresh()
                    }
                    addView(kit.grid(2,listOf(kit.button("موافقم") { answer(true) },kit.button("مخالفم",ButtonKind.SECONDARY) { answer(false) })))
                }
            }
            if(connected) addView(kit.text("زمان رفت‌وبرگشت • "+links[mine]?.quality().orEmpty()))
            if(connected && !requested && offer!=null) addView(kit.button("قوانین را خواندم و آماده‌ام") {
                requested=true
                status="منتظر پذیرش و شروع میزبان"
                links[mine]?.send(requireNotNull(offer).ready())
                host.refresh()
            })
            if(links.isEmpty()) addView(kit.button("اتصال دوباره به همین صندلی") { BoardNetwork.rejoinTable(host,game,mine) })
            return
        }
        roomHandler.removeCallbacks(countdown)
        if(joining== -1 && vote==null) for(i in guests) if(i !in approved) {
            addView(kit.button("دعوت "+m.names[i]+" با QR",ButtonKind.PRIMARY) { connect(i,null) },kit.spaced(5))
        }
        if(!started && joining== -1) editRoster(m)
        if(!started && links.isEmpty()) addView(kit.choiceRow("مهلت بازگشت","پس از مهلت، جایگزینی ربات به رأی همهٔ افراد حاضر نیاز دارد.",
            ConnectLobby.graceOptions.map { it to kit.n("$it ثانیه") },grace) { grace=it; host.refresh() })
        if(vote!=null) addView(kit.button("لغو رأی‌گیری",ButtonKind.GHOST) { evaluateVote(cancel=true) })
        for(i in 0..3) {
            val info=when {
                i==0 -> "میزبان"
                m.controllers[i] -> "ربات"
                i in approved -> "متصل • ${links[i]?.quality().orEmpty()}"
                i in ready -> "آماده"
                i in waiting -> "منتظر آمادگی"
                else -> "آزاد"
            }
            addView(kit.listRow(kit.avatar(m.avatars[i],38),m.names[i],"تیم ${kit.n(i%2+1)} • $info"))
            if(!started && i in approved && joining== -1) addView(kit.button("حذف از اتاق",ButtonKind.GHOST) { lose(i) })
            if(i in guests && i !in approved && joining== -1 && vote==null) {
                if(started && !m.complete && guests.all { it==i || it in approved }) {
                    val left=waitForSeat(i)
                    if(left>0) {
                        addView(kit.text(kit.n("تا امکان رأی‌گیری $left ثانیه باقی است")))
                        roomHandler.postDelayed(countdown,1000)
                    } else addView(kit.button("پیشنهاد جایگزینی با ربات",ButtonKind.SECONDARY) {
                        kit.confirm("جایگزینی تا پایان مسابقه","پس از موافقت همه، ${m.names[i]} دیگر نمی‌تواند به این مسابقه برگردد.") {
                            considerReplacement(i)
                        }
                    })
                }
            }
            if(i in waiting && i !in offers) addView(kit.button("تأیید هویت و ارسال قوانین برای "+m.names[i]) {
                if(i in waiting && i !in offers) {
                    val welcome=ConnectLobby.offer(m,i,grace)
                    offers[i]=welcome
                    links[i]?.send("state:lobby:"+welcome.encode())
                    status="منتظر اعلام آمادگی ${m.names[i]}"
                    host.refresh()
                }
            })
            if(i in ready && i in waiting) addView(kit.button("پذیرش "+m.names[i]) {
                missingSince.remove(i); waiting.remove(i); approved.add(i); joining= -1; status="صندلی تأیید شد"; host.refresh()
            })
        }

        if(joining!=-1) addView(kit.button("لغو دعوت",ButtonKind.GHOST) { lose(joining) })
        if(vote==null && guests.all { it in approved })
            addView(kit.button("قفل اتاق و ادامهٔ میز") { beginPlay() })
    }

    override fun build():View {
        val fixed=packet?.view?.takeIf { live && it.turn==mine && !pending &&
            it.phase in listOf(Phase.PLAY,Phase.DISCARD) && host.resources.displayMetrics.let { d -> d.heightPixels>=d.widthPixels }
        }?.let { kit.vertical() }
        return scaffold(game.title,"دیوان کانکت • "+RoomAccess.mode(host).label,bottom=fixed) {
        val p=packet
        if(!live || p==null) { lobby(); return@scaffold }
        val v=p.view
        val myTurn=v.turn==mine && !pending
        val performing=SystemClock.elapsedRealtime()<cueUntil
        val cardAction=myTurn && v.phase in listOf(Phase.PLAY,Phase.DISCARD)
        addView(kit.grid(2,List(2) { t ->
            val team=(mine+t)%2
            val title=if(t==0) "ما" else "حریف"
            val total=if(p.concealed)"•••" else p.totals[team].toString()
            val bid=v.commitments[team]?.let { " از $it" }.orEmpty()
            kit.text(kit.n("$title  $total  •  دست ${v.wins[team]}$bid"),TextStyle.BODY_BOLD,
                Royal.goldLight,Gravity.CENTER)
        }),kit.spaced(6))
        if(game==TableGame.MENFI && v.phase==Phase.ESTIMATE){
            val dealer=(p.leader-v.step+4)%4
            addView(dealBadge(p.names[dealer],p.names[p.leader],p.avatars[dealer],p.round,p.avatars[p.leader]))
        }
        if(performing){
            addView(TrickTableView(host,look.art,mine,v.turn,p.names,p.bots,v.counts,v.trick,v.trump,
                look,motion,(p.leader-v.step+4)%4,p.leader,-1,p.avatars,v.bySeat,v.phase,p.packet),kit.spaced())
            return@scaffold
        }
        if(game==TableGame.MENFI && v.phase in listOf(Phase.PLAY,Phase.END))
            addView(menfiBoard(v,p.names,p.totals,mine,p.round,look.art,p.announced,concealed=p.concealed))
        if(v.phase==Phase.END) {
            val result=when {
                !p.complete -> "پایان دور"
                p.totals[0]==p.totals[1] -> "تساوی"
                else -> "برنده • تیم "+kit.n(if((p.totals[0]>p.totals[1])==p.highWins) 1 else 2)
            }
            addView(kit.text(result,TextStyle.TITLE,Royal.goldLight,Gravity.CENTER))
            if(!p.complete && match!=null) addView(kit.button("دور بعد") {
                if(packet===p && live) { match.nextDeal(); publish() }
            })
            if(p.complete) addView(kit.button("پایان") { host.pop() })
            return@scaffold
        }
        val first=v.trick.firstOrNull()?.seat ?: if(v.phase==Phase.PLAY) v.turn else p.leader
        val ruler=if(game==TableGame.HOKM || game==TableGame.SHALAM && v.contract>0) v.caller else -1
        val take:(()->Unit)?=if(myTurn && v.phase==Phase.PICKUP) ({ send(p,TAKE_KITTY) }) else null
        val hand=TableDesign.tableOrder(v.hand,v.trump,look.byRank,order)
        addView(TrickTableView(host,look.art,mine,v.turn,p.names,p.bots,v.counts,v.trick,v.trump,
            look,motion,(p.leader-v.step+4)%4,first,ruler,p.avatars,v.bySeat,v.phase,p.packet,take),kit.spaced())
        addView(kit.grid(2,listOf(
            kit.button("ورق و میز",ButtonKind.SECONDARY,height=44) {
                look.options(hand,v.trump) { list ->
                    if(live && packet?.round==p.round && packet?.view?.revision==v.revision) { order=list; host.refresh() }
                }
            },
            kit.button(if(look.byRank) "چینش عددی" else "چینش خال",ButtonKind.SECONDARY,height=44) {
                order=emptyList(); look.sort()
            }
        )))
        val caption=when {
            pending -> "منتظر تأیید میزبان"
            !myTurn -> "نوبت "+p.names[v.turn]
            v.phase==Phase.ESTIMATE -> "تخمین شخصی شما"
            v.phase==Phase.AGREE -> "تعهد نهایی تیم"
            v.phase==Phase.TRUMP -> "خال حکم را انتخاب کنید"
            v.phase==Phase.PICKUP -> "روی چهار برگ وسط میز بزنید"
            v.phase==Phase.DISCARD -> "کنار گذاشتن "+kit.n(v.hand.size-12)+" ورق"
            v.phase==Phase.AUCTION -> "مزایده • "+kit.n(v.contract)
            else -> "ورق را انتخاب و تأیید کنید"
        }
        addView(kit.text(caption,TextStyle.BODY_BOLD,Royal.turquoiseLight,Gravity.CENTER))
        fun choose(id:Int) {
            if(packet!==p) return
            if(!cardAction) look.zoom(id)
            else if(id in v.legal) { selected=id.takeUnless { it==selected }; host.refresh() }
            else kit.toast("ورق مجاز را انتخاب کنید")
        }
        if(look.large) addView(kit.grid(4,hand.map { id ->
            CourtCardView(host,id,look.art,selected==id,cardAction && id in v.legal).apply {
                setOnClickListener { choose(id) }
            }
        }).apply { layoutDirection=View.LAYOUT_DIRECTION_LTR })
        else addView(CourtFan(host,look,hand,selected,if(cardAction) v.legal else null,motion.dealAt,v.trump,
            ::choose) { order=it; host.refresh() })
        val bid=v.bid
        if(bid!=null) {
            val own=bid.mine(mine)?.label()?:"—"
            val mate=bid.teammate(mine)?.label()?:"—"
            addView(kit.text(kit.n("شما $own  •  یار $mate"),TextStyle.BODY_BOLD,Royal.ivory,Gravity.CENTER))
            if(v.phase==Phase.AGREE) addView(kit.text(kit.n("مهلت ${p.remaining} ثانیه • خودکار ${bid.fallback}"),TextStyle.LABEL,Royal.goldLight,Gravity.CENTER))
        }
        if(!myTurn || v.phase==Phase.PICKUP) return@scaffold
        if(cardAction) {
            val card=selected
            (fixed?:this).addView(kit.button(if(card==null) "انتخاب ورق" else "تأیید "+TableDesign.spoken(card)) {
                if(card!=null) send(p,card)
            }.apply { isEnabled=card!=null })
            return@scaffold
        }
        if(v.phase==Phase.AGREE && bid!=null) {
            if(bid.edits<4 && bid.proposals<p.maxOffers) addView(kit.button("اصلاح تخمین خودم",ButtonKind.SECONDARY) {
                val max=26-requireNotNull(bid.teammate(mine)).halves
                val options=estimateChoices(max,p.maybe)
                lateinit var dialog:android.app.Dialog
                val grid=kit.grid(4,options.map { n ->
                    val est=if(n== -1) Estimate(p.maybe,true) else Estimate(n)
                    kit.button(kit.n(est.label()),ButtonKind.SECONDARY) {
                        dialog.dismiss()
                        val current=packet
                        if(current!=null && current.round==p.round && current.view.revision==v.revision &&
                            est!=bid.mine(mine)) send(current,n,true)
                    }
                })
                dialog=kit.dialog("اصلاح تخمین","پیشنهاد پیشین لغو می‌شود و مهلت ادامه دارد.",grid,listOf(DialogAction("بستن")))
                dialog.show()
            })
            bid.proposal?.let { value ->
                addView(kit.button("تأیید پیشنهاد یار • "+kit.n(value)) { send(p,value) })
                if(bid.proposals>=p.maxOffers) {
                    addView(kit.button("رد و ثبت خودکار",ButtonKind.SECONDARY) { send(p,v.legal.first { it!=value }) })
                    return@scaffold
                }
            }
        }
        val choices=if(v.phase==Phase.ESTIMATE) kit.panel(PanelStyle.RAISED,7).also { box ->
            addView(box,kit.spaced())
            box.addView(kit.switchRow("اعلام عدد من پس از توافق دو تیم",
                "فقط با انتخاب هر دو یار. اصلاح تخمین، اجازه را لغو می‌کند.",announce) { announce=it })
        } else this
        choices.addView(kit.grid(if(v.phase==Phase.AUCTION) 3 else 4,v.legal.filter { it!=bid?.proposal }.map { n ->
            val label=when(v.phase) {
                Phase.ESTIMATE -> if(n<0) "شاید ۱" else kit.n(Estimate(n).label())
                Phase.TRUMP -> TableDesign.suits[n]
                Phase.AUCTION -> when(n) { 0 -> "پاس"; p.maximum+5 -> "شلم"; p.maximum+10 -> "شلم دوبل"; else -> kit.n(n) }
                else -> kit.n(n)
            }
            kit.button(label,ButtonKind.SECONDARY,height=44) { send(p,n) }
        }))
        }
    }
}
