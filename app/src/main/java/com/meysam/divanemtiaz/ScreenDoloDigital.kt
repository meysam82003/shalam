package com.meysam.divanemtiaz

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View

internal class DoloSetup(host:MainActivity):PlayScreen(host){
    override val adTarget get()="dolo"
    private val book=DoloBook(host.repo.store)
    private var count=settings.dolo.players.coerceIn(3,12)
    private val names=MutableList(12){"بازیکن "+kit.n(it+1)}
    private val avatars=MutableList(12){10001+it}
    private val bots=MutableList(12){it!=0}
    private var rules=host.repo.store.get("dolo_digital_rules")?.let{runCatching{GameCodec.decodeDolo(org.json.JSONObject(it))}.getOrNull()}?:settings.dolo.rules
    private var mode="local"
    private val practice get()=mode=="practice"
    private var skill=Skill.NORMAL
    private fun start(){
        val r=runCatching{DoloRoster(names.take(count),avatars.take(count),if(practice)List(count){it!=0}else bots.take(count),rules,mode,skill)}.getOrNull()
        if(r==null){kit.toast("نام‌ها، تعداد انسان‌ها و حداقل‌ها را بررسی کنید؛ برای اتاق حداقل دو انسان لازم است");return}
        Gate.open(this,"play.dolo"){
            fun begin(){val m=DoloMatch(r);book.save(m);if(r.mode=="network")BoardNetwork.dolo(host,m)else host.push(DoloDigitalScreen(host,m))}
            if(r.bots.any{it})Gate.open(this,skill.key){begin()}else begin()
        }
    }
    override fun build():View=scaffold("دو لو گشنیز","بازی واقعی آفلاین",bottom=kit.button("شروع بازی",icon=RoyalIcon.PLAY){start()}){
        addView(kit.grid(if(BoardNetwork.available())3 else 2,buildList{
            add(kit.chip("نوبتی / با ربات",mode=="local"){mode="local";host.refresh()})
            add(kit.chip("تمرین با ربات",practice){mode="practice";host.refresh()})
            if(BoardNetwork.available())add(kit.chip("اتاق چندگوشی",mode=="network"){mode="network";if(bots.take(count).count{!it}<2)bots[1]=false;host.refresh()})
        }),kit.spaced())
        if(BoardNetwork.available()){
            addView(kit.button("ورود به اتاق دولو",ButtonKind.SECONDARY,RoyalIcon.PLAYERS){
                if(ProState.access("play.dolo").mode=="disabled")kit.toast("این بازی غیرفعال است")else BoardNetwork.dolo(host,null)
            },kit.spaced())
            if(mode=="network")addView(BoardNetwork.hotspotPanel(this@DoloSetup),kit.spaced())
        }else addView(browserConnectNotice(),kit.spaced())
        addView(kit.stepperRow("بازیکنان",null,count,3,12,1){count=it;host.refresh()})
        addView(kit.text(kit.n("۵۲ ورق بدون جوکر • ${DoloDeck.size(count)} ورق برای هر نفر"),TextStyle.CAPTION,Royal.muted),kit.spaced())
        for(i in 0 until count)addView(kit.horizontal().apply{
            addView(kit.avatar(avatars[i],40).apply{setOnClickListener{avatarPicker(avatars[i]){avatars[i]=it;host.refresh()}.show()}})
            addView(kit.weight(kit.button(names[i],ButtonKind.GHOST){kit.textPrompt("نام بازیکن",names[i]){raw->val s=raw.trim().take(32);if(s.isNotBlank()&&names.take(count).withIndex().none{it.index!=i&&it.value==s}){names[i]=s;host.refresh()}else kit.toast("نام یکتا وارد کنید")}}))
            if(i==0 || !(practice) && !bots[i]) addView(pickSeat(i,count,names,avatars))
            if(i!=0&&!practice)addView(kit.chip(if(bots[i])"ربات" else "انسان",bots[i]){bots[i]=!bots[i];resetSeat(i,bots[i],names,avatars);host.refresh()})
        },kit.spaced(5))
        if(practice||bots.take(count).any{it})addView(skillControl(skill){skill=it},kit.spaced())
        addView(kit.section("حداقل اعلام"))
        addView(kit.stepperRow("۳ تا ۴ نفر",null,rules.minUpTo4,0,13,1){rules=rules.copy(minUpTo4=it);host.refresh()})
        addView(kit.stepperRow("۵ تا ۶ نفر",null,rules.min5to6,0,8,1){rules=rules.copy(min5to6=it);host.refresh()})
        addView(kit.stepperRow("۷ نفر به بالا",null,rules.minFrom7,0,4,1){rules=rules.copy(minFrom7=it);host.refresh()})
        addView(kit.text("حداقل دو نفر نهایی خودکار تعیین نمی‌شود؛ تصمیم صریح داور لازم است.",TextStyle.CAPTION,Royal.muted))
        addView(kit.section("حذف و امتیاز"))
        addView(kit.stepperRow("دست ثابت هر دور (۰ = تعداد بازیکنان)",null,rules.handsPerRound,0,50,1){rules=rules.copy(handsPerRound=it);host.refresh()})
        addView(kit.stepperRow("حذف پس از چند دور",null,rules.eliminateEvery,1,10,1){rules=rules.copy(eliminateEvery=it);host.refresh()})
        addView(kit.stepperRow("تعداد حذف",null,rules.eliminateCount,1,11,1){rules=rules.copy(eliminateCount=it);host.refresh()})
        addView(kit.stepperRow("دست اضافه برای تساوی",null,rules.tieExtraHands,1,50,1){rules=rules.copy(tieExtraHands=it);host.refresh()})
        addView(kit.stepperRow("ضریب موفقیت",null,rules.madeMultiplier,1,10,1){rules=rules.copy(madeMultiplier=it);host.refresh()})
        addView(kit.stepperRow("ضریب ناکامی",null,rules.failMultiplier,1,10,1){rules=rules.copy(failMultiplier=it);host.refresh()})
        addView(kit.switchRow("بازنشانی امتیاز دور پس از حذف",null,rules.resetAfterElimination){rules=rules.copy(resetAfterElimination=it);host.refresh()})
        addView(kit.button("ذخیره قوانین دیجیتال",ButtonKind.SECONDARY,RoyalIcon.SAVE){host.repo.store.write(mapOf("dolo_digital_rules" to GameCodec.encodeDolo(rules).toString()));kit.toast("قوانین ذخیره شد")},kit.spaced())
        addView(kit.button("ثبت امتیاز بازی حضوری",ButtonKind.SECONDARY,RoyalIcon.TROPHY){Gate.open(this@DoloSetup,GameType.DOLO.key){host.push(SetupScreen(host,GameType.DOLO))}},kit.spaced())
        for(id in book.ids()){
            val m=runCatching{book.read(id)}.getOrNull();val result=runCatching{book.result(id)}.getOrNull()
            if(m!=null)addView(doloRow(m),kit.spaced(5))
            else if(result!=null)addView(doloResultRow(result),kit.spaced(5))
        }
    }
}


internal class DoloDigitalScreen(host:MainActivity,private val m:DoloMatch):PlayScreen(host){
    override val adTarget get()="dolo"
    override val fitCourt get() = true
    private val book=DoloBook(host.repo.store);private val r=m.roster;private val look=TableLook(this)
    private val handler=Handler(Looper.getMainLooper());private val bot=BotTurn();private val shared=r.bots.count{!it}>1
    private var viewer=r.bots.indexOf(false);private var revealed=-1;private val orders=mutableMapOf<Int,List<Int>>()
    private var flight:PlayMotion?=null
    private var call:String?=null
    private var pauseUntil=0L
    private fun remaining()=(pauseUntil-android.os.SystemClock.uptimeMillis()).coerceAtLeast(0L)
    private val settle=Runnable { if(host.current===this)host.refresh() }
    private val reply=Runnable{
        if(host.current!==this||!host.adForeground||m.turn<0||m.minimum<0||!m.controllers[m.turn])return@Runnable
        val v=m.view(m.turn)
        when(v.phase){
            DoloPhase.TRUMP->action(v){m.chooseTrump(v.seat,v.rev,DoloBot.trump(v,r.skill))}
            DoloPhase.DECLARE->action(v){m.declare(v.seat,v.rev,DoloBot.bid(v,r.skill))}
            DoloPhase.PLAY->bot.think(v.legal.first(),{ms,stop->DoloBot.play(v,r.skill,ms,stop)}){card->if(host.current===this&&host.adForeground)action(v){m.play(v.seat,v.rev,card)}}
            else->Unit
        }
    }
    private fun schedule(){handler.removeCallbacks(reply);if(host.current===this&&host.adForeground&&m.turn>=0&&m.minimum>=0&&m.controllers[m.turn])handler.postDelayed(reply,maxOf(look.speed.toLong(),remaining()+100L))}
    override fun onShow(){revealed=-1;schedule()}
    override fun onForeground(){revealed=-1;host.refresh();schedule()}
    override fun onHide(){handler.removeCallbacks(reply);handler.removeCallbacks(settle);flight=null;pauseUntil=0;bot.cancel();revealed=-1;kit.dismissDialogs();book.save(m)}
    private fun changed(){revealed=-1;book.save(m);host.refresh();schedule()}
    private fun action(v:DoloView,move:()->Unit) {
        if(host.current!==this || v.rev!=m.rev || remaining()>0L)return
        runCatching(move).onSuccess {
            flight=if(v.phase==DoloPhase.PLAY)PlayMotion(look.duration) else null
            val completed=flight!=null && m.view(-1).trick.isEmpty()
            val after=m.view(-1)
            call=when {
                v.phase==DoloPhase.DECLARE && after.bids[v.turn]>=0 -> r.names[v.turn]+"  •  "+kit.n(after.bids[v.turn])+" دست"
                v.phase==DoloPhase.TRUMP && after.trump>=0 -> r.names[v.turn]+"  •  حکم "+TableDesign.suits[after.trump]
                else -> null
            }
            pauseUntil=android.os.SystemClock.uptimeMillis()+when {
                flight!=null -> look.duration*(if(completed)4L else 1L)
                call!=null -> look.speed.toLong()
                else -> 0L
            }
            handler.removeCallbacks(settle)
            if(remaining()>0L)handler.postDelayed(settle,remaining()+20L)
            changed()
        }.onFailure{kit.toast("حرکت معتبر نیست")}
    }
    private fun report(p:DoloView):View {
        val row=m.rounds.lastOrNull{it.kind==RoundKind.DOLO_HAND}
        return scoreSheet(r.names,r.avatars,p.controllers,listOf("اعلام","گرفته","دور","مجموع")) { i ->
            val bid=p.bids[i]
            listOf(if(bid<0)"—" else kit.n(bid),if(bid<0)"—" else kit.n(p.wins[i]),
                if(bid<0)"—" else kit.signed(row?.score(i)?:0),kit.signed(p.totals[i]))
        }
    }
    override fun build():View {
        val p=m.view(-1)
        if(call!=null && remaining()>0L) return kit.vertical(Gravity.CENTER).apply {
            addView(DoloTableView(host,p,viewer,look))
            addView(kit.text(call.orEmpty(),TextStyle.HEADING,Royal.goldLight,Gravity.CENTER))
        }
        if(p.phase !in listOf(DoloPhase.TRUMP,DoloPhase.DECLARE) || p.needsMinimum ||
            m.controllers[p.turn] || (shared && revealed!=p.turn))return board()
        viewer=p.turn
        val v=m.view(p.turn)
        val saved=orders[v.seat].orEmpty().filter { it in v.hand }
        val ids=saved+(v.hand-saved.toSet()).sorted()
        val fan=CourtFan(host,look,ids,null,null,0L,v.trump,{look.zoom(it)}) { order->
            if(host.current===this && v.rev==m.rev) {orders[v.seat]=order;host.refresh()}
        }
        val choose=v.phase==DoloPhase.TRUMP
        val prompt=if(choose)"دارندهٔ دو لو گشنیز، حکم را انتخاب کن"
            else "حکم: "+TableDesign.suits[v.trump]+" • حداقل "+kit.n(v.minimum)+" • چند دست می‌گیری؟"
        val keys=if(choose)(0..3).map { suit->
            kit.button(TableDesign.suits[suit],ButtonKind.SECONDARY) {action(v){m.chooseTrump(v.seat,v.rev,suit)}}
        } else (v.minimum..v.handSize).map { bid->
            kit.button(kit.n(bid),if(bid==v.minimum)ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                action(v){m.declare(v.seat,v.rev,bid)}
            }
        }
        val change=if(v.bids.all{it<0})minimumButton(p) else null
        val summary=v.bids.indices.filter { v.bids[it]>=0 }.joinToString("  •  "){r.names[it]+" "+kit.n(v.bids[it])}
        return bidFrame(DoloTableView(host,p,viewer,look),"دو لو • نوبت "+r.names[v.seat],prompt,fan,keys,change,summary)
    }
    private fun minimumButton(p:DoloView)=kit.button(kit.n("تغییر حداقل • ${p.minimum}"),ButtonKind.GHOST,height=40) {
        kit.textPrompt("حداقل همین دست",p.minimum.toString()) { raw->
            val value=raw.trim().toIntOrNull()
            if(value==null || value !in 0..p.handSize)kit.toast("عدد معتبر وارد کنید")
            else action(p){m.setMinimum(p.rev,value)}
        }
    }
    private fun board():View=scaffold("دو لو گشنیز",kit.n("دست ${m.handNumber} • "+if(r.mode=="practice")"تمرین" else "بازی محلی")){
        val p=m.view(-1)
        if(p.turn>=0 && !m.controllers[p.turn] && (!shared || revealed==p.turn))viewer=p.turn
        val starter=p.trick.firstOrNull()?.seat ?: p.turn.takeIf{it>=0} ?: p.last?.cards?.firstOrNull()?.seat ?: p.holder
        addView(kit.horizontal().apply {
            val label=when {
                p.turn>=0 -> "نوبت: "+r.names[p.turn]
                p.phase==DoloPhase.COMPLETE -> "برنده: "+r.names[p.winners.single()]
                else -> "پایان دست"
            }
            addView(kit.weight(kit.text(label,TextStyle.HEADING,Royal.turquoiseLight)))
            p.last?.let { last ->
                addView(kit.button("دور قبلی",ButtonKind.SECONDARY,height=38) {
                    trickReview(last.cards,last.winner,r.names,look.art)
                })
            }
        })
        addView(kit.text("پخش: "+r.names[p.dealer]+"  •  حاکم: "+r.names[p.holder]+"  •  آغاز: "+r.names[starter],
            TextStyle.LABEL_BOLD,Royal.goldLight,Gravity.CENTER))
        if(p.turn>=0 || remaining()>0L)addView(DoloTableView(host,p,viewer,look,flight),kit.spaced(3))
        if(remaining()>0L && (p.turn<0 || shared))return@scaffold
        if(p.phase==DoloPhase.COMPLETE){addView(report(p));addView(kit.button("گزارش امتیاز",ButtonKind.SECONDARY,RoyalIcon.HISTORY){host.push(DoloReportScreen(host,DoloResult.from(m)))});addView(kit.button("بازگشت"){host.pop()});return@scaffold}
        if(p.phase==DoloPhase.HAND_END||p.phase==DoloPhase.CUT){
            addView(report(p),kit.spaced())
            if(p.phase==DoloPhase.HAND_END)addView(kit.button("دست بعدی"){action(p){m.next(p.rev)}})
            else {val cut=p.cut!!;if(cut.tied.isNotEmpty()){
                addView(kit.text("تساوی در خط حذف: "+cut.tied.joinToString("، "){r.names[it]}));addView(kit.button("دست اضافه"){action(p){m.extend(p.rev)}})
            }else{addView(kit.text("حذف: "+cut.confirmed.joinToString("، "){r.names[it]}));addView(kit.button("تأیید حذف"){action(p){m.eliminate(p.rev,cut.confirmed)}})}}
            return@scaffold
        }
        if(p.needsMinimum){
            addView(kit.text("حداقل دو نفر نهایی تعیین نشده است. داور باید عدد را انتخاب کند.",TextStyle.BODY_BOLD,Royal.goldLight))
            addView(kit.button("تعیین صریح حداقل"){kit.textPrompt("حداقل دو نفر نهایی",""){raw->val value=raw.trim().toIntOrNull();if(value==null||value !in 0..p.handSize)kit.toast("عدد معتبر وارد کنید")else action(p){m.setMinimum(p.rev,value)}}})
            return@scaffold
        }
        if(p.phase in listOf(DoloPhase.TRUMP,DoloPhase.DECLARE)){
            addView(kit.text(kit.n("حداقل: ${p.minimum}"),TextStyle.LABEL,Royal.muted,Gravity.CENTER))
            if(p.bids.all{it<0})addView(minimumButton(p))
        }
        if(m.controllers[p.turn]){
            addView(kit.text("ربات در حال بازی است",TextStyle.CAPTION,Royal.muted,Gravity.CENTER))
            // Single-human play keeps the owner's hand below the table; never reveal a bot/other human hand.
            if(!shared&&viewer in p.active){val mine=m.view(viewer);val ids=mine.hand.sorted();if(ids.isNotEmpty())addView(CourtFan(host,look,ids,null,emptyList(),0L,mine.trump,{look.zoom(it)},{ }))}
            return@scaffold
        }
        if(shared&&revealed!=p.turn){addView(kit.button("نمایش دست "+r.names[p.turn]){revealed=p.turn;host.refresh()});return@scaffold}
        val v=m.view(p.turn)
        val saved=orders[v.seat].orEmpty().filter{it in v.hand};val ids=saved+(v.hand-saved.toSet()).sorted()
        addView(kit.horizontal().apply{addView(kit.weight(kit.text("دست "+r.names[v.seat],TextStyle.LABEL_BOLD)));addView(kit.button("ظاهر میز",ButtonKind.GHOST,height=40){look.options(ids,v.trump){order->orders[v.seat]=order;host.refresh()}})})
        fun pick(c:Int){if(v.phase==DoloPhase.PLAY){if(c in v.legal)action(v){m.play(v.seat,v.rev,c)}else kit.toast("خال شروع‌شده را رعایت کنید")}else look.zoom(c)}
        if(look.large)addView(kit.grid(5,ids.map{c->CourtCardView(host,c,look.art,legal=c in v.legal,limit=76).apply{setOnClickListener{pick(c)}}}))
        else addView(CourtFan(host,look,ids,null,if(v.phase==DoloPhase.PLAY)v.legal else null,0L,v.trump,{pick(it)},{order->orders[v.seat]=order;host.refresh()}))
    }
}
internal class DoloReportScreen(host:MainActivity,private val result:DoloResult):PlayScreen(host){
    override val adTarget get()="dolo"
    override fun build():View=scaffold("نتیجه دو لو گشنیز","گزارش عمومی امتیاز"){
        addView(kit.text("برنده: "+result.roster.names[result.winners.single()],TextStyle.TITLE,Royal.goldLight))
        addView(scoreSheet(result.roster.names,result.roster.avatars,result.controllers,listOf("مجموع")) { i ->
            listOf(kit.signed(result.totals[i]))
        })
        result.rounds.filter { it.kind==RoundKind.DOLO_HAND }.forEachIndexed { index,row ->
            addView(kit.button("دست "+kit.n(index+1)+" • حکم: "+Suit.title(row.suit),ButtonKind.SECONDARY){
                val sheet=scoreSheet(result.roster.names,result.roster.avatars,result.controllers,listOf("اعلام","دور")) { i ->
                    if(row.numbers[i]<0)listOf("—","—") else listOf(kit.n(row.numbers[i]),kit.signed(row.score(i)))
                }
                kit.dialog("دست "+kit.n(index+1),body=sheet,actions=listOf(DialogAction("بستن"))).show()
            },kit.spaced(4))
        }
    }
}
internal fun Screen.doloRow(m:DoloMatch):View=matchCard("dolo","دو لو گشنیز",DoloBook(host.repo.store).time(m.id),m.complete,
    m.roster.names.indices.map{ParticipantLine(m.roster.names[it],listOf(m.roster.avatars[it]),m.totals[it].toString(),it in m.winners)},
    when(m.roster.mode){"practice"->"تمرین";"network"->if(m.complete)"در انتظار ارسال نتیجه" else "اتاق محلی";else->"بازی"}+(DoloLeagues(host.repo.store).owner(m.id)?.let{" • "+it.title}?:"")){
    if(m.roster.mode=="network"){if(BoardNetwork.available())BoardNetwork.dolo(host,m)else kit.toast("ادامهٔ اتاق فقط روی اندروید میزبان")}
    else host.push(DoloDigitalScreen(host,m))
}
internal fun Screen.doloResultRow(r:DoloResult):View=matchCard("dolo","دو لو گشنیز",DoloBook(host.repo.store).time(r.id),true,
    r.roster.names.indices.map{ParticipantLine(r.roster.names[it],listOf(r.roster.avatars[it]),r.totals[it].toString(),it in r.winners)},
    (if(r.roster.mode=="practice")"تمرین • " else "")+r.rounds.size+" دست"+(DoloLeagues(host.repo.store).owner(r.id)?.let{" • "+it.title}?:"")){
    host.push(DoloReportScreen(host,r))
}
