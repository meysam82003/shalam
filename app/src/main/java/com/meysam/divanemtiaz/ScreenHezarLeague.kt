package com.meysam.divanemtiaz

import android.view.View
import android.view.Gravity

internal class HezarLeagueList(host:MainActivity,private val rules:HezarLocalRules=HezarLocalRules()):PlayScreen(host) {
    override fun build():View {
        val cups=HezarLeagues(host.repo.store)
        return scaffold("جام هزارتایی","مسابقات انفرادی یا تیمی",
            bottom=kit.button("جام تازه",icon=RoyalIcon.PLUS) {
                Gate.open(this@HezarLeagueList,"leagues",cups.ids().size+SevenLeagues(host.repo.store).ids().size+host.repo.leagues().size+NardCups(host.repo.store).ids.size) {
                    host.push(HezarLeagueDraw(host,rules))
                }
            }) {
            for(id in cups.ids()) {
                val c=runCatching { cups.read(id) }.getOrNull() ?: continue
                addView(kit.listRow(kit.iconChip(RoyalIcon.TROPHY),c.title,
                    kit.n("${c.plan.format.title} • ${c.plan.count} شرکت‌کننده • ${c.games.size+c.manual.size} رویارویی آغازشده")) {
                    host.push(HezarLeagueStandings(host,id))
                },kit.spaced())
            }
            if(cups.ids().isEmpty()) addView(kit.text("هنوز جامی ایجاد نشده است."))
        }
    }
}

private class HezarLeagueDraw(host:MainActivity,private var rules:HezarLocalRules):PlayScreen(host) {
    private var title="جام دوستان"
    private var count=4
    private var members=1
    private var format=CupFormat.LEAGUE
    private var groups=2
    private var advance=1
    private var returning=false
    private var bronze=false
    private val entries=mutableMapOf<Int,String>()
    private val players=mutableMapOf<Pair<Int,Int>,String>()
    private fun name(i:Int)=entries[i]?:kit.n((if(members==1) "بازیکن " else "تیم ")+(i+1))
    private fun player(i:Int,j:Int)=if(members==1) name(i) else players[i to j]?:kit.n("تیم ${i+1} نفر ${j+1}")
    private fun edit(before:String,label:String,max:Int,save:(String)->Unit) {
        kit.textPrompt(label,before) {
            val text=it.trim()
            if(text.isBlank() || text.length>max) kit.toast(kit.n("نام باید بین ۱ تا $max نویسه باشد"))
            else { save(text);host.refresh() }
        }
    }
    private fun create() {
        val multi=format==CupFormat.GROUPS
        if(multi && count/groups<=advance) {
            kit.toast("برای این تعداد گروه و صعود، شرکت‌کنندگان بیشتری لازم است");return
        }
        val plan=DivanCup(count,1,format,if(multi) groups else 1,if(multi) advance else 1,
            returning,bronze && format!=CupFormat.LEAGUE && (if(multi) groups*advance else count)>=4)
        val people=List(count) { i -> CupEntry(name(i),List(members) { j -> player(i,j) }) }
        if(people.map { it.name }.distinct().size!=count || people.flatMap { it.players }.distinct().size!=count*members) {
            kit.toast("نام همهٔ شرکت‌کنندگان باید متفاوت باشد");return
        }
        if(rules.totalCards<members*12+1) {kit.toast("دسته برای پخش شش برگ به همه کافی نیست");return}
        fun draw() {
            if(host.current!==this) return
            val c=HezarLeague(title,plan,people.shuffled(),rules.copy(team=members>1))
            HezarLeagues(host.repo.store).create(c)
            host.replace(HezarLeagueStandings(host,c.id))
        }
        if(multi) Gate.open(this,"cup.groups") { draw() } else draw()
    }
    override fun build():View=scaffold("قرعه‌کشی","قواعد در تمام رویارویی‌ها یکسان است",
        bottom=kit.button("قرعه و شروع جام",icon=RoyalIcon.TROPHY) { create() }) {
        addView(kit.listRow(kit.iconChip(RoyalIcon.EDIT),title,"نام جام") { edit(title,"نام جام",40) { title=it } })
        addView(kit.chipRail(CupFormat.values().map { f ->
            kit.chip(f.title+if(f==CupFormat.GROUPS && !ProState.access("cup.groups").allowed) " • Pro" else "",format==f) {
                format=f;host.refresh()
            }
        },format.ordinal))
        addView(kit.stepperRow("شرکت‌کنندگان",null,count,2,32,1) { count=it;host.refresh() })
        addView(kit.stepperRow("نفرات هر تیم","یک نفر برای جام انفرادی",members,1,6,1) { members=it;host.refresh() })
        if(format==CupFormat.GROUPS) {
            addView(kit.chipRail(listOf(2,4,8).map { g -> kit.chip(kit.n("$g گروه"),groups==g) { groups=g;host.refresh() } }))
            addView(kit.stepperRow("صعود از هر گروه",null,advance,1,2,1) { advance=it })
        }
        for(i in 0 until count) {
            addView(kit.button(name(i),ButtonKind.SECONDARY,RoyalIcon.EDIT) { edit(name(i),"نام شرکت‌کننده",32) { entries[i]=it } })
            if(members>1) for(j in 0 until members)
                addView(kit.button(player(i,j),ButtonKind.GHOST) { edit(player(i,j),"نام بازیکن",32) { players[i to j]=it } })
        }
        addView(kit.section("قواعد مسابقه",RoyalIcon.RULES))
        addView(kit.stepperRow("دسته",null,rules.decks,1,4,1){rules=rules.copy(decks=it);host.refresh()})
        addView(kit.stepperRow("جوکر",null,rules.jokers,0,24,1){rules=rules.copy(jokers=it);host.refresh()})
        addView(kit.choiceRow("سهم بعدی",null,listOf(2 to "۲",4 to "۴",6 to "۶"),rules.packet){rules=rules.copy(packet=it);host.refresh()})
        addView(kit.choiceRow("پایان",null,listOf(0 to "امتیاز هدف",1 to "تعداد دور"),if(rules.roundLimit>0)1 else 0){rules=if(it==1)rules.copy(target=0,roundLimit=1)else rules.copy(target=1000,roundLimit=0);host.refresh()})
        if(rules.roundLimit>0)addView(kit.stepperRow("دور",null,rules.roundLimit,1,30,1){rules=rules.copy(roundLimit=it);host.refresh()})
        else addView(kit.stepperRow("هدف",null,rules.target,100,10000,100){rules=rules.copy(target=it);host.refresh()})
        addView(kit.text("تمام اعضای دو تیم هم‌زمان در یک میز بازی می‌کنند. در تساوی و پس از رأی داور، رویارویی بدون برنده نیازمند بازی تعیین‌کننده است.",TextStyle.LABEL))
        addView(kit.switchRow("رفت و برگشت","مجموع برد میزها با تعویض جایگاه",returning) { returning=it })
        if(format!=CupFormat.LEAGUE) addView(kit.switchRow("رده‌بندی","در صورت حضور چهار تیم",bronze) { bronze=it })
    }
}

private class HezarLeagueStandings(host:MainActivity,private val id:String):PlayScreen(host) {
    private val cups=HezarLeagues(host.repo.store)
    private val book=HezarBook(host.repo.store)
    private var played=false
    private var page=0
    private var open:String?=null
    private fun start(board:CupBoard,mode:String) {
        if(host.current!==this) return
        Gate.open(this,"play.hezar") {
            val m=cups.start(id,board.key,mode)
            if(m.roster.mode=="network") BoardNetwork.hezar(host,m) else host.push(HezarScreen(host,m))
        }
    }
    private fun startManual(board:CupBoard){
        Gate.open(this,GameType.HEZARTAII.key){
            cups.manualStart(id,board.key)
            host.push(HezarManualFixtureScreen(host,id,board.key))
        }
    }
    override fun build():View {
        val c=cups.read(id);val state=cups.state(c)
        val visible=state.ties.filter { it.finished==played }
        val last=(visible.size-1).coerceAtLeast(0)/10
        page=page.coerceIn(0,last)
        fun team(i:Int)=c.entrants[i].name
        return scaffold(c.title,kit.n("${c.plan.format.title} • ${state.ties.count { it.finished }} رویارویی پایان‌یافته")) {
            state.champion?.let { winner ->
                addView(kit.panel(PanelStyle.SELECTED,12).apply {
                    addView(kit.text("قهرمان • "+team(winner),TextStyle.TITLE,Royal.goldLight,Gravity.CENTER))
                    state.runnerUp?.let { addView(kit.text("دوم • "+team(it),TextStyle.LABEL_BOLD)) }
                    state.bronze?.let { addView(kit.text("سوم • "+team(it),TextStyle.LABEL_BOLD)) }
                })
            }
            addView(kit.grid(2,listOf(false,true).map { done ->
                kit.button(if(done) "نتایج" else "میزهای باز",if(played==done) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                    played=done;page=0;open=null;host.refresh()
                }
            }))
            if(last>0) addView(kit.grid(2,listOf(-1,1).map { step ->
                kit.button(if(step<0) "قبلی" else "بعدی",ButtonKind.GHOST) { page=(page+step).coerceIn(0,last);host.refresh() }
            }))
            for(tie in visible.drop(page*10).take(10)) {
                val token=tie.boards.first().key
                addView(kit.listRow(kit.iconChip(if(tie.finished) RoyalIcon.TROPHY else RoyalIcon.PLAY),
                    team(tie.a)+" • "+team(tie.b),kit.n("${tie.stage} • ${tie.winsA} – ${tie.winsB}")) {
                    open=if(open==token) null else token;host.refresh()
                })
                if(open==token) for(b in tie.boards) {
                    val ids=c.games[b.key].orEmpty()
                    val leg=when { b.decider -> "تعیین‌کننده"; b.leg==1 -> "برگشت"; c.plan.returning -> "رفت";else->"میز" }
                    addView(kit.text("$leg • "+c.names(b).joinToString(" و "),TextStyle.LABEL_BOLD))
                    for(gid in ids) {
                        val r=book.result(gid)
                        if(r!=null) addView(hezarResultRow(r))
                        else book.read(gid)?.let { addView(hezarRow(it)) }
                    }
                    val result=ids.lastOrNull()?.let { book.result(it) }
                    val physical=c.manual[b.key].orEmpty()
                    val roster=c.forBoard(b,"local")
                    physical.forEach { attempt->
                        val status=attempt.evaluate(roster)
                        addView(kit.text(kit.n("داوری حضوری • "+status.sides.joinToString(" – ")+" • "+if(status.complete)"پایان" else "ادامه")))
                    }
                    if(physical.isNotEmpty()){
                        val status=physical.last().evaluate(roster)
                        if(!status.complete || status.winner==null)
                            addView(kit.button(if(status.complete)"داوری بازی تعیین‌کننده" else "ادامه داوری حضوری",ButtonKind.SECONDARY){startManual(b)})
                    }else if(ids.isEmpty() || result!=null && result.winners.size!=1) {
                        addView(kit.button("بازی روی میز") { start(b,"local") })
                        if(BoardNetwork.available()) addView(kit.button("ساخت اتاق محلی",ButtonKind.SECONDARY) { start(b,"network") })
                        if(ids.isEmpty()) addView(kit.button("داوری حضوری",ButtonKind.SECONDARY) { startManual(b) })
                    }
                }
            }
            if(visible.isEmpty()) addView(kit.text(if(played) "هنوز رویارویی پایان نیافته" else "میز بازی باقی نمانده"))
            state.tables.forEachIndexed { index,rows ->
                addView(kit.section(if(state.tables.size==1) "جدول زنده" else kit.n("گروه ${index+1}"),RoyalIcon.CHART))
                rows.forEachIndexed { rank,row ->
                    addView(kit.listRow(kit.iconChip(if(rank==0) RoyalIcon.CROWN else RoyalIcon.USER),
                        kit.n("${rank+1} ${team(row.index)} • ${row.points} امتیاز"),
                        kit.n("${row.played} بازی • ${row.won} برد • تفاضل ${row.diff}")))
                }
            }
        }
    }
}


/** Referee-only physical round ledger; no generated or simulated card result. */
internal class HezarManualFixtureScreen(host:MainActivity,private val cupId:String,private val key:String):PlayScreen(host){
    private val cups=HezarLeagues(host.repo.store)
    private var draft=mutableMapOf<Int,Int>()
    override fun build():View{
        val cup=cups.read(cupId);val board=cups.state(cup).boards.single{it.key==key}
        val roster=cup.forBoard(board,"local");val m=cup.manual.getValue(key).last();val outcome=m.evaluate(roster)
        val max=roster.rules.decks*400+roster.rules.jokers*40
        fun save(next:HezarManualLedger){
            runCatching{cups.manualUpdate(cupId,key,m,next)}.onSuccess{draft.clear();host.refresh()}
                .onFailure{kit.toast("ثبت ممکن نیست؛ مجموع ورق‌ها و امتیازها را بررسی کنید.")}
        }
        return scaffold("داوری هزارتایی",cup.title){
            addView(kit.grid(2,listOf(board.home,board.away).mapIndexed{i,team->
                kit.panel(PanelStyle.SELECTED,10).apply{
                    addView(kit.text(cup.entrants[team].name,TextStyle.HEADING))
                    addView(kit.text(kit.n(outcome.sides[i]),TextStyle.TITLE,Royal.goldLight))
                }
            }))
            addView(kit.text(kit.n("دورهای ثبت‌شده: "+m.rows.size)))
            for((i,row) in m.rows.withIndex()){
                addView(kit.section(kit.n("دور "+(i+1))))
                row.forEachIndexed{j,v->addView(kit.text(kit.n(roster.names[j]+": "+v)))}
            }
            if(outcome.complete){
                addView(kit.text(outcome.winner?.let{"برنده: "+cup.entrants[if(it==0)board.home else board.away].name}?:"نتیجهٔ مشترک؛ رویارویی تعیین‌کننده لازم است.",TextStyle.HEADING))
                addView(kit.button("بازگشت به جام"){host.pop()})
            }else if(outcome.tie){
                addView(kit.text("تساوی؛ تا تصمیم صریح داور دور تازه آغاز نمی‌شود.",TextStyle.HEADING))
                addView(kit.button("دور اضافه"){kit.confirm("تصمیم داور","یک دور اضافه انجام شود؟"){save(m.rule(roster,true))}})
                addView(kit.button("ثبت مساوی",ButtonKind.SECONDARY){kit.confirm("تصمیم داور","نتیجه با برندهٔ مشترک ثبت شود؟"){save(m.rule(roster,false))}})
            }else{
                addView(kit.section("امتیاز پایان دست",RoyalIcon.TROPHY))
                addView(kit.text("فقط ورق‌های باقی‌ماندهٔ جلوی هر بازیکن. اگر هیچ سری ندارد، ۵۰− ثبت کنید."))
                for(i in roster.names.indices){
                    addView(kit.button(roster.names[i]+" • "+(draft[i]?.let{kit.n(it)}?:"وارد نشده"),ButtonKind.SECONDARY){
                        kit.numberPrompt(roster.names[i],draft[i]?:-50,true,"۵۰− یا مضربی از پنج"){n->
                            if(n!=-50 && (n !in 5..max||n%5!=0))kit.toast("عدد مطابق قواعد امتیازدهی نیست")
                            else{draft[i]=n;host.refresh()}
                        }
                    })
                }
                addView(kit.button("ثبت دست"){
                    if(draft.size!=roster.names.size){kit.toast("امتیاز تمام بازیکنان را وارد کنید");return@button}
                    val next=runCatching{m.append(roster,List(roster.names.size){draft.getValue(it)})}.getOrNull()
                    if(next==null)kit.toast("مجموع امتیاز این دست از دسته‌های بازی بیشتر است")
                    else kit.confirm("ثبت امتیاز","امتیاز همهٔ بازیکنان بررسی و تأیید شده است؟"){save(next)}
                })
            }
        }
    }
}


internal fun Screen.hezarManualRow(report:HezarPhysicalReport):View =
    kit.listRow(kit.iconChip(if(report.outcome.complete)RoyalIcon.TROPHY else RoyalIcon.PLAY),"هزارتایی • داوری جام",
        kit.n(report.title+" • "+report.outcome.sides.joinToString(" – "))){
        if(!report.outcome.complete)host.push(HezarManualFixtureScreen(host,report.cupId,report.fixture))
        else kit.dialog("نتیجهٔ داوری",kit.n(report.ledger.rows.mapIndexed{i,row->
            "دور "+(i+1)+" • "+row.mapIndexed{j,n->report.roster.names[j]+": "+n}.joinToString("، ")
        }.joinToString("\n")),actions=listOf(DialogAction("بستن"))).show()
    }
