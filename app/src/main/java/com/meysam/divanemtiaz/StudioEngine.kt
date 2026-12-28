package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

internal data class Contestant(val name:String,val avatar:Int=0,val team:Int=-1,val group:Boolean=false,
    val factor:Double=1.0,val reserve:Boolean=false,val color:Int=0,val offset:Double=0.0){
    fun json()=pack(name,avatar,team,group,factor,reserve,color,offset)
    companion object{fun read(a:JSONArray)=Contestant(a.getString(0),a.getInt(1),a.getInt(2),a.getBoolean(3),a.getDouble(4),a.getBoolean(5),a.getInt(6),a.getDouble(7))}
}
internal enum class Move(val fa:String){
    SCORE("حرکت"),TURN("پایان نوبت"),ROUND("پایان دور"),NEXT("اتمام مرحله"),TIMEOUT("اتمام زمان"),END("پایان دستی"),
    LOSE("باخت داوری"),OUT("حذف داوری"),ADD("افزودن"),CHANGE("تغییر ترکیب"),PAUSE("توقف"),RESUME("ادامه"),DRAW("انتخاب نوبت"),CARD("کارت"),REPLY("پاسخ"),EDIT("اصلاح"),UNDO("بازگشت")
}
internal data class GameEvent(val kind:Move=Move.SCORE,val player:Int=0,val metric:Int=0,val raw:Double=0.0,
    val at:Long=System.currentTimeMillis(),val id:String=studioId(),val person:Contestant?=null,val ref:String="",val note:String=""){
    fun json()=pack(kind,player,metric,raw,at,id,person?.json()?:JSONArray(),ref,note)
    companion object{fun read(a:JSONArray)=GameEvent(Move.valueOf(a.getString(0)),a.getInt(1),a.getInt(2),a.getDouble(3),a.getLong(4),a.getString(5),
        a.getJSONArray(6).takeIf{it.length()>0}?.let{Contestant.read(it)},a.getString(7),a.getString(8))}
}
internal data class RuleHit(val player:Int,val rule:String,val explanation:String,val action:Effect,val before:Double,val actual:Double,val metric:Int)
internal data class Record(val event:GameEvent,val stage:Int,val round:Int,val before:Double,val after:Double,
    val amount:Double,val hits:List<RuleHit>,val totals:List<Double>,val out:Int,val deadline:List<Float>,val title:String,
    val changes:List<MetricChange>,val effectiveFactor:Double,val effectiveOffset:Double)
internal data class MetricChange(val player:Int,val metric:Int,val old:Double,val new:Double)
internal data class Danger(val value:Double,val goal:Double,val ratio:Float,val label:String)
private class Bucket(private val base:Double){
    var value=base
    var count=0
    var sum=0.0
    fun add(n:Double,m:MetricDefinition,bounded:Boolean){
        sum+=n;count++
        val next=when(m.aggregate){
            Aggregate.SUM->value+n;Aggregate.AVG->sum/count
            Aggregate.MAX->if(count==1)n else max(value,n)
            Aggregate.MIN->if(count==1)n else min(value,n)
            Aggregate.LAST->n
        }
        value=if(bounded)m.limit(next) else next.fixed()
    }
}
private class Track(val m:MetricDefinition){
    var live=Bucket(m.initial)
    val total=Bucket(m.initial)
    var round=Bucket(0.0)
    var stage=Bucket(0.0)
    var previous=0.0
    var last=0.0
    fun add(n:Double){
        val old=live.value
        live.add(n,m,true)
        last=(live.value-old).fixed()
        val delta=if(m.aggregate==Aggregate.SUM)last else n
        total.add(delta,m,false);round.add(delta,m,false);stage.add(delta,m,false)
    }
}
internal class StudioState(val d:GameDefinition,initial:List<Contestant>,val start:Long){
    val people=initial.toMutableList()
    private val cells=initial.map{d.metrics.map(::Track)}.toMutableList()
    val party=d.party?.let(::PartyTurns)
    val out=linkedSetOf<Int>()
    val losses=linkedMapOf<Int,RuleHit>()
    val log=mutableListOf<Record>()
    val streak=initial.map{0}.toMutableList()
    var stage=0;private set
    var round=1;private set
    var overtime=emptySet<Int>();private set
    var judge=emptySet<Int>();private set
    var finished=false;private set
    var winner:Int?=null;private set
    var pausedAt:Long?=null;private set
    var stop:Long?=null;private set
    var stageStart=start;private set
    private var paused=0L
    private var lastTime=start
    private val fired=mutableSetOf<Pair<Int,Int>>()
    val phase get()=d.stages[stage]
    private val lastApplied=mutableMapOf<Pair<Int,Int>,MetricChange>()
    fun elapsed(now:Long)=((stop?:pausedAt?:now)-start-paused).coerceAtLeast(0)
    fun stageSeconds(now:Long)=((stop?:pausedAt?:now)-stageStart).coerceAtLeast(0)/1000
    fun active(i:Int)=i in people.indices && i !in out && !people[i].reserve && people[i].team !in out
    fun qualifies(i:Int,s:Subject)=s==Subject.ALL || people[i].group==(s==Subject.TEAM)
    fun field()=people.indices.filter{active(it) && qualifies(it,d.mode)}
    fun writable(i:Int,k:Int):Boolean{
        val m=d.metrics[k]
        return active(i) && k !in phase.inactive && if(people[i].group)m.teamMode==null && m.subject!=Subject.PLAYER else m.teamMode!=null || m.subject!=Subject.TEAM
    }
    fun value(i:Int,k:Int=0,scope:Window=Window.VALUE):Double{
        if(scope==Window.STREAK)return streak[i].toDouble()
        if(scope==Window.TIME)return stageSeconds(lastTime).toDouble()
        val m=d.metrics[k]
        if(people[i].group && m.teamMode!=null){
            val xs=people.indices.filter{people[it].team==i && !people[it].reserve}.map{value(it,k,scope)}
            return if(xs.isEmpty())m.initial else when(m.teamMode){
                Aggregate.SUM->xs.sum();Aggregate.AVG->xs.average();Aggregate.MIN->xs.min()
                Aggregate.MAX->xs.max();Aggregate.LAST->xs.last()
            }.fixed()
        }
        val c=cells[i][k]
        return when(scope){Window.TOTAL->c.total.value;Window.ROUND->c.round.value;Window.STAGE->c.stage.value;Window.LAST->c.last;else->c.live.value}
    }
    fun rank()=people.indices.filter{qualifies(it,d.mode)}.sortedWith(compareBy<Int>{it in out}.thenBy{value(it,0,Window.TOTAL)*(if(d.high)-1 else 1)})
    fun danger(i:Int):Danger? {
        if(!d.scored)return null
        val options=d.rules.filter{it.enabled && it.condition.join!=Join.NOT && it.action in listOf(Effect.LOSE,Effect.OUT,Effect.TEAM) && it.stage in listOf(-1,stage) && qualifies(i,it.subject)}
        return options.flatMap { it.condition.leaves() }.mapNotNull{c->
            val m=d.metrics[c.metric]
            if(m.hidden || c.scope in setOf(Window.TOP,Window.LOW) || c.op !in setOf(TestOp.GE,TestOp.GT,TestOp.LE,TestOp.LT,TestOp.EQ))return@mapNotNull null
            val v=value(i,c.metric,c.scope)
            val base=if(c.scope in setOf(Window.VALUE,Window.TOTAL))m.initial else 0.0
            val hit=c.op.pass(v,c.a,c.b,0.0)
            val gap=abs(c.a-v)
            val ratio=if(hit)1f else if(c.a==base)(1/(1+gap)).toFloat().coerceAtMost(.999f)
                else (1-gap/abs(c.a-base)).toFloat().coerceIn(0f,.999f)
            Danger(v,c.a,ratio,m.name+" • "+c.op.fa)
        }.maxByOrNull{it.ratio}
    }
    private fun test(n:ConditionGroup,i:Int,pool:List<Int>):Boolean{
        if(n.children.isNotEmpty())return when(n.join){
            Join.AND->n.children.all{test(it,i,pool)}
            Join.OR->n.children.any{test(it,i,pool)}
            Join.NOT->!n.children.all{test(it,i,pool)}
        }
        val v=value(i,n.metric,n.scope)
        return when(n.scope){
            Window.TOP->pool.all{v>=value(it,n.metric)}
            Window.LOW->pool.all{v<=value(it,n.metric)}
            else->n.op.pass(v,n.a,n.b,cells[i][n.metric].previous)
        }
    }
    private fun verifyRoster(){
        require(people.size in 2..80 && people.distinctBy{it.name}.size==people.size)
        people.forEach{p->require(p.name.studioLabel() && p.color in 0..5 && abs(p.factor)<=1000 && abs(p.offset)<=1e9 &&
            (p.team == -1 || (!p.group && people.getOrNull(p.team)?.group==true)))}
    }
    init {
        d.validate();verifyRoster();require(field().size>=2 && start>=0)
        cells.forEach { row ->
            row[0].stage=Bucket(phase.start)
            if(!phase.carry)row[0].live=Bucket(row[0].m.limit(phase.start))
        }
    }
    private fun resetRound(){
        round++
        cells.forEachIndexed{i,row->row.forEachIndexed{k,c->
            c.previous=value(i,k);c.round=Bucket(0.0);c.last=0.0
            if(c.m.reset)c.live=Bucket(c.m.initial)
        }}
    }
    private fun advance(t:Long){
        stage++;round=1;stageStart=t;fired.clear();overtime=emptySet()
        cells.forEach {row->row.forEachIndexed{k,c->
            c.stage=Bucket(if(k==0)phase.start else 0.0);c.round=Bucket(0.0);c.last=0.0
            if(!phase.carry || c.m.reset)c.live=Bucket(if(k==0)c.m.limit(phase.start) else c.m.initial)
        }}
    }
    fun apply(e:GameEvent){
        require(!finished && e.at>=lastTime && e.raw.isFinite() && abs(e.raw)<=1e9 && e.note.length<=240)
        require((pausedAt!=null)==(e.kind==Move.RESUME))
        val oldStage=stage;val oldRound=round
        val i=e.player;val k=e.metric
        require(k in d.metrics.indices && (i in people.indices || (e.kind==Move.ADD && i==people.size)))
        lastTime=e.at
        val before=if(i in people.indices)value(i,k) else 0.0
        val hits=mutableListOf<RuleHit>()
        val prior=people.indices.map{p->DoubleArray(d.metrics.size){value(p,it)}}
        var factor=1.0;var offset=0.0
        var amount=0.0
        var go=false
        var end=false
        var extra=false
        fun resolve(picks:Map<Int,RuleHit>,force:Boolean=false){
            if(picks.isEmpty())return
            if(!force && picks.size>1 && d.policy==Policy.EXTRA){
                overtime=picks.keys.toSet();extra=true;return
            }
            if(!force && d.policy==Policy.JUDGE){judge=picks.keys.toSet();return}
            val accepted=if(d.policy==Policy.FIRST)picks.keys.take(1) else picks.keys
            for(p in accepted){
                val hit=picks.getValue(p)
                out+=p;losses[p]=hit
                if(hit.action!=Effect.OUT && d.policy!=Policy.SURVIVE)end=true
            }
            if(field().size<=1){end=true;winner=field().singleOrNull()}
            overtime=emptySet();judge=emptySet()
        }
        fun checkRules(whenAt:CheckAt){
            val picks=linkedMapOf<Int,RuleHit>()
            for((idx,r) in d.rules.withIndex()){
                if(!r.enabled || r.at!=whenAt || (r.stage!=-1 && r.stage!=stage))continue
                val pool=people.indices.filter{p->active(p) && qualifies(p,if(r.subject==Subject.ALL)d.mode else r.subject) &&
                    (overtime.isEmpty() || p in overtime) && r.condition.leaves().none{it.metric in phase.inactive}}
                val qualified=pool.filter{test(r.condition,it,pool)}
                val matched=if(overtime.isNotEmpty() && qualified.size>1){
                    val worst=qualified.maxOf{value(it,0,Window.ROUND)*(if(d.high)-1 else 1)}
                    qualified.filter{value(it,0,Window.ROUND)*(if(d.high)-1 else 1)==worst}
                }else qualified
                for(p in matched){
                    val target=if(r.action==Effect.TEAM && people[p].team>=0)people[p].team else p
                    if(target in picks || (idx to p) in fired)continue
                    val atoms=r.condition.leaves()
                    val leaf=atoms.firstOrNull{test(it,p,pool)}?:atoms.first()
                    val detail=r.condition.describe(d)+" • "+atoms.joinToString("، "){d.metrics[it.metric].name+" "+value(p,it.metric,it.scope).printed()}
                    val original=prior[p][leaf.metric]
                    val last=lastApplied[p to leaf.metric]
                    val base=if(whenAt!=CheckAt.MOVE && last!=null && last.new==original)last.old else original
                    val hit=RuleHit(target,r.name,detail,r.action,base,value(p,leaf.metric,leaf.scope),leaf.metric)
                    hits+=hit
                    when(r.action){
                        Effect.WIN->{winner=target;end=true;return}
                        Effect.END->{end=true;return}
                        Effect.NEXT->{go=true;return}
                        Effect.BONUS->{cells[p][r.target].add(r.amount);fired+=idx to p}
                        Effect.ALERT->fired+=idx to p
                        else->picks[target]=hit
                    }
                }
                if(picks.isNotEmpty())break
            }
            resolve(picks)
        }
        require(judge.isEmpty() || e.kind in listOf(Move.LOSE,Move.END,Move.PAUSE,Move.RESUME))
        val outcome=if(e.kind in listOf(Move.DRAW,Move.CARD,Move.REPLY))requireNotNull(party).accept(this,e) else null
        if(party?.actor!=null && e.kind !in listOf(Move.DRAW,Move.CARD,Move.PAUSE,Move.RESUME,Move.TIMEOUT,Move.END))error("Complete the turn first")
        fun score(){
                require(d.scored)
                require(writable(i,k))
                val m=d.metrics[k];val person=people[i]
                val base=when(m.formula){
                    Scoring.PLUS->e.raw+value(i,m.source)
                    Scoring.TIMES->e.raw*value(i,m.source)
                    else->e.raw
                }
                factor=m.factor*person.factor
                offset=person.offset+if(m.role==RoleStat.PENALTY)phase.penalty else 0.0
                amount=(base*factor+offset).fixed()
                require(abs(amount)<=1e12)
                cells[i][k].add(amount)
                checkRules(CheckAt.MOVE)
                if(phase.sudden && amount!=0.0 && !end && !extra && judge.isEmpty()){
                    val ranking=field().sortedBy{value(it)*(if(d.high)-1 else 1)}
                    if(ranking.size>1 && value(ranking[0])!=value(ranking[1])){winner=ranking[0];end=true}
                }
            }
        fun closeRound(){
                val pool=field()
                val worst=pool.maxOfOrNull{value(it,0,Window.ROUND)*(if(d.high)-1 else 1)}
                for(p in pool)streak[p]=if(value(p,0,Window.ROUND)*(if(d.high)-1 else 1)==worst)streak[p]+1 else 0
                checkRules(CheckAt.ROUND)
                if(phase.rounds>0 && round>=phase.rounds)go=true
            }
        when(e.kind){
            Move.SCORE->score()
            Move.TURN->checkRules(CheckAt.TURN)
            Move.ROUND->closeRound()
            Move.DRAW,Move.CARD,Move.REPLY->{
                when(outcome?.kind){
                    ResultKind.SCORE->score()
                    ResultKind.OUT,ResultKind.LOSE,ResultKind.WIN->{
                        val action=when(outcome.kind){
                            ResultKind.OUT->Effect.OUT
                            ResultKind.WIN->Effect.WIN
                            else->Effect.LOSE
                        }
                        val hit=RuleHit(i,outcome.name,e.note,action,before,before,k)
                        hits+=hit
                        if(action==Effect.WIN){winner=i;end=true}
                        else {
                            resolve(mapOf(i to hit),true)
                            if(action==Effect.LOSE)end=true
                        }
                    }
                    ResultKind.NEXT->go=true
                    ResultKind.STOP->end=true
                    else->Unit
                }
                if(e.kind==Move.REPLY && !go && !end && judge.isEmpty() && !extra){
                    checkRules(CheckAt.TURN)
                    if(!go && !end && judge.isEmpty() && !extra)closeRound()
                }
            }
            Move.TIMEOUT->{require(phase.seconds>0 && stageSeconds(e.at)>=phase.seconds);checkRules(CheckAt.TIMEOUT);go=true}
            Move.NEXT->go=true
            Move.END->end=true
            Move.OUT,Move.LOSE->{
                require(active(i) && (judge.isEmpty() || i in judge))
                val h=RuleHit(i,e.kind.fa,e.note.ifBlank{"تصمیم داور"},if(e.kind==Move.OUT)Effect.OUT else Effect.LOSE,before,before,k)
                hits+=h;resolve(mapOf(i to h),true)
            }
            Move.ADD->{require(i==people.size);people+=requireNotNull(e.person);cells+=d.metrics.map(::Track);streak+=0;verifyRoster()}
            Move.CHANGE->{val person=requireNotNull(e.person);require(people[i].group==person.group);people[i]=person;verifyRoster();require(field().isNotEmpty())}
            Move.PAUSE->pausedAt=e.at
            Move.RESUME->{val dt=e.at-pausedAt!!;paused+=dt;stageStart+=dt;pausedAt=null}
            Move.EDIT,Move.UNDO->error("correction must be resolved first")
        }
        if((go || end) && party!=null)party.clear()
        if(go && !end && !extra && judge.isEmpty()){
            checkRules(CheckAt.STAGE)
            if(stage==d.stages.lastIndex)end=true
        }
        if(end && !extra && judge.isEmpty() && e.kind!=Move.LOSE)checkRules(CheckAt.END)
        val after=value(i,k)
        val changes=buildList<MetricChange>{
            for(p in prior.indices)for(j in d.metrics.indices){
                val now=value(p,j)
                if(now!=prior[p][j])add(MetricChange(p,j,prior[p][j],now))
            }
        }
        for(change in changes)lastApplied[change.player to change.metric]=change
        log+=Record(e,oldStage,oldRound,before,after,amount,hits.toList(),people.indices.map{value(it,0,Window.TOTAL)},out.size,
            people.indices.map{danger(it)?.ratio?:0f},people[i].name,changes,factor,offset)
        if(judge.isNotEmpty() && e.kind!=Move.END)return
        if(e.kind==Move.END)judge=emptySet()
        when{
            extra->{resetRound();stageStart=e.at}
            end->{finished=true;stop=e.at}
            go->advance(e.at)
            e.kind==Move.ROUND || e.kind==Move.REPLY->resetRound()
        }
    }
}
