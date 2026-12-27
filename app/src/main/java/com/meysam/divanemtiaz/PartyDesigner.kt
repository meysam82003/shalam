package com.meysam.divanemtiaz

import android.view.View
import android.widget.LinearLayout

internal fun Screen.partyOptions(d:GameDefinition,update:(GameDefinition)->Unit):View=kit.vertical().apply{
    val p=requireNotNull(d.party)
    fun accept(next:PartyPlan)=update(d.copy(party=next))
    addView(choices("بعد از انتخاب چه شود؟",DrawPurpose.values().map{it.fa},p.purpose.ordinal){accept(p.copy(purpose=DrawPurpose.values()[it]))})
    addView(choices("نوبت با چه کسی است؟",DrawOrder.values().map{it.fa},p.order.ordinal){accept(p.copy(order=DrawOrder.values()[it]))})
    addView(hint(when(p.order){
        DrawOrder.FREE->"در هر نوبت همهٔ افراد فعال شانس برابر دارند."
        DrawOrder.CYCLE->"تا همه انتخاب نشده‌اند قرعهٔ تکراری نداریم."
        DrawOrder.NEXT->"بعد از آخرین نفر به ابتدای فهرست برمی‌گردیم."
    }))
    addView(kit.switchRow("گردونه","خاموش باشد، نتیجه روی کارت باز می‌شود.",p.wheel){accept(p.copy(wheel=it))})
    addView(kit.switchRow("امتیاز و جریمه","خاموش باشد، فقط انتخاب‌ها و نتیجهٔ نوبت‌ها ثبت می‌شود.",p.scores){
        if(!it && (d.rules.isNotEmpty() || p.decks.any{b->b.replies.any{r->r.kind==ResultKind.SCORE}})){
            kit.confirm("حذف امتیازها؟","قوانین عددی حذف و دکمه‌های امتیاز به ثبت ساده تبدیل می‌شوند.","تبدیل"){
                update(d.copy(rules=emptyList(),party=p.copy(scores=false,decks=p.decks.map{b->b.copy(replies=b.replies.map{r->if(r.kind==ResultKind.SCORE)r.copy(kind=ResultKind.LOG) else r})})))
            }
        }else accept(p.copy(scores=it))
    })
    if(p.purpose==DrawPurpose.PLAY){
        addView(kit.section("کارت‌ها و نتیجه‌ها",RoyalIcon.CARDS))
        addView(hint("هر دسته دکمه‌های خودش را دارد. مثلاً برای معما «درست» و «غلط» بسازید."))
        if(p.decks.size>1)addView(kit.switchRow("قرعه بین دسته‌ها","خاموش باشد، خود بازیکن دسته را انتخاب می‌کند.",p.autoDeck){accept(p.copy(autoDeck=it))})
        fun edit(i:Int){
            host.push(DeckEditor(host,d,i){b->
                accept(p.copy(decks=if(b==null)p.decks.filterIndexed{j,_->j!=i} else if(i==p.decks.size)p.decks+b else p.decks.changed(i,b)))
            })
        }
        p.decks.forEachIndexed{i,b->addView(pair(b.name,kit.n("${b.cards.size} کارت • "+b.replies.joinToString("، "){it.name})){edit(i)})}
        if(p.decks.size<12)addView(kit.button("ساخت دسته",ButtonKind.SECONDARY,RoyalIcon.PLUS){edit(p.decks.size)})
    }else addView(hint(if(p.purpose==DrawPurpose.PICK)"هر انتخاب را ثبت کنید و به نوبت بعد بروید." else "پس از اولین انتخاب، نتیجهٔ قرعه ثبت و بازی تمام می‌شود."))
    p.issue(d)?.let{addView(hint(it,Royal.crimsonLight))}
}

private class DeckEditor(host:MainActivity,val d:GameDefinition,val index:Int,val done:(DeckSpec?)->Unit):PlayScreen(host){
    override val adTarget get()="builder"
    private val source=d.party!!.decks.getOrNull(index)
    private var b=source?:DeckSpec("دسته "+kit.n(index+1),emptyList())
    private fun set(next:DeckSpec){b=next;host.refresh()}
    private fun close(next:DeckSpec?){host.pop();done(next)}
    private fun card(i:Int){
        val text=b.cards.getOrNull(i).orEmpty()
        val q=kit.field("متن کارت",text.substringBefore('|'))
        val a=kit.field("پاسخ پنهان، اختیاری",text.substringAfter('|',""))
        lateinit var dialog:android.app.Dialog
        val actions=mutableListOf(DialogAction("ذخیره",ButtonKind.PRIMARY,dismiss=false){
            val front=q.text.toString().trim();val back=a.text.toString().trim()
            val both=front+if(back.isEmpty())"" else "|"+back
            if('|' in front || front.isBlank() || !both.studioLabel(180))kit.toast("متن کارت را در یک خط و حداکثر ۱۸۰ حرف بنویسید.")
            else if(b.cards.filterIndexed{j,_->j!=i}.contains(both))kit.toast("این کارت در دسته هست.")
            else{dialog.dismiss();set(b.copy(cards=if(i in b.cards.indices)b.cards.changed(i,both) else b.cards+both))}
        })
        if(i in b.cards.indices)actions+=DialogAction("حذف",ButtonKind.DANGER){set(b.copy(cards=b.cards.filterIndexed{j,_->j!=i}))}
        actions+=DialogAction("بستن")
        dialog=kit.dialog("روی کارت و پشت آن",body=kit.vertical().apply{addView(q,kit.fill());addView(a,kit.spaced())},actions=actions)
        dialog.show()
    }
    private fun response(i:Int){
        val r=b.replies[i]
        fun change(next:Reply)=set(b.copy(replies=b.replies.changed(i,next)))
        val options=ResultKind.values().filter{it!=ResultKind.SCORE || d.scored}
        pick(r.name,listOf("تغییر نوشتهٔ دکمه")+options.map{it.fa}+if(b.replies.size>1)listOf("پاک کردن دکمه") else emptyList()){j->
            when(val k=options.getOrNull(j-1)){
                null->if(j==0)kit.textPrompt("نام دکمه",r.name){change(r.copy(name=it.take(32)))} else set(b.copy(replies=b.replies.filterIndexed{n,_->n!=i}))
                ResultKind.SCORE->pick("چه چیزی تغییر کند؟",d.metrics.map{it.name}){m->
                    number("مقدار، مثلاً ۵ یا منفی ۲",r.amount){change(r.copy(kind=k,amount=it,metric=m))}
                }
                else->change(r.copy(kind=k))
            }
        }
    }
    override fun build():View=scaffold("طراحی دسته",b.name,bottom=kit.button("تأیید دسته",icon=RoyalIcon.CHECK){
        if(b.cards.isEmpty())kit.toast("حداقل یک کارت بسازید.") else close(b)
    }){
        addView(pair("نام دسته",b.name){kit.textPrompt("عنوان دلخواه",b.name){set(b.copy(name=it.take(32)))}})
        addView(choices("کارت چطور بیاید؟",listOf("بدون تکرار تا آخر دسته","قرعه با تکرار","به ترتیب چیدمان"),b.order.ordinal){set(b.copy(order=DrawOrder.values()[it]))})
        if(d.stages.size>1)addView(choices("زمان استفاده",listOf("همهٔ مراحل")+d.stages.map{it.name},b.stage+1){set(b.copy(stage=it-1))})
        addView(kit.section("بعد از کارت چه دکمه‌هایی باشد؟"))
        b.replies.forEachIndexed{i,r->
            val desc=if(r.kind==ResultKind.SCORE)d.metrics.getOrNull(r.metric)?.name.orEmpty()+" "+r.amount.printed() else r.kind.fa
            addView(pair(r.name,desc){response(i)})
        }
        if(b.replies.size<6)addView(kit.button("دکمهٔ تازه",ButtonKind.GHOST,RoyalIcon.PLUS){kit.textPrompt("مثلاً رد کرد",""){set(b.copy(replies=b.replies+Reply(it.take(32))))}})
        addView(kit.section("کارت‌ها",RoyalIcon.CARDS))
        if(b.cards.size<100)addView(kit.button("افزودن کارت",icon=RoyalIcon.PLUS){card(b.cards.size)})
        b.cards.forEachIndexed{i,t->addView(pair(kit.n("کارت "+(i+1)),t.substringBefore('|')){card(i)})}
        if(source!=null)addView(kit.button("حذف دسته",ButtonKind.DANGER){kit.confirm("حذف دسته",b.name,"حذف",true){close(null)}})
    }
}
