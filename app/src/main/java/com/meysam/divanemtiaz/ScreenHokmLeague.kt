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
    private val leagues=HokmLeagues(host.repo.store)
    private val store=LocalTables(host)
    override fun build():View {
        val c=leagues.read(id)
        val state=leagues.state(c)
        fun team(i:Int)=c.teams[i].name
        return scaffold(c.title,"لیگ حکم • "+kit.n(hokmLimit(c.rules))) {
            state.champion?.let { addView(kit.text("قهرمان لیگ  •  "+team(it),TextStyle.HEADING,Royal.goldLight)) }
            if(c.knockout) addView(kit.text(kit.n("حذفی • نخستین تیم با ${c.wins} برد صعود می‌کند")))
            else {
            addView(kit.section("جدول لیگ"))
            addView(kit.text("هر برد ۳ امتیاز دارد. برای تساوی صدر جدول در لیگ‌های جدید، فینال برگزار می‌شود.",TextStyle.CAPTION,Royal.muted))
            state.tables.single().forEachIndexed { index,row ->
                addView(kit.text(kit.n("${index+1}  •  ${team(row.index)}  •  ${row.played} بازی  •  ${row.won} برد  •  ${row.points} امتیاز"),
                    TextStyle.BODY_BOLD),kit.spaced())
            }
            }
            addView(kit.section("دیدارها"))
            val active=store.entries().filter { !it.end }.map { it.id }.toSet()
            for(b in state.boards) {
                val key=c.key(b)
                val game=leagues.result(c,b)
                val label=kit.n(state.ties.first { b in it.boards }.stage+"  •  "+team(b.home)+" و "+team(b.away)+"  •  "+(b.leg+1))
                if(game!=null) {
                    val scores=game.total(game.scores.size)
                    val won=if((scores[0]>scores[1])==game.highWins)b.home else b.away
                    addView(kit.listRow(kit.iconChip(RoyalIcon.HISTORY),label,
                        kit.n("${scores[0]} به ${scores[1]}  •  برنده ${team(won)}"+if(!game.highWins)" با عبور حریف از هدف" else "")) {
                        host.push(host.archivedCourt(game))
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
