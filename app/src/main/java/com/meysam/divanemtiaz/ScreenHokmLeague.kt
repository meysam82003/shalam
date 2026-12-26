package com.meysam.divanemtiaz

import android.view.View

internal fun Screen.hokmSettings(initial:TableRules,save:(TableRules)->Unit):View=kit.vertical().apply {
    var rules=initial
    val note=kit.text(kit.n(hokmLimit(rules)),TextStyle.LABEL,Royal.goldLight)
    fun update(next:TableRules) {
        rules=next
        note.text=kit.n(hokmLimit(next))
        save(next)
    }
    addView(kit.stepperRow("امتیاز پایان",null,rules.hokmTarget,1,21,1){update(rules.copy(hokmTarget=it))})
    addView(kit.stepperRow("کوت","حریف هیچ دستی نگرفته",rules.sweep,1,7,1){update(rules.copy(sweep=it))})
    addView(kit.stepperRow("پرکوت","تیم حاکم هیچ دستی نگرفته",rules.reverseSweep,1,7,1){update(rules.copy(reverseSweep=it))})
    addView(kit.switchRow("باخت با عبور از هدف","مثلاً در بازی تا ۷، امتیاز ۸ یا ۹ باخت است.",rules.exactHokm){
        update(rules.copy(exactHokm=it))
    })
    addView(note,kit.spaced())
}

internal fun MainActivity.leagueCount()=repo.leagues().size+DoloLeagues(repo.store).ids().size+
    HezarLeagues(repo.store).ids().size+HokmLeagues(repo.store).ids().size

internal class HokmLeagueSetup(host:MainActivity,initialTitle:String=""):PlayScreen(host) {
    private var title=initialTitle.ifBlank { "لیگ حکم" }
    private var count=4
    private var rules=TableRules(TableGame.HOKM)
    private val teams=MutableList(16) { i ->
        CupEntry(kit.n("تیم ${i+1}"),List(2) { kit.n("بازیکن ${2*i+it+1}") })
    }
    private fun edit(label:String,current:String,apply:(String)->Unit) {
        kit.textPrompt(label,current) { raw ->
            val value=raw.trim()
            if(value.length !in 1..40)kit.toast("نام معتبر وارد کنید")
            else { apply(value); host.refresh() }
        }
    }
    override fun build():View=scaffold("لیگ حکم","دوره‌ای • تیم‌های دونفره",
        bottom=kit.button("ساخت لیگ",icon=RoyalIcon.LEAGUE) {
            Gate.open(this@HokmLeagueSetup,"leagues",host.leagueCount()) {
                val league=runCatching { HokmLeague(title,teams.take(count),rules) }.getOrNull()
                if(league==null)kit.toast("نام تیم‌ها و بازیکنان نباید خالی یا تکراری باشد.")
                else {
                    HokmLeagues(host.repo.store).create(league)
                    host.pop()
                    host.replace(HokmLeagueScreen(host,league.id))
                }
            }
        }) {
        addView(kit.button(title,ButtonKind.SECONDARY){edit("نام لیگ",title){title=it}})
        addView(kit.stepperRow("تعداد تیم‌ها","هر تیم یک بار با هر حریف بازی می‌کند.",count,2,16,1){
            count=it;host.refresh()
        })
        for(i in 0 until count) {
            val team=teams[i]
            addView(kit.panel(PanelStyle.FLAT,8).apply {
                addView(kit.button(team.name,ButtonKind.GHOST){edit("نام تیم",team.name){teams[i]=team.copy(name=it)}})
                addView(kit.grid(2,team.players.mapIndexed { pos,name ->
                    kit.button(name,ButtonKind.SECONDARY) {
                        edit("نام بازیکن",name){ newName ->
                            teams[i]=team.copy(players=team.players.toMutableList().apply { set(pos,newName) })
                        }
                    }
                }))
            },kit.spaced())
        }
        addView(kit.section("قوانین همهٔ بازی‌های لیگ"))
        addView(hokmSettings(rules){rules=it})
    }
}

internal class HokmLeagueScreen(host:MainActivity,private val id:String):PlayScreen(host) {
    private val leagues=HokmLeagues(host.repo.store)
    private val store=LocalTables(host)
    override fun build():View {
        val c=leagues.read(id)
        val state=leagues.state(c)
        fun team(i:Int)=c.teams[i].name
        return scaffold(c.title,"لیگ حکم • "+kit.n(hokmLimit(c.rules))) {
            state.champion?.let { addView(kit.text("قهرمان لیگ  •  "+team(it),TextStyle.HEADING,Royal.goldLight)) }
            addView(kit.section("جدول لیگ"))
            addView(kit.text("هر برد ۳ امتیاز دارد. در تساوی کامل، ترتیب اولیهٔ تیم‌ها ملاک است.",TextStyle.CAPTION,Royal.muted))
            state.tables.single().forEachIndexed { index,row ->
                addView(kit.text(kit.n("${index+1}  •  ${team(row.index)}  •  ${row.played} بازی  •  ${row.won} برد  •  ${row.points} امتیاز"),
                    TextStyle.BODY_BOLD),kit.spaced())
            }
            addView(kit.section("دیدارها"))
            val active=store.entries().filter { !it.end }.map { it.id }.toSet()
            for(b in state.boards) {
                val key=c.key(b)
                val game=leagues.result(c,b)
                val label=team(b.home)+"  •  "+team(b.away)
                if(game!=null) {
                    val scores=game.total(game.scores.size)
                    val won=if((scores[0]>scores[1])==game.highWins)b.home else b.away
                    addView(kit.listRow(kit.iconChip(RoyalIcon.HISTORY),label,
                        kit.n("${scores[0]} به ${scores[1]}  •  برنده ${team(won)}"+if(!game.highWins)" با عبور حریف از هدف" else "")) {
                        host.push(CourtReviewScreen(host,game))
                    },kit.spaced())
                } else addView(kit.listRow(kit.iconChip(RoyalIcon.PLAY),label,
                    if(key in active)"ادامهٔ داوری" else "شروع داوری") {
                    val current=runCatching { store.load(key) }
                    val m=current.getOrNull()
                    when {
                        current.isFailure -> kit.toast("ذخیرهٔ بازی خوانده نشد.")
                        m!=null -> host.push(HokmRefereeScreen(host,m))
                        else -> host.push(TableSetup(host,TableGame.HOKM,true).forLeague(key,c.players(b),c.rules))
                    }
                },kit.spaced())
            }
        }
    }
}
