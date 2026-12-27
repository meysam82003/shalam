package com.meysam.divanemtiaz
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.LinearLayout
internal class HezarSetup(host:MainActivity):PlayScreen(host){
    override val adTarget get()="hezartaii"
    private val book=HezarBook(host.repo.store)
    private var count=4
    private var names=MutableList(12){"بازیکن "+kit.n(it+1)}
    private var avatars=MutableList(12){10001+it}
    private var bots=MutableList(12){it!=0}
    private var rules=host.repo.store.get("hezar_digital_rules")?.let{runCatching{HezarLocalRules.decode(org.json.JSONObject(it))}.getOrNull()}?:HezarLocalRules()
    private var dealer=0
    private var mode="local"
    private val practice get()=mode=="practice"
    private var skill=Skill.NORMAL
    private fun start() {
        val r=runCatching{HezarRoster(names.take(count),avatars.take(count),
            if(practice)List(count){it!=0}else bots.take(count),rules,mode,skill,dealer)
        }.getOrNull()
        if(r==null){kit.toast("تعداد ورق، نام‌ها یا ترکیب تیم را بررسی کنید؛ برای هر بازیکن ۶ برگ و یک برگ وسط لازم است.");return}
        Gate.open(this,"play.hezar"){
            fun begin(){val m=HezarMatch(r);book.save(m);if(mode=="network")BoardNetwork.hezar(host,m)else host.push(HezarScreen(host,m))}
            if(r.bots.any{it})Gate.open(this,skill.key){begin()}else begin()
        }
    }
    override fun build():View=scaffold("هزارتایی","بازی واقعی • قواعد اختصاصی مالک",bottom=kit.button(if(mode=="network")"ساخت اتاق" else "شروع بازی",icon=RoyalIcon.PLAY){start()}){
        addView(kit.grid(2,listOf(
            kit.chip("نوبتی / با ربات",mode=="local"){mode="local";host.refresh()},
            kit.chip("تمرین با ربات",practice){mode="practice";host.refresh()}
        )+if(BoardNetwork.available())listOf(kit.chip("چند گوشی",mode=="network"){
            mode="network";if(bots.take(count).count{!it}<2)bots[1]=false;host.refresh()
        })else emptyList()),kit.spaced())
        if(BoardNetwork.available())addView(BoardNetwork.panel(this@HezarSetup,{
            mode="network";bots[0]=false
            if(bots.take(count).count{!it}<2)bots[1]=false
            start()
        },{
            if(ProState.access("play.hezar").mode=="disabled")kit.toast("این بازی غیرفعال است")else BoardNetwork.hezar(host,null)
        }),kit.spaced())else addView(browserConnectNotice(),kit.spaced())
        addView(kit.stepperRow("بازیکنان",null,count,2,12,1){count=it;dealer=dealer.coerceAtMost(count-1);if(mode=="network"&&bots.take(count).count{!it}<2)bots[1]=false;host.refresh()})
        addView(kit.stepperRow("تعداد دسته",null,rules.decks,1,4,1){rules=rules.copy(decks=it);host.refresh()})
        addView(kit.stepperRow("جوکر",null,rules.jokers,0,24,1){rules=rules.copy(jokers=it);host.refresh()})
        addView(kit.choiceRow("پخش بعد از دست اول",null,listOf(2 to "۲",4 to "۴",6 to "۶"),rules.packet){rules=rules.copy(packet=it);host.refresh()})
        addView(kit.switchRow("خانوادگی / تیمی","تعداد زوج؛ نفرات یک‌درمیان یار هستند.",rules.team){rules=rules.copy(team=it);host.refresh()})
        addView(kit.choiceRow("پایان",null,listOf(0 to "تا امتیاز هدف",1 to "تعداد دور"),if(rules.roundLimit>0)1 else 0){
            rules=if(it==1)rules.copy(target=0,roundLimit=3)else rules.copy(target=1000,roundLimit=0);host.refresh()
        })
        if(rules.roundLimit>0)addView(kit.stepperRow("دور",null,rules.roundLimit,1,30,1){rules=rules.copy(roundLimit=it);host.refresh()})
        else addView(kit.stepperRow("امتیاز هدف",null,rules.target,100,10000,100){rules=rules.copy(target=it);host.refresh()})
        addView(kit.section("بازیکنان و دست‌دهنده"))
        for(i in 0 until count)addView(kit.horizontal().apply{
            addView(kit.avatar(avatars[i],40).apply{setOnClickListener{avatarPicker(avatars[i]){avatars[i]=it;host.refresh()}.show()}})
            addView(kit.weight(kit.button(names[i]+if(i==dealer)" • پخش" else "",ButtonKind.GHOST){
                kit.textPrompt("نام بازیکن",names[i]){raw->
                    val s=raw.trim().take(32)
                    if(s.isBlank()||names.take(count).withIndex().any{it.index!=i&&it.value==s})kit.toast("نام یکتا وارد کنید")
                    else{names[i]=s;host.refresh()}
                }
            }))
            addView(kit.chip("پخش",i==dealer){dealer=i;host.refresh()})
            if(i==0 || !(practice) && !bots[i]) addView(pickSeat(i,count,names,avatars))
            if(i!=0 && !practice)addView(kit.chip(if(bots[i])"ربات" else "انسان",bots[i]){if(mode=="network"&&!bots[i]&&bots.take(count).count{!it}<=2)kit.toast("حداقل دو انسان لازم است")else{bots[i]=!bots[i];resetSeat(i,bots[i],names,avatars);host.refresh()}})
        },kit.spaced(5))
        if(practice||bots.take(count).any{it})addView(skillControl(skill){skill=it},kit.spaced())
        addView(kit.button("ذخیرهٔ قوانین",ButtonKind.SECONDARY,RoyalIcon.SAVE){
            host.repo.store.write(mapOf("hezar_digital_rules" to rules.encode().toString()));kit.toast("قوانین ذخیره شد")
        },kit.spaced())
        addView(kit.button("راهنما",ButtonKind.GHOST,RoyalIcon.RULES){
            kit.dialog("قواعد هزارتایی",hezarGuide,actions=listOf(DialogAction("بستن"))).show()
        })
        addView(kit.button("ثبت امتیاز بازی حضوری",ButtonKind.SECONDARY,RoyalIcon.TROPHY){
            Gate.open(this@HezarSetup,GameType.HEZARTAII.key){host.push(SetupScreen(host,GameType.HEZARTAII))}
        },kit.spaced())
        if(book.ids().isNotEmpty()){
            addView(kit.section("ادامه و تاریخچه",RoyalIcon.HISTORY))
            book.ids().forEach{id->
                val m=runCatching{book.read(id)}.getOrNull()
                val result=runCatching{book.result(id)}.getOrNull()
                if(m!=null)addView(hezarRow(m),kit.spaced(5))
                else if(result!=null)addView(hezarResultRow(result),kit.spaced(5))
            }
        }
    }
}
private const val hezarGuide="ابتدا شش برگ به هر نفر و یک برگ وسط. دست‌دهنده ثابت است و آغازکننده در دور بعد به نفر سمت راست می‌رسد. یک برگ را وسط بیندازید یا با همان رتبه همهٔ سری‌های روباز هم‌رتبه و برگ‌های هم‌رتبهٔ متوالی وسط را بگیرید؛ سری پوشیده قابل برداشت نیست. جوکر فقط جوکر. انداختن به وسط قطعی است. هر برگ ۲ تا ۹ پنج، ۱۰ تا شاه ده، آس بیست و جوکر چهل امتیاز دارد. اگر هیچ سری نماند ۵۰−؛ وسط بدون امتیاز. کمبود سهم کامل در پخش نیاز به داوری دارد."
internal fun HezarRoster.face(id:Int)=if(id>=rules.decks*52)52+(id-rules.decks*52)%2 else id%52
internal class HezarScreen(host:MainActivity,private val m:HezarMatch):PlayScreen(host){
    override val adTarget get()="hezartaii"
    override val fitCourt get() = true
    private val book=HezarBook(host.repo.store)
    private val r=m.roster
    private val look=TableLook(this)
    private val handler=Handler(Looper.getMainLooper())
    private val bot=BotTurn()
    private val shared=r.bots.count{!it}>1
    private var revealed=-1
    private var hint:HezarMove?=null
    private var selected:Int?=null
    private var clearDrag:(()->Unit)?=null
    private var viewer=r.bots.indexOf(false).coerceAtLeast(0)
    private var flight:CaptureFlight?=null
    private val settle=Runnable {if(host.current===this)host.refresh()}
    private val reply=Runnable {
        if(host.current!==this || !host.adForeground || m.ended || m.shortage!=null || !m.controllers[m.turn])return@Runnable
        val v=m.view(m.turn);if(v.legal.isEmpty())return@Runnable
        bot.think(0,{ms,stop->v.legal.indexOf(HezarBot.choose(v,r.skill,budgetMs=ms,stop=stop)).coerceAtLeast(0)}){i->
            if(host.current===this && host.adForeground)play(v,v.legal[i])
        }
    }
    private fun schedule(){handler.removeCallbacks(reply);if(!m.ended && m.shortage==null && m.controllers[m.turn] && host.adForeground)handler.postDelayed(reply,maxOf(look.speed.toLong(),if(flight?.clock?.running==true)look.duration*4L+200 else 0L))}
    override fun onShow(){revealed=-1;selected=null;schedule()}
    override fun onForeground(){if(shared){revealed=-1;selected=null;host.refresh()};schedule()}
    override fun onHide(){clearDrag?.invoke();handler.removeCallbacks(settle);flight=null;handler.removeCallbacks(reply);bot.cancel();revealed=-1;selected=null;kit.dismissDialogs();book.save(m)}
    private fun changed(){selected=null;hint=null;book.save(m);host.refresh();schedule()}
    private fun play(v:HezarView,move:HezarMove,released:Boolean=false) {
        if(host.current!==this||v.rev!=m.rev||v.seat!=m.turn||move !in v.legal||m.ended||m.shortage!=null)return
        if(shared&&!m.controllers[m.turn]&&revealed!=m.turn)return
        if(flight?.clock?.running==true)return
        val before=m.view(-1)
        m.move(v.seat,v.rev,move)
        val time=look.duration*(if(move.action==HezarAction.DROP)2 else 4)
        flight=CaptureFlight(before,move,PlayMotion(time),released)
        handler.removeCallbacks(settle)
        if(time>0)handler.postDelayed(settle,time+30L)
        if(look.sound)host.gameAudio.play("court","tick")
        revealed=-1;changed()
    }
    private fun enableDrag(cardView:View,v:HezarView,id:Int,court:HezarCourt) {
        val choices=v.legal.filter { it.card==id }
        val root=host.window.decorView as android.view.ViewGroup
        val origin=IntArray(2)
        val slop=android.view.ViewConfiguration.get(host).scaledTouchSlop
        var x0=0f
        var y0=0f
        var ghost:View?=null
        fun clear() {
            ghost?.let { root.overlay.remove(it) }
            ghost=null
            cardView.alpha=1f
            cardView.parent?.requestDisallowInterceptTouchEvent(false)
            court.showTargets(v.legal.filter { it.card==selected })
            clearDrag=null
        }
        cardView.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view:View) {}
            override fun onViewDetachedFromWindow(view:View) { if(ghost!=null)clear() }
        })
        cardView.setOnTouchListener { view,event ->
            val x=event.rawX
            val y=event.rawY
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    clearDrag?.invoke()
                    x0=x; y0=y
                    view.parent?.requestDisallowInterceptTouchEvent(true)
                    root.getLocationOnScreen(origin)
                    clearDrag=::clear
                }
                MotionEvent.ACTION_MOVE -> {
                    if(ghost==null && kotlin.math.abs(x-x0)+kotlin.math.abs(y-y0)>slop) {
                        val w=kit.dp(56)
                        val h=kit.dp(88)
                        ghost=CourtCardView(host,r.face(id),look.art,legal=true).apply {
                            layout(0,0,w,h)
                            root.overlay.add(this)
                        }
                        view.alpha=.22f
                    }
                    ghost?.let {
                        val target=court.target(x,y,choices)
                        val scale=court.cardWidthOnScreen()/minOf(it.width*.94f,it.height*.62f)
                        it.scaleX=scale
                        it.scaleY=scale
                        it.x=x-origin[0]-it.width/2f
                        it.y=y-origin[1]-it.height*(.5f+.01f*scale)
                        court.showTargets(choices,target)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val dragged=ghost!=null
                    clear()
                    if(dragged) {
                        val move=court.target(x,y,choices)
                        if(move!=null) {
                            if(look.vibration)view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            play(v,move,released=true)
                        } else kit.toast("ورق را روی محدودهٔ روشن رها کن")
                    } else if(event.eventTime-event.downTime>=450)look.zoom(r.face(id))
                    else view.performClick()
                }
                MotionEvent.ACTION_CANCEL -> clear()
            }
            true
        }
    }
    private fun label(move:HezarMove)=when(move.action){
        HezarAction.DROP->"انداختن وسط"
        HezarAction.MIDDLE->"گرفتن"
        HezarAction.RAID->"غارت"
    }
    private var scoreIndex:Int?=null
    private fun showScore():View=kit.panel(PanelStyle.RAISED).apply{
        val index=scoreIndex?.coerceIn(0,m.ledger.lastIndex.coerceAtLeast(0)) ?: m.ledger.lastIndex
        val row=m.ledger.getOrNull(index)
        if(m.ledger.size>1) addView(kit.grid(3,listOf(
            kit.button("قبلی",ButtonKind.GHOST,height=40) {scoreIndex=index-1;host.refresh()}.apply {isEnabled=index>0},
            kit.text(kit.n("دور ${index+1}"),TextStyle.LABEL_BOLD,Royal.goldLight,Gravity.CENTER),
            kit.button("بعدی",ButtonKind.GHOST,height=40) {scoreIndex=index+1;host.refresh()}.apply {isEnabled=index<m.ledger.lastIndex}
        )))
        val groups=if(r.rules.team) listOf(0,1).map { team -> r.names.indices.filter { r.teams[it]==team } }
            else r.names.indices.map { listOf(it) }
        addView(scoreSheet(groups.map { group -> group.joinToString(" و ") { r.names[it] } },
            groups.map { r.avatars[it.first()] },groups.map { !r.rules.team && m.controllers[it.first()] },
            listOf("دور","مجموع"),if(r.rules.team)"تیم" else "بازیکن") { i ->
            listOf(kit.n(groups[i].sumOf { row?.get(it) ?: 0 }),kit.n(m.ledger.take(index+1).sumOf { scores -> groups[i].sumOf { scores[it] } }))
        })
        if(m.complete)addView(kit.text("برنده: "+m.winners.joinToString("، "){if(r.rules.team)"تیم "+kit.n(it+1)else r.names[it]},TextStyle.TITLE,Royal.goldLight,Gravity.CENTER))
    }
    override fun build():View=scaffold("هزارتایی",kit.n("دور ${m.round} • "+if(r.mode=="practice")"تمرین" else "بازی آفلاین")){
        val moving=flight?.clock?.running==true
        if(m.ended && !moving) {
            addView(showScore(),kit.spaced())
            if(m.needsTieRuling) {
                addView(kit.text("امتیاز برابر است؛ منتظر تصمیم داور.",TextStyle.HEADING,Royal.goldLight))
                addView(kit.button("دست اضافه"){val seq=m.rev;kit.confirm("تصمیم داور","یک دست اضافه بازی شود؟"){if(seq==m.rev){m.resolveTie(seq,true);m.next(m.rev);changed()}}})
                addView(kit.button("برندگان مشترک",ButtonKind.SECONDARY){val seq=m.rev;kit.confirm("تصمیم داور","نتیجه با برندهٔ مشترک ثبت شود؟"){if(seq==m.rev){m.resolveTie(seq,false);changed()}}})
            }else addView(kit.button(if(m.complete)"بازگشت" else "دور بعد"){if(m.complete)host.pop()else{m.next(m.rev);changed()}})
            addView(kit.button("مرور حرکت‌ها",ButtonKind.SECONDARY,RoyalIcon.HISTORY){host.push(HezarReviewScreen(host,m))})
            return@scaffold
        }
        scoreIndex=null
        clearDrag?.invoke()
        val playingBot=m.controllers[m.turn]
        val observer=if(playingBot&&!shared)r.bots.indexOf(false) else m.turn
        val showHand=!shared&&!playingBot || shared&&!playingBot&&revealed==m.turn || !shared&&playingBot
        val v=m.view(if(showHand)observer else -1)
        val enabled=!moving&&showHand&&!playingBot&&v.seat==m.turn&&m.shortage==null
        if(!playingBot && !moving && showHand)viewer=m.turn
        val public=m.view(-1)
        addView(kit.text("نوبت "+r.names[m.turn]+" • پخش "+r.names[r.dealer]+" • آغاز "+r.names[v.starter],TextStyle.LABEL_BOLD,Royal.goldLight,Gravity.CENTER))
        val court=HezarCourt(host,public,viewer,look,flight)
        if(enabled && selected!=null) {
            val choices=v.legal.filter{it.card==selected}
            court.showTargets(choices)
            court.setOnTouchListener { _,e ->
                if(e.actionMasked==MotionEvent.ACTION_UP) {
                    court.target(e.rawX,e.rawY,choices)?.let { play(v,it,released=true) }
                }
                true
            }
        } else v.middleTop?.let { id->court.setOnClickListener { look.zoom(r.face(id)) } }
        addView(court,kit.spaced(2))
        val f=flight?.takeIf{it.before.round==v.round}
        val status=if(f!=null) {
            val sources=f.sources(public).filter{it!=f.before.turn}
            val action=if(sources.isEmpty())label(f.move) else "غارت از "+sources.joinToString(" و "){r.names[it]}
            r.names[f.before.turn]+" • "+TableDesign.spoken(r.face(f.move.card))+" • "+action
        } else ""
        addView(kit.text(if(status.isEmpty())"دسته • "+kit.n(v.stockCount) else status,
            TextStyle.LABEL_BOLD,Royal.turquoiseLight,Gravity.CENTER,1))
            if(v.shortage!=null){
                addView(kit.text("پخش متوقف شد: "+if(v.shortage==HezarShortage.PARTIAL_STOCK)"دسته سهم کامل نمی‌دهد." else "وسط سهم کامل نمی‌دهد.",TextStyle.HEADING,Royal.goldLight))
                addView(kit.text("سهم "+r.names[v.shortageSeat]+" نیاز به تصمیم داور دارد. منابع ترکیب نمی‌شوند."))
                addView(kit.grid(3,listOf(2,4,6).map{p->kit.button(kit.n("$p برگ"),ButtonKind.SECONDARY){
                    val seq=m.rev;kit.confirm("تصمیم داور","پخش با سهم "+kit.n(p)+" برگ امتحان شود؟"){
                        runCatching{m.resumeWithPacket(seq,p)}.onSuccess{changed()}.onFailure{kit.toast("سهم کامل ممکن نیست؛ بازی همچنان متوقف است.")}
                    }
                }}))
            }
        if(!moving && shared && !playingBot && !showHand && m.shortage==null)addView(kit.button("گوشی را به "+r.names[m.turn]+" بدهید • نمایش ورق"){
            revealed=m.turn;host.refresh()
        })
        if(showHand&&v.hand.isNotEmpty()){
            val cards=if(look.byRank)v.hand.sortedWith(compareBy({r.face(it)%13},{r.face(it)}))else v.hand.sortedBy{r.face(it)}
            addView(SeatFan(host,cards,selected?:hint?.card,look.large){id->
                CourtCardView(host,r.face(id),look.art,chosen=id==selected||id==hint?.card,legal=enabled,limit=98).apply{
                    setOnClickListener{if(enabled){selected=if(selected==id)null else id;host.refresh()}else look.zoom(r.face(id))}
                    setOnLongClickListener{look.zoom(r.face(id));true}
                    if(enabled)enableDrag(this,v,id,court)
                }
            },kit.spaced(2))
            val canTake=enabled && v.legal.any { it.action!=HezarAction.DROP && (selected==null || it.card==selected) }
            val hintText=when {
                !enabled -> " "
                canTake -> "وسط برای انداختن • جلوی خودت برای گرفتن"
                else -> "ورق را به وسط میز بکش"
            }
            addView(kit.text(hintText,TextStyle.LABEL,Royal.muted,Gravity.CENTER,1))
            if(enabled) {
                if(r.mode=="practice")addView(kit.button("پیشنهاد حرکت",ButtonKind.SECONDARY,RoyalIcon.STAR){
                    hint=HezarBot.choose(v,r.skill);selected=hint?.card;host.refresh()
                })
            }
        }
        addView(kit.grid(3,listOf(
            kit.button("ورق و میز",ButtonKind.SECONDARY,height=42){look.options(captureGame=true)},
            kit.button("چینش",ButtonKind.SECONDARY,height=42){look.sort()},
            kit.button("راهنما",ButtonKind.SECONDARY,height=42){kit.dialog("قوانین",hezarGuide,actions=listOf(DialogAction("بستن"))).show()}
        )),kit.spaced())
        addView(kit.button("مرور حرکت‌ها",ButtonKind.GHOST,RoyalIcon.HISTORY){
            host.push(HezarReviewScreen(host,m))
        }.apply { if(m.rev==0) visibility=View.INVISIBLE })
    }
}
internal class HezarReviewScreen(host:MainActivity,private val m:HezarMatch):PlayScreen(host){
    override val adTarget get()="hezartaii"
    override val fitCourt get() = true
    private var frame=m.rev
    override fun build():View=scaffold("مرور هزارتایی",kit.n("حرکت $frame از ${m.rev}")){
        val f=m.reviewFrame(frame);val v=f.view;val r=v.roster
        addView(kit.grid(2,listOf(
            kit.button("قبلی",ButtonKind.SECONDARY){frame=(frame-1).coerceAtLeast(0);host.refresh()},
            kit.button("بعدی",ButtonKind.SECONDARY){frame=(frame+1).coerceAtMost(m.rev);host.refresh()}
        )),kit.spaced())
        f.action?.let{a->addView(kit.text(r.names[a.seat]+" • "+TableDesign.spoken(r.face(a.card))+
            if(a.action==HezarAction.DROP)" • انداختن وسط" else " • گرفتن",TextStyle.HEADING))}
        addView(HezarCourt(host,v,0,TableLook(this@HezarReviewScreen),null),kit.spaced(4))
        addView(kit.text(kit.n("دسته ${v.stockCount}"),TextStyle.LABEL,Royal.goldLight,Gravity.CENTER))
    }
}
internal fun Screen.hezarRow(m:HezarMatch):View=matchCard("hezartaii","هزارتایی",HezarBook(host.repo.store).time(m.id),m.complete,
    m.roster.historyLines(m.totals,m.winners),"${m.rev} حرکت"){
    if(m.roster.mode=="network"&&!m.complete){if(BoardNetwork.available())BoardNetwork.hezar(host,m)else kit.toast("ادامهٔ اتاق فقط روی اندروید میزبان")}else host.push(HezarScreen(host,m))
}
internal fun Screen.hezarResultRow(r:HezarResult):View=matchCard("hezartaii","هزارتایی",HezarBook(host.repo.store).time(r.id),true,
    r.roster.historyLines(r.totals,r.winners),"${r.ledger.size} دور"){host.push(HezarScoreReport(host,r.roster,r.ledger,r.winners))}
internal class HezarScoreReport(host:MainActivity,val seats:HezarRoster,val rows:List<List<Int>>,val won:List<Int>):PlayScreen(host){
    override val adTarget get()="hezartaii"
    override fun build():View=scaffold("گزارش هزارتایی",kit.n("${rows.size} دور")){
        val totals=seats.names.indices.map{i->rows.sumOf{it[i]}}
        seats.historyLines(totals,won).forEach{addView(participant(it),kit.spaced(5))}
        rows.forEachIndexed{i,values->
            addView(kit.panel(PanelStyle.NORMAL,10).apply{
                addView(kit.section(kit.n("دور ${i+1}")))
                values.forEachIndexed{j,n->addView(participant(ParticipantLine(seats.names[j],listOf(seats.avatars[j]),kit.signed(n))))}
            },kit.spaced())
        }
    }
}
