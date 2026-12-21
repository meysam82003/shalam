package com.meysam.divanemtiaz

import android.view.View

internal fun searchKey(s:String)=s.trim().lowercase().replace('ي','ی').replace('ك','ک')
    .filterNot { it.isWhitespace() || it=='\u200c' || it in '\u064b'..'\u065f' }

class GameExplorer(host:MainActivity):PlayScreen(host) {
    private val kv=host.repo.store
    private var category=0
    private var query=""
    private val categories=listOf("همه","محبوب‌ها","ورق","فکری","دورهمی","داوری","سفارشی")
    private class Option(val key:String,val title:String,val group:Int,val icon:RoyalIcon,val open:()->Unit)
    private fun options():List<Option> {
        val list=mutableListOf<Option>()
        if(CardFirstScope.nardApproved) list.add(Option("nard","تخته نرد",3,RoyalIcon.MENU) { host.push(NardSetup(host)) })
        TableGame.values().forEach { g ->
            list.add(Option("desk_"+g.name,g.title,2,RoyalIcon.SPADE) { host.push(TableSetup(host,g)) })
        }
        list.add(Option("sevens","هفت‌خبیث",2,RoyalIcon.SPADE) { Gate.open(this,"play.sevens") { host.push(SevenSetup(host)) } })
        list.add(Option("hezar","هزارتایی",2,RoyalIcon.SPADE) { Gate.open(this,"play.hezar"){host.push(HezarSetup(host))} })
        list.add(Option("dolo","دو لو گشنیز",2,RoyalIcon.SPADE) { Gate.open(this,"play.dolo"){host.push(DoloSetup(host))} })
        list.add(Option("family","اسم فامیل",4,RoyalIcon.EDIT) { host.push(FamilySetup(host)) })
        list.add(Option("mafia","راوی مافیا",4,RoyalIcon.PLAYERS) { Gate.open(this,"mafia") { host.push(MafiaHomeScreen(host)) } })
        list.add(Option("panto","پانتومیم",4,RoyalIcon.PLAYERS) { Gate.open(this,"panto") { host.push(PantoHomeScreen(host)) } })
        list.add(Option("spy","جاسوس",4,RoyalIcon.PLAYERS) { Gate.open(this,"spy") { host.push(SpyHomeScreen(host)) } })
        list.add(Option("ref_sevens","هفت‌خبیث",5,RoyalIcon.TROPHY) { Gate.open(this,"referee.sevens") { host.push(SevenSetup(host,true)) } })
        list.add(Option("ref_hokm","حکم",5,RoyalIcon.TROPHY) { host.push(TableSetup(host,TableGame.HOKM,true)) })
        GameType.values().forEach { g ->
            list.add(Option("ref_"+g.key,g.title,5,RoyalIcon.TROPHY) { Gate.open(this,g.key) { host.push(SetupScreen(host,g)) } })
        }
        val book=BuilderBook(kv)
        book.ids.forEach { id ->
            val r=runCatching { book.template(id) }.getOrNull() ?: return@forEach
            list.add(Option("made_"+id,r.name,6,RoyalIcon.EDIT) { launchTemplate(id,r) })
        }
        return list
    }
    override fun build():View=scaffold("جست‌وجوی بازی","ستاره را لمس کنید تا بازی در محبوب‌ها بماند") {
        addView(kit.horizontal().apply {
            addView(kit.weight(kit.button(query.ifBlank { "نام بازی" },ButtonKind.SECONDARY,RoyalIcon.SEARCH) {
                kit.textPrompt("نام بازی",query) { query=it.take(60); host.refresh() }
            }))
            if(query.isNotBlank()) addView(kit.iconButton(RoyalIcon.CLOSE,"پاک کردن جست‌وجو",ButtonKind.GHOST,48) {
                query=""
                host.refresh()
            })
        },kit.spaced(8))
        val categoryIds=categories.indices.filter{it!=3||CardFirstScope.nardApproved}
        addView(kit.chipRail(categoryIds.map { i ->
            kit.chip(categories[i],category==i,ButtonKind.CHIP_GOLD) { category=i; host.refresh() }
        },categoryIds.indexOf(category).coerceAtLeast(0)),kit.spaced())
        val fav=kv.get("hub_stars").orEmpty().split(',').filter { it.isNotEmpty() }.toMutableSet()
        val recent=kv.get("hub_recent").orEmpty().split(',')
        val rows=options().filter {
            (category==0 || category==1 && it.key in fav || category==it.group) &&
                searchKey(it.title+" "+categories[it.group]).contains(searchKey(query))
        }.sortedBy { recent.indexOf(it.key).takeIf { n -> n>=0 } ?: Int.MAX_VALUE }
        if(rows.isEmpty()) addView(emptyState(RoyalIcon.STAR,"بازی‌ای پیدا نشد","دستهٔ دیگری را انتخاب کنید یا نام کوتاه‌تری بنویسید."))
        else addView(kit.listGroup(rows.map { item ->
            val marked=item.key in fav
            kit.listRow(kit.iconChip(item.icon),item.title,categories[item.group],
                kit.iconButton(RoyalIcon.STAR,if(marked) "برداشتن ستاره" else "افزودن به محبوب‌ها",
                    if(marked) ButtonKind.PRIMARY else ButtonKind.GHOST,44) {
                    if(marked) fav.remove(item.key) else fav.add(item.key)
                    kv.write(mapOf("hub_stars" to fav.joinToString(",")))
                    host.refresh()
                }) {
                kv.write(mapOf("hub_recent" to (listOf(item.key)+recent).distinct().take(8).joinToString(",")))
                item.open()
            }
        }))
    }
}
