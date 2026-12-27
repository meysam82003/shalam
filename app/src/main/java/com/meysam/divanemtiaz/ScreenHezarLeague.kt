package com.meysam.divanemtiaz

import android.view.View
import android.view.Gravity

internal class HezarManualFixtureScreen(host:MainActivity,private val cupId:String,private val key:String):PlayScreen(host){
    private val cups=HezarLeagues(host.repo.store)
    private var draft=mutableMapOf<Int,Int>()
    override fun build():View{
        val cup=cups.read(cupId);val board=cups.state(cup).boards.single{it.key==key}
        val roster=cup.forBoard(board,"local");val m=cup.manual.getValue(key).last();val outcome=m.evaluate(roster)
        val max=roster.rules.decks*400+roster.rules.jokers*40
        fun save(next:HezarManualLedger){
            runCatching{cups.manualUpdate(cupId,key,m,next)}.onSuccess{draft.clear();host.refresh()}
                .onFailure{kit.toast("ثبت ممکن نیست؛ مجموع ورق‌ها و امتیازها را بررسی کنید.")}
        }
        return scaffold("داوری هزارتایی",cup.title){
            addView(kit.grid(2,listOf(board.home,board.away).mapIndexed{i,team->
                kit.panel(PanelStyle.SELECTED,10).apply{
                    addView(kit.text(cup.entrants[team].name,TextStyle.HEADING))
                    addView(kit.text(kit.n(outcome.sides[i]),TextStyle.TITLE,Royal.goldLight))
                }
            }))
            addView(kit.text(kit.n("دورهای ثبت‌شده: "+m.rows.size)))
            for((i,row) in m.rows.withIndex()){
                addView(kit.section(kit.n("دور "+(i+1))))
                row.forEachIndexed{j,v->addView(kit.text(kit.n(roster.names[j]+": "+v)))}
            }
            if(outcome.complete){
                addView(kit.text(outcome.winner?.let{"برنده: "+cup.entrants[if(it==0)board.home else board.away].name}?:"نتیجهٔ مشترک؛ رویارویی تعیین‌کننده لازم است.",TextStyle.HEADING))
                addView(kit.button("بازگشت به جام"){host.pop()})
            }else if(outcome.tie){
                addView(kit.text("تساوی؛ تا تصمیم صریح داور دور تازه آغاز نمی‌شود.",TextStyle.HEADING))
                addView(kit.button("دور اضافه"){kit.confirm("تصمیم داور","یک دور اضافه انجام شود؟"){save(m.rule(roster,true))}})
                addView(kit.button("ثبت مساوی",ButtonKind.SECONDARY){kit.confirm("تصمیم داور","نتیجه با برندهٔ مشترک ثبت شود؟"){save(m.rule(roster,false))}})
            }else{
                addView(kit.section("امتیاز پایان دست",RoyalIcon.TROPHY))
                addView(kit.text("فقط ورق‌های باقی‌ماندهٔ جلوی هر بازیکن. اگر هیچ سری ندارد، ۵۰− ثبت کنید."))
                for(i in roster.names.indices){
                    addView(kit.button(roster.names[i]+" • "+(draft[i]?.let{kit.n(it)}?:"وارد نشده"),ButtonKind.SECONDARY){
                        kit.numberPrompt(roster.names[i],draft[i]?:-50,true,"۵۰− یا مضربی از پنج"){n->
                            if(n!=-50 && (n !in 5..max||n%5!=0))kit.toast("عدد مطابق قواعد امتیازدهی نیست")
                            else{draft[i]=n;host.refresh()}
                        }
                    })
                }
                addView(kit.button("ثبت دست"){
                    if(draft.size!=roster.names.size){kit.toast("امتیاز تمام بازیکنان را وارد کنید");return@button}
                    val next=runCatching{m.append(roster,List(roster.names.size){draft.getValue(it)})}.getOrNull()
                    if(next==null)kit.toast("مجموع امتیاز این دست از دسته‌های بازی بیشتر است")
                    else kit.confirm("ثبت امتیاز","امتیاز همهٔ بازیکنان بررسی و تأیید شده است؟"){save(next)}
                })
            }
        }
    }
}


internal fun Screen.hezarManualRow(report:HezarPhysicalReport):View =
    kit.listRow(kit.iconChip(if(report.outcome.complete)RoyalIcon.TROPHY else RoyalIcon.PLAY),"هزارتایی • داوری جام",
        kit.n(report.title+" • "+report.outcome.sides.joinToString(" – "))){
        if(!report.outcome.complete)host.push(HezarManualFixtureScreen(host,report.cupId,report.fixture))
        else kit.dialog("نتیجهٔ داوری",kit.n(report.ledger.rows.mapIndexed{i,row->
            "دور "+(i+1)+" • "+row.mapIndexed{j,n->report.roster.names[j]+": "+n}.joinToString("، ")
        }.joinToString("\n")),actions=listOf(DialogAction("بستن"))).show()
    }
