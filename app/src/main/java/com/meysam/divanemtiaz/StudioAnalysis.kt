package com.meysam.divanemtiaz

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

internal fun studioDate(time:Long)=SimpleDateFormat("yyyy/MM/dd HH:mm:ss",Locale.US).format(Date(time))
internal data class ReportFilter(val person:Int=-1,val stage:Int=-1,val round:Int=-1,val kind:Move?=null,val search:String="")
internal data class PointStat(val name:String,val value:Double)
internal data class Sheet(val title:String,val headers:List<String>,val rows:List<List<String>>)
internal val chartTitles=listOf("روند امتیاز","جریمه","خطا","روند حذف","تیم‌ها","نزدیکی به باخت","مراحل","توزیع امتیاز")
internal class ReportSnapshot(val m:MatchSession,val f:ReportFilter=ReportFilter(),val columns:List<Int> = m.rule.metrics.indices.toList(),val order:Int=0,val descending:Boolean=false){
    val s=m.state
    val d=m.rule
    private fun selected(i:Int)=f.person<0 || f.person==i || s.people[i].team==f.person
    val people=s.people.indices.filter{selected(it) && s.people[it].name.contains(f.search,true)}
    val records=s.log.filter{r->
        (f.stage<0||r.stage==f.stage) && (f.round<0||r.round==f.round) && (f.kind==null||r.event.kind==f.kind) &&
        (selected(r.event.player) || r.hits.any{selected(it.player)} || r.changes.any{selected(it.player)}) &&
        (f.search.isBlank() || (r.title+" "+r.event.note+" "+r.event.kind.fa+" "+r.hits.joinToString{it.rule+" "+s.people[it.player].name}).contains(f.search,true))
    }
    val summary=listOf(
        listOf("مسابقه",d.name),listOf("وضعیت",s.verdict()),listOf("شروع",studioDate(m.start)),
        listOf("پایان",s.stop?.let(::studioDate)?:"—"),listOf("زمان خالص به ثانیه",(s.elapsed(System.currentTimeMillis())/1000).toString()),
        listOf("افراد",s.people.count{!it.group}.toString()),listOf("تیم‌ها",s.people.count{it.group}.toString()),
        listOf("مرحله",(s.stage+1).toString()),listOf("دور",((s.log.map{it.stage to it.round}+(listOf(s.stage to s.round))).distinct().size).toString()),
        listOf("حرکت",s.log.count{it.event.kind==Move.SCORE}.toString()),listOf("حذف",s.out.size.toString()),
        listOf("فعال‌سازی قانون",s.log.sumOf{it.hits.size}.toString()))
    fun table(sort:Int=order,desc:Boolean=descending):Sheet{
        val rank=s.rank()
        val headers=listOf("رتبه","نام")+columns.map{d.metrics[it].name}+listOf("وضعیت")
        val rows=people.map{i->listOf(if(i in rank)(rank.indexOf(i)+1).toString() else "—",s.people[i].name)+
            columns.map{s.value(i,it,Window.TOTAL).printed()}+
            when{ i in s.losses->s.losses.getValue(i).action.fa;s.people[i].reserve->"ذخیره";!s.active(i)->"خارج";(s.danger(i)?.ratio?:0f)>=.9f->"در خطر";else->"فعال"}}
        val sorted=rows.sortedWith {a,b->
            val x=a[sort];val y=b[sort]
            if(sort==1||sort==headers.lastIndex)x.compareTo(y) else (x.toDoubleOrNull()?:Double.POSITIVE_INFINITY).compareTo(y.toDoubleOrNull()?:Double.POSITIVE_INFINITY)
        }
        return Sheet("عملکرد کل",headers,if(desc)sorted.reversed() else sorted)
    }
    fun rounds(metric:Int=0):Sheet{
        val grouped=records.groupBy{it.stage to it.round}
        val rows=people.map{i->
            val totals=grouped.values.map{group->group.sumOf{row->row.changes.filter{it.player==i && it.metric==metric}.sumOf{it.new-it.old}}.fixed()}
            listOf(s.people[i].name)+totals.map{it.printed()}+totals.sum().fixed().printed()
        }
        return Sheet("تغییر دورها • "+d.metrics[metric].name,listOf("نام")+grouped.keys.map{"${it.first+1} / ${it.second}"}+"جمع تغییر",rows)
    }
    fun events()=Sheet("رویدادها",listOf("زمان","مرحله","دور","نام","حرکت","شاخص","قبل","ورودی","تغییر","بعد","قانون","نتیجه","شرح","شناسه","ضریب","افزوده","محاسبه"),
        records.map{r->listOf(studioDate(r.event.at),d.stages[r.stage].name,r.round.toString(),r.title,r.event.kind.fa,
            d.metrics[r.event.metric].name,r.before.printed(),r.event.raw.printed(),(r.after-r.before).fixed().printed(),r.after.printed(),
            r.hits.joinToString{it.rule},r.hits.joinToString{it.action.fa},r.event.note,r.event.id,r.effectiveFactor.printed(),r.effectiveOffset.printed(),r.amount.printed())})
    fun losers()=Sheet("علت باخت و حذف",listOf("نام","نتیجه","قانون","شرط و مقدار","قبل","تغییر","واقعی","مرحله","دور","زمان","هم‌زمان"),
        records.flatMap{r->
            val lost=r.hits.filter{h->s.losses[h.player]===h}
            lost.filter{it.player in people}.map{h->listOf(s.people[h.player].name,h.action.fa,h.rule,h.explanation,h.before.printed(),
                (h.actual-h.before).fixed().printed(),h.actual.printed(),d.stages[r.stage].name,r.round.toString(),studioDate(r.event.at),
                lost.filter{it!=h}.joinToString{ s.people[it.player].name })}
        })
    fun formulas()=Sheet("فرمول‌ها",listOf("عنوان","شرح"),d.metrics.map{listOf(it.name,
        it.aggregate.fa+" • "+it.formula.fa+" • مبنا "+d.metrics[it.source].name+" • ضریب "+it.factor.printed()+" • شروع "+it.initial.printed())}+
        d.stages.map{listOf(it.name,"شروع "+it.start.printed()+" • جریمه "+it.penalty.printed())}+
        s.people.map{listOf(it.name,"ضریب ${it.factor.printed()} • افزوده ${it.offset.printed()}")}+
        d.rules.map{listOf(it.name,it.condition.describe(d)+" • "+it.at.fa+" • "+it.action.fa+if(it.enabled)"" else " • خاموش")})
    fun chart(kind:Int,i:Int):List<PointStat>{
        fun label(r:Record)="${r.stage+1} / ${r.round} • "+studioDate(r.event.at).takeLast(8)
        return when(kind){
            0->records.mapNotNull{r->r.totals.getOrNull(i)?.let{PointStat(label(r),it)}}
            1,2->{
                val keys=d.metrics.indices.filter{d.metrics[it].role==if(kind==1)RoleStat.PENALTY else RoleStat.ERROR}
                if(keys.isEmpty())emptyList() else people.map{p->PointStat(s.people[p].name,keys.sumOf{s.value(p,it,Window.TOTAL)}.fixed())}
            }
            3->records.map{PointStat(label(it),it.out.toDouble())}
            4->people.filter{s.people[it].group}.map{PointStat(s.people[it].name,s.value(it,0,Window.TOTAL))}
            5->records.mapNotNull{r->r.deadline.getOrNull(i)?.let{PointStat(label(r),(100.0*it).fixed())}}
            6->records.groupBy{it.stage}.map{(k,rs)->PointStat(d.stages[k].name,rs.sumOf{row->row.changes.filter{it.player==i && it.metric==0}.sumOf{it.new-it.old}}.fixed())}
            else->people.groupingBy{s.value(it,0,Window.TOTAL)}.eachCount().toSortedMap().map{PointStat(it.key.printed()+" امتیاز",it.value.toDouble())}
        }
    }
    fun sheets()=listOf(Sheet("خلاصه",listOf("شاخص","مقدار"),summary),table(),losers())+columns.map{rounds(it)}+events()+formulas()+
        Sheet("سابقهٔ اصلاح",listOf("زمان","نوع","شناسهٔ مرجع","مقدار"),m.history.filter{it.kind==Move.EDIT || it.kind==Move.UNDO}.map{
            listOf(studioDate(it.at),it.kind.fa,it.ref,it.raw.printed())})
    fun json()=JSONObject().put("match",m.json()).put("tables",JSONArray(sheets().map{
        JSONObject().put("title",it.title).put("columns",JSONArray(it.headers)).put("rows",JSONArray(it.rows.map(::JSONArray))) }))
    fun csv():String{
        fun quote(x:String):String{
            val safe=if(x.trimStart().firstOrNull() in listOf('=','+','-','@') && x.toDoubleOrNull()==null)"'"+x else x
            return "\""+safe.replace("\"","\"\"")+"\""
        }
        return "\uFEFF"+sheets().joinToString("\r\n\r\n"){sheet->
            (listOf(listOf(sheet.title),sheet.headers)+sheet.rows).joinToString("\r\n"){it.joinToString(","){x->quote(x)}}
        }
    }
}
