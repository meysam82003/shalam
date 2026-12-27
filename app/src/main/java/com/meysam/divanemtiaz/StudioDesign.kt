package com.meysam.divanemtiaz

import android.animation.ValueAnimator
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.os.Build

internal fun Screen.motionAllowed()=settings.general.animations && if(Build.VERSION.SDK_INT>=26)ValueAnimator.areAnimatorsEnabled()
    else android.provider.Settings.Global.getFloat(host.contentResolver,"animator_duration_scale",1f)>0f

internal fun Screen.revealStudio(v:View,delay:Int=0,zoom:Boolean=false){
    if(!motionAllowed())return
    v.alpha=0f
    if(zoom){v.scaleX=.87f;v.scaleY=.87f}else v.translationY=kit.dpf(15f)
    v.animate().translationY(0f).scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(delay.coerceIn(0,450).toLong())
        .setDuration(if(zoom)660 else 420).setInterpolator(Motion.EASE_OUT).start()
}
internal fun Screen.pick(title:String,items:List<String>,selected:Int=-1,act:(Int)->Unit){
    if(items.isEmpty()){kit.toast("گزینه‌ای برای انتخاب نیست");return}
    lateinit var dlg:android.app.Dialog
    val choices=kit.vertical().apply{
        items.forEachIndexed{i,name->
            addView(kit.button(kit.n(name),if(i==selected)ButtonKind.SUCCESS else ButtonKind.SECONDARY,height=46){
                dlg.dismiss();act(i)
            },kit.spaced(4))
        }
    }
    dlg=kit.dialog(title,body=choices,actions=listOf(DialogAction("بستن")))
    dlg.show()
}
internal fun Screen.number(title:String,n:Double,change:(Double)->Unit){
    kit.textPrompt(title,kit.n(n.printed())){ s->
        val a=s.studioNumber()
        if(a==null)kit.toast("عدد مثبت یا منفی معتبر بنویسید")else change(a)
    }
}
internal fun Screen.pair(label:String,value:String,act:()->Unit)=kit.listRow(kit.iconChip(RoyalIcon.EDIT,32),label,kit.n(value),onClick=act)
internal fun <T>List<T>.changed(i:Int,v:T)=toMutableList().apply{set(i,v)}.toList()
internal fun Screen.hint(s:String,ink:Int=Royal.muted)=kit.text(kit.n(s),TextStyle.LABEL,ink,Gravity.CENTER).apply {setPadding(0,kit.dp(5),0,kit.dp(5))}
internal fun Screen.choices(title:String,values:List<String>,selected:Int,action:(Int)->Unit)=
    pair(title,values.getOrElse(selected){"انتخاب"}){pick(title,values,selected,action)}

internal class StudioDesign(host:MainActivity,private var d:GameDefinition,private val id:String?=null):PlayScreen(host){
    override val adTarget get()="builder"
    private var tab=0
    private var index=-1
    private var animate=true
    private var advanced=false
    private val book=StudioBook(host.repo.store)
    private fun set(next:GameDefinition){d=next;host.refresh()}
    private fun go(page:Int,pos:Int=-1){tab=page;index=pos;animate=true;host.refreshScore()}
    override fun onBack():Boolean{
        when{index>=0->go(tab);tab!=0->go(0);advanced->{advanced=false;go(0)};else->return false}
        return true
    }
    private fun runDesign(save:Boolean){
        d.party?.issue(d)?.let{kit.toast(it);return}
        if(runCatching{d.validate()}.isFailure){kit.toast("نام‌ها، محدودهٔ شاخص‌ها، شرط‌ها و مراحل فعال را بررسی کنید.");return}
        authorizeTemplate(id){pro->
            if(!save)host.push(StudioSetup(host,d,id,true))
            else{
                book.save(d,id,pro)
                kit.toast("طرح ذخیره شد")
                host.pop()
            }
        }
    }
    override fun build():View {
        val titles=listOf("بازی","امتیازها","مراحل","قوانین","مرور")
        val simple=!advanced && index<0 && tab==0
        return scaffold("طراحی بازی",kit.n(if(simple)"شروع • "+d.name else "${tab+1} از ۵ • "+d.name),bottom=when{
            index>=0->kit.button("بازگشت به "+titles[tab],icon=RoyalIcon.CHECK){go(tab)}
            tab==4->kit.grid(2,listOf(kit.button("ذخیرهٔ بازی",icon=RoyalIcon.SAVE){runDesign(true)},kit.button("اجرای آزمایشی",ButtonKind.SECONDARY){runDesign(false)}))
            simple->kit.button("مرور و آزمایش",icon=RoyalIcon.NEXT){go(4)}
            else->kit.button("بعدی • "+titles[tab+1],icon=RoyalIcon.NEXT){go(tab+1)}
        }){
            if(simple){
                addView(kit.grid(2,listOf(kit.button("آزمایش",ButtonKind.SUCCESS,height=42){runDesign(false)},
                    if(d.scored)kit.button("قوانین",ButtonKind.CHIP,height=42){advanced=true;go(3)}
                    else kit.button("زمان و مراحل",ButtonKind.CHIP,height=42){advanced=true;go(2)})))
            }else addView(kit.grid(3,titles.mapIndexed{i,t->kit.button(t,if(i==tab)ButtonKind.PRIMARY else ButtonKind.CHIP,height=42){go(i)}}+
                kit.button("آزمایش",ButtonKind.SUCCESS,height=42){runDesign(false)},4))
            val block=kit.panel(PanelStyle.RAISED,12)
            addView(block,kit.spaced(10))
            with(block){
                when(tab){
                    0->basics()
                    1->if(index<0)metricList() else metric(d.metrics[index])
                    2->if(index<0)stageList() else stage(d.stages[index])
                    3->if(index<0)ruleList() else rule(d.rules[index])
                    4->{
                        addView(kit.section(d.name,RoyalIcon.CROWN))
                        addView(hint(d.description))
                        addView(hint("${d.players} • ${d.mode.fa}"+if(d.scored)" • "+d.policy.fa else " • بدون امتیاز"))
                        d.party?.let{p->
                            addView(hint(p.purpose.fa+" • "+p.order.fa,Royal.ivory))
                            if(p.purpose==DrawPurpose.PLAY)p.decks.forEach{b->
                                addView(hint(b.name+" • "+b.cards.size+" کارت • "+b.replies.joinToString("، "){it.name+" ← "+it.kind.fa+if(it.kind==ResultKind.SCORE)" "+it.amount.printed() else ""}))
                            }
                            p.issue(d)?.let{addView(hint(it,Royal.crimsonLight))}
                        }
                        d.stages.forEachIndexed{i,s->
                            addView(kit.section(kit.n("${i+1} • "+s.name)))
                            addView(hint(if(s.rounds==0)"دور آزاد" else "${s.rounds} دور"))
                            d.rules.filter{it.enabled && it.stage in listOf(-1,i)}.forEach{addView(hint(summary(it),Royal.ivory))}
                        }
                        d.warnings().forEach{addView(hint(it,Royal.crimsonLight))}
                    }
                }
            }
            if(animate){revealStudio(block);animate=false}
        }
    }
    private fun LinearLayout.basics(){
        if(!advanced){
            addView(kit.section("چه بازی‌ای می‌سازی؟",RoyalIcon.STAR))
            addView(kit.grid(2,listOf("امتیازی","دورهمی").mapIndexed{i,t->
                kit.button(t,if((d.party!=null)==(i==1))ButtonKind.PRIMARY else ButtonKind.SECONDARY){
                    if((d.party!=null)!=(i==1))kit.confirm("تغییر روش بازی","کارت‌ها و قوانین این پیش‌نویس از نو تنظیم می‌شوند.","ادامه"){
                        set((if(i==1)freshParty() else GameDefinition()).copy(name=d.name,players=d.players,mode=d.mode))
                    }
                }
            }))
        }
        addView(pair("نام بازی",d.name){kit.textPrompt("نام بازی",d.name){set(d.copy(name=it.take(60)))}})
        addView(pair("معرفی کوتاه",d.description){kit.textPrompt("روش بازی",d.description){set(d.copy(description=it.take(160)))}})
        addView(pair("دسته",d.category){kit.textPrompt("دسته",d.category){set(d.copy(category=it.take(60)))}})
        addView(choices("رقابت",listOf("ترکیبی","انفرادی","تیمی"),d.mode.ordinal){set(d.copy(mode=Subject.values()[it]))})
        addView(kit.stepperRow("تعداد اولیه",null,d.players,2,24,1){d=d.copy(players=it)})
        if(d.party!=null)addView(partyOptions(d,::set))
        if(!advanced){
            if(d.party==null && d.rules.size<=1){
                val r=d.rules.firstOrNull()
                if(r==null || (r.condition.children.isEmpty() && r.condition.metric==0 && r.condition.scope==Window.VALUE && r.at==CheckAt.MOVE && r.condition.op==TestOp.GE && r.action in listOf(Effect.WIN,Effect.LOSE))){
                    val a=r?.condition?.a?:500.0
                    addView(choices("چه کسی بازی را تمام می‌کند؟",listOf("اولین نفر به سقف برسد می‌بازد","اولین نفر به هدف برسد می‌برد","خودم پایان را می‌زنم"),when(r?.action){Effect.WIN->1;Effect.LOSE->0;else->2}){
                        val title=if(it==1)"هدف برد" else "سقف باخت"
                        set(d.copy(rules=if(it==2)emptyList() else listOf(RuleDefinition(title,ConditionGroup(a=a),action=if(it==1)Effect.WIN else Effect.LOSE)),high=it!=0,
                            description=when(it){0->"اولین نفر به سقف برسد می‌بازد";1->"اولین نفر به هدف برسد می‌برد";else->"پایان به انتخاب داور"}))
                    })
                    if(r!=null)addView(pair("چند امتیاز؟",a.printed()){number("امتیاز هدف",a){set(d.copy(rules=listOf(r.copy(condition=r.condition.copy(a=it))),description=if(r.action==Effect.WIN)"رسیدن به هدف برد است" else "رسیدن به سقف باخت است"))}})
                }
            }
            addView(kit.stepperRow("چند نوبت در مرحلهٔ اول؟","صفر یعنی تا وقتی خودتان پایان را بزنید یا قانون فعال شود.",d.stages.first().rounds,0,999,1){d=d.copy(stages=d.stages.changed(0,d.stages.first().copy(rounds=it)))})
            addView(kit.button("تنظیمات پیشرفته",ButtonKind.SECONDARY,RoyalIcon.SLIDERS){advanced=true;host.refreshScore()})
            addView(hint("برای زمان‌سنج، چند مرحله، حذف و قانون‌های ترکیبی وارد تنظیمات پیشرفته شوید."))
            return
        }
        addView(kit.button("بازگشت به طراحی ساده",ButtonKind.GHOST){advanced=false;host.refreshScore()})
        addView(choices("اگر چند نفر با هم باختند",Policy.values().map{it.fa},d.policy.ordinal){set(d.copy(policy=Policy.values()[it]))})
        addView(kit.switchRow("امتیاز بیشتر بهتر است","رتبه‌بندی مستقل از قانون باخت",d.high){d=d.copy(high=it)})
        addView(hint("در یک ثبت، قانون بالاتر اولویت دارد. حذف مستقل از پایان بازی است."))
        if(d.party!=null)return
        addView(kit.section("کارت‌های سؤال و مأموریت"))
        d.prompts.forEachIndexed{i,p->addView(kit.button(p,ButtonKind.GHOST){kit.textPrompt("ویرایش • برای حذف خط تیره بنویسید",p){
            set(d.copy(prompts=if(it=="-")d.prompts.filterIndexed{j,_->i!=j} else d.prompts.changed(i,it.take(180))))
        }})}
        if(d.prompts.size<100)addView(kit.button("افزودن کارت",ButtonKind.SECONDARY,RoyalIcon.PLUS){kit.textPrompt("پرسش یا مأموریت",""){set(d.copy(prompts=d.prompts+it.take(180)))}})
    }
    private fun LinearLayout.metricList(){
        if(!d.scored){addView(hint("این بازی بدون امتیاز است. برای ثبت امتیاز به بخش بازی بروید."));return}
        addView(hint("اولین شاخص برای رتبه‌بندی است. هر شاخص قانون جداگانه می‌پذیرد."))
        d.metrics.forEachIndexed{i,m->addView(pair(m.name,"${m.aggregate.fa} • شروع ${m.initial.printed()} • گام ${m.step.printed()}"){go(1,i)})}
        if(d.metrics.size<16)addView(kit.button("افزودن شاخص",icon=RoyalIcon.PLUS){
            d=d.copy(metrics=d.metrics+MetricDefinition(kit.n("شاخص ${d.metrics.size+1}"),role=RoleStat.OTHER));go(1,d.metrics.lastIndex)
        })
    }
    private fun LinearLayout.metric(m:MetricDefinition){
        fun update(n:MetricDefinition)=set(d.copy(metrics=d.metrics.changed(index,n)))
        fun num(t:String,v:Double,f:(Double)->MetricDefinition){addView(pair(t,v.printed()){number(t,v){update(f(it))}})}
        addView(pair("عنوان شاخص",m.name){kit.textPrompt("نام شاخص",m.name){update(m.copy(name=it.take(60)))}})
        addView(choices("کاربرد در گزارش",RoleStat.values().map{it.fa},m.role.ordinal){update(m.copy(role=RoleStat.values()[it]))})
        addView(choices("نوع",MetricType.values().map{it.fa},m.type.ordinal){update(m.copy(type=MetricType.values()[it]))})
        addView(pair("واحد",m.unit.ifBlank{"بدون واحد"}){kit.textPrompt("واحد • خط تیره برای حذف",m.unit){update(m.copy(unit=if(it=="-")"" else it.take(20)))}})
        num("مقدار اولیه",m.initial){m.copy(initial=it)}
        num("گام مثبت یا منفی",m.step){m.copy(step=it)}
        num("حداقل",m.min){m.copy(min=it)}
        num("حداکثر",m.max){m.copy(max=it)}
        num("ضریب شاخص",m.factor){m.copy(factor=it)}
        addView(choices("محاسبهٔ حرکت",Scoring.values().map{it.fa},m.formula.ordinal){update(m.copy(formula=Scoring.values()[it]))})
        if(m.formula in listOf(Scoring.TIMES,Scoring.PLUS))addView(choices("شاخص مبنا",d.metrics.map{it.name},m.source){update(m.copy(source=it))})
        addView(choices("تجمیع",Aggregate.values().map{it.fa},m.aggregate.ordinal){update(m.copy(aggregate=Aggregate.values()[it]))})
        addView(choices("ثبت برای",Subject.values().map{it.fa},m.subject.ordinal){update(m.copy(subject=Subject.values()[it]))})
        addView(choices("امتیاز تیم",listOf("مستقل")+Aggregate.values().map{it.fa+" اعضا"},(m.teamMode?.ordinal?:-1)+1){update(m.copy(teamMode=Aggregate.values().getOrNull(it-1)))})
        addView(kit.switchRow("شروع دوباره در هر دور",null,m.reset){update(m.copy(reset=it))})
        addView(kit.switchRow("پنهان در میز","قابل مشاهده در گزارش داور",m.hidden){update(m.copy(hidden=it))})
        if(index>0)addView(kit.button("حذف شاخص",ButtonKind.DANGER){
            if(d.party?.decks?.any{b->b.replies.any{it.kind==ResultKind.SCORE && it.metric==index}}==true){
                kit.toast("اول نتیجهٔ دکمه‌های این امتیاز را در دستهٔ کارت تغییر دهید.");return@button
            }
            if(d.rules.any{r->r.target==index||r.condition.leaves().any{it.metric==index}} || d.metrics.any{it.source==index}){
                kit.toast("ابتدا پیوند این شاخص را از قوانین و فرمول‌ها بردارید");return@button
            }
            fun shift(i:Int)=if(i>index)i-1 else i
            fun fix(c:ConditionGroup):ConditionGroup=c.copy(metric=shift(c.metric),children=c.children.map{fix(it)})
            d=d.copy(metrics=d.metrics.filterIndexed{i,_->i!=index}.map{it.copy(source=shift(it.source))},
                stages=d.stages.map{it.copy(inactive=(it.inactive-index).map(::shift))},
                party=d.party?.let{p->p.copy(decks=p.decks.map{b->b.copy(replies=b.replies.map{it.copy(metric=shift(it.metric))})})},
                rules=d.rules.map{it.copy(target=shift(it.target),condition=fix(it.condition))})
            go(1)
        })
    }
    private fun LinearLayout.stageList(){
        d.stages.forEachIndexed{i,s->addView(pair(s.name,"${s.rounds} دور • ${s.seconds} ثانیه"){go(2,i)})}
        if(d.stages.size<16)addView(kit.button("مرحلهٔ تازه",icon=RoyalIcon.PLUS){
            d=d.copy(stages=d.stages+StageDefinition(kit.n("مرحلهٔ ${d.stages.size+1}")));go(2,d.stages.lastIndex)
        })
    }
    private fun LinearLayout.stage(s:StageDefinition){
        fun update(n:StageDefinition)=set(d.copy(stages=d.stages.changed(index,n)))
        addView(pair("نام مرحله",s.name){kit.textPrompt("نام مرحله",s.name){update(s.copy(name=it.take(60)))}})
        addView(hint("صفر یعنی بدون محدودیت. انتقال زودهنگام را در بخش قوانین بسازید."))
        addView(pair("تعداد دور",s.rounds.toString()){kit.numberPrompt("بین صفر و ۹۹۹",s.rounds,false){update(s.copy(rounds=it.coerceIn(0,999)))}})
        addView(pair("مهلت به ثانیه",s.seconds.toString()){kit.numberPrompt("حداکثر یک روز",s.seconds,false){update(s.copy(seconds=it.coerceIn(0,86400)))}})
        if(d.scored){
        addView(kit.switchRow("انتقال مقدار جاری","جمع کل همیشه محفوظ است",s.carry){update(s.copy(carry=it))})
        addView(pair("شروع امتیاز مرحله",s.start.printed()){number("مقدار اولیه",s.start){update(s.copy(start=it))}})
        addView(pair("افزودهٔ هر جریمه",s.penalty.printed()){number("جریمهٔ مرحله",s.penalty){update(s.copy(penalty=it))}})
        addView(kit.switchRow("مرگ ناگهانی","اولین پیشتاز مستقل برنده است",s.sudden){update(s.copy(sudden=it))})
        addView(kit.section("شاخص‌های فعال"))
        d.metrics.forEachIndexed{i,m->addView(kit.switchRow(m.name,null,i !in s.inactive){on->update(s.copy(inactive=if(on)s.inactive-i else s.inactive+i))})}
        }
        if(d.stages.size>1)addView(kit.button("حذف مرحله",ButtonKind.DANGER){
            if(d.rules.any{it.stage==index} || d.party?.decks?.any{it.stage==index}==true)kit.toast("ابتدا کارت‌ها و قوانین وابسته به این مرحله را تغییر دهید")
            else{d=d.copy(party=d.party?.let{p->p.copy(decks=p.decks.map{if(it.stage>index)it.copy(stage=it.stage-1) else it})},stages=d.stages.filterIndexed{i,_->i!=index},rules=d.rules.map{if(it.stage>index)it.copy(stage=it.stage-1) else it});go(2)}
        })
    }
    private fun summary(r:RuleDefinition)="اگر "+r.condition.describe(d)+"، آنگاه "+r.action.fa+" • "+r.at.fa
    private fun LinearLayout.ruleList(){
        if(!d.scored){addView(hint("نتیجهٔ هر کارت را در دستهٔ خودش انتخاب کنید. برای قانون عددی، امتیاز و جریمه را در بخش بازی روشن کنید."));return}
        addView(hint("اولویت از بالا به پایین است. برای جابه‌جایی، قانون را یک ردیف بالا ببرید."))
        d.rules.forEachIndexed{i,r->
            addView(kit.panel(PanelStyle.FLAT,10).apply{
                addView(kit.switchRow(kit.n("${i+1} • "+r.name),null,r.enabled){set(d.copy(rules=d.rules.changed(i,r.copy(enabled=it))))})
                addView(hint(summary(r),Royal.ivory))
                addView(kit.grid(2,listOf(kit.button("ویرایش",ButtonKind.SECONDARY,RoyalIcon.EDIT){go(3,i)},
                    kit.button("اولویت بالاتر",ButtonKind.GHOST){
                        if(i>0)set(d.copy(rules=d.rules.changed(i,d.rules[i-1]).changed(i-1,r)))
                    })))
            },kit.spaced())
        }
        if(d.rules.size<48)addView(kit.button("قانون تازه",icon=RoyalIcon.PLUS){
            d=d.copy(rules=d.rules+RuleDefinition(kit.n("قانون ${d.rules.size+1}")));go(3,d.rules.lastIndex)
        },kit.spaced())
    }
    private fun LinearLayout.rule(r:RuleDefinition){
        fun update(n:RuleDefinition)=set(d.copy(rules=d.rules.changed(index,n)))
        addView(pair("نام قانون",r.name){kit.textPrompt("نام قانون",r.name){update(r.copy(name=it.take(60)))}})
        addView(choices("زمان بررسی",CheckAt.values().map{it.fa},r.at.ordinal){update(r.copy(at=CheckAt.values()[it]))})
        addView(choices("مرحله",listOf("تمام مراحل")+d.stages.map{it.name},r.stage+1){update(r.copy(stage=it-1))})
        addView(choices("اعمال روی",listOf("طرف‌های مسابقه","بازیکنان","تیم‌ها"),r.subject.ordinal){update(r.copy(subject=Subject.values()[it]))})
        addView(kit.section("اگر",RoyalIcon.SLIDERS))
        addView(node(r.condition,0){update(r.copy(condition=it))})
        addView(kit.section("آنگاه",RoyalIcon.FLAG))
        addView(choices("نتیجه",Effect.values().map{it.fa},r.action.ordinal){update(r.copy(action=Effect.values()[it]))})
        if(r.action==Effect.BONUS){
            addView(choices("شاخص مقصد",d.metrics.map{it.name},r.target){update(r.copy(target=it))})
            addView(pair("تغییر • یک بار در مرحله",r.amount.printed()){number("مقدار تغییر",r.amount){update(r.copy(amount=it))}})
        }
        addView(hint(summary(r),Royal.turquoiseLight))
        addView(kit.button("حذف قانون",ButtonKind.DANGER){d=d.copy(rules=d.rules.filterIndexed{i,_->i!=index});go(3)})
    }
    private fun node(n:ConditionGroup,depth:Int,save:(ConditionGroup)->Unit):View=kit.panel(if(depth%2==0)PanelStyle.SELECTED else PanelStyle.FLAT,6).apply{
        if(n.children.isEmpty()){
            addView(choices("شاخص",d.metrics.map{it.name},n.metric){save(n.copy(metric=it))})
            addView(choices("دامنه",Window.values().map{it.fa},n.scope.ordinal){save(n.copy(scope=Window.values()[it]))})
            if(n.scope!=Window.TOP && n.scope!=Window.LOW){
                addView(choices("مقایسه",TestOp.values().map{it.fa},n.op.ordinal){save(n.copy(op=TestOp.values()[it]))})
                addView(pair("آستانه",n.a.printed()){number("آستانه",n.a){save(n.copy(a=it))}})
                if(n.op==TestOp.BETWEEN)addView(pair("تا",n.b.printed()){number("حد بالا",n.b){save(n.copy(b=it))}})
            }
            if(depth<5)addView(kit.button("گروه‌بندی",ButtonKind.SECONDARY,RoyalIcon.PLUS){
                save(ConditionGroup(children=listOf(n,ConditionGroup())))
            })
        }else{
            addView(choices("ترکیب",listOf("همه • و","حداقل یکی • یا","نقیض همه"),n.join.ordinal){save(n.copy(join=Join.values()[it]))})
            n.children.forEachIndexed{i,c->
                addView(node(c,depth+1){save(n.copy(children=n.children.changed(i,it)))},kit.spaced())
                addView(kit.button("برداشتن شرط "+kit.n(i+1),ButtonKind.GHOST){
                    save(if(n.children.size==1)c else n.copy(children=n.children.filterIndexed{j,_->i!=j}))
                })
            }
            if(n.children.size<12)addView(kit.button("افزودن شرط",ButtonKind.SECONDARY,RoyalIcon.PLUS){save(n.copy(children=n.children+ConditionGroup()))})
        }
    }
}
