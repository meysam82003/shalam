package com.meysam.divanemtiaz

import org.json.JSONArray
import java.security.SecureRandom

internal enum class DrawOrder(val fa:String) {
    CYCLE("قرعه بدون تکرار تا پایان جمع"), FREE("قرعه با امکان تکرار"), NEXT("به ترتیب فهرست")
}
internal enum class DrawPurpose(val fa:String) {
    PLAY("اجرای کارت"), PICK("فقط انتخاب و ثبت نوبت"), WIN("قرعهٔ برنده"), LOSE("قرعهٔ بازنده")
}
internal enum class ResultKind(val fa:String){
    LOG("فقط ثبت"), SCORE("تغییر امتیاز"), OUT("حذف"), WIN("برد"), LOSE("باخت"), NEXT("مرحله بعد"), STOP("پایان بازی")
}
internal data class Reply(val name:String,val kind:ResultKind=ResultKind.LOG,val amount:Double=1.0,val metric:Int=0){
    fun json()=pack(name,kind,amount,metric)
}
internal data class DeckSpec(val name:String,val cards:List<String>,val replies:List<Reply> = listOf(Reply("انجام داد"),Reply("رد کرد")),
    val order:DrawOrder=DrawOrder.CYCLE,val stage:Int = -1){
    fun json()=pack(name,JSONArray(cards),JSONArray(replies.map{it.json()}),order,stage)
    companion object{
        fun read(a:JSONArray)=DeckSpec(a.getString(0),a.getJSONArray(1).words(),
            a.getJSONArray(2).items(6){Reply(it.getString(0),ResultKind.valueOf(it.getString(1)),it.getDouble(2),it.getInt(3))},
            DrawOrder.valueOf(a.getString(3)),a.getInt(4))
    }
}
internal data class PartyPlan(val decks:List<DeckSpec> = emptyList(),val order:DrawOrder=DrawOrder.CYCLE,
    val purpose:DrawPurpose=DrawPurpose.PLAY,val autoDeck:Boolean=false,val scores:Boolean=false,val wheel:Boolean=true){
    fun json()=pack(JSONArray(decks.map{it.json()}),order,purpose,autoDeck,scores,wheel)
    fun active(stage:Int)=decks.indices.filter{decks[it].stage in listOf(-1,stage)}
    fun issue(d:GameDefinition):String?{
        if(purpose==DrawPurpose.PLAY && decks.isEmpty())return "یک دسته بسازید و دست‌کم یک کارت به آن اضافه کنید."
        if(decks.size>12 || decks.sumOf{it.cards.size}>300)return "حداکثر ۱۲ دسته و ۳۰۰ کارت مجاز است."
        if(decks.map{it.name}.distinct().size!=decks.size)return "نام دسته‌ها باید متفاوت باشد."
        if(purpose==DrawPurpose.PLAY)for((i,stage) in d.stages.withIndex())if(active(i).isEmpty())return "برای "+stage.name+" یک دستهٔ فعال تعیین کنید."
        for(b in decks){
            if(!b.name.studioLabel(32) || b.stage !in -1..d.stages.lastIndex)return "نام یا مرحلهٔ دسته را اصلاح کنید."
            if(b.cards.isEmpty() || b.cards.size>100 || b.cards.any{!it.studioLabel(180) || it.substringBefore('|').isBlank()})
                return "در "+b.name+" بین ۱ تا ۱۰۰ کارت با متن حداکثر ۱۸۰ حرف بنویسید."
            if(b.cards.distinct().size!=b.cards.size)return "متن تکراری در "+b.name+" را تغییر دهید تا شانس هر کارت برابر بماند."
            if(b.replies.size !in 1..6 || b.replies.distinctBy{it.name}.size!=b.replies.size)return "برای "+b.name+" نتیجه‌های متفاوت تعریف کنید."
            for(r in b.replies){
                if(!r.name.studioLabel(32) || kotlin.math.abs(r.amount)>1e9 || !r.amount.isFinite())return "عنوان یا مقدار نتیجه را اصلاح کنید."
                if(purpose==DrawPurpose.PLAY && r.kind==ResultKind.SCORE){
                    val k=d.metrics.getOrNull(r.metric)?:return "برای "+r.name+" امتیاز مورد نظر را دوباره انتخاب کنید."
                    if(!scores)return "ثبت امتیاز را روشن کنید یا نتیجهٔ "+r.name+" را تغییر دهید."
                    if((d.mode!=Subject.PLAYER && (k.teamMode!=null || k.subject==Subject.PLAYER)) ||
                        (d.mode!=Subject.TEAM && k.teamMode==null && k.subject==Subject.TEAM))
                        return "برای "+r.name+" امتیازی قابل ثبت برای طرف‌های بازی انتخاب کنید."
                    if(d.stages.indices.any{(b.stage<0 || b.stage==it) && r.metric in d.stages[it].inactive})return "امتیاز "+r.name+" در مرحلهٔ دسته غیرفعال است."
                }
            }
        }
        return null
    }
    companion object{
        fun read(a:JSONArray)=PartyPlan(a.getJSONArray(0).items(12,DeckSpec::read),DrawOrder.valueOf(a.getString(1)),
            DrawPurpose.valueOf(a.getString(2)),a.getBoolean(3),a.getBoolean(4),a.getBoolean(5))
    }
}

// One bounded random selection per decision. UI and replay only consume the recorded event.
internal object PartyDraw {
    private val source by lazy { SecureRandom() }
    fun choose(pool:List<Int>):Int=pool[source.nextInt(pool.size)]
    fun roll(sides:Int)=1+source.nextInt(sides)
    fun available(ids:List<Int>,previous:List<Int>,order:DrawOrder):List<Int>{
        require(ids.isNotEmpty())
        return when(order){
            DrawOrder.FREE->ids
            DrawOrder.NEXT->listOf(ids.firstOrNull{it>(previous.lastOrNull()?:-1)}?:ids.first())
            DrawOrder.CYCLE->{
                val used=mutableSetOf<Int>()
                for(p in previous){
                    if(p !in ids)continue
                    if(used.size==ids.size || p in used)used.clear()
                    used+=p
                }
                ids.filterNot{it in used}.ifEmpty{ids}
            }
        }
    }
}
internal class PartyTurns(private val plan:PartyPlan){
    private val turns=mutableListOf<Int>()
    private val seen=mutableMapOf<Int,MutableList<Int>>()
    var lastPool:List<Int> = emptyList();private set
    var actor:Int?=null;private set
    var deck=-1;private set
    var card=-1;private set
    val current get()=plan.decks.getOrNull(deck)
    val prompt get()=current?.cards?.getOrNull(card)
    fun pool(s:StudioState)=PartyDraw.available(s.field().filter{s.overtime.isEmpty() || it in s.overtime},turns,plan.order)
    fun cards(j:Int)=PartyDraw.available(plan.decks[j].cards.indices.toList(),seen[j].orEmpty(),plan.decks[j].order)
    private fun drawNote(count:Int)=plan.purpose.fa+" • "+plan.order.fa+" • "+count+" گزینه"
    private fun cardNote(b:DeckSpec,n:Int)=b.name+" • "+b.cards[n].substringBefore('|')
    fun draw(s:StudioState,at:Long,which:Int=-1):GameEvent{
        if(actor==null){
            val candidates=pool(s)
            return GameEvent(Move.DRAW,PartyDraw.choose(candidates),at=at,note=drawNote(candidates.size))
        }
        require(plan.purpose==DrawPurpose.PLAY && deck<0)
        val active=plan.active(s.stage)
        val j=if(plan.autoDeck)PartyDraw.choose(active) else which.also{require(it in active)}
        val n=PartyDraw.choose(cards(j))
        val b=plan.decks[j]
        return GameEvent(Move.CARD,actor!!,at=at,ref=j.toString(),raw=n.toDouble(),note=cardNote(b,n))
    }
    fun response(index:Int,at:Long):GameEvent{
        val r=current?.replies?.get(index)?:Reply("ثبت انتخاب")
        return GameEvent(Move.REPLY,requireNotNull(actor),if(r.kind==ResultKind.SCORE)r.metric else 0,
            if(r.kind==ResultKind.SCORE)r.amount else 0.0,at,ref=index.toString(),note=r.name+" • "+r.kind.fa)
    }
    fun accept(s:StudioState,e:GameEvent):Reply?{
        when(e.kind){
            Move.DRAW->{
                val options=pool(s)
                require(actor==null && e.player in options && e.note==drawNote(options.size))
                lastPool=options
                turns+=e.player;actor=e.player
                return when(plan.purpose){
                    DrawPurpose.WIN->Reply(plan.purpose.fa,ResultKind.WIN)
                    DrawPurpose.LOSE->Reply(plan.purpose.fa,ResultKind.LOSE)
                    else->null
                }
            }
            Move.CARD->{
                val j=e.ref.toInt()
                require(actor==e.player && deck<0 && plan.purpose==DrawPurpose.PLAY && j in plan.active(s.stage))
                require(e.raw==e.raw.toInt().toDouble() && e.raw.toInt() in cards(j))
                require(e.note==cardNote(plan.decks[j],e.raw.toInt()))
                deck=j;card=e.raw.toInt()
                seen.getOrPut(j){mutableListOf()}+=card
            }
            Move.REPLY->{
                require(actor==e.player && (plan.purpose==DrawPurpose.PICK || current!=null))
                val index=e.ref.toInt()
                require(index in (current?.replies?.indices ?: 0..0))
                val expected=response(index,e.at)
                require(e.raw==expected.raw && e.metric==expected.metric && e.note==expected.note)
                val r=current?.replies?.get(index)?:Reply("ثبت انتخاب")
                clear()
                return r
            }
            else->Unit
        }
        return null
    }
    fun clear(){actor=null;deck=-1;card=-1}
}
internal fun freshParty(p:PartyPlan=PartyPlan(),title:String="دورهمی من")=
    GameDefinition(title,"هر نوبت یک انتخاب تازه",rules=emptyList(),category="دورهمی",party=p,high=true)
internal fun partyIdeas():List<GameDefinition>{
    val yesNo=listOf(Reply("درست",ResultKind.SCORE),Reply("اشتباه",ResultKind.SCORE,-1.0))
    return listOf(
        freshParty(PartyPlan(listOf(DeckSpec("جرئت",listOf("با سه کلمهٔ جمع یک شعر بساز","ادای یک گزارشگر را دربیاور","یک دقیقه با صدای ربات حرف بزن")),
            DeckSpec("حقیقت",listOf("بامزه‌ترین اشتباهت چه بود؟","کدام عادتت را عوض می‌کنی؟","آخرین بار از چه کسی تشکر کردی؟")))),"جرئت یا حقیقت"),
        freshParty(PartyPlan(purpose=DrawPurpose.WIN),"قرعهٔ برنده"),
        freshParty(PartyPlan(purpose=DrawPurpose.PICK),"گردونهٔ تیم‌ها").copy(mode=Subject.TEAM),
        freshParty(PartyPlan(listOf(DeckSpec("معما",listOf("چه چیزی دندان دارد ولی غذا نمی‌خورد؟|شانه","کدام سیاره به سیارهٔ سرخ معروف است؟|مریخ"),yesNo)),
            order=DrawOrder.NEXT,scores=true),"مسابقهٔ دانستنی‌ها").copy(stages=listOf(StageDefinition(rounds=8))),
        freshParty(PartyPlan(listOf(DeckSpec("همکاری",listOf("بدون حرف زدن به ترتیب قد بایستید","یک داستان با پنج کلمه بسازید"),listOf(Reply("انجام شد"),Reply("حذف",ResultKind.OUT))))),"ماموریت گروهی").copy(mode=Subject.TEAM),
        freshParty(PartyPlan(purpose=DrawPurpose.LOSE),"قرعهٔ بازنده"))
}
