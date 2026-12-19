package com.meysam.divanemtiaz

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

internal fun Screen.familyRow(m:FamilyMatch)=kit.listRow(kit.iconChip(if(m.complete) RoyalIcon.TROPHY else RoyalIcon.PLAY),
    "اسم فامیل • "+m.mode+if(m.complete) " • پایان" else " • ادامه",
    kit.n("${m.history.size} از ${m.rules.rounds} دور • ${m.rules.names.joinToString("، ")}")) {
    if(m.mode=="شبکه" && !m.complete && BoardNetwork.available()) BoardNetwork.family(host,m)
    else host.push(FamilyPlay(host,m))
}

internal class FamilySetup(host:MainActivity):PlayScreen(host) {
    private val kv=host.repo.store
    private val saved=kv.get("family_preset")?.let { runCatching { FamilyRules.read(JSONObject(it)) }.getOrNull() }
    private val category=(saved?.categories?:FamilyLexicon.categories.take(6)).toMutableList()
    private val names=MutableList(8) { i -> saved?.names?.getOrNull(i)?:kit.n("بازیکن ${i+1}") }
    private val avatars=MutableList(8) { i->saved?.avatars?.getOrNull(i)?:10001+i }
    private var count=saved?.names?.size?:3
    private var seconds=saved?.seconds?:90
    private var rounds=saved?.rounds?:3
    private var minimum=saved?.minimum?:1
    private var merge=saved?.merge?:true
    private var easy=saved?.easy?:true
    private var teams=saved?.teams?:false
    private val scores=(saved?.scores?:listOf(10,5,20,0)).toMutableList()
    private var editing=false
    private fun rules(n:Int=count)=FamilyRules(category.toList(),names.take(n),seconds,rounds,minimum.coerceAtMost(category.size),
        merge,easy,n>1 && teams,scores.toList(),avatars.take(n))
    private fun start(mode:String) {
        val r=runCatching { rules(if(mode=="تمرین") 1 else count) }.getOrNull()
        if(r==null) { kit.toast("نام‌ها و دسته‌ها تکراری نباشند. برای تیمی ۴، ۶ یا ۸ نفر انتخاب کنید."); return }
        if(mode=="ذخیره") {
            kv.write(mapOf("family_preset" to r.encode().toString()))
            kit.toast("چیدمان برای بازی بعد ذخیره شد")
            return
        }
        Gate.open(this,if(mode=="کاغذی") "referee.family" else "play.family") {
            val m=FamilyMatch(r,mode)
            FamilyBook(kv).save(m)
            if(mode=="شبکه") BoardNetwork.family(host,m) else host.push(FamilyPlay(host,m))
        }
    }
    override fun build():View=scaffold("اسم فامیل","حرف، سرعت و حضور ذهن") {
        if (!BoardNetwork.available()) addView(browserConnectNotice(), kit.spaced())
        val book=FamilyBook(kv)
        book.ids.asSequence().mapNotNull { runCatching { book.read(it) }.getOrNull() }.firstOrNull { !it.complete }?.let {
            addView(familyRow(it),kit.spaced())
        }
        addView(kit.panel(PanelStyle.RAISED,14).apply {
            addView(kit.text(kit.n("$rounds دور   •   $seconds ثانیه   •   ${category.size} ستون"),TextStyle.HEADING,Royal.goldLight))
            addView(kit.text(category.joinToString("   •   "),TextStyle.LABEL))
            addView(kit.grid(2,listOf(
                kit.button("تمرین فردی",icon=RoyalIcon.PLAY) { start("تمرین") },
                kit.button("بازی کاغذی",ButtonKind.SECONDARY,RoyalIcon.EDIT) { start("کاغذی") }
            )))
        },kit.spaced())
        if(BoardNetwork.available()) {
            addView(kit.section("گوشی‌های جدا • وای‌فای محلی",RoyalIcon.PLAYERS))
            addView(kit.grid(2,listOf(kit.button("ساخت اتاق") { start("شبکه") },
                kit.button("ورود با کد",ButtonKind.SECONDARY) { BoardNetwork.family(host,null) })),kit.spaced())
        }
        addView(kit.button(if(editing) "بستن تنظیمات" else "بازیکنان و قواعد",ButtonKind.SECONDARY,RoyalIcon.SLIDERS) { editing=!editing; host.refresh() })
        if(!editing) {
            addView(kit.text("پیش از استپ، دست‌کم "+kit.n(minimum)+" ستون را پر کنید. پاسخ ناشناخته با داوری بررسی می‌شود.",TextStyle.LABEL))
            addView(kit.text(kit.n("متفاوت ${scores[0]} • مشترک ${scores[1]} • تنها ${scores[2]} • خالی یا غلط ${scores[3]}")))
            return@scaffold
        }
        addView(kit.stepperRow("بازیکنان","تمرین با نفر اول",count,2,8,1) { count=it;host.refresh() })
        addView(kit.switchRow("دو تیم","اعضای هر تیم به صورت یکی در میان",teams) { teams=it;host.refresh() })
        for(i in 0 until count) addView(kit.horizontal().apply {
            addView(kit.avatar(avatars[i],42).apply { setOnClickListener {
                avatarPicker(avatars[i]) { avatars[i]=it;host.refresh() }
            } })
            addView(kit.weight(kit.button(names[i]+if(teams) kit.n(" • تیم ${i%2+1}") else "",ButtonKind.GHOST) {
                kit.textPrompt("نام بازیکن",names[i]) { if(it.isNotBlank()) { names[i]=it.trim().take(20);host.refresh() } }
            }))
        })
        addView(kit.section("دسته‌ها • ۱ تا ۱۰",RoyalIcon.MENU))
        addView(kit.grid(3,(FamilyLexicon.categories+category).distinct().map { c ->
            kit.chip(c,c in category) {
                if(c in category && category.size>1) category.remove(c)
                else if(c !in category && category.size<10) category.add(c)
                minimum=minOf(minimum,category.size);host.refresh()
            }
        }))
        addView(kit.button("دستهٔ تازه",ButtonKind.GHOST,RoyalIcon.PLUS) {
            kit.textPrompt("نام دسته","") { raw ->
                val c=raw.trim().take(18)
                if(c.isNotBlank() && category.size<10 && c !in category) { category.add(c);host.refresh() }
                else kit.toast("دستهٔ تکراری یا بیش از ۱۰ دسته")
            }
        })
        addView(kit.stepperRow("دورها",null,rounds,1,30,1) { rounds=it })
        addView(kit.stepperRow("زمان هر دور","ثانیه",seconds,10,600,10) { seconds=it })
        addView(kit.stepperRow("حداقل پاسخ برای استپ",null,minimum,1,category.size,1) { minimum=it })
        addView(kit.switchRow("آ و ا یک حرف باشند",null,merge) { merge=it })
        addView(kit.switchRow("حذف حروف سخت","ث، ذ، ژ، ض، ظ و غ",easy) { easy=it })
        listOf("پاسخ متفاوت","پاسخ تکراری","تنها پاسخ معتبر","خالی یا نادرست").forEachIndexed { i,t ->
            addView(kit.stepperRow(t,null,scores[i],0,100,1) { scores[i]=it })
        }
        addView(kit.button("ذخیرهٔ چیدمان") { start("ذخیره") })
    }
}

internal fun PlayScreen.familyFields(parent:LinearLayout,r:FamilyRules,answers:MutableList<String>,writable:()->Boolean,changed:()->Unit) {
    r.categories.forEachIndexed { i,c ->
        parent.addView(kit.horizontal(Gravity.CENTER_VERTICAL).apply {
            addView(kit.weight(kit.text(c,TextStyle.LABEL_BOLD,Royal.goldLight),.34f))
            addView(kit.weight(kit.field(c,answers[i]).apply {
                addTextChangedListener(object:TextWatcher {
                    override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
                    override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) {}
                    override fun afterTextChanged(s:Editable?) {
                        if(!writable()) return
                        val raw=s?.toString().orEmpty()
                        answers[i]=raw.take(24)
                        if(raw.length>24) setText(answers[i]) else changed()
                    }
                })
            }))
        },kit.spaced(6))
    }
}
internal fun PlayScreen.familyTable(parent:LinearLayout,m:FamilyMatch) {
    val r=m.rules
    val totals=m.totals
    if(r.teams) parent.addView(kit.text(kit.n("تیم ۱   ${m.teamScores[0]}     •     تیم ۲   ${m.teamScores[1]}"),TextStyle.HEADING,Royal.turquoiseLight))
    for(i in totals.indices.sortedByDescending { totals[it] }) {
        val top=m.complete && !r.teams && totals[i]==totals.max()
        parent.addView(kit.listRow(kit.avatar(r.avatars[i],38),r.names[i]+if(r.teams) kit.n(" • تیم ${i%2+1}") else "",
            (if(top) "برنده   " else "")+kit.n("${totals[i]} امتیاز"),titleColor=if(top) Royal.goldLight else Royal.ivory))
    }
}

internal class FamilyPlay(host:MainActivity,private val m:FamilyMatch):PlayScreen(host) {
    private val r=m.rules
    private val book=FamilyBook(host.repo.store)
    private val storage="draft_family_"+m.id
    private val handler=Handler(Looper.getMainLooper())
    private var letter:Char?=null
    private var answers=MutableList(r.categories.size) { "" }
    private var points=MutableList<Int?>(r.names.size) { null }
    private var judge:FamilyJudge?=null
    private var deadline=0L
    private var clock:TextView?=null
    private var remaining=r.seconds*1000L
    init {
        host.repo.store.get(storage)?.let { raw ->
            val o=JSONObject(raw)
            if(!m.complete && o.getInt("round")==m.round) {
                letter=o.getString("letter").single()
                answers=o.getJSONArray("a").words().toMutableList()
                remaining=o.getLong("left")
                points=o.getJSONArray("p").points().map { it.takeIf { v->v>=0 } }.toMutableList()
                if(o.getBoolean("lock")) judge=FamilyJudge(r,letter!!,listOf(answers.toList()))
            }
        }
    }
    private fun now()=SystemClock.elapsedRealtime()
    private fun save() {
        val data=letter?.let {
            JSONObject().put("round",m.round).put("letter",it.toString()).put("a",JSONArray(answers))
                .put("p",JSONArray(points.map { v -> v?:-1 })).put("lock",judge!=null).put("left",left()).toString()
        }
        host.repo.store.write(mapOf(storage to data))
    }
    private fun left()=if(deadline>0) maxOf(0L,deadline-now()) else remaining
    private val beat=object:Runnable {
        override fun run() {
            if(deadline==0L || host.current!==this@FamilyPlay) return
            val ms=left()
            clock?.text=kit.n("حرف $letter     •     ${(ms+999)/1000} ثانیه")
            if(ms==0L) lock() else handler.postDelayed(this,200)
        }
    }
    private fun resume() {
        handler.removeCallbacks(beat)
        if(letter!=null && judge==null && m.mode=="تمرین") {
            if(deadline==0L) deadline=now()+remaining
            handler.post(beat)
        }
    }
    override fun onShow()=resume()
    override fun onHide() {
        handler.removeCallbacks(beat)
        remaining=left();deadline=0;save()
    }
    private fun lock() {
        if(judge!=null || letter==null) return
        if(left()>0 && answers.count { FamilyLexicon.key(it,r.merge).isNotBlank() }<r.minimum) {
            kit.toast(kit.n("حداقل ${r.minimum} پاسخ لازم است"));return
        }
        handler.removeCallbacks(beat)
        remaining=0;deadline=0
        judge=FamilyJudge(r,letter!!,listOf(answers.toList()))
        save();host.refresh()
    }
    private fun finish(rev:Int,score:List<Int>,notes:List<String>) {
        if(rev!=m.round || m.complete) return
        m.record(rev,requireNotNull(letter),score,notes)
        book.save(m)
        letter=null;judge=null;remaining=r.seconds*1000L
        answers=MutableList(r.categories.size) { "" };points=MutableList(r.names.size) { null }
        save();savedScroll=0;host.refresh()
    }
    override fun build():View {
        val rev=m.round
        val j=judge
        val running=letter!=null && j==null && m.mode=="تمرین"
        return scaffold("اسم فامیل",if(m.complete) "نتیجهٔ نهایی" else kit.n("دور $rev از ${r.rounds} • ${m.mode}"),
            bottom=if(running) kit.button("استپ",icon=RoyalIcon.FLAG) { lock() } else null) {
            if(m.complete || m.mode=="شبکه" || letter==null) {
                if(!m.complete && m.mode!="شبکه") {
                    fun begin(c:Char) {
                        if(letter!=null || c !in m.available()) return
                        letter=c;save();host.refresh();resume()
                    }
                    addView(kit.button("حرف تصادفی",icon=RoyalIcon.PLAY) { begin(m.draw()) })
                    addView(kit.chipRail(m.available().map { ch ->kit.chip(ch.toString(),false) { begin(ch) } }))
                    addView(kit.text("یک حرف انتخاب کنید یا قرعه بزنید.",TextStyle.LABEL,Royal.muted))
                }
                familyTable(this,m)
                for(h in m.history.asReversed()) {
                    addView(kit.section("حرف "+h.letter))
                    h.points.forEachIndexed { i,n -> addView(kit.text(r.names[i]+"   "+kit.n(n))) }
                    if(h.reasons.isNotEmpty()) addView(kit.text(h.reasons.joinToString(" • "),TextStyle.CAPTION))
                }
            } else if(m.mode=="کاغذی") {
                addView(kit.text("حرف $letter",TextStyle.TITLE,Royal.goldLight,Gravity.CENTER))
                r.names.forEachIndexed { i,n ->
                    addView(kit.button(n+"   •   "+(points[i]?.let { kit.n(it) }?:"ثبت امتیاز"),ButtonKind.SECONDARY) {
                        kit.numberPrompt(n,points[i],false,"۰ تا ۱۰۰۰۰") {
                            if(it in 0..10000) { points[i]=it;save();host.refresh() } else kit.toast("امتیاز معتبر نیست")
                        }
                    })
                }
                addView(kit.button("پایان دور") {
                    if(points.contains(null)) kit.toast("امتیاز همه را ثبت کنید")
                    else kit.confirm("پایان دور",points.joinToString(" • ") { kit.n(it!!) }) { finish(rev,points.filterNotNull(),emptyList()) }
                })
            } else if(j==null) {
                clock=kit.text("حرف $letter",TextStyle.TITLE,Royal.goldLight,Gravity.CENTER)
                addView(clock)
                familyFields(this,r,answers,{ judge==null && left()>0 }) { save() }
            } else {
                addView(kit.section("داوری • حرف $letter",RoyalIcon.FLAG))
                for(i in j.cells) {
                    addView(kit.listRow(null,r.categories[i]+"   •   "+j.word(i).ifBlank { "—" },j.reason(i)))
                    if(j.notes[i]!="خالی") addView(kit.grid(2,listOf(true,false).map { valid ->
                        kit.button(if(valid) "پذیرش" else "رد پاسخ",if(j.accepted(i)==valid) ButtonKind.SUCCESS else ButtonKind.GHOST) {
                            j.rule(i,valid,if(valid) "تأیید در تمرین" else "رد در تمرین");host.refresh()
                        }
                    }))
                }
                addView(kit.button("ثبت نتیجهٔ تمرین") {
                    if(j.cells.any { j.accepted(it)==null }) kit.toast("پاسخ‌های نامشخص را داوری کنید")
                    else if(!j.closed) finish(rev,j.finish(),j.cells.map { j.reason(it) })
                })
            }
        }
    }
}
