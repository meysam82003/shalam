package com.meysam.divanemtiaz

import kotlin.random.Random

/** No dice source is exposed to strategy code. Evaluate contact separately from racing. */
object NardStrategy {
    private fun value(p:NardPosition,side:Int):Int {
        if(p.off(side)==15) return 100000*p.multiplier(side)
        val race=p.pip(-side)-p.pip(side)
        var score=4*race+17*(p.off(side)-p.off(-side))+25*(p.bar(-side)-p.bar(side))
        val back=(24 downTo 1).firstOrNull { p.stack(NardPosition.distance(side,it))*side>0 }?:0
        val other=(1..24).firstOrNull { p.stack(NardPosition.distance(side,it))*side<0 }?:25
        if(back<other && p.bar(side)+p.bar(-side)==0) {
            // In a race there are no shots. Penalise wasted pips and gaps instead of rewarding primes.
            val gaps=(1..minOf(back,6)).count { p.stack(NardPosition.distance(side,it))==0 }
            return race*9+6*(p.off(side)-p.off(-side))-back*2-gaps*2
        }
        score-=maxOf(0,back-18)*3
        var run=0
        for(i in 1..24) {
            val n=p.stack(NardPosition.distance(side,i))*side
            if(n>=2) {
                run++
                score+=if(i<=6) 14 else 6
                score+=run*4-(n-4).coerceAtLeast(0)*4
            } else {
                run=0
                if(n==1) {
                    val shots=(1..6).count { d ->
                        val from=i-d
                        if(from==0) p.bar(-side)>0 else from>0 && p.stack(NardPosition.distance(side,from))*side<0
                    }
                    score-=shots*(26-i)
                }
            }
        }
        return score
    }

    internal fun cubeAction(p:NardPosition,s:Int,responding:Boolean,away:Int,cube:Int):Boolean {
        val edge=value(p,s)-value(p,-s)
        return if(responding) away<=cube || edge>=-235 else away>cube && edge>150
    }

    internal val rolls=(1..6).flatMap { a -> (1..a).map { b ->
        (if(a==b) List(4){a} else listOf(a,b)) to (if(a==b) 1 else 2)
    } }

    fun choose(p:NardPosition,s:Int,dice:List<Int>,level:Skill,budget:Long,stop:()->Boolean={false}):NardMove {
        val start=System.nanoTime()
        fun timeout()=stop() || (System.nanoTime()-start)/1000000>=budget
        val moves=p.legal(s,dice)
        require(moves.isNotEmpty())
        if(moves.size==1) return moves.first()
        if(level==Skill.EASY) return moves.random(Random(p.pip(s)*37+p.pip(-s)))
        if(level==Skill.NORMAL) return moves.maxBy { m ->
            val q=p.after(s,m)
            val cover=if(m.to!=0 && p.stack(m.to)==s) 15 else 0
            val leave=if(m.from!=25 && p.stack(m.from)==2*s) 10 else 0
            val hit=if(q.bar(-s)>p.bar(-s)) 8 else 0
            val bear=if(m.to==0) 12 else 0
            cover-leave+hit+bear+m.die
        }
        // Weight the opponent's best single reply for each unordered roll by its actual frequency.
        fun risk(q:NardPosition):Int {
            if(q.off(s)==15) return 0
            val before=value(q,s)
            val danger=IntArray(6) { idx ->
                q.single(-s,idx+1).maxOfOrNull { before-value(q.after(-s,it),s) } ?: 0
            }
            var total=0
            for(a in 0..5) for(b in 0..a) total+=maxOf(danger[a],danger[b])*(if(a==b) 1 else 2)
            return total/36
        }
        fun best(q:NardPosition,left:List<Int>,depth:Int):Int {
            if(depth<=0 || left.isEmpty() || timeout())
                return value(q,s)-if(level==Skill.SULTAN && !timeout()) risk(q) else 0
            val opts=q.legal(s,left)
            if(opts.isEmpty()) return value(q,s)
            var top=Int.MIN_VALUE
            for(o in opts) {
                top=maxOf(top,best(q.after(s,o),left-o.die,depth-1))
                if(timeout()) break
            }
            return top
        }
        var pick=moves.maxBy { value(p.after(s,it),s) }
        if(level==Skill.STRONG) return pick
        for(depth in 1 until dice.size.coerceAtLeast(2)) {
            var top=Int.MIN_VALUE
            var current=pick
            for(m in moves) {
                val score=best(p.after(s,m),dice-m.die,depth)
                if(timeout()) return pick
                if(score>top) { top=score; current=m }
            }
            pick=current
        }
        if(level!=Skill.SULTAN || timeout()) return pick
        // Compare whole-turn plans against the same distribution. Discard incomplete passes.
        fun plan(q:NardPosition,side:Int,left:List<Int>):NardPosition {
            if(left.isEmpty() || timeout() || q.off(side)==15) return q.endTurn()
            val m=q.legal(side,left).maxByOrNull { value(q.after(side,it),side) } ?: return q.endTurn()
            return plan(q.after(side,m),side,left-m.die)
        }
        var high=Double.NEGATIVE_INFINITY
        var candidate=pick
        for(m in moves) {
            val end=plan(p.after(s,m),s,dice-m.die)
            if(end.off(s)==15) return m
            var ev=0.0
            for((reply,weight) in rolls) {
                val response=plan(end,-s,reply)
                if(timeout()) return pick
                ev+=weight*(value(response,s)-value(response,-s))
            }
            if(ev>high) { high=ev; candidate=m }
        }
        return candidate
    }
}
