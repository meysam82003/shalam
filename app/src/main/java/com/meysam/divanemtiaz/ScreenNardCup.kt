package com.meysam.divanemtiaz

import android.view.View
import android.view.Gravity

internal class NardCupList(host:MainActivity,private val rules:NardRules=NardRules()):PlayScreen(host) {
    override fun build():View {
        val cups=NardCups(host.repo.store)
        return scaffold("جام تخته نرد","میز دیجیتال یا داوری تختهٔ واقعی",
            bottom=kit.button("جام تازه",icon=RoyalIcon.PLUS) {
                Gate.open(this@NardCupList,"leagues",cups.ids.size+host.repo.leagues().size+SevenLeagues(host.repo.store).ids().size+HezarLeagues(host.repo.store).ids().size) {
                    host.push(NardDraw(host,rules.copy(practice=false)))
                }
            }) {
            if(cups.ids.isEmpty()) addView(kit.listRow(kit.iconChip(RoyalIcon.TROPHY),"دوره‌ای، حذفی یا چندگروهی",
                "از ۲ تا ۳۲ نفر یا تیم وارد کنید. هر میز از تاریخچه و جدول ادامه پیدا می‌کند."))
            for(id in cups.ids) {
                val c=runCatching { cups.read(id) }.getOrNull() ?: continue
                addView(kit.listRow(kit.iconChip(RoyalIcon.LEAGUE),c.title,
                    kit.n("${c.plan.format.title} • ${c.plan.count} شرکت‌کننده • ${c.games.size} میز آغازشده")) {
                    host.push(NardStandings(host,id))
                },kit.spaced())
            }
        }
    }
}

private class NardDraw(host:MainActivity,private var rules:NardRules):PlayScreen(host) {
    private var name="جام دوستان"
    private var count=4
    private var members=1
    private var format=CupFormat.LEAGUE
    private var groups=2
    private var advance=1
    private var returning=false
    private var third=true
    private var winsFirst=false
    private val names=mutableMapOf<Int,String>()
    private val roster=mutableMapOf<Pair<Int,Int>,String>()
    private fun team(i:Int)=names[i]?:kit.n((if(members==1) "بازیکن " else "تیم ")+(i+1))
    private fun player(i:Int,j:Int)=if(members==1) team(i) else roster[i to j]?:kit.n("نفر ${j+1} • تیم ${i+1}")
    private fun edit(before:String,title:String,max:Int=22,save:(String)->Unit) {
        kit.textPrompt(title,before) {
            val text=it.trim()
            if(text.isBlank() || text.length>max) kit.toast(kit.n("بین ۱ تا $max نویسه وارد کنید"))
            else { save(text); host.refresh() }
        }
    }
    private fun create() {
        val multi=format==CupFormat.GROUPS
        if(multi && count/groups<=advance) {
            kit.toast(kit.n("برای این صعود دست‌کم ${groups*(advance+1)} شرکت‌کننده لازم است"))
            return
        }
        val podium=third && format!=CupFormat.LEAGUE && (if(multi) groups*advance else count)>=4
        val plan=DivanCup(count,members,format,if(multi) groups else 1,if(multi) advance else 1,returning,podium,winsFirst)
        val people=List(count) { i -> CupEntry(team(i),List(members) { j -> player(i,j) }) }
        if(people.map { it.name }.distinct().size!=count || people.any { it.players.distinct().size!=members }) {
            kit.toast("نام تیم‌ها و نام اعضای هر تیم باید متفاوت باشد")
            return
        }
        fun draw() {
            if(host.current!==this) return
            val c=NardCup(name,plan,people.shuffled(),rules)
            NardCups(host.repo.store).create(c)
            host.replace(NardStandings(host,c.id))
        }
        if(multi) Gate.open(this,"cup.groups") { draw() } else draw()
    }
    override fun build():View=scaffold("قرعه‌کشی","قواعد با شروع جام ثابت می‌مانند",
        bottom=kit.button("قرعه و شروع جام",icon=RoyalIcon.TROPHY) { create() }) {
        addView(kit.listRow(kit.iconChip(RoyalIcon.EDIT),name,"تغییر نام جام") { edit(name,"نام جام",40) { name=it } })
        addView(kit.chipRail(CupFormat.values().map { f ->
            kit.chip(f.title+if(f==CupFormat.GROUPS && !ProState.access("cup.groups").allowed) " • Pro" else "",format==f) {
                format=f; host.refresh()
            }
        },format.ordinal))
        addView(kit.stepperRow("شرکت‌کنندگان",null,count,2,32,1) { count=it; host.refresh() })
        addView(kit.stepperRow("نفرات هر تیم","یک نفر برای جام انفرادی",members,1,5,1) { members=it; host.refresh() })
        if(format==CupFormat.GROUPS) {
            addView(kit.section("تعداد گروه"))
            addView(kit.chipRail(listOf(2,4,8).map { g -> kit.chip(kit.n(g),groups==g) { groups=g; host.refresh() } }))
            addView(kit.stepperRow("صعود از هر گروه",null,advance,1,2,1) { advance=it; host.refresh() })
        }
        addView(kit.section("فهرست قرعه",RoyalIcon.PLAYERS))
        addView(kit.grid(2,List(count) { i ->
            kit.vertical().apply {
                addView(kit.button(team(i),ButtonKind.SECONDARY,RoyalIcon.EDIT) { edit(team(i),"نام") { names[i]=it } })
                if(members>1) repeat(members) { j ->
                    addView(kit.button(player(i,j),ButtonKind.GHOST) { edit(player(i,j),"نام بازیکن") { roster[i to j]=it } })
                }
            }
        }))
        addView(kit.section("قواعد مسابقه",RoyalIcon.RULES))
        addView(kit.stepperRow("امتیاز پایان هر میز",null,rules.target,1,99,1) { rules=rules.copy(target=it) })
        addView(kit.switchRow("گونهٔ ایرانی","پرتاب دوباره پس از قرعه و توقف پس از زدن در خانه",rules.traditional) {
            rules=rules.copy(traditional=it,holdHomeHits=it,triple=!it); host.refresh()
        })
        addView(kit.switchRow("مارس اکبر سه‌امتیازی",null,rules.triple) { rules=rules.copy(triple=it) })
        addView(kit.switchRow("داو",if(rules.crawford) "با کرافورد" else "بدون کرافورد",rules.doubling) { rules=rules.copy(doubling=it) })
        addView(kit.switchRow("رفت و برگشت","مجموع برد میزها با تعویض رنگ",returning) { returning=it })
        if(format!=CupFormat.LEAGUE) {
            addView(kit.switchRow("رده‌بندی","در صورت حضور چهار تیم در مرحلهٔ حذفی",third) { third=it })
            addView(kit.text("در تساوی حذفی، نفر اول هر تیم یک میز تعیین‌کننده بازی می‌کند. در تعداد فرد، قرعهٔ استراحت خودکار است.",TextStyle.LABEL))
        }
        if(format!=CupFormat.KNOCKOUT) {
            addView(kit.switchRow("اولویت تعداد برد در تساوی","در حالت خاموش ابتدا تفاضل برد و باخت میزها ملاک است.",winsFirst) { winsFirst=it })
            addView(kit.text("برد ۳، مساوی ۱، باخت صفر. پس از بررسی تفاضل و تعداد برد، مجموع میزهای برده و سپس ترتیب قرعه ملاک است.",TextStyle.LABEL))
        }
    }
}

private class NardStandings(host:MainActivity,private val id:String):PlayScreen(host) {
    private val cups=NardCups(host.repo.store)
    private var page=0
    private var played=false
    private var open:String?=null
    private fun begin(b:CupBoard,mode:NardMode) {
        if(host.current!==this) return
        Gate.open(this,if(mode==NardMode.PAIR) "play.nard" else "referee.nard") {
            val game=cups.start(id,b.key,mode)
            open=null
            host.push(NardPlay(host,game))
        }
    }
    override fun build():View {
        val c=cups.read(id)
        val state=cups.state(c)
        fun team(i:Int)=c.entrants[i].name
        val matches=state.ties.filter { it.finished==played }
        val last=(matches.size-1).coerceAtLeast(0)/10
        page=page.coerceIn(0,last)
        return scaffold(c.title,kit.n("${c.plan.format.title} • تا ${c.rules.target} امتیاز • ${state.ties.count { it.finished }} رویارویی پایان‌یافته")) {
            state.champion?.let { winner ->
                addView(kit.panel(PanelStyle.SELECTED,12).apply {
                    addView(kit.text("قهرمان • "+team(winner),TextStyle.TITLE,Royal.goldLight,Gravity.CENTER))
                    state.runnerUp?.let { addView(kit.text("دوم • "+team(it),TextStyle.LABEL_BOLD)) }
                    state.bronze?.let { addView(kit.text("سوم • "+team(it),TextStyle.LABEL_BOLD)) }
                })
            }
            addView(kit.grid(2,listOf(false,true).map { done ->
                kit.button(if(done) "نتایج" else "میزهای باز",if(played==done) ButtonKind.SUCCESS else ButtonKind.SECONDARY) {
                    played=done; page=0; open=null; host.refresh()
                }
            }))
            if(last>0) addView(kit.grid(2,listOf(-1,1).map { step ->
                kit.button(if(step<0) "قبلی" else "بعدی",ButtonKind.GHOST) { page=(page+step).coerceIn(0,last);host.refresh() }
            }))
            for(m in matches.drop(page*10).take(10)) {
                val token=m.boards.first().key
                addView(kit.listRow(kit.iconChip(if(m.finished) RoyalIcon.TROPHY else RoyalIcon.PLAY),
                    team(m.a)+" • "+team(m.b),kit.n("${m.stage}   ${m.winsA} – ${m.winsB}")+
                        (m.winner?.let { "   برد "+team(it) }?:if(m.finished) "   مساوی" else "")) {
                    open=if(open==token) null else token; host.refresh()
                },kit.spaced(5))
                if(open==token) for(b in m.boards) {
                    val gid=c.games[b.key]
                    if(gid!=null) addView(nardRow(gid,NardBook(host.repo.store).read(gid)))
                    else {
                        val r=c.forBoard(b,NardMode.PAIR)
                        val leg=when { b.decider->"تعیین‌کننده"; b.leg==1->"برگشت"; c.plan.returning->"رفت"; else->"میز" }
                        addView(kit.text("$leg • ${r.first} و ${r.second}",TextStyle.LABEL_BOLD))
                        addView(kit.grid(2,listOf(
                            kit.button("بازی روی میز") { begin(b,NardMode.PAIR) },
                            kit.button("داوری",ButtonKind.SECONDARY) { begin(b,NardMode.REFEREE) }
                        )),kit.spaced())
                    }
                }
            }
            if(matches.isEmpty()) addView(kit.text(if(played) "هنوز رویارویی تمام نشده" else "همهٔ میزها پایان یافته‌اند"))
            state.tables.forEachIndexed { index,rows ->
                addView(kit.section(if(state.tables.size==1) "جدول زنده" else kit.n("گروه ${index+1}"),RoyalIcon.CHART))
                rows.forEachIndexed { rank,row ->
                    addView(kit.listRow(kit.iconChip(if(rank==0) RoyalIcon.CROWN else RoyalIcon.USER),
                        kit.n("${rank+1}   ${team(row.index)}   •   ${row.points} امتیاز"),
                        kit.n("${row.played} بازی   ${row.won} برد   ${row.drawn} مساوی   تفاضل ${row.diff}")))
                }
            }
        }
    }
}
