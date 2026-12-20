package com.meysam.divanemtiaz

import kotlin.random.Random

/** Private-information-safe opponent policies. Stronger levels reason about an
 * exchangeable unknown deck, and sample plausible rival hands, not the real deal. */
internal object SevenBot {
    private fun rank(c:Int)=SevenMatch.rank(c)
    private fun suit(c:Int)=SevenMatch.faceSuit(c)
    private fun next(v:SevenView,seat:Int,direction:Int=v.direction):Int {
        var i=seat
        do { i=(i+direction+v.counts.size)%v.counts.size } while(v.out[i])
        return i
    }
    private fun target(v:SevenView,m:SevenMove):Int=when(rank(m.card)) {
        6->v.seat
        8->next(v,v.seat,-v.direction)
        12->next(v,next(v,v.seat))
        else->next(v,v.seat)
    }
    private fun base(v:SevenView,m:SevenMove,strong:Boolean):Double {
        if(m.card<0) return if(m.card==-2) -6.0 else -12.0-v.debt
        if(v.hand.size==1) return 10000.0
        val remaining=v.hand.filter { it!=m.card }
        val s=if(m.suit>=0) m.suit else suit(m.card)
        val r=rank(m.card)
        val follow=remaining.count { rank(it)==r || suit(it)==s || rank(it)==9 }
        var value=SevenMatch.points(m.card)*0.45+follow*(if(strong) 2.4 else 0.9)
        value+=when(r) {5->8.0;6->if(follow>0) 10.0 else -2.0;9->if(follow==0) -7.0 else -1.0;12->3.0;else->0.0}
        if(m.target>=0) value+=(8-v.counts[m.target]).coerceAtLeast(0)*0.7
        if(v.hand.size==2 && v.roster.rules.lastCall && !m.call) value-=35.0
        if(strong) {
            val who=target(v,m)
            // A skip in heads-up play has the same tempo as an eight. Plan
            // the actual legal continuation and reserve wildcards when possible.
            if(who==v.seat) {
                value+=if(follow>0) 12.0+follow.coerceAtMost(3)*2.0 else -12.0
                if(remaining.size==1 && follow>0) value+=180.0
            } else {
                if(r==9 && remaining.size>2) value-=4.0
                if(r==8) value+=(v.counts[who]-v.counts[next(v,v.seat)])*1.1
                if(r==5 && v.counts[who]<=2) value+=9.0
                if(r==0 && m.target>=0 && v.counts[m.target]==1) value+=12.0
            }
        }
        return value
    }
    fun choose(v:SevenView,skill:Skill,budgetMs:Long=18L,stop:()->Boolean={false}):SevenMove {
        require(v.legal.isNotEmpty())
        val random=Random(v.rev*151+v.seat*19+v.hand.hashCode())
        if(v.legal.size==1) return v.legal.first()
        if(skill==Skill.EASY) {
            val called=v.legal.filter { m -> m.call || m.copy(call=true) !in v.legal }
            return called.random(random)
        }
        val strong=skill!=Skill.NORMAL
        val candidates=v.legal.sortedByDescending { base(v,it,strong) }
        val best=candidates.first()
        if(skill==Skill.NORMAL || skill==Skill.STRONG || v.hand.size==1 || best.card<0 || budgetMs<=0) return best
        val start=System.currentTimeMillis()
        val limit=if(skill==Skill.SULTAN) 64 else 20
        val pool=(0 until if(v.counts.size>=6) 104 else 52).filterNot { it in v.hand || it in v.recent || it==v.top }
        val top=candidates.filter { it.card>=0 }.take(if(skill==Skill.SULTAN) 16 else 8)
        val scores=DoubleArray(top.size)
        var samples=0
        while(samples<limit && !stop() && System.currentTimeMillis()-start<budgetMs) {
            val unseen=pool.shuffled(random)
            val hands=mutableMapOf<Int,List<Int>>()
            var offset=0
            for(i in v.counts.indices) if(i!=v.seat && !v.out[i]) {
                val end=(offset+v.counts[i]).coerceAtMost(unseen.size)
                hands[i]=unseen.subList(offset,end)
                offset=end
            }
            for((i,m) in top.withIndex()) {
                val r=rank(m.card); val s=if(m.suit>=0) m.suit else suit(m.card)
                val who=target(v,m)
                val enemy=hands[who].orEmpty()
                val remaining=v.hand.filter { it!=m.card }
                val options=if(r==5) enemy.filter { rank(it)==5 && v.roster.rules.stack }
                    else enemy.filter { rank(it)==r || suit(it)==s || rank(it)==9 }
                // Value an opponent being unable to answer or being forced to take a penalty.
                // Extra-turn effects instead value our own legal continuation.
                // Threat estimates are most useful near the opponent's finish.
                // Do not sacrifice a long legal own-suit chain for a noisy
                // early-game estimate drawn from the unknown pool.
                val threat=if(enemy.size<=2) 1.0 else if(enemy.size<=4) 0.45 else 0.16
                var x=if(who==v.seat) 0.0
                    else if(options.isEmpty()) (6.0+if(r==5) (v.debt+2)*1.5 else 0.0)*threat
                    else (-options.size*0.9-(if(enemy.size==1) 45.0 else 0.0))*threat
                if(skill==Skill.SULTAN && who!=v.seat && options.isNotEmpty()) {
                    // Evaluate likely response suits against our own hand; never use future draws.
                    x+=options.minOf { c ->
                        if(rank(c)==9) (0..3).minOf { t->remaining.count { suit(it)==t || rank(it)==9 } }
                        else remaining.count { suit(it)==suit(c) || rank(it)==rank(c) || rank(it)==9 }
                    }*(if(remaining.size<=3) 2.4 else 0.6)
                }
                scores[i]+=x
            }
            samples++
        }
        return if(samples==0) best else top.indices.maxByOrNull { base(v,top[it],true)+scores[it]/samples }?.let { top[it] }?:best
    }
    fun explain(v:SevenView,m:SevenMove):String=when {
        m.card==-1 && v.debt>0 -> "جریمه را بگیر؛ امکان پاسخ بهتر وجود ندارد."
        m.card==-1 -> "ورق هم‌خال، هم‌رتبه یا سرباز مناسب نداریم؛ یک ورق بردار."
        m.card==-2 -> "این نوبت را رد کن."
        v.hand.size==1 -> "آخرین ورق، پایان دور."
        m.call -> "اعلام تک را فراموش نکن."
        rank(m.card)==9 -> "خال را به خالی با ورق‌های بیشتر تغییر بده."
        rank(m.card)==5 -> "با هفت، جریمهٔ ورق ایجاد کن."
        rank(m.card)==6 -> "با هشت، نوبت اضافه بگیر."
        rank(m.card)==12 -> "با آس، نوبت بعدی را رد کن."
        else -> "ورق پرامتیاز یا خالی را انتخاب کن که ادامهٔ بازی را آسان‌تر کند."
    }
}
