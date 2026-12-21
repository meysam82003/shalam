package com.meysam.divanemtiaz

import android.view.View

internal class DoloLeagueList(host:MainActivity,private val rules:DoloRules=DoloRules()):PlayScreen(host){
    private val leagues=DoloLeagues(host.repo.store)
    override fun build():View=scaffold("لیگ و جام دولو","مسابقات دیجیتال چندنفره",bottom=kit.button("مسابقه تازه",icon=RoyalIcon.PLUS){
        val used=leagues.ids().size+host.repo.leagues().size+HezarLeagues(host.repo.store).ids().size+SevenLeagues(host.repo.store).ids().size+NardCups(host.repo.store).ids.size
        Gate.open(this@DoloLeagueList,"leagues",used){host.push(DoloLeagueSetup(host,rules))}
    }){
        leagues.ids().forEach{id->
            val c=leagues.read(id);val state=leagues.state(c)
            addView(kit.listRow(kit.iconChip(RoyalIcon.TROPHY),c.title,
                (if(c.format==DoloFormat.CUP)"جام" else "لیگ")+" • "+kit.n(state.results.size)+" نتیجه"+if(state.complete)" • پایان‌یافته" else ""){
                host.push(DoloLeagueScreen(host,id))
            },kit.spaced())
        }
        if(leagues.ids().isEmpty())addView(kit.text("مسابقه‌ای ساخته نشده است."))
    }
}
private class DoloLeagueSetup(host:MainActivity,private var rules:DoloRules):PlayScreen(host){
    private var title="مسابقه دولو"
    private var count=3
    private var rounds=1
    private var format=DoloFormat.LEAGUE
    private var bots=false
    private val names=MutableList(36){"بازیکن "+kit.n(it+1)}
    private fun create(){
        val c=runCatching{DoloCompetition(title,names.take(count),format,if(format==DoloFormat.CUP)1 else rounds,rules,bots)}.getOrElse{
            kit.toast("نام‌ها و قوانین مسابقه را بررسی کنید");return
        }
        DoloLeagues(host.repo.store).create(c);host.pop();host.push(DoloLeagueScreen(host,c.id))
    }
    override fun build():View=scaffold("ساخت مسابقه دولو","لیگ یا جام",bottom=kit.button("ساخت مسابقه",icon=RoyalIcon.PLUS){create()}){
        addView(kit.button(title,ButtonKind.SECONDARY){kit.textPrompt("نام مسابقه",title){if(it.trim().length in 1..40){title=it.trim();host.refresh()}else kit.toast("نام معتبر وارد کنید")}})
        addView(kit.grid(2,listOf(
            kit.chip("لیگ دوره‌ای",format==DoloFormat.LEAGUE){format=DoloFormat.LEAGUE;count=count.coerceAtMost(12);host.refresh()},
            kit.chip("جام حذفی",format==DoloFormat.CUP){format=DoloFormat.CUP;host.refresh()}
        )),kit.spaced())
        addView(kit.text(if(format==DoloFormat.LEAGUE)"جدول: تعداد برد، سپس مجموع امتیاز؛ تساوی کامل = رتبه مشترک."
            else "تا ۱۲ نفر یک فینال؛ بیشتر از آن، میزهای گروهی متوازن و صعود برنده هر میز به فینال.",TextStyle.CAPTION,Royal.muted))
        addView(kit.stepperRow("بازیکنان",null,count,3,if(format==DoloFormat.CUP)36 else 12,1){count=it;host.refresh()})
        if(format==DoloFormat.LEAGUE)addView(kit.stepperRow("تعداد مسابقه‌های لیگ",null,rounds,1,20,1){rounds=it;host.refresh()})
        addView(kit.switchRow("ربات در صندلی‌های دیگر","صندلی اول هر میز انسان؛ برای بازی نوبتی خاموش کنید",bots){bots=it;host.refresh()})
        for(i in 0 until count)addView(kit.button(names[i],ButtonKind.GHOST){kit.textPrompt("نام بازیکن",names[i]){raw->
            val name=raw.trim();if(name.length in 1..32&&names.take(count).withIndex().none{it.index!=i&&it.value==name}){names[i]=name;host.refresh()}else kit.toast("نام یکتا وارد کنید")
        }},kit.spaced(3))
        addView(kit.section("قوانین هر میز"))
        addView(kit.stepperRow("حداقل ۳ تا ۴ نفر",null,rules.minUpTo4,0,13,1){rules=rules.copy(minUpTo4=it);host.refresh()})
        addView(kit.stepperRow("حداقل ۵ تا ۶ نفر",null,rules.min5to6,0,8,1){rules=rules.copy(min5to6=it);host.refresh()})
        addView(kit.stepperRow("حداقل ۷ نفر به بالا",null,rules.minFrom7,0,4,1){rules=rules.copy(minFrom7=it);host.refresh()})
        addView(kit.text("حداقل دو نفر نهایی فقط با تصمیم صریح داور در خود بازی.",TextStyle.CAPTION,Royal.muted))
        addView(kit.stepperRow("دست ثابت هر دور (۰ = تعداد بازیکنان)",null,rules.handsPerRound,0,50,1){rules=rules.copy(handsPerRound=it);host.refresh()})
        addView(kit.stepperRow("حذف پس از چند دور",null,rules.eliminateEvery,1,10,1){rules=rules.copy(eliminateEvery=it);host.refresh()})
        addView(kit.stepperRow("تعداد حذف",null,rules.eliminateCount,1,11,1){rules=rules.copy(eliminateCount=it);host.refresh()})
        addView(kit.stepperRow("دست اضافه برای تساوی",null,rules.tieExtraHands,1,50,1){rules=rules.copy(tieExtraHands=it);host.refresh()})
        addView(kit.stepperRow("ضریب موفقیت",null,rules.madeMultiplier,1,10,1){rules=rules.copy(madeMultiplier=it);host.refresh()})
        addView(kit.stepperRow("ضریب ناکامی",null,rules.failMultiplier,1,10,1){rules=rules.copy(failMultiplier=it);host.refresh()})
        addView(kit.switchRow("بازنشانی امتیاز دور پس از حذف",null,rules.resetAfterElimination){rules=rules.copy(resetAfterElimination=it);host.refresh()})
    }
}
internal class DoloLeagueScreen(host:MainActivity,private val id:String):PlayScreen(host){
    private val leagues=DoloLeagues(host.repo.store)
    private fun start(c:DoloCompetition,b:DoloFixture){
        Gate.open(this,"play.dolo"){
            fun open(){val m=leagues.start(id,b.key);host.push(DoloDigitalScreen(host,m))}
            if(c.withBots)Gate.open(this,Skill.NORMAL.key){open()}else open()
        }
    }
    override fun build():View{
        val c=leagues.read(id);val state=leagues.state(c)
        return scaffold(c.title,(if(c.format==DoloFormat.CUP)"جام دولو" else "لیگ دولو")+" • "+kit.n(state.results.size)+" مسابقه ثبت شده"){
            if(state.complete)addView(kit.text("قهرمان: "+state.winners.joinToString("، "){c.names[it]},TextStyle.TITLE,Royal.goldLight))
            addView(kit.section(if(c.format==DoloFormat.LEAGUE)"جدول لیگ" else "جدول نتایج جام"))
            addView(kit.text("رتبه • بازیکن • بازی • برد • امتیاز",TextStyle.LABEL_BOLD))
            for(s in state.standings)addView(kit.text(kit.n(s.rank)+" • "+c.names[s.seat]+" • "+kit.n(s.played)+" • "+kit.n(s.wins)+" • "+kit.n(s.points)))
            addView(kit.section("میزهای مسابقه"))
            for(b in state.fixtures){
                val result=state.results[b.key]
                addView(kit.text(b.title+" • "+b.seats.joinToString("، "){c.names[it]},TextStyle.LABEL_BOLD),kit.spaced(3))
                if(result!=null)addView(kit.button("نتیجه: "+result.roster.names[result.winners.single()],ButtonKind.SECONDARY,RoyalIcon.HISTORY){host.push(DoloReportScreen(host,result))},kit.spaced())
                else addView(kit.button(if(b.key in c.games)"ادامه مسابقه" else "شروع مسابقه",icon=RoyalIcon.PLAY){start(c,b)},kit.spaced())
            }
            if(c.format==DoloFormat.CUP&&state.fixtures.none{it.key=="final"})addView(kit.text("فینال پس از پایان همه گروه‌ها باز می‌شود.",TextStyle.CAPTION,Royal.muted))
        }
    }
}
