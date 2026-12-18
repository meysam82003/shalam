package com.meysam.divanemtiaz

import kotlin.random.Random

enum class Skill(val title:String, val key:String, val premium:Boolean=false) {
    EASY("آسان","ai.easy"), NORMAL("معمولی","ai.normal"), STRONG("حرفه‌ای","ai.strong"),
    MASTER("استاد","ai.master",true), SULTAN("سلطان دیوان","ai.sultan",true)
}

/** This player receives a seat observation. Only played cards, a known deck composition,
 * and the player's own hand are used in samples. Losing the lead suit is public information. */
object SeatStrategy {
    fun voids(v:SeatView):List<Set<Int>> {
        val missing=List(4){mutableSetOf<Int>()}
        var lead=-1
        v.exposed.forEachIndexed { i,p ->
            val suit=Tricks.suit(p.card,v.trump)
            if(i%4==0) lead=suit else if(lead!=suit) missing[p.seat].add(lead)
        }
        return missing
    }

    private fun strength(c:Int) = if(c>=52) c-39 else c%13
    private fun winner(cards:List<Played>, trump:Int):Played {
        val lead=Tricks.suit(cards.first().card,trump)
        return cards.maxBy { Tricks.power(it.card,lead,trump) }
    }
    private fun tactic(hand:List<Int>,pile:List<Played>,turn:Int,trump:Int):Int {
        fun cost(c:Int)=strength(c)+if(Tricks.suit(c,trump)==trump) 16 else 0
        if(pile.isEmpty()) return hand.filter { strength(it)>=12 }.minByOrNull(::cost) ?: hand.minBy(::cost)
        val lead=Tricks.suit(pile.first().card,trump)
        val valid=hand.filter { Tricks.suit(it,trump)==lead }.ifEmpty { hand }
        val best=winner(pile,trump)
        if(best.seat%2!=turn%2) {
            val power=Tricks.power(best.card,lead,trump)
            valid.filter { Tricks.power(it,lead,trump)>power }.minByOrNull(::cost)?.let { return it }
        }
        return valid.minBy(::cost)
    }
    /** Cash the highest live rank first. Only the leading cards of completed tricks
     * are suit requests. A forced follow or a discard by our partner is not a request. */
    internal fun opening(v:SeatView):Int? {
        if(v.phase!=Phase.PLAY || v.trick.isNotEmpty()) return null
        val out=v.exposed.mapTo(mutableSetOf()) { it.card }
        val absent=voids(v)
        val opponents=listOf((v.turn+1)%4,(v.turn+3)%4)
        val partner=(v.turn+2)%4
        fun suit(id:Int)=Tricks.suit(id,v.trump)
        val hasTrumpOutstanding=v.deckIds.any { suit(it)==v.trump && it !in v.hand && it !in out }
        fun vulnerable(s:Int)=s!=v.trump && hasTrumpOutstanding &&
            opponents.any { s in absent[it] && v.trump !in absent[it] }
        val requested=v.archive.asReversed().firstNotNullOfOrNull { row ->
            val start=row.cards.first()
            val s=suit(start.card)
            s.takeIf { start.seat==partner && v.legal.any { suit(it)==s } && !vulnerable(s) }
        }
        val tops=v.legal.filter { card ->
            val s=suit(card)
            !vulnerable(s) && v.deckIds.none { it !in out && suit(it)==s && strength(it)>strength(card) }
        }
        return tops.maxByOrNull { (if(suit(it)==requested) 100 else 0)+strength(it) }
            ?: v.legal.filter { suit(it)==requested }.minByOrNull { strength(it) }
    }
    fun choose(v:SeatView, skill:Skill, budgetMs:Long=55, stop:()->Boolean={false}):Int {
        require(v.legal.isNotEmpty())
        if(v.legal.size==1) return v.legal.first()
        val random=Random(197*v.revision+v.turn*103+v.hand.hashCode())
        if(skill!=Skill.EASY) opening(v)?.let { return it }
        if(skill==Skill.NORMAL) return TableBot.choose(v)
        if(skill==Skill.EASY) return when(v.phase) {
            Phase.PLAY,Phase.TRUMP,Phase.DISCARD -> v.legal.random(random)
            Phase.AUCTION -> if(random.nextBoolean()) 0 else v.legal[1]
            else -> TableBot.choose(v)
        }
        if(v.phase==Phase.DISCARD) return v.legal.minBy { strength(it)+Tricks.points(it) }
        if(v.phase==Phase.AUCTION) {
            val controls=v.hand.sumOf { (strength(it)-9).coerceAtLeast(0) }
            val length=(0..3).maxOf { s -> v.hand.count { it/13==s } }
            val value=(if(53 in v.deckIds) 85 else 65)+controls*4+length*4
            return v.legal.firstOrNull { it in 1..value } ?: 0
        }
        if(v.phase!=Phase.PLAY) return TableBot.choose(v)
        val unknown=v.deckIds.filterNot { c -> c in v.hand || v.exposed.any { it.card==c } }
        val base=if(v.trick.isEmpty()) v.legal.minBy {
            strength(it)+if(Tricks.suit(it,v.trump)==v.trump) 16 else 0
        } else tactic(v.legal,v.trick,v.turn,v.trump)
        if(skill==Skill.STRONG || budgetMs<=0) return base
        val start=System.currentTimeMillis()
        val absent=voids(v)
        val sums=IntArray(v.legal.size)
        var done=0
        val rounds=if(skill==Skill.MASTER) 24 else 84
        val depth=if(skill==Skill.MASTER) 1 else 3
        val seats=(0..3).filter { it!=v.turn }.sortedByDescending { absent[it].size }
        // The four unknown discards in Shalam may remain in the pool.
        trials@ for(attempt in 0 until rounds) {
            if(stop() || System.currentTimeMillis()-start>=budgetMs) break
            val pool=unknown.shuffled(random).toMutableList()
            val deal=List(4){mutableListOf<Int>()}
            deal[v.turn].addAll(v.hand)
            for(seat in seats) for(index in 0 until v.counts[seat]) {
                val at=pool.indexOfFirst { Tricks.suit(it,v.trump) !in absent[seat] }
                if(at<0) continue@trials
                deal[seat].add(pool.removeAt(at))
            }
            // Common random numbers: score every candidate against exactly the same deal.
            val scores=IntArray(v.legal.size)
            for((i,c) in v.legal.withIndex()) {
                if(stop() || System.currentTimeMillis()-start>=budgetMs) break@trials
                val hands=deal.map { it.toMutableList() }
                val pile=v.trick.toMutableList()
                var turn=v.turn
                var n=0
                var first=true
                while(n<depth && hands[turn].isNotEmpty()) {
                    val choice=if(first) c else tactic(hands[turn],pile,turn,v.trump)
                    first=false
                    hands[turn].remove(choice)
                    pile.add(Played(turn,choice))
                    if(pile.size<4) turn=(turn+v.step+4)%4 else {
                        turn=winner(pile,v.trump).seat
                        val points=if(v.contract>0) 5+pile.sumOf { Tricks.points(it.card) } else 10
                        scores[i]+= (if(turn%2==v.turn%2) 1 else -1)*points*(4-n)
                        pile.clear()
                        n++
                    }
                }
            }
            for(i in scores.indices) sums[i]+=scores[i]
            done++
        }
        if(done==0) return base
        return v.legal[sums.indices.maxBy { sums[it]*32 - strength(v.legal[it]) + if(v.legal[it]==base) 18 else 0 }]
    }
}
