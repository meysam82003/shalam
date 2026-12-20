package com.meysam.divanemtiaz
import kotlin.random.Random

/** Paired seats on identical shuffled initial decks; each policy only sees its own legal view. */
internal object HezarBotProbe {
    @JvmStatic fun main(args:Array<String>){
        val games=args.firstOrNull()?.toIntOrNull()?:24
        val skills=Skill.values()
        for(idx in 1 until skills.size){
            val challenger=skills[idx];val opponent=skills[idx-1]
            var wins=0;var ties=0;var total=0;val latency=mutableListOf<Long>()
            for(seed in 0 until games) for(seat in 0..1){
                val r=HezarRoster(listOf("A","B"),listOf(0,1),listOf(false,true),
                    HezarLocalRules(jokers=1,packet=2,target=0,roundLimit=1))
                val m=HezarMatch(r,initialDeck=(0 until 53).shuffled(Random(seed)))
                val rng=List(2){Random(seed*31+it*17+2)}
                while(!m.ended){
                    check(m.shortage==null)
                    val v=m.view(m.turn);val start=System.nanoTime()
                    val move=HezarBot.choose(v,if(m.turn==seat)challenger else opponent,rng[m.turn],1000)!!
                    if(m.turn==seat)latency.add((System.nanoTime()-start)/1000)
                    check(move in v.legal);m.move(v.seat,v.rev,move)
                }
                val diff=m.totals[seat]-m.totals[1-seat];if(diff>0)wins++ else if(diff==0)ties++
                total+=diff
            }
            latency.sort()
            println("$challenger vs $opponent games=${games*2} wins=$wins ties=$ties avgMargin=${total.toDouble()/(games*2)} p95us=${latency[(latency.size*95/100).coerceAtMost(latency.lastIndex)]}")
        }
    }
}
