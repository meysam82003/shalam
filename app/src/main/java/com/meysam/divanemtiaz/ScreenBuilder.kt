package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View
import java.io.ByteArrayOutputStream

private fun symbol(kind:TemplateKind)=when(kind) {
    TemplateKind.CARDS -> RoyalIcon.CARDS
    TemplateKind.GRID -> RoyalIcon.MENU
    TemplateKind.QUIZ -> RoyalIcon.RULES
    TemplateKind.WORD -> RoyalIcon.EDIT
    TemplateKind.WHEEL -> RoyalIcon.STAR
    TemplateKind.TEAMS -> RoyalIcon.PLAYERS
    TemplateKind.SCORE -> RoyalIcon.TROPHY
}

private fun Blueprint.ink()=listOf(Royal.goldLight,Royal.turquoiseLight,Royal.ivory,Royal.crimsonLight)[tint]

internal fun Screen.authorizeTemplate(id:String?, action:(Boolean)->Unit) {
    Gate.open(this,"builder") {
        val slot=BuilderBook(host.repo.store).slot(id)
        when {
            slot<0 -> kit.toast("این بازی دیگر موجود نیست")
            slot<3 -> action(false)
            else -> Gate.open(this,"builder.extra") { action(true) }
        }
    }
}

internal fun Screen.builtRow(game:BuiltMatch):View=matchCard("builder",game.rule.name,BuilderBook(host.repo.store).time(game.id),game.finished,
    game.names.mapIndexed{i,n->ParticipantLine(n,listOf(game.avatars.getOrNull(i)?:knownAvatar(n,game.rule.kind==TemplateKind.TEAMS)),game.totals[i].toString(),game.finished && i in game.leaders)},
    game.rule.kind.title+" • دور "+game.round,{BuilderBook(host.repo.store).removeMatch(game.id)}){host.push(BuiltPlay(host,game,false))}

internal fun Screen.launchTemplate(id:String,rule:Blueprint)=authorizeTemplate(id) { host.push(BuiltSetup(host,rule,id)) }

internal class ClassicWorkshop(host:MainActivity):PlayScreen(host){
    override val adTarget get()="builder"
    private val book=BuilderBook(host.repo.store)
    private var choosing=false
    private fun edit(rule:Blueprint,id:String?=null)=authorizeTemplate(id) {
        choosing=false
        host.push(TemplateEditor(host,rule,id))
    }
    private fun importRule() {
        host.pickDocument(false,"") { uri ->
            if(uri==null) return@pickDocument
            val rule=runCatching {
                requireNotNull(host.contentResolver.openInputStream(uri)).use { stream ->
                    val out=ByteArrayOutputStream()
                    val buf=ByteArray(4096)
                    while(true) {
                        val n=stream.read(buf)
                        if(n<0) break
                        require(n>0 && out.size()+n<=131072)
                        out.write(buf,0,n)
                    }
                    val raw=out.toByteArray().decodeToString(throwOnInvalidSequence=true)
                    if(org.json.JSONObject(raw).optInt("schema")==2)
                        GameDefinition.read(org.json.JSONObject(raw)) else Blueprint.parse(raw)
                }
            }.getOrNull()
            if(rule==null) kit.toast("فایل بازی معتبر نیست یا بیش از ۱۲۸ کیلوبایت است")
            else if(rule is GameDefinition)authorizeTemplate(null){host.push(StudioDesign(host,rule))}
            else edit((rule as Blueprint).copy(version=1))
        }
    }

    override fun build():View=scaffold("الگوهای کلاسیک","بازی‌های قبلی و ورود از فایل") {
        addView(kit.grid(2,listOf(
            kit.button(if(choosing) "بستن الگوها" else "بازی تازه",icon=RoyalIcon.PLUS) {
                choosing=!choosing
                host.refresh()
            },
            kit.button("ورود از فایل",ButtonKind.SECONDARY,RoyalIcon.SHARE) { importRule() }
        )),kit.spaced())
        if(choosing) {
            addView(kit.section("الگوی شروع",RoyalIcon.CARDS))
            addView(kit.grid(2,TemplateKind.values().map { k ->
                kit.button(k.title,ButtonKind.SECONDARY,symbol(k),64) { edit(Blueprint(k)) }
            }),kit.spaced(12))
        }
        val recent=book.matches.mapNotNull { runCatching { book.match(it) }.getOrNull() }
        if(recent.isNotEmpty()) {
            addView(kit.section("آخرین مسابقه‌ها",RoyalIcon.HISTORY))
            addView(kit.listGroup(recent.map { builtRow(it) }),kit.spaced())
        }
        if(book.ids.isEmpty() && !choosing) {
            addView(emptyState(RoyalIcon.CARDS,"قانون بازی با شماست","یک الگو انتخاب کنید، قانون و امتیازها را تنظیم کنید و قبل از ذخیره یک دور آزمایشی بازی کنید."))
        }
        book.ids.forEachIndexed { index,id ->
            val rule=runCatching { book.template(id) }.getOrNull() ?: return@forEachIndexed
            addView(kit.panel(PanelStyle.RAISED,14).apply {
                addView(kit.text(rule.name,TextStyle.TITLE,rule.ink()))
                val badge=if(index>=3 && !ProState.access("builder.extra").allowed) " • ویژه" else ""
                addView(kit.text(rule.kind.title+" • ویرایش "+kit.n(rule.version)+badge,TextStyle.LABEL,Royal.muted),kit.spaced(8))
                addView(kit.grid(2,listOf(
                    kit.button("بازی کن",icon=RoyalIcon.PLAY) {
                        authorizeTemplate(id) { host.push(BuiltSetup(host,rule,id)) }
                    },
                    kit.button("ویرایش",ButtonKind.SECONDARY,RoyalIcon.EDIT) { edit(rule,id) }
                )),kit.spaced(6))
                addView(kit.button("برداشتن رونوشت در قانون‌ساز",ButtonKind.GHOST){authorizeTemplate(null){
                    host.push(StudioDesign(host,rule.toStudio()))
                }})
                addView(kit.grid(3,listOf(
                    kit.button("تکثیر",ButtonKind.GHOST) { edit(rule.copy(name="رونوشت "+rule.name.take(38),version=1)) },
                    kit.button("فایل",ButtonKind.GHOST) {
                        host.pickDocument(true,"divan-template.json") { uri ->
                            if(uri!=null) runCatching {
                                requireNotNull(host.contentResolver.openOutputStream(uri)).use {
                                    it.write(rule.json().toString().toByteArray(Charsets.UTF_8))
                                }
                            }.onSuccess { kit.toast("قالب بازی ذخیره شد") }.onFailure { kit.toast("خطا در ذخیرهٔ فایل") }
                        }
                    },
                    kit.button("حذف",ButtonKind.GHOST) {
                        kit.confirm("حذف قالب", "مسابقه‌های ذخیره‌شده باقی می‌مانند.", "حذف",true) {
                            book.erase(id)
                            host.refresh()
                        }
                    }
                )))
            },kit.spaced(10))
        }
    }
}

private class TemplateEditor(host:MainActivity,private var r:Blueprint,private val id:String?):PlayScreen(host){
    override val adTarget get()="builder"
    private fun update(block:()->Blueprint) {
        try { r=block(); host.refresh() }
        catch(_:IllegalArgumentException) { kit.toast("مقدار نامعتبر یا تکراری است. محدودیت طول و قالب نوشته را بررسی کنید.") }
    }
    override fun build():View=scaffold("طراحی بازی",r.kind.title,bottom=kit.grid(2,listOf(
        kit.button("ذخیرهٔ بازی",icon=RoyalIcon.SAVE) {
            authorizeTemplate(id) { unlimited ->
                BuilderBook(host.repo.store).save(r,id,unlimited)
                host.pop()
            }
        },
        kit.button("اجرای آزمایشی",ButtonKind.SECONDARY,RoyalIcon.PLAY) {
            authorizeTemplate(id) { host.push(BuiltSetup(host,r,id,true)) }
        }
    ))) {
        val k=r.kind
        addView(kit.panel(PanelStyle.RAISED,14).apply {
            addView(kit.icon(symbol(k),r.ink(),36))
            addView(kit.text(r.name,TextStyle.TITLE,r.ink()))
            addView(kit.text(k.guide,TextStyle.BODY,Royal.ivory),kit.spaced(10))
            addView(kit.button("تغییر نام",ButtonKind.SECONDARY,RoyalIcon.EDIT,44) {
                kit.textPrompt("نام بازی تا ۴۸ نویسه",r.name) { s -> update { r.copy(name=s) } }
            })
            addView(kit.choiceRow("رنگ",null,listOf(0 to "طلا",1 to "آبی",2 to "صدف",3 to "سرخ"),r.tint) {
                update { r.copy(tint=it) }
            })
        },kit.spaced())
        addView(kit.section("قانون مسابقه",RoyalIcon.SLIDERS))
        if(k==TemplateKind.GRID) {
            addView(kit.stepperRow("اندازهٔ ضلع","دو بازیکن و یک دور",r.size,3,5,1) { r=r.copy(size=it) })
        } else {
            addView(kit.stepperRow(if(k==TemplateKind.TEAMS) "تعداد تیم" else "تعداد نفر",null,r.players,2,8,1) { r=r.copy(players=it) })
            addView(kit.stepperRow("دور",null,r.rounds,1,30,1) { r=r.copy(rounds=it) })
            addView(kit.button("هدف امتیاز  •  "+if(r.target==0) "ندارد" else kit.n(r.target),ButtonKind.SECONDARY) {
                kit.numberPrompt("هدف تا ۱۰۰۰۰، صفر برای حذف",r.target,false) { n -> update { r.copy(target=n) } }
            })
            addView(kit.switchRow("شکستن تساوی","تا سه دور اضافه با فرصت برابر",r.extraRound) { r=r.copy(extraRound=it) })
        }
        if(k!=TemplateKind.SCORE) addView(kit.stepperRow("پاداش",null,r.gain,1,100,1) { r=r.copy(gain=it) })
        if(k.examples.isNotEmpty()) addView(kit.stepperRow("جریمه",null,r.penalty,-100,0,1) { r=r.copy(penalty=it) })
        addView(kit.stepperRow("ضریب امتیاز",null,r.multiplier,1,10,1) { r=r.copy(multiplier=it) })
        addView(kit.stepperRow("ثانیه در هر نوبت","صفر برای حذف زمان‌سنج داور",r.seconds,0,600,5) { r=r.copy(seconds=it) })
        if(k.examples.isNotEmpty()) {
            val title=if(k==TemplateKind.QUIZ) "پرسش و پاسخ با جداکنندهٔ |" else "متن کارت تا ۱۸۰ نویسه"
            addView(kit.section("کارت‌های بازی",RoyalIcon.CARDS))
            addView(kit.button("افزودن کارت",ButtonKind.SECONDARY,RoyalIcon.PLUS) {
                kit.textPrompt(title,"") { s -> update { r.copy(items=r.items+s) } }
            },kit.spaced())
            r.items.forEachIndexed { i,line ->
                addView(kit.horizontal().apply {
                    addView(kit.weight(kit.button(line,ButtonKind.GHOST) {
                        kit.textPrompt(title,line) { s -> update { r.copy(items=r.items.toMutableList().apply { set(i,s) }) } }
                    }))
                    if(r.items.size>1) addView(kit.iconButton(RoyalIcon.TRASH,"حذف کارت",ButtonKind.GHOST,44) {
                        update { r.copy(items=r.items-line) }
                    })
                })
            }
        }
    }
}

private class BuiltSetup(host:MainActivity,private val rule:Blueprint,private val id:String?,private val preview:Boolean=false):PlayScreen(host){
    override val adTarget get()="builder"
    private val portraits=MutableList(rule.players){10001+it%4}
    private val names=MutableList(rule.players) { (if(rule.kind==TemplateKind.TEAMS) "تیم " else "بازیکن ")+kit.n(it+1) }
    override fun build():View=scaffold(rule.name,if(preview) "آزمایشی • ذخیره نمی‌شود" else rule.kind.title,
        bottom=kit.button("شروع مسابقه",icon=RoyalIcon.PLAY) {
            authorizeTemplate(id) {
                val game=runCatching { BuiltMatch(rule,names,avatars=portraits.toList()) }.getOrNull()
                if(game==null) kit.toast("نام‌ها را کوتاه و متفاوت انتخاب کنید")
                else {
                    if(!preview) BuilderBook(host.repo.store).storeMatch(game)
                    host.replace(BuiltPlay(host,game,preview))
                }
            }
        }) {
        addView(designButton("builder","بازی‌ساز"),kit.spaced(6))
        addView(kit.text(rule.kind.guide,TextStyle.BODY,rule.ink()),kit.spaced())
        addView(kit.section("به ترتیب نوبت",RoyalIcon.PLAYERS))
        names.forEachIndexed { i,s ->
            addView(kit.listRow(kit.avatar(portraits[i],40),s,"نام و تصویر",kit.iconButton(RoyalIcon.PLAYERS,"از فهرست"){
                rosterPicker(rule.kind==TemplateKind.TEAMS){names[i]=it.name;portraits[i]=it.avatar;host.refresh()}
            }){
                pick(s,listOf("تغییر نام","انتخاب کاراکتر")){choice->
                    if(choice==0)kit.textPrompt("نام تا ۳۶ نویسه",s){names[i]=it;host.refresh()}
                    else avatarPicker(portraits[i]){portraits[i]=it;host.refresh()}
                }
            },kit.spaced(6))
        }
    }
}

private class BuiltPlay(host:MainActivity,private val m:BuiltMatch,private val preview:Boolean):PlayScreen(host){
    override val adTarget get()="builder"
    private val r=m.rule
    private var previous:List<Int>?=null
    private var showing=false
    private var revealed=false
    private var timer:Countdown?=null
    override fun onHide() { timer?.pause() }
    private fun record() {
        timer?.pause()
        timer=null
        revealed=false
        if(!preview) BuilderBook(host.repo.store).storeMatch(m)
        host.refresh()
    }

    override fun build():View {
        val prev=previous
        previous=null
        val style=host.skin("builder")
        val play=prev!=null && motionAllowed()
        val duel=if(play && prev!=null && m.names.size==2)
            menfiDuel(prev.indices.map{m.totals[it].compareTo(prev[it])}) else null
        val wait=if(duel!=null)DuelArt.LENGTH else 0L
        val reveal=showing && motionAllowed()
        showing=false
        val seq=m.revision
        val k=r.kind
        fun act(n:Int) {
            if(host.current!==this || seq!=m.revision || m.finished) return
            if(n !in -9999..9999) { kit.toast("حداکثر چهار رقم وارد کنید"); return }
            previous=m.totals
            m.play(seq,n)
            record()
        }
        return scaffold(r.name,if(preview) "اجرای آزمایشی" else "ویرایش ${kit.n(r.version)} • دور ${kit.n(m.round)}") {
            val board=kit.grid(2,m.names.mapIndexed { i,name ->
                val active=!m.finished && m.turn==i
                kit.panel(if(active) PanelStyle.SELECTED else PanelStyle.FLAT,8).apply {
                    addView(kit.horizontal(Gravity.CENTER).apply{addView(kit.avatar(m.avatars.getOrNull(i)?:knownAvatar(name,r.kind==TemplateKind.TEAMS),32))})
                    addView(kit.text(name,TextStyle.BODY_BOLD,if(active) r.ink() else Royal.ivory,Gravity.CENTER,1))
                    if(style==ScoreDesign.CLASSIC)addView(kit.text(kit.n(m.totals[i]),TextStyle.NUMBER_L,r.ink(),Gravity.CENTER))
                    else addView(studioNumber(m.totals[i],style,play && prev?.getOrNull(i)!=m.totals[i],wait),-1,kit.dp(44))
                }
            })
            if(duel==null)addView(board,kit.spaced()) else {
                val sides=m.names.mapIndexed{i,name->Side(name,m.avatars.getOrNull(i)?:knownAvatar(name,r.kind==TemplateKind.TEAMS))}
                val label=prev!!.indices.filter{m.totals[it]<prev[it]}.joinToString(" و "){m.names[it]}
                addView(RoundBanner(this@BuiltPlay,sides,duel,board,true,"کسر امتیاز • "+label),kit.spaced())
            }
            if(m.finished) {
                addView(kit.button("گزارش نوبت‌ها",ButtonKind.SECONDARY,RoyalIcon.CHART){
                    val replay=BuiltMatch(r,m.names,m.seed)
                    val rows=kit.vertical()
                    m.playedMoves().forEachIndexed{i,v->
                        val n=replay.turn
                        val prior=replay.totals
                        replay.play(i,v)
                        val delta=prior.indices.filter{prior[it]!=replay.totals[it]}.joinToString("، "){
                            m.names[it]+" "+kit.signed(replay.totals[it]-prior[it])
                        }
                        rows.addView(participant(ParticipantLine(m.names[n],listOf(m.avatars.getOrNull(n)?:knownAvatar(m.names[n])),
                            detail="نوبت ${i+1} • "+delta.ifEmpty{"بدون تغییر امتیاز"})),kit.spaced(5))
                    }
                    kit.dialog("گزارش نوبت‌ها",body=rows,actions=listOf(DialogAction("بستن"))).show()
                })
                addView(kit.panel(PanelStyle.RAISED,18).apply {
                    gravity=Gravity.CENTER
                    if(m.leaders.size==1)addView(AwardView(this@BuiltPlay,play,delay=wait),-1,kit.dp(54))
                    addView(kit.text(if(m.leaders.size==1) "قهرمان مسابقه" else "تساوی",TextStyle.HEADING,Royal.ivory))
                    addView(kit.text(m.leaders.joinToString(" و ") { m.names[it] },TextStyle.TITLE,r.ink(),Gravity.CENTER))
                },kit.spaced())
            } else {
                addView(kit.text("نوبت "+m.names[m.turn],TextStyle.HEADING,r.ink(),Gravity.CENTER),kit.spaced())
                if(r.seconds>0) {
                    timer?.pause()
                    val ms=timer?.remaining ?: (r.seconds*1000L)
                    val display=kit.text(clockText(ms),TextStyle.NUMBER_L,Royal.ivory,Gravity.CENTER)
                    val counter=Countdown(ms,{ display.text=clockText(it) },{ kit.toast("زمان تمام شد، نتیجه را ثبت کنید") })
                    timer=counter
                    addView(display)
                    addView(kit.button("شروع یا مکث زمان",ButtonKind.SECONDARY,RoyalIcon.TIMER) {
                        if(counter.running) counter.pause() else counter.start()
                    },kit.spaced())
                }
            }
            if(k==TemplateKind.CARDS && m.cardIds.isNotEmpty()) {
                val count=if(m.turn==0) r.players else m.turn
                addView(kit.grid(count.coerceAtMost(4),m.cardIds.takeLast(count).mapIndexed { i,id ->
                    kit.vertical().apply {
                        addView(CourtCardView(host,id,DeckArt.QAJAR,limit=78))
                        addView(kit.text(m.names[i],TextStyle.LABEL,Royal.ivory,Gravity.CENTER))
                    }
                }),kit.spaced())
            }
            if(k==TemplateKind.GRID) {
                addView(kit.grid(r.size,List(r.size*r.size) { i ->
                    kit.button(listOf("·","●","×")[m.cell(i)],ButtonKind.SECONDARY) {
                        if(m.cell(i)==0) act(i)
                    }
                }),kit.spaced())
            }
            if(!m.finished) when(k) {
                TemplateKind.SCORE -> addView(kit.button("ثبت عدد",icon=RoyalIcon.PLUS) {
                    kit.numberPrompt("امتیاز مثبت یا منفی",null,true) { act(it) }
                })
                TemplateKind.CARDS -> addView(kit.button("کشیدن ورق",icon=RoyalIcon.CARDS) { act(0) })
                TemplateKind.GRID -> Unit
                else -> {
                    if(k==TemplateKind.QUIZ) addView(kit.text(m.item.substringBefore('|'),TextStyle.TITLE,Royal.ivory,Gravity.CENTER),kit.spaced())
                    if(!revealed) {
                        val action=when(k) {
                            TemplateKind.QUIZ -> "دیدن پاسخ"
                            TemplateKind.WHEEL -> "قرعهٔ چالش"
                            TemplateKind.WORD -> "فقط اجراکننده ببیند"
                            else -> "نمایش مأموریت"
                        }
                        addView(kit.button(action,icon=RoyalIcon.EYE) { revealed=true; showing=true; host.refresh() })
                    } else {
                        val body=if(k==TemplateKind.QUIZ) m.item.substringAfter('|') else m.item
                        addView(kit.panel(PanelStyle.RAISED,20).apply {
                            addView(present(kit.text(body,TextStyle.TITLE,r.ink(),Gravity.CENTER),play=reveal,style=style))
                        },kit.spaced())
                        addView(kit.grid(2,listOf(
                            kit.button("موفق  "+kit.n(r.gain*r.multiplier)) { act(1) },
                            kit.button("ناموفق  "+kit.n(r.penalty*r.multiplier),ButtonKind.SECONDARY) { act(0) }
                        )))
                    }
                }
            }
            if(m.canUndo) addView(kit.button("برگشت حرکت",ButtonKind.GHOST,RoyalIcon.UNDO) {
                if(m.revision==seq && host.current===this@BuiltPlay) { m.undo(seq); record() }
            })
            if(m.finished) addView(kit.button("بازگشت",ButtonKind.SECONDARY) { host.pop() })
        }
    }
}
