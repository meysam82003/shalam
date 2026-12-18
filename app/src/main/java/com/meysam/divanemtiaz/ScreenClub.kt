package com.meysam.divanemtiaz

import android.view.View
import android.widget.LinearLayout

private val badges=listOf("زرین","فیروزه‌ای","یاقوتی","لاجوردی")
private fun badgeColor(i:Int)=if(ThemeEngine.spec.light)
    intArrayOf(0xff865211.toInt(),0xff006556.toInt(),0xff9d183e.toInt(),0xff204e9d.toInt())[i]
    else intArrayOf(0xffffd276.toInt(),0xff7af5dd.toInt(),0xffffa4bc.toInt(),0xffa4cdff.toInt())[i]

internal class ClubLobby(host:MainActivity):PlayScreen(host) {
    private val book=ClubBook(host.repo.store)
    private fun create() {
        kit.textPrompt("نام باشگاه","") { raw ->
            val club=runCatching { FriendsClub(raw.trim()) }.getOrNull()
            if(club==null || book.ids.any { TeamIdentity.person(book.read(it).name)==TeamIdentity.person(club.name) }) {
                kit.toast("نام یکتا تا ۳۲ نویسه وارد کنید")
            } else if(book.ids.isNotEmpty() && !ProState.access("club.extra").allowed) kit.toast("برای باشگاه بیشتر، دسترسی Pro لازم است")
            else {
                book.save(club,ProState.access("club.extra").allowed)
                host.push(ClubHouse(host,club.id))
            }
        }
    }
    override fun build():View=scaffold("باشگاه دوستان","روی همین دستگاه",bottom=kit.button("ساخت باشگاه",ButtonKind.PRIMARY,RoyalIcon.PLUS) {
        if(book.ids.isEmpty()) create() else Gate.open(this,"club.extra") { create() }
    }) {
        if(book.ids.isEmpty()) addView(emptyState(RoyalIcon.TROPHY,"فصل اول شما","اعضا را از افراد و تیم‌ها انتخاب کنید یا با یک مسابقهٔ پایان‌یافته شروع کنید. اولین باشگاه رایگان است."))
        for(id in book.ids) {
            val c=book.read(id)
            addView(kit.listRow(kit.avatar(c.logo,52),c.name,c.seasons.last().name+kit.n("  •  ${c.members.count { !it.isTeam }} نفر  •  ${c.games.size} بازی"),
                kit.iconChip(RoyalIcon.TROPHY,tint=badgeColor(c.color))) { host.push(ClubHouse(host,id)) },kit.spaced())
        }
    }
}

private fun Screen.gameLine(g:ClubGame):String=kit.n(g.sides.indices.joinToString("   •   ") { i ->
    g.sides[i].name+"  "+g.scores[i]
})

internal class ClubHouse(host:MainActivity,private val clubId:String):PlayScreen(host) {
    private val book=ClubBook(host.repo.store)
    private var club=book.read(clubId)
    private var season=club.seasons.lastIndex
    private var tab=0
    private var group=0
    private var showTeams=true
    private var pages=1
    private var practice=false
    private var options:List<ClubGame>?=null
    private fun editable()=ProState.access("club").allowed && (book.ids.firstOrNull()==clubId || ProState.access("club.extra").allowed)
    private fun save(c:FriendsClub) {
        if(!editable()) { kit.toast("سوابق محفوظ است. برای ویرایش، دسترسی باشگاه را فعال کنید.");return }
        book.save(c,ProState.access("club.extra").allowed)
        club=c
        host.refresh()
    }
    private fun open(i:Int) { tab=i;pages=1;options=null;group=0;host.refresh() }
    override fun build():View=scaffold(club.name,"باشگاه دوستان") {
        val current=club.seasons[season]
        addView(kit.panel(PanelStyle.RAISED,10).apply {
            addView(kit.listRow(kit.avatar(club.logo,50),current.name,
                kit.n("${club.members.count { !it.isTeam }} نفر   •   ${club.members.count { it.isTeam }} تیم   •   ${current.games.size} بازی"),
                kit.iconChip(RoyalIcon.CROWN,40,badgeColor(club.color))) { open(3) })
            if(club.seasons.size>1) addView(kit.chipRail(club.seasons.mapIndexed { i,s ->
                kit.chip(s.name,season==i) { season=i;open(0) }
            },season))
        },kit.spaced())
        if(!editable()) addView(kit.button("سوابق محفوظ است • فعال‌سازی ویرایش",ButtonKind.SECONDARY) {
            Gate.open(this@ClubHouse,"club.extra") { host.refresh() }
        },kit.spaced())
        addView(kit.grid(4,listOf("جدول","اعضا","بازی‌ها","مدیریت").mapIndexed { i,s -> kit.chip(s,i==tab) { open(i) } },4),kit.spaced())
        when(tab) {
            0 -> standings(this,current)
            1 -> members(this)
            2 -> fixtures(this,current)
            3 -> settingsPanel(this)
        }
    }
    private fun standings(p:LinearLayout,s:ClubSeason)=with(p) {
        if(s.games.isEmpty()) {
            addView(emptyState(RoyalIcon.CHART,"هنوز مسابقه‌ای ثبت نشده","امتیاز جدول هر بازی و هر شیوهٔ رقابت جدا محاسبه می‌شود."),kit.spaced())
            if(editable() && season==club.seasons.lastIndex) addView(kit.button("افزودن از تاریخچه") { open(2) })
            return@with
        }
        val groups=s.games.map { Triple(it.title,it.mode,it.teams) }.distinct()
        val (title,mode,teams)=groups[group]
        addView(kit.chipRail(groups.mapIndexed { i,g ->
            kit.chip(g.first+" • "+g.second.title+if(g.third) " • تیمی" else " • فردی",i==group) { group=i;host.refresh() }
        },group),kit.spaced())
        if(teams) addView(kit.grid(2,listOf(
            kit.chip("تیم‌ها",showTeams) { showTeams=true;host.refresh() },
            kit.chip("عملکرد اعضا",!showTeams) { showTeams=false;host.refresh() }
        )),kit.spaced())
        val records=s.ranking(club.members.filter { it.isTeam==(showTeams && teams) },title,mode,teams)
        fun tie(a:ClubRecord,b:ClubRecord)=a.points==b.points && a.wins==b.wins && a.losses==b.losses
        if(club.honors && records.size>=2 && records.zipWithNext().take(3).none { tie(it.first,it.second) })
            addView(podium(records.take(3).map { r -> PodiumItem(r.member.name,r.member.avatar,kit.n(r.points),kit.n("${r.wins} برد")) {
                host.push(ClubProfile(host,r,records,club.honors))
            } }))
        addView(kit.text("برد ۳، تساوی ۱، باخت ۰  •  سپس برد بیشتر و باخت کمتر",TextStyle.CAPTION,Royal.muted),kit.spaced())
        var rank=1
        records.forEachIndexed { i,r ->
            if(i>0 && !tie(records[i-1],r)) rank=i+1
            addView(kit.listRow(kit.avatar(r.member.avatar,40),kit.n("$rank. ")+r.member.name,
                kit.n("${r.wins} برد   ${r.draws} تساوی   ${r.losses} باخت"),kit.stat(kit.n(r.points),"امتیاز")) {
                host.push(ClubProfile(host,r,records,club.honors))
            })
        }
    }
    private fun members(p:LinearLayout)=with(p) {
        if(editable()) addView(kit.grid(2,listOf(false,true).map { team ->
            kit.button(if(team) "افزودن تیم" else "افزودن فرد",ButtonKind.SECONDARY,RoyalIcon.PLUS) {
                rosterPicker(team) { e ->
                    val roster=host.repo.roster().filter { !it.isTeam && TeamIdentity.person(it.name) in TeamIdentity.members(e.members) }
                    save(club.join(listOf(e)+roster))
                }
            }
        }),kit.spaced())
        addView(kit.text("عضویت فقط در همین باشگاه تغییر می‌کند. اعضای دارای سابقه یا عضو تیم در فهرست می‌مانند.",TextStyle.CAPTION,Royal.muted))
        club.members.sortedByDescending { it.isTeam }.forEach { e ->
            val games=club.games.count { it.sideOf(TeamIdentity.key(e))>=0 }
            addView(kit.listRow(kit.avatar(e.avatar,42),e.name,
                (if(e.isTeam) e.members.joinToString(" و ")+"  •  " else "")+kit.n("$games بازی")) {
                if(editable()) {
                    val actions=mutableListOf(DialogAction("تغییر نشان") { avatarPicker(e.avatar) { a ->
                        save(club.copy(members=club.members.map { if(it==e) it.copy(avatar=a) else it }))
                    } })
                    if(games==0) actions.add(DialogAction("خروج از باشگاه") {
                        val next=runCatching { club.leave(e) }.getOrNull()
                        if(next==null) kit.toast("این فرد هنوز عضو تیم است") else save(next)
                    })
                    actions.add(DialogAction("بستن"))
                    kit.dialog(e.name,null,null,actions).show()
                }
            })
        }
    }
    private fun fixtures(p:LinearLayout,s:ClubSeason)=with(p) {
        if(editable() && season==club.seasons.lastIndex) {
            addView(kit.section("از بازی‌های پایان‌یافته",RoyalIcon.HISTORY))
            addView(kit.grid(2,listOf(kit.chip("رسمی",!practice) { practice=false;host.refresh() },
                kit.chip("تمرینی",practice) { practice=true;host.refresh() })),kit.spaced())
            val pending=(options?:book.candidates(host.repo).also { options=it }).filter { g -> club.games.none { it.key==g.key } }
            if(pending.isEmpty()) addView(kit.text("مسابقهٔ تازه‌ای با نام‌های متمایز در تاریخچه نیست.",TextStyle.LABEL))
            pending.take(pages*10).forEach { g ->
                addView(kit.listRow(kit.iconChip(RoyalIcon.PLUS),g.title+" • "+g.mode.title,gameLine(g)+"\n"+JalaliDate.format(g.at,settings.general.persianDigits)) {
                    val names=g.entries.filter { e -> club.members.none { TeamIdentity.key(it)==TeamIdentity.key(e) } }.map { it.name }
                    val details=gameLine(g)+if(names.isEmpty()) "" else "\nاعضای جدید\n"+names.joinToString("، ")
                    kit.dialog(s.name+" • "+if(practice) "تمرینی" else g.mode.title,details,null,listOf(
                        DialogAction("ثبت در فصل",ButtonKind.PRIMARY) {
                            if(club.games.none { it.key==g.key }) {
                                val roster=host.repo.roster().filter { e -> g.entries.any { TeamIdentity.key(it)==TeamIdentity.key(e) } }
                                val next=club.join(roster).register(g,practice)
                                group=next.seasons.last().games.map { Triple(it.title,it.mode,it.teams) }.distinct().indexOf(Triple(g.title,if(practice) ClubMode.PRACTICE else g.mode,g.teams))
                                tab=0;save(next)
                            }
                        },DialogAction("لغو"))).show()
                })
            }
            if(pending.size>pages*10) addView(kit.button("نمایش بیشتر",ButtonKind.GHOST) { pages++;host.refresh() })
        }
        addView(kit.section("آرشیو فصل",RoyalIcon.FLAG))
        s.games.sortedByDescending { it.at }.forEach { g ->
            addView(kit.listRow(kit.iconChip(RoyalIcon.CHECK),g.title+" • "+g.mode.title,
                gameLine(g)+"\n"+JalaliDate.format(g.at,settings.general.persianDigits)))
        }
    }
    private fun settingsPanel(p:LinearLayout)=with(p) {
        if(!editable()) return@with
        addView(kit.section("رنگ و نشان باشگاه",RoyalIcon.STAR))
        addView(kit.grid(2,badges.mapIndexed { i,label ->
            kit.listRow(kit.iconChip(if(i==club.color) RoyalIcon.CHECK else RoyalIcon.STAR,30,badgeColor(i)),label) {
                save(club.copy(color=i))
            }
        }),kit.spaced())
        addView(kit.button("انتخاب نشان",ButtonKind.SECONDARY) { avatarPicker(club.logo) { save(club.copy(logo=it)) } },kit.spaced())
        addView(kit.chip(if(club.honors) "نمایش افتخارات روشن" else "نمایش افتخارات خاموش",club.honors) {
            save(club.copy(honors=!club.honors))
        },kit.spaced())
        addView(kit.text("با آغاز فصل تازه، فصل قبلی بسته می‌شود و جدول آن برای مرور باقی می‌ماند.",TextStyle.LABEL),kit.spaced())
        addView(kit.button("شروع فصل جدید") {
            kit.textPrompt("نام فصل تازه","") { raw ->
                val next=runCatching { club.next(raw) }.getOrNull()
                if(next==null) kit.toast("نام یکتا تا ۳۲ نویسه وارد کنید")
                else if(editable()) { season=next.seasons.lastIndex;tab=0;group=0;save(next) }
            }
        })
    }
}

private class ClubProfile(host:MainActivity,private val record:ClubRecord,private val group:List<ClubRecord>,
                          private val honors:Boolean):PlayScreen(host) {
    override fun build():View=scaffold(record.member.name,record.games.first().title+" • "+record.games.first().mode.title) {
        addView(kit.panel(PanelStyle.RAISED).apply {
            addView(kit.listRow(kit.avatar(record.member.avatar,56),kit.n("${record.games.size} مسابقه"),kit.n("بهترین رکورد   ${record.bestRun} برد پیاپی")))
            addView(kit.grid(3,listOf(kit.stat(kit.n(record.wins),"برد"),kit.stat(kit.n(record.draws),"تساوی"),kit.stat(kit.n(record.losses),"باخت"))))
            addView(kit.text("روند اخیر از قدیم به جدید",TextStyle.CAPTION,Royal.muted))
            addView(kit.text(record.trend.takeLast(5).joinToString("  •  ") { if(it>0) "برد" else if(it<0) "باخت" else "تساوی" },TextStyle.LABEL_BOLD))
        },kit.spaced())
        if(honors) record.honors.forEach { addView(kit.listRow(kit.iconChip(RoyalIcon.STAR),it)) }
        addView(kit.section("رویارویی مستقیم",RoyalIcon.FLAG))
        group.filter { it.id!=record.id }.forEach { other ->
            val r=record.against(other.id)
            if(r.games.isNotEmpty()) addView(kit.listRow(kit.avatar(other.member.avatar,38),other.member.name,
                kit.n("${r.wins} برد    ${r.draws} تساوی    ${r.losses} باخت")) {
                kit.dialog(other.member.name,r.games.sortedByDescending { it.at }.joinToString("\n\n") {
                    JalaliDate.format(it.at,settings.general.persianDigits)+"\n"+gameLine(it)
                },null,listOf(DialogAction("بستن"))).show()
            })
        }
    }
}
