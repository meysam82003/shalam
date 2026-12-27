package com.meysam.divanemtiaz

import android.animation.ValueAnimator
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import java.io.ByteArrayOutputStream
import kotlin.math.*

internal fun ReportSnapshot.pdf(format:(String)->String={it}):ByteArray {
    val pdf=PdfDocument()
    val p=Paint(Paint.ANTI_ALIAS_FLAG)
    var page:PdfDocument.Page?=null
    var y=0f
    var num=0
    fun page(title:String){
        page?.let{pdf.finishPage(it)}
        val next=pdf.startPage(PdfDocument.PageInfo.Builder(842,595,++num).create())
        page=next
        p.color=0xff11294a.toInt()
        next.canvas.drawRect(25f,22f,817f,66f,p)
        p.color=Color.WHITE;p.textSize=16f;p.textAlign=Paint.Align.RIGHT
        next.canvas.drawText(format("دیوان امتیاز   •   "+title),799f,50f,p)
        p.textSize=11f;p.color=0xff24456a.toInt()
        next.canvas.drawText(format("صفحه $num   •   "+studioDate(m.start)),810f,578f,p)
        y=76f
    }
    fun wrap(s:String,width:Float):List<String>{
        val lines=mutableListOf<String>()
        var raw=format(s)
        while(raw.isNotEmpty()){
            val length=p.breakText(raw,true,width-12,null).coerceAtLeast(1)
            val split=if(length<raw.length)raw.lastIndexOf(' ',length).takeIf{it>0}?:length else length
            lines+=raw.take(split);raw=raw.drop(split).trimStart()
        }
        return lines
    }
    try{
        for(sheet in sheets()){
            if(sheet.rows.isEmpty())continue
            val batches=sheet.headers.indices.drop(1).chunked(5)
            for(batch in batches){
                val cols=listOf(0)+batch
                val width=792f/cols.size
                fun row(values:List<String>,head:Boolean,n:Int){
                    p.textSize=11f;p.isFakeBoldText=head
                    val lines=cols.map{wrap(values[it],width)}
                    val h=12f+max(1,lines.maxOf{it.size})*16
                    val c=page!!.canvas
                    p.color=if(head)0xffcfdfed.toInt() else if(n%2==0)0xfff0f5fa.toInt() else Color.WHITE
                    c.drawRect(25f,y,817f,y+h,p)
                    p.color=0xff142e49.toInt()
                    lines.forEachIndexed{i,parts->parts.forEachIndexed{j,line->c.drawText(line,810-i*width,y+16+j*16,p)}}
                    y+=h
                    p.isFakeBoldText=false
                }
                fun start(){page(sheet.title);row(sheet.headers,true,0)}
                start()
                sheet.rows.forEachIndexed{i,values->
                    p.textSize=11f
                    val lines=cols.map{wrap(values[it],width)}
                    for(offset in 0 until max(1,lines.maxOf{it.size}) step 25){
                        val h=12f+min(25,max(1,lines.maxOf{it.size}-offset))*16
                        if(y+h>560f)start()
                        if(offset==0 && lines.maxOf{it.size}<=25)row(values,false,i)
                        else{
                            val current=page!!.canvas
                            p.color=0xff142e49.toInt()
                            lines.forEachIndexed{k,parts->parts.drop(offset).take(25).forEachIndexed{j,x->current.drawText(x,810-k*width,y+16+j*16,p)}}
                            y+=h
                        }
                    }
                }
            }
        }
        page?.let{pdf.finishPage(it)}
        return ByteArrayOutputStream().use{pdf.writeTo(it);it.toByteArray()}
    }finally{pdf.close()}
}

private class StudioGraph(val screen:Screen,val points:List<PointStat>,val line:Boolean,animate:Boolean):View(screen.host){
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private var fraction=1f
    private var selection=-1
    private val u=screen.kit.density
    private val low=min(0.0,points.minOf{it.value})
    private val high=max(low+1,points.maxOf{it.value})
    private val labels=points.map{screen.kit.n(it.name+" • "+it.value.printed())}
    private fun x(i:Int)=width-(i+.5f)*width/points.size
    private fun y(v:Double)=(height-30*u-(height-55*u)*(v-low)/(high-low)).toFloat()
    init{
        isClickable=true;isFocusable=true
        contentDescription=labels.take(12).joinToString("، ")
        if(animate && screen.motionAllowed())ValueAnimator.ofFloat(0f,1f).apply{
            duration=850;interpolator=Motion.EASE_OUT;addUpdateListener{fraction=it.animatedFraction;invalidate()};start()
        }
    }
    override fun onDraw(c:Canvas){
        val zero=y(0.0)
        p.color=Royal.alpha(Royal.muted,.4f);p.strokeWidth=u
        c.drawLine(0f,zero,width.toFloat(),zero,p)
        p.strokeCap=Paint.Cap.ROUND
        for(i in points.indices){
            val a=x(i);val b=y(points[i].value*fraction)
            p.color=if(i==selection)Royal.goldLight else if(points[i].value<0)Royal.crimsonLight else Royal.turquoiseLight
            p.strokeWidth=2.3f*u
            if(line){
                if(i>0)c.drawLine(x(i-1),y(points[i-1].value*fraction),a,b,p)
                c.drawCircle(a,b,4*u,p)
            }else{
                val r=min(20*u,width*.31f/points.size)
                c.drawRoundRect(a-r,min(b,zero),a+r,max(b,zero)+1,4*u,4*u,p)
            }
            if(points.size<=6){
                p.textSize=11*u;p.textAlign=Paint.Align.CENTER;p.color=Royal.ivory
                c.drawText(screen.kit.n(points[i].value.printed()),a,max(13*u,b-7*u),p)
                c.drawText(screen.kit.n(points[i].name.take(6)),a,height-6*u,p)
            }
        }
    }
    override fun onTouchEvent(e:MotionEvent):Boolean{
        if(e.action==MotionEvent.ACTION_UP){selection=((width-e.x)*points.size/width).toInt().coerceIn(points.indices);performClick()}
        return true
    }
    override fun performClick():Boolean{
        super.performClick()
        if(selection<0)selection=0
        screen.kit.toast(labels[selection]);invalidate();return true
    }
}

internal class StudioReport(host:MainActivity,private val m:MatchSession,private val preview:Boolean=false):PlayScreen(host){
    override val adTarget get()="builder"
    private val s get()=m.state
    private val d=m.rule
    private var f=ReportFilter()
    private var page=0
    private var sort=0
    private var desc=false
    private var shown=d.metrics.indices.toList()
    private var kind=if(d.scored)0 else 8
    private var focus=0
    private var animate=true
    private var offset=0
    private var metric=0
    private var sharing=false
    private fun refresh(){animate=true;offset=0;host.refreshScore()}
    private fun filters(){
        pick("فیلتر",listOf("فرد یا تیم","مرحله","دور","نوع رویداد","جست‌وجو","پاک کردن همه")){n->
            when(n){
                0->pick("فرد یا تیم",listOf("همه")+s.people.map{it.name}){f=f.copy(person=it-1);focus=max(0,it-1);refresh()}
                1->pick("مرحله",listOf("همه")+d.stages.map{it.name}){f=f.copy(stage=it-1);refresh()}
                2->kit.numberPrompt("شمارهٔ دور • صفر برای همه",null,false){f=f.copy(round=if(it>0)it else -1);refresh()}
                3->pick("نوع رویداد",listOf("همه")+Move.values().dropLast(2).map{it.fa}){f=f.copy(kind=Move.values().getOrNull(it-1));refresh()}
                4->kit.textPrompt("نام، قانون یا حرکت",f.search){f=f.copy(search=it);refresh()}
                5->{f=ReportFilter();refresh()}
            }
        }
    }
    private fun export(report:ReportSnapshot){
        pick("خروجی داور • JSON شامل کل بازی است",listOf("ذخیرهٔ PDF","ذخیرهٔ CSV","ذخیرهٔ JSON","اشتراک PDF","اشتراک CSV","اشتراک JSON")){action->
            if(sharing)return@pick
            sharing=true
            val type=action%3
            val name="divan-studio-"+m.id.take(8)+"."+listOf("pdf","csv","json")[type]
            val persian=settings.general.persianDigits
            Thread{
                val result=runCatching{when(type){
                    0->report.pdf{PersianText.digits(it,persian)}
                    1->report.csv().toByteArray()
                    else->report.json().toString().toByteArray()
                }}
                host.runOnUiThread{
                    sharing=false
                    if(host.current===this){
                        val bytes=result.getOrNull()
                        if(bytes==null)kit.toast("ساخت گزارش ناموفق بود")
                        else if(action>=3)host.shareBytes(name,bytes,listOf("application/pdf","text/csv","application/json")[type])
                        else host.pickDocument(true,name){uri->if(uri!=null)runCatching{
                            requireNotNull(host.contentResolver.openOutputStream(uri)).use{it.write(bytes)}
                        }.onSuccess{kit.toast("گزارش ذخیره شد")}.onFailure{kit.toast("ذخیره ناموفق بود")}}
                    }
                }
            }.start()
        }
    }
    private fun LinearLayout.sheet(sheet:Sheet,action:((Int)->Unit)?=null){
        addView(kit.section(sheet.title,RoyalIcon.CHART))
        if(sheet.rows.isEmpty()){addView(emptyState(RoyalIcon.HISTORY,"داده‌ای نیست","فیلتر یا رویدادهای این مسابقه را بررسی کنید."));return}
        val table=kit.vertical()
        val rows=sheet.rows.drop(offset).take(30)
        val width=kit.dp(if(sheet.headers.size<=3)120 else 105)
        fun row(values:List<String>,index:Int)=kit.horizontal().apply{
            setBackgroundColor(if(index<0)Royal.alpha(Royal.gold,.18f) else Royal.alpha(Royal.muted,if(index%2==0).06f else .13f))
            values.forEachIndexed{i,text->
                val label=kit.text(kit.n(text.ifEmpty{"—"}),if(index<0)TextStyle.LABEL_BOLD else TextStyle.LABEL,
                    if(index<0)Royal.goldLight else Royal.ivory,Gravity.CENTER)
                label.setPadding(kit.dp(6),kit.dp(11),kit.dp(6),kit.dp(11))
                if(index<0 && page==0 && d.scored){label.isClickable=true;label.setOnClickListener{desc=sort==i && !desc;sort=i;refresh()}}
                val person=if(index>=0 && sheet.headers[i]=="نام")s.people.firstOrNull{it.name==text} else null
                val cell=if(person==null)label else kit.horizontal().apply{
                    addView(kit.avatar(person.avatar,28));addView(kit.weight(label))
                }
                addView(cell,LinearLayout.LayoutParams(when(sheet.headers[i]){
                    "زمان","نام"->kit.dp(145)
                    "شرح","شرط و مقدار","نتیجه"->kit.dp(174)
                    else->width
                },-2))
            }
            if(index>=0 && action!=null){isClickable=true;isFocusable=true;setOnClickListener{action(offset+index)}}
        }
        table.addView(row(sheet.headers,-1))
        rows.forEachIndexed{i,v->val item=row(v,i);table.addView(item);if(animate && i<10)revealStudio(item,45*i)}
        addView(android.widget.HorizontalScrollView(host).apply{
            layoutDirection=View.LAYOUT_DIRECTION_RTL;addView(table);isHorizontalScrollBarEnabled=true
        },kit.fill())
        if(sheet.rows.size>30)addView(kit.grid(2,listOf(
            kit.button("قبلی",ButtonKind.GHOST){offset=max(0,offset-30);host.refreshScore()},
            kit.button("بعدی",ButtonKind.GHOST){if(offset+30<sheet.rows.size){offset+=30;host.refreshScore()}}
        )))
    }
    // Keep the draw, prompt and response together even on a narrow phone.
    private fun LinearLayout.turnCards(report:ReportSnapshot){
        val story=report.story()
        val turns=report.records.indices.filter{report.records[it].event.kind in listOf(Move.DRAW,Move.CARD,Move.REPLY)}
            .groupBy{val r=report.records[it];Triple(r.stage,r.round,r.event.player)}.values.toList().asReversed()
        if(turns.isEmpty()){
            addView(emptyState(RoyalIcon.HISTORY,"نوبتی پیدا نشد","فیلترها یا انتخاب‌های مسابقه را بررسی کنید."))
            return
        }
        turns.drop(offset).take(16).forEachIndexed{n,indices->
            val first=report.records[indices.first()]
            val person=s.people[first.event.player]
            val sub=if(person.group)s.people.filter{it.team==first.event.player}.joinToString(" و "){it.name}
                    else s.people.getOrNull(person.team)?.name.orEmpty()
            val block=kit.panel(PanelStyle.NORMAL,12).apply{
                addView(participant(ParticipantLine(first.title,listOf(person.avatar),kit.n("نوبت "+first.round),detail=sub)))
                addView(kit.text(kit.n(d.stages[first.stage].name+" • "+JalaliDate.format(first.event.at,settings.general.persianDigits)),
                    TextStyle.CAPTION,Royal.muted))
                for(i in indices){
                    val event=report.records[i].event
                    val text=story.rows[i]
                    val color=when(event.kind){Move.REPLY->Royal.turquoiseLight;Move.CARD->Royal.ivory;else->Royal.muted}
                    addView(kit.text(kit.n(text[4]),if(event.kind==Move.CARD)TextStyle.BODY_BOLD else TextStyle.LABEL,color),kit.spaced(5))
                    if(text[5].isNotBlank())addView(kit.text(kit.n(text[5]),TextStyle.LABEL,Royal.goldLight),kit.spaced(4))
                }
                setOnClickListener{
                    val details=indices.joinToString("\n\n"){i->story.headers.zip(story.rows[i]).filter{it.second.isNotEmpty()}
                        .joinToString("\n"){it.first+" • "+it.second}}
                    kit.dialog("جزئیات نوبت",kit.n(details),actions=listOf(DialogAction("بستن"))).show()
                }
            }
            addView(block,kit.spaced(8))
            if(animate && n<5)revealStudio(block,70*n)
        }
        if(turns.size>16)addView(kit.grid(2,listOf(
            kit.button("جدیدتر",ButtonKind.GHOST){offset=max(0,offset-16);host.refreshScore()},
            kit.button("قدیمی‌تر",ButtonKind.GHOST){if(offset+16<turns.size){offset+=16;host.refreshScore()}}
        )))
    }
    private fun profile(i:Int){
        val p=s.people[i]
        val book=StudioBook(host.repo.store)
        val matches=(if(preview)listOf(m) else book.games.mapNotNull{runCatching{book.load(it)}.getOrNull()}).filter{it.rule.name==d.name && it.rule.scored==d.scored}.ifEmpty{listOf(m)}.mapNotNull{game->
            val idx=game.state.people.indexOfFirst{it.name==p.name && it.group==p.group}
            if(idx<0)null else game.state to idx
        }.reversed()
        val vals=matches.map{(state,k)->state.value(k,0,Window.TOTAL)}
        fun role(stat:RoleStat)=matches.map{(state,k)->state.d.metrics.indices.filter{state.d.metrics[it].role==stat}.sumOf{state.value(k,it,Window.TOTAL)}}
        val body=kit.vertical().apply{
            addView(participant(ParticipantLine(p.name,listOf(p.avatar),detail=if(p.group)s.people.filter{it.team==i}.joinToString(" و "){it.name} else s.people.getOrNull(p.team)?.name.orEmpty())))
            addView(hint("بر اساس نام • ${vals.size} مسابقه • ${matches.count{it.second in it.first.losses}} باخت یا حذف"))
            if(d.party!=null){
                val events=s.log.filter{it.event.player==i}
                addView(hint("این بازی • "+events.count{it.event.kind==Move.DRAW}+" نوبت"))
                events.filter{it.event.kind==Move.REPLY}.groupingBy{it.event.note}.eachCount().forEach{(n,v)->addView(hint(n+" • "+v))}
            }
            if(!d.scored)return@apply
            addView(hint("میانگین ${vals.average().fixed().printed()} • بیشترین ${vals.max().printed()} • کمترین ${vals.min().printed()}"))
            addView(hint("بیشترین جریمه ${role(RoleStat.PENALTY).max().printed()} • خطا ${role(RoleStat.ERROR).sum().printed()}"))
            addView(hint("حذف ${matches.count{it.first.losses[it.second]?.action==Effect.OUT}} • بهترین ${(if(d.high)vals.max() else vals.min()).printed()} • بدترین ${(if(d.high)vals.min() else vals.max()).printed()}"))
            addView(StudioGraph(this@StudioReport,vals.mapIndexed{j,v->PointStat("مسابقه ${j+1}",v)},true,true),LinearLayout.LayoutParams(-1,kit.dp(152)))
            ReportSnapshot(m).chart(6,i).forEach{addView(hint(it.name+" • "+it.value.printed()))}
        }
        kit.dialog(p.name,body=body,actions=listOf(DialogAction("بستن"))).show()
    }
    override fun build():View {
        val report=ReportSnapshot(m,f,shown,sort,desc)
        val tabs=listOf(if(d.scored)"عملکرد" else "مشارکت",if(d.party==null)"دورها" else "نوبت‌ها","رویدادها","باخت‌ها","نمودارها","جزئیات")
        val book=StudioBook(host.repo.store)
        return scaffold("تحلیل مسابقه",d.name,actions=listOf(kit.iconButton(RoyalIcon.SLIDERS,"فیلتر"){filters()}),
            bottom=kit.grid(2,listOf(kit.button("خروجی",icon=RoyalIcon.SHARE){export(report)},kit.button("مدیریت",ButtonKind.SECONDARY,RoyalIcon.MENU){
                val ops=mutableListOf<Pair<String,()->Unit>>()
                ops+="بازگشت" to {host.pop()}
                if(!preview){
                    ops+="باز کردن میز" to {host.replace(StudioRoom(host,m))}
                    ops+="مسابقهٔ دوباره" to {authorizeTemplate(m.template.takeIf{it in book.ids}){host.push(StudioSetup(host,d,m.template,false,m.initial))}}
                    ops+="تکثیر طرح" to {authorizeTemplate(null){host.push(StudioDesign(host,d.copy(version=1)))}}
                    ops+="حذف مسابقه" to {kit.confirm("حذف مسابقه","همهٔ حرکت‌های این مسابقه پاک می‌شوند.","حذف",true){
                        book.delete(m.id);host.resetTo(HomeScreen(host),BuilderHome(host))
                    }}
                }
                pick("مدیریت مسابقه",ops.map{it.first}){ops[it].second()}
            }))){
            val banner=kit.panel(PanelStyle.RAISED,10).apply{
                addView(kit.text(s.verdict(),TextStyle.HEADING,Royal.goldLight,Gravity.CENTER))
                addView(hint(JalaliDate.format(m.start,settings.general.persianDigits)+" • "+s.log.size+" رویداد"))
                val results=s.losses.entries.toList().takeLast(2)
                results.forEach{(i,h)->
                    addView(participant(ParticipantLine(s.people[i].name,listOf(s.people[i].avatar),h.action.fa,detail=h.rule+" • "+h.explanation)))
                }
                if(results.isEmpty())s.resultLeader()?.let{i->addView(participant(ParticipantLine(s.people[i].name,listOf(s.people[i].avatar),won=true)))}
                val finalHit=s.log.lastOrNull()?.hits?.lastOrNull()
                if(finalHit!=null && finalHit.action==Effect.WIN)addView(hint(finalHit.rule+" • "+finalHit.explanation))
                if(s.finished && results.isEmpty() && finalHit==null)addView(hint(if(s.log.lastOrNull()?.event?.kind==Move.END)"پایان به انتخاب داور" else "پایان مرحلهٔ آخر"))
                if(f!=ReportFilter())addView(kit.button("پاک کردن فیلترها",ButtonKind.GHOST){f=ReportFilter();refresh()})
            }
            addView(banner)
            if(animate)revealStudio(banner,0,true)
            addView(kit.grid(3,tabs.mapIndexed{i,t->kit.button(t,if(i==page)ButtonKind.PRIMARY else ButtonKind.CHIP,height=44){page=i;refresh()}}),kit.spaced())
            when(page){
                0->{
                    if(!d.scored){
                        val activity=report.activity()
                        sheet(activity){i->profile(s.people.indexOfFirst{it.name==activity.rows[i][0]})}
                        animate=false
                        return@scaffold
                    }
                    addView(hint("برای مرتب‌سازی عنوان ستون و برای پرونده نام فرد را بزنید."))
                    addView(kit.button("ستون‌ها",ButtonKind.GHOST,RoyalIcon.SLIDERS){pick("نمایش یا پنهان‌سازی",d.metrics.mapIndexed{i,x->(if(i in shown)"✓ " else "")+x.name}){
                        shown=if(it in shown)shown-it else (shown+it).sorted();sort=0;refresh()
                    }})
                    val table=report.table(sort,desc)
                    sheet(table){i->profile(s.people.indexOfFirst{it.name==table.rows[i][1]})}
                }
                1->if(d.party!=null){turnCards(report)}else{addView(choices("امتیاز",d.metrics.map{it.name},metric){metric=it;refresh()});sheet(report.rounds(metric))}
                2->{
                    addView(hint("برای جزئیات روی ردیف بزنید. اصلاح از منوی میز انجام می‌شود."))
                    val t=report.story()
                    sheet(t){i->kit.dialog("جزئیات حرکت",kit.n(t.headers.zip(t.rows[i]).joinToString("\n"){it.first+" • "+it.second}),actions=listOf(DialogAction("بستن"))).show()}
                }
                3->{val t=report.losers();sheet(t){i->kit.dialog("شرح باخت",kit.n(t.headers.zip(t.rows[i]).joinToString("\n"){it.first+" • "+it.second}),actions=listOf(DialogAction("بستن"))).show()}}
                4->{
                    if(d.scored)addView(choices("نمودار",if(d.party==null)chartTitles else chartTitles+"تعداد نوبت",kind){kind=it;refresh()})
                    if(kind in listOf(0,5,6))addView(choices("طرف مسابقه",s.people.map{it.name},focus){focus=it;refresh()})
                    val data=report.chart(kind,focus)
                    if(data.isNotEmpty()){
                        addView(StudioGraph(this@StudioReport,data,kind in listOf(0,3,5),animate),LinearLayout.LayoutParams(-1,kit.dp(215)))
                        sheet(Sheet(chartTitles.getOrElse(kind){"تعداد نوبت"},listOf("عنوان","مقدار"),data.map{listOf(it.name,it.value.printed())}))
                    }else addView(emptyState(RoyalIcon.CHART,"داده‌ای نیست","شاخص یا رویداد لازم در این مسابقه ثبت نشده است."))
                }
                else->{report.summary.forEach{addView(hint(it.joinToString(" • "),Royal.ivory))};if(d.scored)sheet(report.formulas()) else addView(hint(d.party?.order?.fa.orEmpty()))}
            }
            animate=false
        }
    }
}
