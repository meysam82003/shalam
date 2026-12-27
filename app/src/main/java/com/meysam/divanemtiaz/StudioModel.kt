package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.*

internal fun studioId()=UUID.randomUUID().toString()
internal fun Double.printed()=if(this==round(this)) toLong().toString() else java.math.BigDecimal.valueOf(this).stripTrailingZeros().toPlainString()
internal fun Double.fixed()=round(this*1000)/1000
internal fun String.studioNumber()=PersianText.toLatin(trim()).replace('٫','.').replace('−','-').toDoubleOrNull()?.takeIf{it.isFinite() && abs(it)<=1e9}?.fixed()
internal fun String.studioLabel(max:Int=60)=isNotBlank() && length<=max && none{it<' '||it=='<'||it=='>'||it in '\u202a'..'\u202e'}
internal fun pack(vararg fields:Any):JSONArray=JSONArray().apply { fields.forEach {put(if(it is Enum<*>)it.name else it)} }
internal fun <T> JSONArray.items(limit:Int,read:(JSONArray)->T):List<T>{
    require(length()<=limit)
    return List(length()){read(getJSONArray(it))}
}
internal enum class Aggregate(val fa:String){SUM("جمع"),AVG("میانگین"),MAX("بیشترین"),MIN("کمترین"),LAST("آخرین")}
internal enum class Subject(val fa:String){ALL("همه"),PLAYER("فرد"),TEAM("تیم")}
internal enum class Window(val fa:String){VALUE("مقدار جاری"),TOTAL("کل بازی"),ROUND("این دور"),STAGE("این مرحله"),LAST("آخرین تغییر"),STREAK("آخر شدن پیاپی"),TIME("ثانیهٔ مرحله"),TOP("بیشترین"),LOW("کمترین")}
internal enum class TestOp(val fa:String){GE("حداقل"),GT("بیشتر از"),EQ("برابر"),LT("کمتر از"),LE("حداکثر"),BETWEEN("بین"),MULTIPLE("مضرب"),CHANGE("تغییر از دور قبل ≥");
    fun pass(v:Double,a:Double,b:Double,previous:Double)=when(this){
        GE->v>=a;GT->v>a;EQ->v==a;LT->v<a;LE->v<=a;BETWEEN->v in a..b
        MULTIPLE->abs(a)>=.001 && (v*1000).roundToLong()%(a*1000).roundToLong()==0L
        CHANGE->(v-previous).fixed()>=a
    }
}
internal enum class CheckAt(val fa:String){MOVE("ثبت حرکت"),TURN("پایان نوبت"),ROUND("پایان دور"),STAGE("پایان مرحله"),END("پایان بازی"),TIMEOUT("اتمام زمان")}
internal enum class Effect(val fa:String){LOSE("باخت"),OUT("حذف"),TEAM("باخت تیم"),NEXT("مرحلهٔ بعد"),END("پایان"),WIN("برد"),BONUS("تغییر شاخص"),ALERT("هشدار")}
internal enum class Policy(val fa:String){FIRST("اولین بازنده"),ALL("باخت مشترک"),SURVIVE("آخرین بازمانده"),EXTRA("دور اضافه"),JUDGE("رأی داور")}
internal enum class Join(val fa:String){AND("و"),OR("یا"),NOT("نقیض گروه")}
internal enum class MetricType(val fa:String){NUMBER("عدد صحیح"),REAL("اعشاری"),SECONDS("زمان"),FLAG("صفر یا یک")}
internal enum class Scoring(val fa:String){PLAIN("ثابت"),PLUS("افزودن شاخص"),TIMES("ضرب در شاخص"),RANDOM("قرعه از ۱ تا گام")}
internal enum class RoleStat(val fa:String){SCORE("امتیاز"),PENALTY("جریمه"),ERROR("خطا"),LIFE("جان"),OTHER("سایر")}

internal data class MetricDefinition(val name:String="امتیاز",val initial:Double=0.0,val step:Double=1.0,
    val min:Double=-1e9,val max:Double=1e9,val unit:String="",val aggregate:Aggregate=Aggregate.SUM,
    val reset:Boolean=false,val hidden:Boolean=false,val subject:Subject=Subject.ALL,val teamMode:Aggregate?=null,
    val factor:Double=1.0,val type:MetricType=MetricType.NUMBER,val role:RoleStat=RoleStat.SCORE,
    val formula:Scoring=Scoring.PLAIN,val source:Int=0){
    fun limit(n:Double)=when(type){
        MetricType.NUMBER,MetricType.SECONDS->round(n)
        MetricType.FLAG->if(n>0)1.0 else 0.0
        else->n.fixed()
    }.coerceIn(min,max)
    fun json()=pack(name,initial,step,min,max,unit,aggregate,reset,hidden,subject,teamMode?.name?:"",factor,type,role,formula,source)
    companion object{fun read(a:JSONArray)=MetricDefinition(a.getString(0),a.getDouble(1),a.getDouble(2),a.getDouble(3),a.getDouble(4),a.getString(5),
        Aggregate.valueOf(a.getString(6)),a.getBoolean(7),a.getBoolean(8),Subject.valueOf(a.getString(9)),a.getString(10).takeIf{it!=""}?.let{Aggregate.valueOf(it)},
        a.getDouble(11),MetricType.valueOf(a.getString(12)),RoleStat.valueOf(a.getString(13)),Scoring.valueOf(a.getString(14)),a.getInt(15))}
}
internal data class StageDefinition(val name:String="مرحلهٔ اصلی",val rounds:Int=0,val seconds:Int=0,
    val carry:Boolean=true,val start:Double=0.0,val penalty:Double=0.0,val inactive:List<Int> = emptyList(),val sudden:Boolean=false){
    fun json()=pack(name,rounds,seconds,carry,start,penalty,JSONArray(inactive),sudden)
    companion object{fun read(a:JSONArray)=StageDefinition(a.getString(0),a.getInt(1),a.getInt(2),a.getBoolean(3),a.getDouble(4),a.getDouble(5),a.getJSONArray(6).points(),a.getBoolean(7))}
}
internal data class ConditionGroup(val metric:Int=0,val op:TestOp=TestOp.GE,val a:Double=500.0,val b:Double=1000.0,
    val scope:Window=Window.VALUE,val join:Join=Join.AND,val children:List<ConditionGroup> = emptyList()){
    fun leaves():List<ConditionGroup> = if(children.isEmpty())listOf(this) else children.flatMap{it.leaves()}
    fun describe(d:GameDefinition):String {
        if(children.isNotEmpty())return (if(join==Join.NOT)"نقیض " else "")+children.joinToString(if(join==Join.OR)" یا " else " و ","(",")"){it.describe(d)}
        val label=d.metrics.getOrNull(metric)?.name?:"؟"
        return "$label • ${scope.fa}"+if(scope==Window.TOP || scope==Window.LOW)"" else " ${op.fa} ${a.printed()}"+if(op==TestOp.BETWEEN)" تا ${b.printed()}" else ""
    }
    fun json():JSONArray=pack(metric,op,a,b,scope,join,JSONArray(children.map{it.json()}))
    companion object{fun read(x:JSONArray,depth:Int=0):ConditionGroup{
        require(depth<=5)
        return ConditionGroup(x.getInt(0),TestOp.valueOf(x.getString(1)),x.getDouble(2),x.getDouble(3),Window.valueOf(x.getString(4)),Join.valueOf(x.getString(5)),
            x.getJSONArray(6).items(12){read(it,depth+1)})
    }}
}
internal data class RuleDefinition(val name:String="سقف باخت",val condition:ConditionGroup=ConditionGroup(),
    val at:CheckAt=CheckAt.MOVE,val action:Effect=Effect.LOSE,val stage:Int=-1,val subject:Subject=Subject.ALL,
    val enabled:Boolean=true,val target:Int=0,val amount:Double=1.0){
    fun json()=pack(name,condition.json(),at,action,stage,subject,enabled,target,amount)
    companion object{fun read(a:JSONArray)=RuleDefinition(a.getString(0),ConditionGroup.read(a.getJSONArray(1)),CheckAt.valueOf(a.getString(2)),
        Effect.valueOf(a.getString(3)),a.getInt(4),Subject.valueOf(a.getString(5)),a.getBoolean(6),a.getInt(7),a.getDouble(8))}
}
internal data class GameDefinition(val name:String="سقف ۵۰۰",val description:String="هر کس زودتر به سقف برسد می‌بازد",
    val players:Int=4,val metrics:List<MetricDefinition> = listOf(MetricDefinition()),val rules:List<RuleDefinition> = listOf(RuleDefinition()),
    val stages:List<StageDefinition> = listOf(StageDefinition()),val policy:Policy=Policy.ALL,val mode:Subject=Subject.PLAYER,
    val high:Boolean=false,val version:Int=1,val category:String="رقابتی",val prompts:List<String> = emptyList(),val party:PartyPlan?=null){
    val scored get()=party?.scores!=false
    fun validate(){
        require(party?.issue(this)==null)
        require(name.studioLabel() && description.studioLabel(160) && category.studioLabel() && players in 2..24 && version>0)
        require(metrics.size in 1..16 && stages.size in 1..16 && rules.size<=48 && prompts.size<=100 && prompts.all{it.studioLabel(180)})
        require(metrics.map{it.name}.distinct().size==metrics.size)
        fun bounded(vararg nums:Double)=nums.all{it.isFinite() && abs(it)<=1e9}
        for(m in metrics)require(m.name.studioLabel() && (m.unit.isEmpty()||m.unit.studioLabel(20)) && bounded(m.initial,m.step,m.min,m.max,m.factor) &&
            m.initial in m.min..m.max && m.step!=0.0 && m.source in metrics.indices && m.initial==m.limit(m.initial) && abs(m.factor)<=1000)
        for(s in stages)require(s.name.studioLabel() && s.rounds in 0..999 && s.seconds in 0..86400 && bounded(s.start,s.penalty) &&
            s.inactive.all{it in metrics.indices} && s.inactive.distinct().size<metrics.size)
        for(r in rules){
            require(r.name.studioLabel() && r.stage in -1..stages.lastIndex && r.target in metrics.indices && bounded(r.amount))
            fun validateNode(n:ConditionGroup,depth:Int){
                require(depth<=5 && n.children.size<=12 && n.metric in metrics.indices && bounded(n.a,n.b))
                if(n.children.isEmpty())require((n.op!=TestOp.BETWEEN||n.a<=n.b) && (n.op!=TestOp.MULTIPLE||abs(n.a)>=.001))
                n.children.forEach{validateNode(it,depth+1)}
            }
            validateNode(r.condition,0)
            require(r.condition.leaves().size<=48)
        }
    }
    fun warnings():List<String> = buildList {
        val active=rules.filter{it.enabled}
        if(active.isEmpty() && stages.last().rounds==0)add("پایان بازی با داور است.")
        for(r in active){
            if(r.subject==Subject.TEAM && mode==Subject.PLAYER)add("برای «${r.name}» باید در ترکیب تیم بسازید.")
            if(r.at==CheckAt.STAGE && stages.all{it.rounds==0 && it.seconds==0})add("اتمام مرحله را از منوی داور ثبت کنید.")
            if(stages.filterIndexed{i,_-> r.stage==-1 || i==r.stage}.all{stage->r.condition.leaves().any{it.metric in stage.inactive}})
                add("شاخص لازم برای «${r.name}» در مرحله فعال نیست.")
            val cond=r.condition
            val atoms=cond.leaves()
            if(r.at==CheckAt.TIMEOUT && stages.withIndex().none{(i,s)->s.seconds>0 && r.stage in listOf(-1,i)})add("برای «${r.name}» زمان تعیین نشده است.")
            if(atoms.any{n->val m=metrics[n.metric]; n.scope==Window.VALUE && when(n.op){
                TestOp.GE->n.a>m.max;TestOp.GT->n.a>=m.max;TestOp.LE->n.a<m.min;TestOp.LT->n.a<=m.min
                TestOp.EQ->n.a !in m.min..m.max;else->false
            }})add("شرطی در «${r.name}» بیرون از محدودهٔ شاخص است.")
            if(cond.join==Join.AND && cond.children.all{it.children.isEmpty()} && atoms.any{x->atoms.any{y->
                x.metric==y.metric && x.scope==y.scope && x.op in listOf(TestOp.GE,TestOp.GT,TestOp.EQ) && y.op in listOf(TestOp.LE,TestOp.LT,TestOp.EQ) &&
                    (x.a>y.a || (x.a==y.a && (x.op==TestOp.GT||y.op==TestOp.LT)))
            }})add("شرط‌های «${r.name}» تناقض دارند.")
            if(active.any{it.condition==cond && it.at==r.at && it.stage==r.stage && it.subject==r.subject && it.action!=r.action})add("چند نتیجه برای یک شرط تعریف شده است. ترتیب قوانین را بررسی کنید.")
        }
    }.distinct()
    fun json()=JSONObject().put("schema",2).put("name",name).put("description",description).put("players",players)
        .put("metrics",JSONArray(metrics.map{it.json()})).put("rules",JSONArray(rules.map{it.json()})).put("stages",JSONArray(stages.map{it.json()}))
        .put("policy",policy.name).put("mode",mode.name).put("high",high).put("version",version).put("category",category).put("prompts",JSONArray(prompts)).apply{party?.let{put("party",it.json())}}
    companion object{
        fun read(o:JSONObject):GameDefinition{
            require(o.getInt("schema")==2)
            return GameDefinition(o.getString("name"),o.getString("description"),o.getInt("players"),
                o.getJSONArray("metrics").items(16){MetricDefinition.read(it)},o.getJSONArray("rules").items(48){RuleDefinition.read(it)},
                o.getJSONArray("stages").items(16){StageDefinition.read(it)},Policy.valueOf(o.getString("policy")),Subject.valueOf(o.getString("mode")),
                o.getBoolean("high"),o.getInt("version"),o.getString("category"),o.getJSONArray("prompts").words(),o.optJSONArray("party")?.let(PartyPlan::read)).also{it.validate()}
        }
    }
}
