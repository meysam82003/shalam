package com.meysam.divanemtiaz

import kotlin.math.abs
import kotlin.random.Random

/** Iterative deepening only returns completed depths. An interrupted search retains a legal move. */
object BoardStrategy {
    fun choose(board:LineBoard, skill:Skill, budgetMs:Long=75, stop:()->Boolean={false}):Int {
        val legal=board.legal()
        require(legal.isNotEmpty())
        if(legal.size==1) return legal.first()
        if(skill==Skill.EASY) return legal.random(Random(board.moves.hashCode()))
        val preferred=board.pick()
        if(skill==Skill.NORMAL || budgetMs<=0 || stop()) return preferred
        val start=System.currentTimeMillis()
        val me=board.turn
        val w=board.kind.width
        val h=board.kind.height
        val limit=when(skill) { Skill.STRONG->2; Skill.MASTER->4; else->if(w==3) 9 else 7 }
        val maxNodes=when(skill) { Skill.STRONG->256; Skill.MASTER->2100; else->13000 }
        var nodes=0
        var aborted=false
        fun score(b:LineBoard):Int {
            var value=0
            for(p in 0 until w*h) {
                val side=b.cell(p)
                if(side==0) continue
                val x=p%w
                val y=p/w
                val sign=if(side==me) 1 else -1
                if(b.kind==BoardKind.FLIP) {
                    val dx=minOf(x,w-1-x)
                    val dy=minOf(y,h-1-y)
                    value+=sign*when {
                        dx+dy==0->180
                        dx<=1 && dy<=1 && b.cell((if(x<w/2) 0 else w-1)+(if(y<h/2) 0 else (h-1)*w))==0-> -36
                        dx*dy==0->14
                        else->1
                    }
                } else value+=sign*(12-abs(2*x-w+1)-abs(2*y-h+1))
            }
            if(b.kind==BoardKind.FLIP) value+=b.legal().size*(if(b.turn==me) 6 else -6)
            return value
        }
        fun search(b:LineBoard, depth:Int, low:Int, high:Int):Int {
            ++nodes
            if(nodes>maxNodes || stop() || System.currentTimeMillis()-start>=budgetMs) { aborted=true; return 0 }
            b.result?.let { return when(it) { me -> 10000+depth; 0->0; else-> -10000-depth } }
            if(depth<=0) return score(b)
            var alpha=low
            var beta=high
            val maximize=b.turn==me
            var best=if(maximize) -20000 else 20000
            for(move in b.legal()) {
                val child=b.copyPosition()
                child.place(child.turn,child.revision,move)
                val value=search(child,depth-1,alpha,beta)
                if(aborted) return 0
                if(maximize) {
                    best=maxOf(best,value); alpha=maxOf(alpha,best)
                } else {
                    best=minOf(best,value); beta=minOf(beta,best)
                }
                if(alpha>=beta) break
            }
            return best
        }
        var reply=preferred
        for(depth in 2..limit) {
            var best= -20000
            var at=reply
            for(move in listOf(reply)+legal.filter { it!=reply }) {
                val child=board.copyPosition()
                child.place(me,child.revision,move)
                val result=search(child,depth-1,best,20000)
                if(aborted) return reply
                if(result>best) { at=move; best=result }
            }
            reply=at
            if(best>=10000) break
        }
        return reply
    }
}
