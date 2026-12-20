package com.meysam.divanemtiaz

import kotlin.random.Random
import kotlin.math.pow

/** Each policy consumes only the same private-safe observation available to its seat.
 * Samples are counterfactual, never the authority's shuffled deck or other hands. */
internal object HezarBot {
    private fun rank(v:HezarView,c:Int)=if(c>=v.roster.rules.decks*52)13 else c%13
    private fun value(v:HezarView,c:Int)=when(rank(v,c)){13->40;12->20;in 8..11->10;else->5}
    private fun ownTeam(v:HezarView,i:Int)=v.roster.teams[i]==v.roster.teams[v.seat]
    private fun captured(v:HezarView,m:HezarMove)=if(m.action==HezarAction.DROP) emptyList() else
        v.exposed.flatten().filter{rank(v,it)==rank(v,m.card)}+
        v.middleRun.filter{rank(v,it)==rank(v,m.card)}
    private fun remaining(v:HezarView): List<Int> {
        val known=(v.hand+v.exposed.flatten()+v.middleRun).toSet()
        return (0 until v.roster.rules.totalCards).filter{it !in known}
    }
    private fun score(v:HezarView,m:HezarMove):Double {
        val c=captured(v,m);val r=rank(v,m.card)
        if(m.action==HezarAction.DROP) return -value(v,m.card)*0.45+
            v.hand.count{rank(v,it)==r && it!=m.card}*2.0
        val own=v.exposed[v.seat].filter{rank(v,it)==r}.sumOf{value(v,it)}
        val allies=v.exposed.indices.filter{it!=v.seat && ownTeam(v,it)}.sumOf{i->
            v.exposed[i].filter{rank(v,it)==r}.sumOf{value(v,it)}}
        var gain=(c.sumOf{value(v,it)}+value(v,m.card)-own-allies).toDouble()
        val enemies=v.exposed.indices.filter{!ownTeam(v,it) && v.exposed[it].firstOrNull()?.let{c->rank(v,c)==r}==true}
        gain+=enemies.sumOf{i->v.exposed[i].sumOf{value(v,it)}*0.75+
            if(v.exposed[i].size==v.capturedCounts[i]) 25.0 else 0.0}
        if(v.capturedCounts[v.seat]==0) gain+=35
        // Taking a teammate's sole series can impose the penalty on our own team.
        gain-=v.exposed.indices.filter{it!=v.seat && ownTeam(v,it) &&
            v.exposed[it].isNotEmpty() && v.exposed[it].size==v.capturedCounts[it] &&
            rank(v,v.exposed[it][0])==r}.size*42
        return gain
    }
    private fun strongScore(v:HezarView,m:HezarMove,pool:List<Int>):Double {
        val r=rank(v,m.card);val p=pool.count{rank(v,it)==r}.toDouble()/pool.size.coerceAtLeast(1)
        val hostile=v.counts.indices.filter{!ownTeam(v,it)}.sumOf{v.counts[it]}
        val risk=1-(1-p).pow(hostile)
        val gain=score(v,m)
        return if(m.action==HezarAction.DROP) gain-risk*value(v,m.card)*1.1
            else gain-risk*(captured(v,m).sumOf{value(v,it)}+value(v,m.card))*0.55
    }
    fun choose(v:HezarView,skill:Skill=v.roster.skill,random:Random=Random.Default,
        budgetMs:Long=if(skill==Skill.SULTAN) 45 else 20,stop:()->Boolean={false}):HezarMove? {
        require(budgetMs>=0)
        if(v.legal.isEmpty())return null
        val start=System.nanoTime()
        fun expired()=stop() || (System.nanoTime()-start)/1_000_000>=budgetMs
        if(skill==Skill.EASY)return v.legal.random(random)
        if(skill==Skill.NORMAL)return v.legal.maxByOrNull{score(v,it)}
        val pool=remaining(v)
        val fast=v.legal.sortedByDescending{strongScore(v,it,pool)}
        if(skill==Skill.STRONG || expired() || fast.size==1)return fast.first()
        val candidates=fast.take(if(skill==Skill.MASTER) 5 else 9)
        val samples=if(skill==Skill.MASTER) 24 else 90
        val totals=DoubleArray(candidates.size); var done=0
        while(done<samples && !expired()) {
            val unknown=pool.shuffled(random)
            val h=mutableMapOf<Int,List<Int>>()
            var offset=0
            // No cards from the actual authority enter this hypothetical sample.
            for(i in v.counts.indices)if(i!=v.seat) {
                val end=(offset+v.counts[i]).coerceAtMost(unknown.size)
                h[i]=unknown.subList(offset,end);offset=end
            }
            candidates.forEachIndexed{i,m->
                val r=rank(v,m.card)
                val ordered=(1 until v.counts.size).map{(v.seat+it)%v.counts.size}
                val first=ordered.firstOrNull{s->h[s].orEmpty().any{rank(v,it)==r}}
                val gross=(captured(v,m).sumOf{value(v,it)}+value(v,m.card)).toDouble()
                var outcome=score(v,m)
                if(first!=null && !ownTeam(v,first)){
                    outcome-=gross*(if(m.action==HezarAction.DROP) 0.8 else 1.15)
                    if(skill==Skill.SULTAN) {
                        val after=h[first].orEmpty().count{rank(v,it)==r}
                        val recapture=v.hand.any{it!=m.card && rank(v,it)==r}
                        if(recapture && after<=1) outcome+=gross*0.65
                    }
                } else if(first!=null && ownTeam(v,first) && m.action==HezarAction.DROP) outcome+=gross*0.75
                totals[i]+=outcome
            }
            done++
        }
        if(done==0)return fast.first()
        return candidates.indices.maxByOrNull{i->totals[i]/done+strongScore(v,candidates[i],pool)*0.35}?.let{candidates[it]}
    }
}
