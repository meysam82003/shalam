package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

internal fun StudioState.resultLeader():Int?{
    if(!finished)return null
    winner?.let{return it}
    if(losses.isNotEmpty() || !d.scored || field().size<2)return null
    val candidates=field().toSet()
    val ranked=rank().filter{it in candidates}
    val first=ranked.firstOrNull()?:return null
    return first.takeIf{ranked.count{value(it,0,Window.TOTAL)==value(first,0,Window.TOTAL)}==1}
}
internal fun StudioState.verdict():String=when{
    judge.isNotEmpty()->"منتظر رأی داور"
    pausedAt!=null->"متوقف"
    !finished->if(overtime.isNotEmpty())"دور اضافه" else "در جریان"
    winner!=null->"برنده • "+people[winner!!].name
    losses.isNotEmpty()->"بازنده • "+losses.keys.joinToString("، "){people[it].name}
    d.scored && field().size>=2->resultLeader()?.let{"برنده • "+people[it].name}?:"مساوی"
    else->"پایان مسابقه"
}
internal fun Screen.studioRow(m:MatchSession):View=matchCard("builder",m.rule.name,m.time,m.state.finished,
    m.state.displayLines(),m.state.verdict()+" • "+m.state.phase.name+" • دور "+m.state.round,
    {StudioBook(host.repo.store).delete(m.id)}){
    if(m.state.finished)host.push(StudioReport(host,m))else host.push(StudioRoom(host,m))
}
class BuilderHome(host:MainActivity):PlayScreen(host){
    override val adTarget get()="builder"
    private val book=StudioBook(host.repo.store)
    private val classic=BuilderBook(host.repo.store)
    private var enter=true
    private var category=""
    private var query=""
    private var gallery=false
    private var galleryIn=false
    private var archive=false
    private fun design(d:GameDefinition,id:String?=null)=authorizeTemplate(id){host.push(StudioDesign(host,d,id))}
    override fun build():View {
        val games=book.games.mapNotNull{runCatching{book.load(it)}.getOrNull()}
        val definitions=book.ids.associateWith{book.template(it)}
        val live=games.filterNot{it.state.finished}
        val old=classic.matches.mapNotNull{runCatching{classic.match(it)}.getOrNull()}
        return scaffold("بازی‌ساز","استودیوی دیوان",actions=listOf(kit.iconButton(RoyalIcon.PLAYERS,"افراد و تیم‌ها"){host.push(PlayersScreen(host))})){
            val hero=kit.panel(PanelStyle.RAISED,12).apply{
                addView(kit.horizontal().apply{
                    addView(crest("builder",94))
                    addView(kit.vertical().apply{
                        addView(present(kit.text("قانون با توست",TextStyle.TITLE,Royal.goldLight),220L,enter && motionAllowed(),host.skin("builder")))
                        addView(kit.text(kit.n("${definitions.size+classic.ids.size} طرح  •  ${games.size+old.size} مسابقه"),TextStyle.LABEL_BOLD))
                        addView(kit.text(kit.n("${live.size+old.count{!it.finished}} در جریان"),TextStyle.LABEL,Royal.turquoiseLight))
                    },LinearLayout.LayoutParams(0,-2,1f))
                })
                addView(kit.grid(2,listOf(
                    kit.button("ساخت بازی",icon=RoyalIcon.PLUS){design(GameDefinition(name="بازی من",description="اولین نفر که به ۵۰۰ برسد می‌بازد"))},
                    kit.button(if(gallery)"بستن قالب‌ها" else "قالب‌های آماده",ButtonKind.SECONDARY,RoyalIcon.CARDS){gallery=!gallery;galleryIn=gallery;host.refresh()}
                )))
                addView(kit.button("ساخت دورهمی و قرعه‌کشی",ButtonKind.SUCCESS,RoyalIcon.STAR){design(freshParty())},kit.spaced(5))
                addView(kit.grid(2,listOf(kit.button("گزارش‌ها",ButtonKind.GHOST,RoyalIcon.CHART){archive=!archive;gallery=false;host.refresh()},
                    kit.button("کلاسیک و فایل",ButtonKind.GHOST,RoyalIcon.SHARE){host.push(ClassicWorkshop(host))})))
            }
            addView(hero)
            if(enter)revealStudio(hero,0,true)
            if(gallery){
                addView(kit.section("قالب‌های قابل ویرایش"))
                (partyIdeas()+studioTemplates()).forEachIndexed{i,d->
                    val v=kit.listRow(kit.iconChip(listOf(RoyalIcon.FLAG,RoyalIcon.HEART,RoyalIcon.STAR,RoyalIcon.CROWN)[i%4]),d.name,d.description){design(d)}
                    addView(v,kit.spaced(5));if(galleryIn)revealStudio(v,i*44)
                }
                addView(kit.button("هفت الگوی کلاسیک",ButtonKind.SECONDARY){host.push(ClassicWorkshop(host))})
            }
            if(archive){
                addView(kit.section("مرکز گزارش‌ها",RoyalIcon.CHART))
                if(games.isEmpty() && old.isEmpty())addView(emptyState(RoyalIcon.CHART,"گزارشی نیست","پس از آغاز مسابقه، گزارش زنده اینجا می‌آید."))
                val cards=games.map {m->
                    val v=matchCard("builder",m.rule.name,m.time,m.state.finished,m.state.displayLines(),m.state.verdict()){host.push(StudioReport(host,m))}
                    v to (m.rule.name+" "+m.state.people.joinToString(" "){it.name})
                }
                kit.searchFilter("نام بازی یا بازیکن",cards)?.let{addView(it)}
                cards.forEach{addView(it.first,kit.spaced())}
                old.forEach{addView(builtRow(it),kit.spaced())}
            }
            if(!archive && (live.isNotEmpty() || old.any{!it.finished})){
                addView(kit.section("ادامهٔ مسابقه",RoyalIcon.PLAY))
                live.forEachIndexed{i,m->val row=studioRow(m);addView(row,kit.spaced());if(enter)revealStudio(row,i*50+100)}
                old.filterNot{it.finished}.forEach{addView(builtRow(it),kit.spaced())}
            }
            if(archive){enter=false;return@scaffold}
            addView(kit.section("طرح‌های من",RoyalIcon.CARDS,kit.button(category.ifBlank{"دسته‌ها"},ButtonKind.GHOST,height=40){
                val cats=definitions.values.map{it.category}.distinct()
                pick("دسته‌بندی",listOf("همه")+cats){category=cats.getOrNull(it-1)?:"";host.refresh()}
            }))
            if(definitions.isEmpty() && classic.ids.isEmpty())addView(emptyState(RoyalIcon.SLIDERS,"اولین قانونت را بساز","مثلاً هر کس به ۵۰۰ امتیاز یا سه خطا رسید، می‌بازد."))
            val cards=definitions.filterValues{category==""||category==it.category}.map{(id,d)->
                val plays=games.filter{it.template==id}
                val card=kit.panel(PanelStyle.RAISED,12).apply{
                    addView(kit.listRow(kit.iconChip(listOf(RoyalIcon.CROWN,RoyalIcon.STAR,RoyalIcon.FLAG,RoyalIcon.TROPHY)[(id.hashCode() and 3)]),d.name,
                        kit.n("${d.category} • ${d.players} ${d.mode.fa} • ${plays.size} مسابقه"),
                        kit.iconButton(RoyalIcon.MENU,"عملیات "+d.name){
                            pick(d.name,listOf("تکثیر","فایل طرح","حذف طرح")){n->when(n){
                                0->design(d.copy(name="رونوشت "+d.name.take(48),version=1))
                                1->host.shareFile("divan-studio.json",d.json().toString(),"application/json")
                                2->kit.confirm("حذف طرح","مسابقه‌ها باقی می‌مانند.","حذف",true){book.erase(id);category="";host.refresh()}
                            }}
                        }))
                    addView(hint(d.description))
                    plays.firstOrNull()?.let{addView(hint("آخرین وضعیت • "+it.state.verdict(),Royal.turquoiseLight))}
                    plays.firstOrNull{it.state.finished}?.let{addView(hint("آخرین نتیجه • "+it.state.verdict()))}
                    addView(kit.grid(2,listOf(kit.button("شروع",icon=RoyalIcon.PLAY){authorizeTemplate(id){host.push(StudioSetup(host,d,id))}},
                        kit.button("ویرایش",ButtonKind.SECONDARY,RoyalIcon.EDIT){design(d,id)})))
                }
                card as View to (d.name+" "+d.category+" "+d.description)
            }
            kit.searchFilter("جست‌وجوی طرح",cards,query){query=it}?.let{addView(it)}
            cards.forEachIndexed{i,(v,_)->addView(v,kit.spaced(9));if(enter)revealStudio(v,140+55*i)}
            classic.ids.forEach{id->
                val d=classic.template(id)
                addView(kit.listRow(kit.iconChip(RoyalIcon.CARDS),d.name,"کلاسیک • "+d.kind.title){launchTemplate(id,d)},kit.spaced())
            }
            if(!archive && games.any{it.state.finished}){
                addView(kit.section("آخرین نتایج",RoyalIcon.HISTORY))
                games.filter{it.state.finished}.take(3).forEach{addView(studioRow(it),kit.spaced())}
            }
            enter=false;galleryIn=false
        }
    }
}
