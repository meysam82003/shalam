package com.meysam.divanemtiaz

import kotlin.random.Random

/** Fair policies consume only their private seat projection and actually played public cards. */
internal object DoloBot {
    private fun random(v:DoloView)=Random(v.rev*31+v.seat*37+v.hand.hashCode())
    private fun cost(c:Int,trump:Int)=c%13+if(c/13==trump)20 else 0
    fun trump(v:DoloView,skill:Skill):Int {
        require(v.seat==v.holder&&v.phase==DoloPhase.TRUMP&&v.hand.isNotEmpty())
        if(skill==Skill.EASY)return random(v).nextInt(4)
        return (0..3).maxBy { suit->v.hand.filter{it/13==suit}.sumOf{c->3+c%13/3} }
    }
    fun bid(v:DoloView,skill:Skill):Int {
        require(v.mayDeclare&&v.hand.isNotEmpty())
        if(skill==Skill.EASY)return v.minimum
        val estimate=v.hand.sumOf { c->when {c/13==v.trump&&c%13>=8->1.0;c/13==v.trump->0.5;c%13==12->0.8;c%13==11->0.35;else->0.0} }
        return estimate.toInt().coerceIn(v.minimum,v.handSize)
    }
    private fun tactic(legal:List<Int>,trick:List<Played>,trump:Int,needed:Boolean):Int {
        if(!needed)return legal.minBy{cost(it,trump)}
        if(trick.isEmpty())return legal.maxBy{cost(it,trump)}
        val lead=trick.first().card/13
        val best=trick.maxOf{Tricks.power(it.card,lead,trump)}
        return legal.filter{Tricks.power(it,lead,trump)>best}.minByOrNull{cost(it,trump)}?:legal.minBy{cost(it,trump)}
    }
    private fun counted(v:DoloView):Int{
        val need=v.wins[v.seat]<v.bids[v.seat]
        if(need&&v.trick.isEmpty()){
            val gone=v.played.flatMap{t->t.cards.map{it.card}}.toSet()+v.removed
            val top=v.legal.filter{c->(c+1 until (c/13+1)*13).all{it in gone||it in v.hand}}
            if(top.isNotEmpty())return top.maxBy{cost(it,v.trump)}
        }
        return tactic(v.legal,v.trick,v.trump,need)
    }
    /** A sampled hidden assignment respects known void suits and remaining card counts.
     * It never reads the authoritative match or treats a sample as an actual opponent hand. */
    internal fun sample(v:DoloView,rng:Random):List<List<Int>>?{
        require(v.seat in v.active&&v.hand.size==v.counts[v.seat])
        val n=v.roster.names.size;val voids=List(n){mutableSetOf<Int>()}
        val history=v.played.map{it.cards}+listOf(v.trick)
        for(trick in history)if(trick.isNotEmpty()){
            val lead=trick.first().card/13
            for(p in trick.drop(1))if(p.card/13!=lead)voids[p.seat].add(lead)
        }
        val seen=history.flatten().map{it.card}.toSet()+v.removed+v.hand
        val unseen=(0..51).filter{it !in seen};val others=v.active.filter{it!=v.seat}
        if(unseen.size!=others.sumOf{v.counts[it]})return null
        repeat(5){
            val hands=List(n){mutableListOf<Int>()};hands[v.seat].addAll(v.hand)
            val order=unseen.shuffled(rng).sortedBy{c->others.count{s->c/13 !in voids[s]&&v.counts[s]>0}}
            var ok=true
            for(c in order){
                val possible=others.filter{s->c/13 !in voids[s]&&hands[s].size<v.counts[s]}
                if(possible.isEmpty()){ok=false;break}
                val weighted=possible.flatMap{s->List(v.counts[s]-hands[s].size){s}}
                hands[weighted[rng.nextInt(weighted.size)]].add(c)
            }
            if(ok&&hands.indices.all{hands[it].size==v.counts[it]})return hands.map{it.toList()}
        }
        return null
    }
    private fun simulate(v:DoloView,sample:List<List<Int>>,first:Int,horizon:Int):Double{
        val hands=sample.map{it.toMutableList()};val wins=v.wins.toMutableList();val trick=v.trick.toMutableList()
        var seat=v.seat;var move=first
        fun next(s:Int)=(1..v.roster.names.size).map{(s+it)%v.roster.names.size}.first{it in v.active}
        repeat(horizon){
            while(trick.size<v.active.size){
                check(hands[seat].remove(move));trick.add(Played(seat,move))
                if(trick.size==v.active.size)break
                seat=next(seat);val lead=trick.first().card/13
                val legal=hands[seat].filter{it/13==lead}.ifEmpty{hands[seat]}
                move=tactic(legal,trick,v.trump,wins[seat]<v.bids[seat])
            }
            val lead=trick.first().card/13;seat=trick.maxBy{Tricks.power(it.card,lead,v.trump)}.seat;wins[seat]++;trick.clear()
            if(hands[seat].isEmpty())return objective(v,wins)
            move=tactic(hands[seat],emptyList(),v.trump,wins[seat]<v.bids[seat])
        }
        return objective(v,wins)
    }
    private fun objective(v:DoloView,wins:List<Int>):Double{
        fun progress(s:Int):Double{
            val target=v.bids[s];if(target<=0)return 0.0
            val improved=(minOf(wins[s],target)-minOf(v.wins[s],target)).toDouble()
            return improved+if(v.wins[s]<target&&wins[s]>=target)1.0 else 0.0
        }
        return 2.0*progress(v.seat)-v.active.filter{it!=v.seat}.sumOf{progress(it)}/(v.active.size-1)
    }
    fun play(v:DoloView,skill:Skill,budgetMs:Long=55,stop:()->Boolean={false}):Int {
        require(v.seat==v.turn&&v.legal.isNotEmpty()&&v.phase==DoloPhase.PLAY)
        if(v.legal.size==1)return v.legal.first()
        if(skill==Skill.EASY)return v.legal.random(random(v))
        if(skill==Skill.NORMAL)return tactic(v.legal,v.trick,v.trump,v.wins[v.seat]<v.bids[v.seat])
        val base=counted(v);if(skill==Skill.STRONG||budgetMs<=0||stop())return base
        val start=System.currentTimeMillis();val rng=random(v);val max=if(skill==Skill.MASTER)8 else 24
        val horizon=if(skill==Skill.MASTER)1 else 3
        val scores=DoubleArray(v.legal.size);var trials=0
        repeat(max){
            if(stop()||System.currentTimeMillis()-start>=budgetMs)return@repeat
            val sample=sample(v,rng)?:return@repeat
            // Commit only a full paired trial over every candidate (no unequal sample advantage).
            val paired=DoubleArray(v.legal.size)
            for(i in v.legal.indices){if(stop()||System.currentTimeMillis()-start>=budgetMs)return@repeat;paired[i]=simulate(v,sample,v.legal[i],horizon)}
            for(i in paired.indices)scores[i]+=paired[i];trials++
        }
        if(trials==0)return base
        return v.legal.indices.maxWith(compareBy<Int>{scores[it]}.thenBy{if(v.legal[it]==base)1 else 0}.thenBy{-cost(v.legal[it],v.trump)}).let{v.legal[it]}
    }
}
