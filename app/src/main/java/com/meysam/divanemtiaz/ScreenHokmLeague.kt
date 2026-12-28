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

internal fun MainActivity.leagueCount()=repo.leagues().size+HokmLeagues(repo.store).ids().size

internal class HokmLeagueScreen(host:MainActivity,private val id:String):PlayScreen(host) {
    private var awardShown=false
    override val adTarget get()="hokm"
    private val leagues=HokmLeagues(host.repo.store)
    private val store=LocalTables(host)
    private var page=0
    private var stage=""
    override fun build():View {
        val c=leagues.read(id)
        val state=leagues.state(c)
        val roster=host.repo.roster()
        fun team(i:Int,score:String,win:Boolean=false):View{
            val t=c.teams[i]
            val faces=t.players.mapIndexed{j,n->roster.singleOrNull{!it.isTeam && it.name==n}?.avatar?:10001+(i%2)+2*j}
            return participant(ParticipantLine(t.name,faces,score,win,
                if(t.players.joinToString(" و ")==t.name)"" else t.players.joinToString(" و ")))
        }
        val mode=if(c.knockout)"حذفی" else if(c.returning)"دوره‌ای رفت و برگشت" else "دوره‌ای"
        val filter=state.ties.map{it.stage}.distinct()
        val list=state.ties.filter{stage.isEmpty() || it.stage==stage}
        val active=store.entries().filter{!it.end}.map{it.id}.toSet()
        val rules=kit.n(listOf(
            hokmLimit(c.rules),
            "کوت ${c.rules.sweep} • پرکوت ${c.rules.reverseSweep}",
            "گردش حاکم پس از شکست "+if(c.rules.step==1)"پادساعتگرد" else "ساعتگرد",
            if(c.knockout)"هر تیم با ${c.wins} برد صعود می‌کند. در تعداد فرد، بعضی تیم‌ها در مرحلهٔ اول استراحت دارند."
            else "هر برد ۳ امتیاز دارد. "+when{c.playFinal->"دو تیم اول فینال دارند.";c.modern->"در تساوی صدر، دو تیم اول جدول فینال دارند.";else->"صدر جدول قهرمان است."}
        ).joinToString("\n\n"))
        return scaffold(c.title,kit.n("حکم • $mode • ${c.teams.size} تیم"),
            actions=listOf(kit.iconButton(RoyalIcon.PLAYERS,"تیم‌ها"){
                val view=kit.vertical()
                c.teams.indices.forEach{view.addView(team(it,""),kit.spaced())}
                kit.dialog("تیم‌های لیگ",body=view,actions=listOf(DialogAction("بستن"))).show()
            })){
            state.champion?.let{addView(kit.panel(PanelStyle.SELECTED,12).apply{
                addView(kit.section("قهرمان لیگ",RoyalIcon.TROPHY,AwardView(this@HokmLeagueScreen,(!awardShown).also{awardShown=true}).apply{minimumWidth=kit.dp(52);minimumHeight=kit.dp(48)}))
                addView(team(it,"",true))
            })}
            state.tables.firstOrNull()?.let{table->
                addView(kit.section("جدول لیگ",RoyalIcon.CHART))
                addView(kit.panel(PanelStyle.NORMAL,10).apply{
                    table.forEach{r->addView(team(r.index,kit.n("${r.points} امتیاز"),state.champion==r.index),kit.spaced(5))
                        addView(hint("${r.played} بازی • ${r.won} برد • ${r.played-r.won} باخت"))}
                })
            }
            if(filter.size>1)addView(choices("مرحله",listOf("همه")+filter,filter.indexOf(stage)+1){
                stage=filter.getOrNull(it-1).orEmpty();page=0;host.refreshScore()
            })
            var title=""
            list.drop(page*12).take(12).forEachIndexed{i,t->
                if(title!=t.stage){title=t.stage;addView(kit.section(kit.n(title),RoyalIcon.FLAG))}
                addView(kit.panel(PanelStyle.NORMAL,12).apply{
                    addView(kit.horizontal().apply{
                        addView(kit.badge(kit.n("رویارویی ${page*12+i+1}"),Royal.gold))
                        addView(kit.hgap(6))
                        addView(kit.badge(if(t.finished)"پایان‌یافته" else if(t.boards.any{c.key(it) in active})"در جریان" else "آماده",Royal.turquoise,true))
                    })
                    addView(team(t.a,t.winsA.toString(),t.winner==t.a),kit.spaced(9))
                    addView(team(t.b,t.winsB.toString(),t.winner==t.b),kit.spaced(9))
                    for(b in t.boards){
                        val key=c.key(b)
                        val game=leagues.result(c,b)
                        if(game!=null){
                            val score=game.total(game.scores.size)
                            addView(kit.button(kit.n("گزارش بازی ${b.leg+1} • ${score[0]} به ${score[1]}"),ButtonKind.SECONDARY,RoyalIcon.CHART){
                                host.push(host.archivedCourt(game))
                            },kit.spaced())
                        }else addView(kit.button(kit.n((if(key in active)"ادامهٔ بازی " else "شروع بازی ")+(b.leg+1)),icon=RoyalIcon.PLAY){
                            val current=runCatching{store.load(key)}
                            val m=current.getOrNull()
                            when{
                                current.isFailure->kit.toast("ذخیرهٔ بازی خوانده نشد.")
                                m!=null->host.push(HokmRefereeScreen(host,m))
                                else->host.push(TableSetup(host,TableGame.HOKM,true).forLeague(key,c.players(b),c.rules))
                            }
                        },kit.spaced())
                    }
                },kit.spaced())
            }
            if(list.size>12)addView(kit.grid(2,listOf(
                kit.button("قبلی",ButtonKind.GHOST){if(page>0){page--;host.refreshScore()}},
                kit.button("بعدی",ButtonKind.GHOST){if((page+1)*12<list.size){page++;host.refreshScore()}}
            )))
            addView(kit.section("قوانین لیگ",RoyalIcon.RULES))
            addView(kit.panel(PanelStyle.NORMAL,12).apply{addView(kit.text(rules,TextStyle.LABEL,Royal.ivory))})
        }
    }
}
