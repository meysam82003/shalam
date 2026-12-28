package com.meysam.divanemtiaz

import android.animation.ValueAnimator
import android.graphics.*
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import kotlin.math.*

private fun ink(i:Int)=listOf(Royal.goldLight,Royal.turquoiseLight,Royal.ivory,Royal.crimsonLight,Royal.gold,Royal.muted)[i%6]
private fun Screen.changePerson(list:List<Contestant>,i:Int,save:(Contestant)->Unit){
    val p=list[i]
    val teams=list.indices.filter{list[it].group}
    pick(p.name,listOf("تغییر نام","از فهرست دیوان","آواتار","رنگ","ضریب شخصی","افزودهٔ هر حرکت",if(p.reserve)"ورود به میدان" else "انتقال به ذخیره")+
        if(p.group)emptyList() else listOf("تغییر تیم")){n->
        when(n){
            0->kit.textPrompt("نام",p.name){save(p.copy(name=it))}
            1->rosterPicker(p.group){save(p.copy(name=it.name,avatar=it.avatar))}
            2->avatarPicker(p.avatar){save(p.copy(avatar=it))}
            3->pick("رنگ",listOf("اصلی","فیروزه‌ای","صدفی","زرشکی","طلایی","خنثی"),p.color){save(p.copy(color=it))}
            4->number("ضریب شخصی",p.factor){save(p.copy(factor=it))}
            5->number("افزوده",p.offset){save(p.copy(offset=it))}
            6->save(p.copy(reserve=!p.reserve))
            7->pick("عضویت",listOf("بدون تیم")+teams.map{list[it].name}){save(p.copy(team=teams.getOrNull(it-1)?:-1))}
        }
    }
}
internal class StudioSetup(host:MainActivity,private val d:GameDefinition,private val template:String?,private val preview:Boolean=false,
    original:List<Contestant>?=null):PlayScreen(host){
    override val adTarget get()="builder"
    private val people=(original?:buildList{
        if(d.mode==Subject.PLAYER)repeat(d.players){add(Contestant(kit.n("بازیکن ${it+1}"),10001+it%4,color=it%6))}
        else {
            repeat(d.players){add(Contestant(kit.n("تیم ${it+1}"),10001+it%4,group=true,color=it%6))}
            repeat(d.players*2){add(Contestant(kit.n("بازیکن ${it+1}"),10001+it%4,team=it/2,color=(it/2)%6))}
        }
    }).toMutableList()
    private var previousCount=0
    private fun append(p:Contestant){
        if(people.size>=80 || people.any{it.name==p.name})kit.toast("نام تکراری یا ظرفیت کامل است")
        else{people.add(p);host.refresh()}
    }
    override fun build():View=scaffold(d.name,if(preview)"آزمایشی • بدون ذخیره" else "آماده‌سازی مسابقه",
        bottom=kit.button("آغاز مسابقه",icon=RoyalIcon.PLAY){
            val m=runCatching{MatchSession(d,people.toList(),template.orEmpty())}.getOrNull()
            if(m==null)kit.toast("دو طرف فعال، نام‌های متفاوت و ضرایب معتبر لازم است")
            else{if(!preview)StudioBook(host.repo.store).store(m);host.replace(StudioRoom(host,m,preview))}
        }){
        addView(designButton("builder","بازی‌ساز"),kit.spaced(6))
        d.party?.let{addView(hint(it.purpose.fa+" • "+it.order.fa,Royal.turquoiseLight))}
        addView(hint("برای تغییر نام، کاراکتر یا تیم روی بازیکن بزنید."))
        addView(kit.grid(2,listOf(
            kit.button("از افراد",ButtonKind.SECONDARY,RoyalIcon.USER){rosterPicker(false){append(Contestant(it.name,it.avatar))}},
            kit.button("از تیم‌ها",ButtonKind.SECONDARY,RoyalIcon.PLAYERS){rosterPicker(true){t->
                if(people.any{it.name in (t.members+t.name)} || people.size+t.members.size>=80)kit.toast("عضو تکراری یا ظرفیت کامل است")
                else{
                    val idx=people.size
                    people+=Contestant(t.name,t.avatar,group=true)
                    t.members.forEach{n->people+=Contestant(n,host.repo.roster().firstOrNull{!it.isTeam && it.name==n}?.avatar?:0,idx)}
                    host.refresh()
                }
            }},
            kit.button("بازیکن",ButtonKind.GHOST,RoyalIcon.PLUS){kit.textPrompt("نام بازیکن",""){append(Contestant(it))}},
            kit.button("تیم",ButtonKind.GHOST,RoyalIcon.PLUS){kit.textPrompt("نام تیم",""){append(Contestant(it,group=true))}}
        )))
        addView(kit.section(kit.n("ترکیب • ${people.size}"),RoyalIcon.PLAYERS,kit.button("پاک کردن",ButtonKind.GHOST,height=40){
            kit.confirm("پاک کردن ترکیب","فقط فهرست این صفحه خالی می‌شود.","پاک کردن"){people.clear();host.refresh()}
        }))
        val startAt=previousCount
        previousCount=people.size
        people.forEachIndexed{i,p->
            addView(kit.listRow(kit.avatar(p.avatar,40),p.name,
                (if(p.group)"تیم" else people.getOrNull(p.team)?.name?:"فرد")+" • "+if(p.reserve)"ذخیره" else "فعال",
                kit.iconButton(RoyalIcon.TRASH,"برداشتن "+p.name,ButtonKind.GHOST,40){
                    people.removeAt(i)
                    people.indices.forEach{j->val t=people[j].team;if(t>=i)people[j]=people[j].copy(team=if(t==i)-1 else t-1)}
                    host.refresh()
                },ink(p.color)){changePerson(people,i){people[i]=it;host.refresh()}}.also{row->
                    if(i>=startAt && i-startAt<6)revealStudio(row,(i-startAt)*70)
                },kit.spaced())
        }
    }
}

private class RiskMeter(screen:Screen,val danger:Danger,from:Float,animate:Boolean):View(screen.host){
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private var progress=danger.ratio
    private var animator:ValueAnimator?=null
    private val warn=Royal.crimsonLight
    private val gold=Royal.goldLight
    private val safe=Royal.turquoiseLight
    init {
        contentDescription=screen.kit.n(danger.label+" • "+danger.value.printed()+" از "+danger.goal.printed())
        if(animate && screen.motionAllowed() && from!=progress){
            animator=ValueAnimator.ofFloat(from,progress).apply{
                duration=720;interpolator=Motion.EASE_OUT;addUpdateListener{progress=it.animatedValue as Float;invalidate()};start()
            }
        }
    }
    override fun onDetachedFromWindow(){animator?.cancel();super.onDetachedFromWindow()}
    override fun onDraw(c:Canvas){
        val w=width.toFloat();val h=height.toFloat()
        p.color=Royal.alpha(gold,.16f);c.drawRoundRect(0f,0f,w,h,h/2,h/2,p)
        p.color=if(progress>=.9f)warn else if(progress>=.7f)gold else safe
        c.drawRoundRect(w*(1-progress),0f,w,h,h/2,h/2,p)
    }
}
internal class StudioRoom(host:MainActivity,private val m:MatchSession,private val preview:Boolean=false):PlayScreen(host){
    override val adTarget get()="builder"
    private val d=m.rule
    private val s get()=m.state
    private val book=StudioBook(host.repo.store)
    private data class LastCard(val value:Double,val danger:Float,val active:Boolean)
    private var previous=emptyList<LastCard>()
    private var priorStage=-1
    private var clock:View?=null
    private var since=-1
    private var secret=false
    private var entrants=emptyList<Int>()
    private var pending:String?=null
    private var busy=false
    private fun commit(correction:Boolean=false,action:()->Unit){
        if(busy || host.current!==this@StudioRoom)return
        busy=true
        try{
            val old=s.people.indices.map{LastCard(s.value(it),s.danger(it)?.ratio?:0f,s.active(it))}
            val count=s.log.size
            entrants=s.field()
            priorStage=s.stage
            action()
            if(!preview)book.store(m)
            pending=if(!correction && s.log.size==count+1)s.log.last().event.id else null
            previous=old
            secret=false
            if((pending!=null && s.setback(entrants)?.duel!=null) || s.finished || s.stage!=priorStage || s.judge.isNotEmpty() || s.party!=null)host.refreshScore() else host.refresh()
        }catch(e:IllegalArgumentException){kit.toast("حرکت مجاز نیست. وضعیت بازیکن و ورودی را بررسی کنید.")}
        finally{busy=false}
    }
    private fun act(kind:Move,i:Int=0,k:Int=0,v:Double=0.0,p:Contestant?=null,note:String=""){
        commit{m.record(GameEvent(kind,i,k,v,at=maxOf(m.time,System.currentTimeMillis()),person=p,note=note))}
    }
    private fun edit(r:Record){number("اصلاح "+d.metrics[r.event.metric].name,r.event.raw){commit(correction=true){m.edit(r.event,it)}}}
    private fun score(i:Int,k:Int){
        val metric=d.metrics[k]
        val rev=m.revision
        fun save(n:Double){
            if(rev!=m.revision || host.current!==this@StudioRoom)return
            val note=d.prompts.getOrNull(s.log.count{it.event.kind==Move.SCORE}%max(1,d.prompts.size)).orEmpty()
            act(Move.SCORE,i,k,n,note=note)
        }
        val random=metric.formula==Scoring.RANDOM
        pick(s.people[i].name+" • "+metric.name,listOf(if(random)"قرعه" else "ثبت "+metric.step.printed(),"عدد دلخواه","معکوس گام")){
            when(it){
                0->save(if(random)PartyDraw.roll(abs(metric.step).toInt().coerceAtLeast(1)).toDouble() else metric.step)
                1->number(metric.name,metric.step,::save)
                2->save(-metric.step)
            }
        }
    }
    private fun person(i:Int){
        val p=s.people[i]
        val ops=mutableListOf<Pair<String,()->Unit>>()
        if(d.scored)d.metrics.forEachIndexed{k,v->if(s.writable(i,k))ops+=v.name to {score(i,k)}}
        ops+="تغییر مشخصات و ترکیب" to {changePerson(s.people,i){act(Move.CHANGE,i,p=it)}}
        if(s.active(i)){
            ops+="حذف" to {kit.confirm("حذف از میدان",p.name,"حذف"){act(Move.OUT,i)}}
            ops+="اعلام باخت" to {kit.textPrompt("علت باخت","تصمیم داور"){act(Move.LOSE,i,note=it.take(200))}}
        }
        pick(p.name,ops.map{it.first}){ops[it].second()}
    }
    private fun more(){
        val ops=mutableListOf<Pair<String,()->Unit>>()
        if(!s.finished && s.pausedAt==null && s.judge.isEmpty()){
            if(s.party?.actor==null){
            if(s.party==null)ops+="پایان نوبت" to {act(Move.TURN)}
            ops+="اتمام مرحله" to {kit.confirm("اتمام مرحله",s.phase.name,"تأیید"){act(Move.NEXT)}}
            ops+="افزودن بازیکن" to {kit.textPrompt("نام بازیکن",""){act(Move.ADD,s.people.size,p=Contestant(it))}}
            ops+="افزودن تیم" to {kit.textPrompt("نام تیم",""){act(Move.ADD,s.people.size,p=Contestant(it,group=true))}}
            ops+="انتخاب از فهرست" to {rosterPicker(false){act(Move.ADD,s.people.size,p=Contestant(it.name,it.avatar))}}
            }
            ops+="پایان دستی" to {kit.confirm("پایان مسابقه","نتیجهٔ فعلی ثبت شود؟","پایان"){act(Move.END)}}
        }
        val scores=s.log.filter{it.event.kind==Move.SCORE}
        if(scores.isNotEmpty() && s.party?.actor==null)ops+="اصلاح حرکت" to {
            val reverse=scores.reversed()
            pick("حرکت مورد نظر",reverse.map{"دور ${it.round} • ${it.title} • "+d.metrics[it.event.metric].name+" "+it.event.raw.printed()}){edit(reverse[it])}
        }
        ops+="طرح ثبت و نمایش" to {chooseLook("builder","بازی‌ساز")}
        ops+="تاریخچه و گزارش" to {host.push(StudioReport(host,m,preview))}
        pick("مدیریت مسابقه",ops.map{it.first}){ops[it].second()}
    }
    override fun onHide(){clock?.removeCallbacks(tick)}
    override fun onForeground(){clock?.removeCallbacks(tick);clock?.post(tick)}
    private val tick=object:Runnable{
        override fun run(){
            val v=clock as? android.widget.TextView?:return
            if(host.current!==this@StudioRoom)return
            val now=System.currentTimeMillis()
            val seconds=s.phase.seconds
            val elapsed=s.stageSeconds(now)
            val t=if(seconds>0)(seconds-elapsed).coerceAtLeast(0) else s.elapsed(now)/1000
            v.text=kit.n((if(s.pausedAt!=null)"توقف • " else if(seconds>0)"مانده • " else "زمان • ")+
                (t/60).toString().padStart(2,'0')+"∶"+(t%60).toString().padStart(2,'0'))
            if(s.finished || s.pausedAt!=null || s.judge.isNotEmpty())return
            if(seconds>0 && t==0L){kit.dismissDialogs();act(Move.TIMEOUT);return}
            v.postDelayed(this,500)
        }
    }
    override fun build():View{
        clock?.removeCallbacks(tick)
        val old=previous
        val changed=since!=m.revision
        val animate=changed && motionAllowed()
        val style=host.skin("builder")
        val fresh=animate && pending!=null && s.log.lastOrNull()?.event?.id==pending
        pending=null
        val loss=if(fresh)s.setback(entrants) else null
        val duel=loss?.duel
        val wait=if(duel==null)0L else DuelArt.LENGTH
        val leader=s.resultLeader()
        val updates=if(fresh && !d.metrics.first().hidden)
            s.people.indices.filter{it in old.indices && old[it].value!=s.value(it)} else emptyList()
        since=m.revision
        val paused=s.pausedAt!=null
        val live=!s.finished && !paused && s.judge.isEmpty()
        val end=s.finished
        val controls=mutableListOf<View>()
        if(live && s.party==null)controls+=kit.button("پایان دور"){act(Move.ROUND)}
        if(!end)controls+=kit.button(if(paused)"ادامه" else "توقف",ButtonKind.SECONDARY){act(if(paused)Move.RESUME else Move.PAUSE)}
        if(s.log.isNotEmpty())controls+=kit.button("برگشت",ButtonKind.SECONDARY){commit(correction=true){m.undo()}}
        if(end)controls+=kit.button("گزارش",icon=RoyalIcon.CHART){host.push(StudioReport(host,m,preview))}
        return scaffold(d.name,kit.n((if(preview)"آزمایش • " else "")+s.phase.name+" • دور "+s.round),
            actions=listOf(kit.iconButton(RoyalIcon.CHART,"گزارش زنده"){host.push(StudioReport(host,m,preview))},
                kit.iconButton(RoyalIcon.MENU,"مدیریت مسابقه"){more()}),bottom=kit.grid(controls.size,controls)){
            val banner=kit.panel(if(end && s.losses.isNotEmpty())PanelStyle.DANGER else PanelStyle.RAISED,10).apply{
                addView(kit.horizontal().apply{
                    addView(kit.weight(kit.text(if(s.overtime.isNotEmpty())"دور اضافه" else if(end)"نتیجهٔ نهایی" else kit.n("مرحله ${s.stage+1} از ${d.stages.size}"),TextStyle.BODY_BOLD,Royal.goldLight)))
                    val label=kit.text("",TextStyle.BODY_BOLD,Royal.turquoiseLight)
                    clock=label;addView(label);label.post(tick)
                })
                if(leader!=null) addView(AwardView(this@StudioRoom,fresh,delay=wait),LinearLayout.LayoutParams(-1,kit.dp(56)))
                if((end && !(s.party!=null && s.log.lastOrNull()?.event?.kind==Move.DRAW)) || s.judge.isNotEmpty())addView(kit.text(s.verdict(),TextStyle.TITLE,Royal.ivory,Gravity.CENTER))
                if(s.judge.isNotEmpty() && !paused)s.judge.forEach{i->addView(kit.button("باخت "+s.people[i].name,ButtonKind.DANGER){act(Move.LOSE,i)})}
                val last=s.log.lastOrNull()
                if(last!=null && last.event.kind !in listOf(Move.DRAW,Move.CARD)){
                    val label=if(last.event.kind==Move.SCORE)last.title+" • "+d.metrics[last.event.metric].let{it.name+if(it.hidden)"" else " "+last.amount.printed()} else last.event.kind.fa
                    val summary=hint(label)
                    when {
                        duel!=null -> {
                            val sides=entrants.map{s.people[it].let{p->Side(p.name,p.avatar)}}
                            addView(RoundBanner(this@StudioRoom,sides,duel,summary,true,loss.label))
                        }
                        loss!=null -> addView(present(hint(loss.label,Royal.crimsonLight),play=true,style=style))
                        else -> addView(present(summary,play=fresh && updates.isEmpty(),style=style))
                    }
                    if(loss!=null && duel==null)addView(summary)
                    for(hit in last.hits)addView(hint(s.people[hit.player].name+" • "+hit.rule+" • "+hit.action.fa,Royal.crimsonLight))
                }
                if(live && s.party==null && d.prompts.isNotEmpty()){
                    val prompt=d.prompts[s.log.count{it.event.kind==Move.SCORE}%d.prompts.size]
                    addView(present(hint(prompt.substringBefore('|'),Royal.ivory),wait,
                        fresh && last?.event?.kind==Move.SCORE && loss==null,style))
                    if('|' in prompt)addView(kit.button(if(secret)prompt.substringAfter('|') else "نمایش پاسخ",ButtonKind.GHOST){secret=!secret;host.refresh()})
                }
            }
            addView(banner)
            if(animate)revealStudio(banner,0,end || priorStage!=s.stage || !s.log.lastOrNull()?.hits.isNullOrEmpty())
            if(s.party!=null && (live || end && s.log.lastOrNull()?.event?.kind==Move.DRAW))
                addView(showParty(m,fresh){event->commit{m.record(event)}},kit.spaced())
            if(s.party!=null && !d.scored){
                addView(kit.section("نوبت‌ها",RoyalIcon.PLAYERS))
                addView(kit.grid(2,s.people.indices.map{i->
                    val p=s.people[i]
                    val n=s.log.count{it.event.kind==Move.DRAW && it.event.player==i}
                    kit.listRow(kit.avatar(p.avatar,34),p.name,if(!s.active(i))"خارج" else kit.n("$n نوبت")){
                        if(live && s.party?.actor==null)person(i) else host.push(StudioReport(host,m,preview))
                    }
                }))
            }else s.people.forEachIndexed{i,p->
                val risk=s.danger(i)
                val before=old.getOrNull(i)
                val gone=!s.active(i)
                val card=kit.panel(when{gone || (risk?.ratio?:0f)>=.9f->PanelStyle.DANGER;p.group->PanelStyle.SELECTED;else->PanelStyle.NORMAL},10).apply{
                    val caption=when{i in s.overtime->"دور اضافه";p.reserve->"ذخیره";i in s.losses->s.losses.getValue(i).action.fa;gone->"خارج";p.group->"تیم";else->s.people.getOrNull(p.team)?.name?:"فعال"}
                    val row=kit.horizontal().apply{
                        addView(kit.avatar(p.avatar,38));addView(kit.hgap(8))
                        addView(kit.weight(kit.vertical().apply{
                            addView(kit.text(p.name,TextStyle.BODY_BOLD,ink(p.color)))
                            addView(kit.text(caption,TextStyle.CAPTION,Royal.muted))
                        }))
                        val score=s.value(i)
                        val metric=d.metrics[0]
                        val changedScore=updates.indexOf(i) in 0..1
                        if(!metric.hidden && style!=ScoreDesign.CLASSIC && metric.unit.isBlank() &&
                            score in -999999.0..999999.0 && score==score.toInt().toDouble()){
                            addView(studioNumber(score.toInt(),style,changedScore,wait),kit.dp(84),kit.dp(42))
                        }else{
                            val text=if(metric.hidden)"•••" else kit.n(score.printed()+" "+metric.unit)
                            val num=kit.text(text,TextStyle.TITLE,Royal.goldLight)
                            addView(num)
                            if(changedScore && before!=null){
                                ValueAnimator.ofFloat(0f,1f).apply{
                                    startDelay=wait;duration=540;interpolator=Motion.EASE_OUT
                                    addUpdateListener{
                                        num.text=kit.n((before.value+(score-before.value)*it.animatedFraction).fixed().printed()+" "+metric.unit)
                                    }
                                    start()
                                }
                            }
                        }
                        if(live && s.party?.actor==null){addView(kit.hgap(6));addView(kit.iconButton(RoyalIcon.MENU,"گزینه‌های "+p.name,ButtonKind.GHOST,40){person(i)})}
                    }
                    addView(row)
                    if(risk!=null && !gone){
                        addView(hint(risk.label+" • "+risk.value.printed()+" از "+risk.goal.printed(),if(risk.ratio>=.9f)Royal.crimsonLight else Royal.muted))
                        addView(RiskMeter(this@StudioRoom,risk,before?.danger?:0f,animate),LinearLayout.LayoutParams(-1,kit.dp(6)))
                    }
                    if(!d.metrics[0].hidden && (d.stages.size>1||d.metrics[0].reset))addView(hint("مرحله "+s.value(i,0,Window.STAGE).printed()+" • کل "+s.value(i,0,Window.TOTAL).printed()))
                    if(d.metrics.size>1)addView(hint(d.metrics.indices.drop(1).joinToString(" • "){k->d.metrics[k].name+" "+if(d.metrics[k].hidden)"•••" else s.value(i,k).printed()}))
                    if(live && !gone && s.party?.actor==null){
                        val keys=d.metrics.indices.filter{s.writable(i,it)}
                        if(keys.isNotEmpty())addView(kit.grid(min(3,keys.size),keys.map{k->
                            val metric=d.metrics[k]
                            kit.button(metric.name,if(k==0)ButtonKind.PRIMARY else ButtonKind.SECONDARY,height=44){score(i,k)}
                        }),kit.spaced(5))
                    }
                }
                addView(card,kit.spaced(7))
                if(animate && before==null)revealStudio(card,i*60)
                if(fresh && duel==null && before!=null && before.active && (gone || ((risk?.ratio?:0f)>=.9f && (before.danger)<.9f))){
                    android.animation.ObjectAnimator.ofFloat(card,"translationX",0f,kit.dpf(-3f),kit.dpf(3f),0f).setDuration(350).start()
                }
            }
            addView(kit.button("تاریخچه و گزارش",ButtonKind.SECONDARY,RoyalIcon.HISTORY){host.push(StudioReport(host,m,preview))},kit.spaced())
        }
    }
}
