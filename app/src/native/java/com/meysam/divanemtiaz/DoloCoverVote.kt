package com.meysam.divanemtiaz

import java.util.UUID

/** Host proposal counts as host consent. Everyone else still playing as a human must
 * consent to this specific vacancy; the token is never reused on a later proposal. */
internal class DoloCoverVote(val missing:Int,eligible:Set<Int>,val token:String=UUID.randomUUID().toString()){
    private val voters=eligible.toSet()
    private val pending=voters.toMutableSet()
    var rejected=false;private set
    val agreed get()=!rejected&&pending.isEmpty()
    init{require(missing in 1..11&&voters.all{it in 1..11&&it!=missing}&&UUID.fromString(token).toString()==token)}
    fun query()="state:dolo-vote:$missing:$token"
    fun reply(yes:Boolean)="move:dolo-vote:$token:"+if(yes)"yes"else "no"
    fun receive(seat:Int,raw:String){
        require(!rejected&&seat in pending&&(raw==reply(true)||raw==reply(false)))
        pending.remove(seat);if(raw==reply(false))rejected=true
    }
    fun validElectorate(approved:Set<Int>)=approved==voters
    companion object{
        fun read(raw:String,seat:Int,n:Int):DoloCoverVote{
            val f=raw.split(':');require(f.size==4&&seat in 1 until n&&n in 3..12)
            val missing=f[2].toInt();require(missing in 1 until n)
            return DoloCoverVote(missing,setOf(seat),f[3]).also{require(it.query()==raw)}
        }
    }
}
