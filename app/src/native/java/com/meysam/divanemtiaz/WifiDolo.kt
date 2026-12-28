package com.meysam.divanemtiaz

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/** Only one authenticated seat projection travels down each LocalLink. */
internal class WifiDolo(host:MainActivity,private val match:DoloMatch?,private val invite:Invite?):ConnectGameScreen(host){
    private val mine=invite?.topic?.substringAfterLast('.')?.toInt()?:0
    private val book=DoloBook(host.repo.store)
    private val authority=match?.let{DoloRoomHost(it,book)}
    private val look=TableLook(this)
    private val ui=Handler(Looper.getMainLooper())
    private val bot=BotTurn()
    private val links=mutableMapOf<Int,LocalLink>()
    private var ticket:String?=null
    private var tried=false
    private var connected=false
    private var requested=false
    private var admitted=false
    private var guestLive=false
    private var started=match?.rosterLocked?:false
    private var pending=false
    private var offer:DoloOffer?=null
    private var packet:DoloView?=null
    private var receiver:DoloResultWire.Receiver?=null
    private var resultSaved=false
    private var resultConfirmed=false
    private var frames:List<String>?=null
    private val resultAt=mutableMapOf<Int,Int>()
    private var order=emptyList<Int>()
    private var ballot:DoloCoverVote?=null
    private val countdown=Runnable{if(!live&&host.current===this)host.refresh()}
    private var status="دعوت هر صندلی را فقط به همان بازیکن بدهید"
    private val live get()=authority?.live?:guestLive
    override val ongoingRoom get()=started&&!(if(match!=null)match.complete&&authority!!.guests.isEmpty()else resultConfirmed)
    init{require((match==null)!=(invite==null));if(invite!=null)require(invite.topic==doloTopic(mine))}
    override fun onShow(){if(invite!=null&&!tried){tried=true;connect(mine,invite)}else if(live)schedule()}
    override fun onForeground(){if(live)schedule()}
    override fun onHide(){
        ui.removeCallbacksAndMessages(null);bot.cancel();kit.dismissDialogs()
        links.values.forEach{it.close()};links.clear();authority?.close()
        guestLive=false;pending=false;packet=null;offer=null;receiver=null;connected=false;requested=false;admitted=false;ticket=null
        resultAt.clear();ballot=null
    }
    private fun stopRoom(message:String){
        authority?.close();guestLive=false;pending=false;bot.cancel();ui.removeCallbacks(beat)
        links.values.forEach{it.close()};links.clear();ticket=null;resultAt.clear()
        status=message;host.refresh()
    }
    private fun storageFailure()=stopRoom("ثبت ذخیره ممکن نشد؛ برای جلوگیری از از‌دست‌رفتن داده، از آخرین ذخیره وارد شوید.")
    private fun lose(seat:Int){
        links.remove(seat)?.close();ticket=null;pending=false
        if(match!=null){
            val a=authority!!;a.lose(seat)
            if(!a.live){
                ui.removeCallbacks(beat);bot.cancel();resultAt.clear()
                a.approved.forEach{links[it]?.send("state:dolo-pause")}
                status="میز متوقف شد. برای همان صندلی دعوت تازه بسازید."
            }
        }else{
            guestLive=false;connected=false;requested=false;admitted=false;offer=null;packet=null;receiver=null;ballot=null
            status=if(resultConfirmed)"نتیجه با موفقیت ثبت شد."else "ارتباط قطع شد. برای همان صندلی از میزبان دعوت تازه بگیرید."
        }
        if(host.current===this)host.refresh()
    }
    private fun connect(seat:Int,key:Invite?){
        if(host.current!==this||seat in links||live)return
        val a=authority
        if(a!=null){if(a.damaged)return;a.invite(seat)}else require(key!=null&&seat==mine)
        status="در انتظار اتصال محلی…"
        links[seat]=LocalLink(host,doloTopic(seat),key,match?.id,match?.roster?.encode()?.toString()){raw->
            if(host.current===this&&seat in links){
                try{receive(seat,raw)}catch(_:Exception){if(authority?.damaged==true)storageFailure()else lose(seat)}
            }
        }
        links.getValue(seat).start();host.refresh()
    }
    private fun receive(seat:Int,raw:String){
        val a=authority;val m=match
        when{
            raw=="lost"->{lose(seat);return}
            a!=null&&raw.startsWith("qr:")&&a.joining==seat->{
                ticket=raw.drop(3)
                status="فقط "+a.match.roster.names[seat]+" این دعوت را اسکن کند"
                host.refreshScore()
                return
            }
            raw=="ready"->{
                ticket=null
                if(a!=null){a.connected(seat);status="هویت بازیکن را حضوری بررسی کنید"}
                else{connected=true;status="منتظر دریافت نام و قوانین میز"}
            }
            a!=null&&raw.startsWith("move:dolo-ready:")->{a.ready(seat,raw);status="اعلام آمادگی "+a.match.roster.names[seat]}
            a!=null&&raw.startsWith("move:dolo-vote:")&&seat in a.approved->{
                val v=a.vote?:return
                if(raw!=v.reply(true)&&raw!=v.reply(false))return
                showVoteResult(a.voteReply(seat,raw));return
            }
            a!=null&&m!=null&&raw.startsWith("move:dolo-result-ack:")&&seat in a.approved->{
                if(!a.live||!m.complete)return
                val fs=requireNotNull(frames);val index=DoloResultWire.ackIndex(raw);val expected=resultAt[seat]?:return
                if(index<expected)return
                require(index==expected&&index in fs.indices);resultAt[seat]=index+1
                if(index+1<fs.size){links[seat]?.send(fs[index+1]);return}
                a.resultDelivered(seat);links[seat]?.send("state:dolo-delivered")
                if(a.guests.isEmpty())a.resultsDelivered()
            }
            a!=null&&raw.startsWith("move:dolo:")&&seat in a.approved->{if(a.live){a.guestMove(seat,raw);publish()};return}
            a==null&&raw.startsWith("state:dolo-offer:")&&connected&&offer==null->{
                val o=DoloOffer.read(raw,mine);require(links[mine]?.matchesMatch(o.matchId)==true)
                offer=o;receiver=DoloResultWire.Receiver(o);status="نام، صندلی و قوانین را بررسی کنید"
            }
            a==null&&raw=="state:dolo-accepted"&&requested&&!admitted->{admitted=true;status="آماده‌اید؛ منتظر شروع میزبان"}
            a==null&&raw=="state:dolo-pause"&&admitted->{
                guestLive=false;pending=false;ballot=null;receiver=offer?.let{DoloResultWire.Receiver(it)}
                status="میز متوقف شد. منتظر ادامهٔ میزبان بمانید."
            }
            a==null&&raw.startsWith("state:dolo-vote:")&&admitted&&!guestLive->{
                ballot=DoloCoverVote.read(raw,mine,requireNotNull(offer).roster.names.size)
                status="رأی شما برای ادامه لازم است"
            }
            a==null&&raw in listOf("state:dolo-vote-covered","state:dolo-vote-declined")&&admitted&&!guestLive->{
                ballot=null;status=if(raw.endsWith("covered"))"ربات جایگزین شد؛ منتظر شروع میزبان"else "جایگزینی لغو شد"
            }
            a==null&&raw.startsWith("state:dolo:")&&admitted->{
                val o=requireNotNull(offer);packet=DoloPacket.read(raw,o.matchId,o.roster,mine,packet)
                pending=false;guestLive=true;started=true;ballot=null
            }
            a==null&&raw.startsWith("state:dolo-result:")&&admitted&&guestLive->{
                val (index,result)=requireNotNull(receiver).accept(raw,requireNotNull(packet))
                if(result!=null){
                    host.repo.store.write(book.merge(JSONArray().put(JSONObject().put("at",System.currentTimeMillis()).put("result",result.encode()))))
                    require(book.result(result.id)==result);resultSaved=true
                }
                links[mine]?.send(DoloResultWire.ack(index));if(result==null)return
            }
            a==null&&raw=="state:dolo-delivered"&&resultSaved->{resultConfirmed=true}
            else->error("unexpected Dolo room message")
        }
        if(host.current===this)host.refresh()
    }
    private fun showVoteResult(result:DoloRoomHost.VoteResult){
        val a=authority?:return
        when(result){
            DoloRoomHost.VoteResult.PENDING->status="در انتظار رأی همهٔ بازیکنان حاضر"
            DoloRoomHost.VoteResult.COVERED->{status="ربات جایگزین شد؛ اتاق را دوباره آغاز کنید";a.approved.forEach{links[it]?.send("state:dolo-vote-covered")}}
            DoloRoomHost.VoteResult.DECLINED->{status="جایگزینی لغو شد";a.approved.forEach{links[it]?.send("state:dolo-vote-declined")}}
        }
        host.refresh()
    }
    private fun proposeCover(seat:Int){
        val a=authority?:return
        try{
            val v=a.proposeCover(seat);a.approved.forEach{links[it]?.send(v.query())}
            showVoteResult(a.resolveVote())
        }catch(_:Exception){if(a.damaged)storageFailure()else kit.toast("هنوز امکان جایگزینی نیست")}
    }
    private fun begin(){
        val a=authority?:return
        if(!a.canStart||host.current!==this)return
        try{a.start{seat->requireNotNull(links[seat]).approve()};started=true;resultAt.clear();publish()}
        catch(_:Exception){started=a.match.rosterLocked;if(a.damaged)storageFailure()else stopRoom("قفل هویت کامل نشد. برای همان مسابقه دعوت تازه بسازید.")}
    }
    private fun publish(){
        val a=authority?:return
        if(!a.live||a.damaged||host.current!==this)return
        try{
            for(seat in a.guests){
                links.getValue(seat).send(a.state(seat))
                if(a.match.complete&&seat !in resultAt){
                    val fs=frames?:DoloResultWire.frames(a.match).also{frames=it}
                    resultAt[seat]=0;links.getValue(seat).send(fs.first())
                }
            }
            if(a.match.complete&&a.guests.isEmpty())a.resultsDelivered()
        }catch(_:Exception){
            if(a.damaged)storageFailure()else stopRoom("ارسال وضعیت ممکن نشد؛ مسابقه در آخرین ذخیره محفوظ است.")
            return
        }
        host.refresh();schedule()
    }
    private fun local(v:DoloView,move:()->Unit){
        val a=authority?:return
        if(host.current!==this)return
        try{if(a.localMove(v.rev,move))publish()}catch(_:Exception){if(a.damaged)storageFailure()else kit.toast("حرکت معتبر نیست")}
    }
    private fun send(v:DoloView,kind:String,value:Int){
        if(!live||pending||host.current!==this)return
        if(match!=null){
            if(v.seat!=0||match.rev!=v.rev)return
            local(v){when(kind){"trump"->match.chooseTrump(0,v.rev,value);"declare"->match.declare(0,v.rev,value);"play"->match.play(0,v.rev,value);else->error("move")}}
        }else{
            if(packet!=v)return
            val cmd=runCatching{DoloPacket.command(v,requireNotNull(offer).matchId,kind,value)}.getOrNull()?:return
            pending=true;links[mine]?.send(cmd);host.refresh()
        }
    }
    private val beat=Runnable{
        val m=match?:return@Runnable
        if(!live||host.current!==this||!host.adForeground||m.turn<0||m.minimum<0||!m.controllers[m.turn])return@Runnable
        val v=m.view(m.turn)
        when(v.phase){
            DoloPhase.TRUMP->local(v){m.chooseTrump(v.seat,v.rev,DoloBot.trump(v,m.roster.skill))}
            DoloPhase.DECLARE->local(v){m.declare(v.seat,v.rev,DoloBot.bid(v,m.roster.skill))}
            DoloPhase.PLAY->bot.think(v.legal.first(),{ms,stop->DoloBot.play(v,m.roster.skill,ms,stop)}){card->
                if(live&&host.current===this&&host.adForeground&&m.rev==v.rev)local(v){m.play(v.seat,v.rev,card)}
            }
            else->Unit
        }
    }
    private fun schedule(){
        ui.removeCallbacks(beat);val m=match?:return
        if(live&&host.adForeground&&m.turn>=0&&m.minimum>=0&&m.controllers[m.turn])ui.postDelayed(beat,maxOf(250L,look.speed.toLong()))
    }
    private fun LinearLayout.ruleSummary(r:DoloRoster){
        addView(kit.text(kit.n("حداقل‌ها: ۳–۴ نفر "+r.rules.minUpTo4+" • ۵–۶ نفر "+r.rules.min5to6+" • ۷+ نفر "+r.rules.minFrom7)))
        addView(kit.text("دوی گشنیز حکم را تعیین می‌کند؛ رعایت خال و گردش به راست. حداقل دو نفر نهایی باید صریح تعیین شود."))
        addView(kit.text("سطح ربات: "+r.skill.title))
    }
    private fun LinearLayout.lobby(){
        ui.removeCallbacks(countdown)
        addView(kit.text(status,TextStyle.BODY_BOLD,Royal.goldLight,Gravity.CENTER),kit.spaced())
        ticket?.let { qr ->
            addView(RoomQr.image(host,qr,"کد دعوت صندلی"))
            addView(connectCode(qr))
        }
        if(ConnectHotspot.running) addView(ConnectHotspot.panel(this@WifiDolo),kit.spaced(4))
        val a=authority
        if(a==null){
            offer?.let{o->
                ruleSummary(o.roster)
                for(i in o.roster.names.indices){
                    val role=when{i==mine->"شما";i==0->"میزبان";o.roster.bots[i]->"ربات";else->"بازیکن"}
                    addView(kit.listRow(kit.avatar(o.roster.avatars[i],38),o.roster.names[i],kit.n("صندلی "+(i+1)+" • "+role)))
                }
                if(connected&&!requested)addView(kit.button("صندلی درست است، آماده‌ام"){
                    if(connected&&!requested){requested=true;links[mine]?.send(o.ready());status="منتظر پذیرش میزبان";host.refresh()}
                })
            }
            ballot?.let{v->
                val names=requireNotNull(offer).roster.names
                addView(kit.text("آیا ربات تا پایان جای "+names[v.missing]+" بازی کند؟",TextStyle.LABEL_BOLD))
                fun answer(yes:Boolean){if(ballot===v){ballot=null;links[mine]?.send(v.reply(yes));status="رأی ارسال شد";host.refresh()}}
                addView(kit.grid(2,listOf(kit.button("موافقم"){answer(true)},kit.button("مخالفم",ButtonKind.SECONDARY){answer(false)})))
            }
            if(connected)addView(kit.text("زمان رفت‌وبرگشت • "+links[mine]?.quality().orEmpty()))
            if(resultConfirmed)addView(kit.button("پایان"){host.pop()})
            else if(links.isEmpty()&&resultSaved)addView(kit.button("نتیجه ذخیره شد؛ بازگشت",ButtonKind.SECONDARY){host.pop()})
            else if(links.isEmpty())addView(kit.button("اتصال دوباره به همین صندلی"){BoardNetwork.joinRoom(host,"دو لو گشنیز",listOf(doloTopic(mine))){WifiDolo(host,null,it)}})
            return
        }
        val m=a.match
        if(a.damaged){addView(kit.button("بازگشت"){host.pop()});return}
        if(a.joining<0 && a.vote==null)for(i in a.guests) if(a.status(i)==null)
            addView(kit.button("دعوت "+m.roster.names[i]+" با QR",ButtonKind.PRIMARY){connect(i,null)},kit.spaced(5))
        ruleSummary(m.roster)
        addView(kit.text(if(m.complete)"نتیجه در تاریخچهٔ میزبان محفوظ است؛ دعوت دریافت‌کنندگان باقی‌مانده را انجام دهید."else "با قطع بازیکن، میز متوقف می‌شود. پس از ۳۰ ثانیه فقط با رضایت همهٔ حاضران ربات جایگزین می‌شود."))
        for(i in m.roster.names.indices){
            val st=a.status(i)
            val label=when{
                i==0->"میزبان";m.controllers[i]->if(m.roster.bots[i])"ربات"else "ربات جایگزین"
                m.complete&&i !in a.guests->"نتیجه دریافت شد"
                st==DoloRoomHost.SeatStatus.APPROVED->"آماده • "+links[i]?.quality().orEmpty()
                st==DoloRoomHost.SeatStatus.READY->"منتظر پذیرش"
                st==DoloRoomHost.SeatStatus.OFFERED->"منتظر آمادگی"
                st==DoloRoomHost.SeatStatus.CONNECTED->"متصل"
                else->"منتظر"
            }
            addView(kit.listRow(kit.avatar(m.roster.avatars[i],38),m.roster.names[i],kit.n("صندلی "+(i+1)+" • "+label)))
            if(a.mayCover(i)){
                val seconds=a.seconds(i)
                if(seconds>0){addView(kit.text(kit.n(seconds.toString()+" ثانیه تا رأی‌گیری")));ui.removeCallbacks(countdown);ui.postDelayed(countdown,1000L)}
                else addView(kit.button("پیشنهاد جایگزینی با ربات",ButtonKind.SECONDARY){
                    kit.confirm("جایگزینی تا پایان","در صورت موافقت همه، "+m.roster.names[i]+" دیگر به این مسابقه برنمی‌گردد."){proposeCover(i)}
                })
            }
            if(st==DoloRoomHost.SeatStatus.CONNECTED)addView(kit.button("تأیید هویت و ارسال قوانین"){
                if(a.status(i)==DoloRoomHost.SeatStatus.CONNECTED){links[i]?.send(a.offer(i).message());status="منتظر اعلام آمادگی "+m.roster.names[i];host.refresh()}
            })
            if(st==DoloRoomHost.SeatStatus.READY)addView(kit.button("پذیرش "+m.roster.names[i]){
                if(a.status(i)==DoloRoomHost.SeatStatus.READY){a.approve(i);links[i]?.send("state:dolo-accepted");status="صندلی تأیید شد";host.refresh()}
            })
            if(st==DoloRoomHost.SeatStatus.APPROVED&&!m.rosterLocked&&a.joining<0)addView(kit.button("لغو پذیرش",ButtonKind.GHOST){lose(i)})
        }

        if(a.joining>=0)addView(kit.button("لغو دعوت",ButtonKind.GHOST){lose(a.joining)})
        if(a.vote!=null)addView(kit.button("لغو رأی‌گیری",ButtonKind.GHOST){showVoteResult(a.resolveVote(true))})
        if(a.canStart)addView(kit.button(if(started)"قفل اتاق و ادامهٔ میز"else "قفل اتاق و شروع بازی"){begin()})
    }
    private fun LinearLayout.table(v:DoloView){
        val r=v.roster
        val public=v.copy(seat=-1,hand=emptyList(),legal=emptyList())
        val turn=if(v.turn>=0)"نوبت: "+r.names[v.turn] else if(v.phase==DoloPhase.COMPLETE)"برنده: "+r.names[v.winners.single()] else "پایان دست"
        addView(kit.horizontal().apply{
            addView(kit.weight(kit.text(turn,TextStyle.HEADING,Royal.goldLight)))
            addView(kit.text(if(v.trump>=0)"حکم: "+Suit.title(v.trump+1)else "حکم انتخاب نشده",TextStyle.LABEL_BOLD))
        })
        addView(DoloTableView(host,public,mine,look),kit.spaced(3))
        if(pending)addView(kit.text("در انتظار تأیید حرکت میزبان",TextStyle.LABEL_BOLD))
        if(v.phase in listOf(DoloPhase.HAND_END,DoloPhase.CUT,DoloPhase.COMPLETE)){
            for(i in r.names.indices)addView(kit.text(kit.n(r.names[i]+": "+v.totals[i]+" امتیاز • "+v.wins[i]+" دست")))
            if(v.phase==DoloPhase.COMPLETE){
                val done=if(match!=null)authority!!.guests.isEmpty()else resultConfirmed
                if(done)addView(kit.button("پایان"){host.pop()})
                else addView(kit.text(if(match==null)"در حال ثبت و تأیید نتیجه…"else "در انتظار دریافت نتیجه توسط مهمانان",TextStyle.LABEL_BOLD))
            }else if(match!=null){
                if(v.phase==DoloPhase.HAND_END)addView(kit.button("دست بعدی"){local(v){match.next(v.rev)}})
                else {
                    val cut=v.cut!!
                    if(cut.tied.isNotEmpty()){
                        addView(kit.text("تساوی در خط حذف: "+cut.tied.joinToString("، "){r.names[it]}))
                        addView(kit.button("دست اضافه"){local(v){match.extend(v.rev)}})
                    }else{
                        addView(kit.text("حذف: "+cut.confirmed.joinToString("، "){r.names[it]}))
                        addView(kit.button("تأیید حذف"){local(v){match.eliminate(v.rev,cut.confirmed)}})
                    }
                }
            }else addView(kit.text("منتظر تصمیم میزبان"))
            return
        }
        if(v.needsMinimum)addView(kit.text("حداقل دو نفر نهایی هنوز تعیین نشده؛ منتظر تصمیم صریح داور.",TextStyle.BODY_BOLD,Royal.goldLight))
        else if(v.phase in listOf(DoloPhase.TRUMP,DoloPhase.DECLARE))addView(kit.text(kit.n("حداقل: "+v.minimum),TextStyle.LABEL))
        if(match!=null&&(v.phase==DoloPhase.TRUMP||v.phase==DoloPhase.DECLARE&&v.bids.all{it<0})){
            addView(kit.button(if(v.needsMinimum)"تعیین صریح حداقل"else "تغییر حداقل",ButtonKind.GHOST){
                kit.textPrompt("حداقل همین دست",if(v.needsMinimum)""else v.minimum.toString()){raw->
                    val n=raw.trim().toIntOrNull();if(n==null||n !in 0..v.handSize)kit.toast("عدد معتبر وارد کنید")else local(v){match.setMinimum(v.rev,n)}
                }
            })
        }
        if(!pending&&!v.needsMinimum&&mine in v.active){
            if(v.phase==DoloPhase.TRUMP&&v.holder==mine)addView(kit.grid(4,(0..3).map{s->kit.button(Suit.title(s+1)){send(v,"trump",s)}}),kit.spaced())
            if(v.mayDeclare){
                addView(kit.text("کی می‌خواهد بیشتر از حداقل بخواند؟",TextStyle.LABEL_BOLD))
                addView(kit.button(kit.n("همان حداقل ("+v.minimum+")")){send(v,"declare",v.minimum)})
                val higher=(v.minimum+1..v.handSize).toList()
                if(higher.isNotEmpty())addView(kit.grid(minOf(5,higher.size),higher.map{n->kit.button(kit.n(n),ButtonKind.SECONDARY){send(v,"declare",n)}}))
            }
        }
        if(v.hand.isEmpty())return
        val kept=order.filter{it in v.hand};val ids=kept+(v.hand-kept.toSet()).sorted()
        addView(kit.horizontal().apply{
            addView(kit.weight(kit.text("دست شما",TextStyle.LABEL_BOLD)))
            addView(kit.button("ظاهر میز",ButtonKind.GHOST,height=40){look.options(ids,v.trump){order=it;host.refresh()}})
        })
        val playable=!pending&&v.phase==DoloPhase.PLAY&&v.turn==mine
        fun pick(c:Int){if(playable&&c in v.legal)send(v,"play",c)else if(playable)kit.toast("خال شروع‌شده را رعایت کنید")else look.zoom(c)}
        if(look.large)addView(kit.grid(5,ids.map{c->CourtCardView(host,c,look.art,legal=!playable||c in v.legal,limit=76).apply{setOnClickListener{pick(c)}}}))
        else addView(CourtFan(host,look,ids,null,if(playable)v.legal else null,0L,v.trump,{pick(it)},{order=it;host.refresh()}))
    }
    override fun build():View=scaffold("دو لو گشنیز",kit.n("دیوان کانکت • صندلی "+(mine+1))){
        val v=if(live)match?.view(0)?:packet else null
        if(v==null)lobby()else table(v)
    }
}
