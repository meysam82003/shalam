package com.meysam.divanemtiaz

import java.security.SecureRandom

/** Public lottery cards are never reused as the private deal. Seat zero receives the first card. */
internal object FirstAce {
    private val random by lazy { SecureRandom() }
    fun shuffle()=(0..51).toMutableList().also { java.util.Collections.shuffle(it,random) }
    fun turn(deck:List<Int>):List<Int>{
        require(deck.size==52 && deck.toSet()==(0..51).toSet())
        return deck.take(deck.indexOfFirst{it%13==12}+1)
    }
    fun owner(cards:List<Int>,step:Int):Int{
        require(step==1 || step== -1)
        require(cards.size in 1..49 && cards.all{it in 0..51} && cards.distinct().size==cards.size)
        require(cards.indexOfFirst{it%13==12}==cards.lastIndex)
        return (cards.lastIndex*step+52)%4
    }
}
