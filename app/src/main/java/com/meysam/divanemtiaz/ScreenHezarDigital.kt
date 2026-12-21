package com.meysam.divanemtiaz

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.LinearLayout

private class HezarBackView(host:MainActivity,private val blue:Boolean):View(host){
    private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    override fun onMeasure(w:Int,h:Int){val width=MeasureSpec.getSize(w);setMeasuredDimension(width,(width*0.8f).toInt().coerceAtMost((resources.displayMetrics.density*120).toInt()))}
    override fun onDraw(canvas:android.graphics.Canvas){
        val w=minOf(width*0.72f,height*0.62f);val h=w*1.52f
        val x=(width-w)/2;val y=(height-h)/2
        val rect=android.graphics.RectF(x,y,x+w,y+h)
        paint.color=0xffead5a2.toInt();canvas.drawRoundRect(rect,8f,8f,paint)
        rect.inset(w*0.045f,w*0.045f)
        paint.color=if(blue)0xff19335a.toInt()else 0xff743047.toInt();canvas.drawRoundRect(rect,7f,7f,paint)
        paint.color=0xffd7b977.toInt();paint.style=android.graphics.Paint.Style.STROKE;paint.strokeWidth=w*0.025f
        canvas.drawOval(android.graphics.RectF(x+w*0.2f,y+h*0.2f,x+w*0.8f,y+h*0.8f),paint);paint.style=android.graphics.Paint.Style.FILL
    }
}
internal class HezarSetup(host:MainActivity):PlayScreen(host) {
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
        if(BoardNetwork.available())addView(kit.button("پیوستن به اتاق",ButtonKind.SECONDARY,RoyalIcon.PLAYERS){
            if(ProState.access("play.hezar").mode=="disabled")kit.toast("این بازی غیرفعال است")else BoardNetwork.hezar(host,null)
        },kit.spaced())else addView(browserConnectNotice(),kit.spaced())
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
        addView(kit.button("جام هزارتایی",ButtonKind.SECONDARY,RoyalIcon.LEAGUE){host.push(HezarLeagueList(host,rules))},kit.spaced())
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
private fun HezarRoster.face(id:Int)=if(id>=rules.decks*52)52+(id-rules.decks*52)%2 else id%52

internal class HezarScreen(host:MainActivity,private val m:HezarMatch):PlayScreen(host) {
    private val book=HezarBook(host.repo.store)
    private val r=m.roster
    private val look=TableLook(this)
    private val handler=Handler(Looper.getMainLooper())
    private val bot=BotTurn()
    private val shared=r.bots.count{!it}>1
    private var revealed=-1
    private var hint:HezarMove?=null
    private var selected:Int?=null
    private var middleTarget:View?=null
    private var centerTarget:View?=null
    private var ownTarget:View?=null
    private val reply=Runnable {
        if(host.current!==this || !host.adForeground || m.ended || m.shortage!=null || !m.controllers[m.turn])return@Runnable
        val v=m.view(m.turn);if(v.legal.isEmpty())return@Runnable
        bot.think(0,{ms,stop->v.legal.indexOf(HezarBot.choose(v,r.skill,budgetMs=ms,stop=stop)).coerceAtLeast(0)}){i->
            if(host.current===this && host.adForeground)play(v,v.legal[i])
        }
    }
    private fun schedule(){handler.removeCallbacks(reply);if(!m.ended && m.shortage==null && m.controllers[m.turn] && host.adForeground)handler.postDelayed(reply,look.speed.toLong())}
    override fun onShow(){revealed=-1;selected=null;schedule()}
    override fun onForeground(){if(shared){revealed=-1;selected=null;host.refresh()};schedule()}
    override fun onHide(){handler.removeCallbacks(reply);bot.cancel();revealed=-1;selected=null;kit.dismissDialogs();book.save(m)}
    private fun changed(){selected=null;hint=null;book.save(m);host.refresh();schedule()}
    private fun play(v:HezarView,move:HezarMove) {
        if(host.current!==this||v.rev!=m.rev||v.seat!=m.turn||move !in v.legal||m.ended||m.shortage!=null)return
        if(shared&&!m.controllers[m.turn]&&revealed!=m.turn)return
        m.move(v.seat,v.rev,move)
        if(look.sound)host.gameAudio.play("court","tick")
        revealed=-1;changed()
    }
    private fun hit(target:View?,x:Float,y:Float):Boolean{
        if(target==null)return false
        val location=IntArray(2);target.getLocationOnScreen(location)
        return x>=location[0]&&x<location[0]+target.width&&y>=location[1]&&y<location[1]+target.height
    }
    private fun enableDrag(cardView:View,v:HezarView,id:Int) {
        var x0=0f;var y0=0f;var time=0L;var dragged=false
        cardView.setOnTouchListener{view,event->
            when(event.actionMasked){
                MotionEvent.ACTION_DOWN->{x0=event.rawX;y0=event.rawY;time=event.eventTime;dragged=false;view.parent?.requestDisallowInterceptTouchEvent(true);true}
                MotionEvent.ACTION_MOVE->{
                    val dx=event.rawX-x0;val dy=event.rawY-y0
                    if(kotlin.math.abs(dx)+kotlin.math.abs(dy)>kit.dp(9))dragged=true
                    if(dragged){view.translationX=dx;view.translationY=dy};true
                }
                MotionEvent.ACTION_UP->{
                    view.translationX=0f;view.translationY=0f;view.parent?.requestDisallowInterceptTouchEvent(false)
                    if(dragged){
                        val choices=v.legal.filter{it.card==id}
                        val move=when {
                            (hit(middleTarget,event.rawX,event.rawY)||hit(centerTarget,event.rawX,event.rawY))->choices.firstOrNull{it.action==HezarAction.DROP}
                            hit(ownTarget,event.rawX,event.rawY)->choices.firstOrNull{it.action!=HezarAction.DROP}
                            else->null
                        }
                        if(move!=null){if(look.vibration)view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);play(v,move)}
                        else {kit.toast("رهاسازی نامعتبر؛ ورق برگردانده شد")}
                    }else if(event.eventTime-time>=450)look.zoom(r.face(id))else view.performClick()
                    true
                }
                MotionEvent.ACTION_CANCEL->{view.translationX=0f;view.translationY=0f;view.parent?.requestDisallowInterceptTouchEvent(false);true}
                else->false
            }
        }
    }
    private fun label(move:HezarMove)=if(move.action==HezarAction.DROP)"انداختن قطعی وسط" else "گرفتن همهٔ هم‌رتبه‌های روباز"
    private fun showScore():View=kit.panel(PanelStyle.RAISED).apply{
        if(r.rules.team)addView(kit.text(kit.n("تیم ۱: ${m.sideTotals[0]} • تیم ۲: ${m.sideTotals[1]}"),TextStyle.HEADING,Royal.goldLight,Gravity.CENTER))
        m.ledger.forEachIndexed{i,row->addView(kit.text(kit.n("دور ${i+1} • "+row.mapIndexed{j,p->"${r.names[j]}: $p"}.joinToString("، "))))}
        addView(kit.text(kit.n("مجموع • "+m.totals.mapIndexed{i,p->"${r.names[i]}: $p"}.joinToString("، ")),TextStyle.BODY_BOLD))
        if(m.complete)addView(kit.text("برنده: "+m.winners.joinToString("، "){if(r.rules.team)"تیم "+kit.n(it+1)else r.names[it]},TextStyle.TITLE,Royal.goldLight,Gravity.CENTER))
    }
    override fun build():View=scaffold("هزارتایی",kit.n("دور ${m.round} • "+if(r.mode=="practice")"تمرین" else "بازی آفلاین")){
        if(m.ended) {
            addView(showScore(),kit.spaced())
            if(m.needsTieRuling) {
                addView(kit.text("امتیاز برابر است؛ منتظر تصمیم داور.",TextStyle.HEADING,Royal.goldLight))
                addView(kit.button("دست اضافه"){val seq=m.rev;kit.confirm("تصمیم داور","یک دست اضافه بازی شود؟"){if(seq==m.rev){m.resolveTie(seq,true);m.next(m.rev);changed()}}})
                addView(kit.button("برندگان مشترک",ButtonKind.SECONDARY){val seq=m.rev;kit.confirm("تصمیم داور","نتیجه با برندهٔ مشترک ثبت شود؟"){if(seq==m.rev){m.resolveTie(seq,false);changed()}}})
            }else addView(kit.button(if(m.complete)"بازگشت" else "دور بعد"){if(m.complete)host.pop()else{m.next(m.rev);changed()}})
            addView(kit.button("مرور حرکت‌ها",ButtonKind.SECONDARY,RoyalIcon.HISTORY){host.push(HezarReviewScreen(host,m))})
            return@scaffold
        }
        middleTarget=null;centerTarget=null;ownTarget=null
        val playingBot=m.controllers[m.turn]
        val observer=if(playingBot&&!shared)r.bots.indexOf(false) else m.turn
        val showHand=!shared&&!playingBot || shared&&!playingBot&&revealed==m.turn || !shared&&playingBot
        val v=m.view(if(showHand)observer else -1)
        val enabled=showHand&&!playingBot&&v.seat==m.turn&&m.shortage==null
        addView(kit.panel(PanelStyle.RAISED,8).apply{
            addView(kit.text("نوبت "+r.names[m.turn],TextStyle.TITLE,Royal.goldLight,Gravity.CENTER))
            addView(kit.text("پخش: "+r.names[r.dealer]+" • آغاز: "+r.names[v.starter],TextStyle.LABEL,Royal.muted,Gravity.CENTER))
            addView(kit.grid(if(r.names.size>6)3 else 2,r.names.indices.map{i->kit.panel(if(i==v.turn)PanelStyle.SELECTED else PanelStyle.FLAT,5).apply{
                addView(kit.avatar(r.avatars[i],35),LinearLayout.LayoutParams(kit.dp(35),kit.dp(35)).apply{gravity=Gravity.CENTER_HORIZONTAL})
                addView(kit.text(r.names[i]+if(r.rules.team)" • تیم "+kit.n(r.teams[i]+1)else "",TextStyle.LABEL_BOLD,Royal.ivory,Gravity.CENTER,1))
                addView(kit.text(kit.n("${v.counts[i]} ورق • ${v.totals[i]} امتیاز"),TextStyle.CAPTION,Royal.goldLight,Gravity.CENTER))
                if(v.exposed[i].isNotEmpty())addView(kit.grid(minOf(v.exposed[i].size,4),v.exposed[i].take(4).map{c->CourtCardView(host,r.face(c),look.art,limit=46)}))
                addView(kit.text(kit.n("گرفته: ${v.capturedCounts[i]} • روباز: ${v.exposed[i].size}"),TextStyle.CAPTION,Royal.muted,Gravity.CENTER))
            }},4),kit.spaced(5))
            addView(kit.grid(2,listOf(
                kit.vertical(Gravity.CENTER_HORIZONTAL).apply{
                    val c=v.middleTop
                    if(c!=null)addView(CourtCardView(host,r.face(c),look.art,limit=80).apply{setOnClickListener{look.zoom(r.face(c))}})
                    else addView(kit.text("خالی",TextStyle.HEADING,Royal.muted))
                    addView(kit.text(kit.n("وسط • ${v.middleCount} برگ"),TextStyle.LABEL_BOLD,Royal.goldLight,Gravity.CENTER))
                }.also{centerTarget=it},
                kit.vertical(Gravity.CENTER_HORIZONTAL).apply{
                    addView(HezarBackView(host,look.blue));addView(kit.text(kit.n("دسته • ${v.stockCount} برگ"),TextStyle.LABEL,Royal.ivory,Gravity.CENTER))
                }
            )),kit.spaced())
            if(v.shortage!=null){
                addView(kit.text("پخش متوقف شد: "+if(v.shortage==HezarShortage.PARTIAL_STOCK)"دسته سهم کامل نمی‌دهد." else "وسط سهم کامل نمی‌دهد.",TextStyle.HEADING,Royal.goldLight))
                addView(kit.text("سهم "+r.names[v.shortageSeat]+" نیاز به تصمیم داور دارد. منابع ترکیب نمی‌شوند."))
                addView(kit.grid(3,listOf(2,4,6).map{p->kit.button(kit.n("$p برگ"),ButtonKind.SECONDARY){
                    val seq=m.rev;kit.confirm("تصمیم داور","پخش با سهم "+kit.n(p)+" برگ امتحان شود؟"){
                        runCatching{m.resumeWithPacket(seq,p)}.onSuccess{changed()}.onFailure{kit.toast("سهم کامل ممکن نیست؛ بازی همچنان متوقف است.")}
                    }
                }}))
            }
        },kit.spaced())
        addView(kit.grid(3,listOf(
            kit.button("ورق و میز",ButtonKind.SECONDARY,height=42){look.options(captureGame=true)},
            kit.button("چینش",ButtonKind.SECONDARY,height=42){look.sort()},
            kit.button("راهنما",ButtonKind.SECONDARY,height=42){kit.dialog("قوانین",hezarGuide,actions=listOf(DialogAction("بستن"))).show()}
        )),kit.spaced())
        if(playingBot)addView(kit.text(r.names[m.turn]+" در حال بازی…",TextStyle.HEADING,Royal.muted,Gravity.CENTER))
        else if(shared&&!showHand&&m.shortage==null)addView(kit.button("گوشی را به "+r.names[m.turn]+" بدهید • نمایش ورق"){
            revealed=m.turn;host.refresh()
        })
        if(showHand&&v.hand.isNotEmpty()){
            addView(kit.text("ورق‌های "+r.names[v.seat],TextStyle.HEADING))
            if(enabled)addView(kit.grid(2,listOf(
                kit.panel(PanelStyle.FLAT,8).apply{addView(kit.text("انداختن وسط",TextStyle.LABEL_BOLD,Royal.ivory,Gravity.CENTER))}.also{middleTarget=it},
                kit.panel(PanelStyle.SELECTED,8).apply{addView(kit.text("گرفتن جلوی خودم",TextStyle.LABEL_BOLD,Royal.ivory,Gravity.CENTER))}.also{ownTarget=it}
            )),kit.spaced(5))
            val cards=if(look.byRank)v.hand.sortedWith(compareBy({r.face(it)%13},{r.face(it)}))else v.hand.sortedBy{r.face(it)}
            addView(kit.grid(if(look.large)3 else 5,cards.map{id->
                CourtCardView(host,r.face(id),look.art,chosen=id==selected||id==hint?.card,legal=enabled,limit=98).apply{
                    setOnClickListener{if(enabled){selected=if(selected==id)null else id;host.refresh()}else look.zoom(r.face(id))}
                    setOnLongClickListener{look.zoom(r.face(id));true}
                    if(enabled)enableDrag(this,v,id)
                }
            },3).apply{layoutDirection=View.LAYOUT_DIRECTION_LTR},kit.spaced())
            if(enabled) {
                val moves=v.legal.filter{it.card==selected}
                if(moves.isNotEmpty())addView(kit.grid(moves.size,moves.map{move->kit.button(label(move),if(move.action==HezarAction.DROP)ButtonKind.SECONDARY else ButtonKind.SUCCESS){
                    if(move.action==HezarAction.DROP)kit.confirm("انداختن وسط","پس از انداختن، امکان گرفتن با همین ورق نیست."){play(v,move)}
                    else play(v,move)
                }}))
                else addView(kit.text("ورق را به ناحیهٔ وسط یا جلوی خود بکشید؛ یا لمس و انتخاب کنید.",TextStyle.LABEL,Royal.muted))
                if(r.mode=="practice")addView(kit.button("پیشنهاد حرکت",ButtonKind.SECONDARY,RoyalIcon.STAR){
                    hint=HezarBot.choose(v,r.skill);selected=hint?.card;host.refresh()
                })
            }
        }
        if(m.rev>0)addView(kit.button("مرور حرکت‌ها",ButtonKind.GHOST,RoyalIcon.HISTORY){host.push(HezarReviewScreen(host,m))})
    }
}
internal class HezarReviewScreen(host:MainActivity,private val m:HezarMatch):PlayScreen(host){
    private var frame=m.rev
    override fun build():View=scaffold("مرور هزارتایی",kit.n("حرکت $frame از ${m.rev}")){
        val f=m.reviewFrame(frame);val v=f.view;val r=v.roster
        addView(kit.grid(2,listOf(
            kit.button("قبلی",ButtonKind.SECONDARY){frame=(frame-1).coerceAtLeast(0);host.refresh()},
            kit.button("بعدی",ButtonKind.SECONDARY){frame=(frame+1).coerceAtMost(m.rev);host.refresh()}
        )),kit.spaced())
        f.action?.let{a->addView(kit.text(r.names[a.seat]+" • "+TableDesign.spoken(r.face(a.card))+
            if(a.action==HezarAction.DROP)" • انداختن وسط" else kit.n(" • گرفتن ${a.captured.size} برگ"),TextStyle.HEADING))}
        v.middleTop?.let{addView(CourtCardView(host,r.face(it),DeckArt.QAJAR,limit=80))}
        addView(kit.text(kit.n("وسط ${v.middleCount} • دسته ${v.stockCount}")))
        r.names.forEachIndexed{i,name->
            addView(kit.text(kit.n("$name • دست ${v.counts[i]} • گرفته ${v.capturedCounts[i]} • امتیاز ${v.totals[i]}")))
            if(v.exposed[i].isNotEmpty())addView(kit.grid(5,v.exposed[i].map{CourtCardView(host,r.face(it),DeckArt.QAJAR,limit=58)}))
        }
    }
}

internal fun Screen.hezarRow(m:HezarMatch):View=kit.listRow(kit.iconChip(if(m.complete)RoyalIcon.TROPHY else RoyalIcon.PLAY),
    "هزارتایی • "+if(m.complete)"پایان" else "ادامه",kit.n(m.roster.names.indices.joinToString(" • "){i->m.roster.names[i]+": "+m.totals[i]})){
        if(m.roster.mode=="network"&&!m.complete){if(BoardNetwork.available())BoardNetwork.hezar(host,m)else kit.toast("ادامهٔ اتاق فقط روی اندروید میزبان")}else host.push(HezarScreen(host,m))
    }
internal fun Screen.hezarResultRow(r:HezarResult):View=kit.listRow(kit.iconChip(RoyalIcon.TROPHY),"هزارتایی • پایان",
    kit.n(r.roster.names.indices.joinToString(" • "){i->r.roster.names[i]+": "+r.totals[i]})){
        kit.dialog("نتیجهٔ هزارتایی",kit.n(r.ledger.mapIndexed{i,row->"دور "+(i+1)+" • "+row.mapIndexed{j,n->r.roster.names[j]+": "+n}.joinToString("، ")}.joinToString("\n")),actions=listOf(DialogAction("بستن"))).show()
    }
