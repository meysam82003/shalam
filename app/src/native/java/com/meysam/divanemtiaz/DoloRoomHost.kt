package com.meysam.divanemtiaz

/** Host-only room lifecycle. The screen owns authenticated LocalLinks, this class never
 * trusts a guest message to assign a seat or unlock a room. Persist before publishing. */
internal class DoloRoomHost(val match:DoloMatch,private val book:DoloBook,private val now:()->Long={System.nanoTime()/1_000_000L}){
    enum class SeatStatus{INVITING,CONNECTED,OFFERED,READY,APPROVED}
    private val stages=mutableMapOf<Int,SeatStatus>()
    private val offers=mutableMapOf<Int,DoloOffer>()
    private val missingSince=mutableMapOf<Int,Long>()
    var vote:DoloCoverVote?=null;private set
    enum class VoteResult{PENDING,COVERED,DECLINED}
    val humanGuests get()=(1 until match.roster.names.size).filter{!match.controllers[it]}
    val guests get()=humanGuests.filterNot{match.complete&&it in book.deliveredSeats(match)}
    var live=false;private set
    var damaged=false;private set
    val joining get()=stages.entries.firstOrNull{it.value!=SeatStatus.APPROVED}?.key?:-1
    val approved get()=stages.filterValues{it==SeatStatus.APPROVED}.keys.toSet()
    val canStart get()=!live&&!damaged&&vote==null&&joining<0&&guests.all{it in approved}
    init{require(match.roster.mode=="network"&&!match.roster.bots[0]);if(match.rosterLocked)guests.forEach{missingSince[it]=now()}}
    fun status(seat:Int)=stages[seat]
    fun invite(seat:Int){
        require(!live&&!damaged&&vote==null&&seat in guests&&seat !in stages&&joining<0)
        stages[seat]=SeatStatus.INVITING
    }
    fun connected(seat:Int){require(stages[seat]==SeatStatus.INVITING);stages[seat]=SeatStatus.CONNECTED}
    fun offer(seat:Int):DoloOffer{
        require(stages[seat]==SeatStatus.CONNECTED)
        val o=DoloOffer(match.roster,seat,match.id);offers[seat]=o;stages[seat]=SeatStatus.OFFERED;return o
    }
    fun ready(seat:Int,raw:String){
        require(stages[seat]==SeatStatus.OFFERED);requireNotNull(offers[seat]).verify(seat,raw);stages[seat]=SeatStatus.READY
    }
    fun approve(seat:Int){require(stages[seat]==SeatStatus.READY);stages[seat]=SeatStatus.APPROVED;missingSince.remove(seat)}
    fun checkpoint(){
        check(!damaged)
        try{book.save(match)}catch(e:Exception){live=false;damaged=true;throw e}
    }
    fun start(pin:(Int)->Unit){
        require(canStart)
        // Lock and persist first. If pinning fails, no private state is published.
        match.lockRoster();checkpoint()
        guests.forEach(pin)
        live=true
    }
    fun lose(seat:Int){
        stages.remove(seat);offers.remove(seat);vote=null
        if(!match.complete||seat in guests)live=false
        if(match.rosterLocked&&seat in guests)missingSince[seat]=now()
    }
    fun close(){live=false;stages.clear();offers.clear();vote=null}
    fun seconds(seat:Int):Int{
        require(seat in guests)
        val since=missingSince.getOrPut(seat){now()}
        return ((30_000L-(now()-since)).coerceAtLeast(0)+999).div(1000).toInt()
    }
    fun mayCover(seat:Int)=!live&&!damaged&&match.rosterLocked&&!match.complete&&vote==null&&joining<0&&
        seat in guests&&seat !in stages&&guests.filter{it!=seat}.toSet()==approved
    fun proposeCover(seat:Int):DoloCoverVote{
        require(mayCover(seat)&&seconds(seat)==0)
        return DoloCoverVote(seat,approved).also{vote=it}
    }
    fun voteReply(seat:Int,raw:String):VoteResult{
        val v=requireNotNull(vote)
        v.receive(seat,raw);return resolveVote()
    }
    fun resolveVote(cancel:Boolean=false):VoteResult{
        val v=requireNotNull(vote)
        if(cancel||v.rejected){vote=null;return VoteResult.DECLINED}
        if(!v.agreed)return VoteResult.PENDING
        require(!live&&v.validElectorate(approved)&&guests.filter{it!=v.missing}.toSet()==approved)
        match.coverSeat(v.missing);vote=null;missingSince.remove(v.missing);checkpoint()
        return VoteResult.COVERED
    }
    fun guestMove(authenticatedSeat:Int,raw:String):Boolean{
        require(live&&!damaged&&authenticatedSeat in approved)
        val accepted=DoloPacket.accept(match,authenticatedSeat,raw)
        if(accepted)checkpoint()
        return accepted
    }
    fun localMove(rev:Int,move:()->Unit):Boolean{
        if(!live||damaged||match.rev!=rev)return false
        move();checkpoint();return true
    }
    fun state(seat:Int):String{
        require(live&&!damaged&&seat in approved)
        return DoloPacket.state(match,seat)
    }
    fun resultDelivered(seat:Int){
        require(live&&!damaged&&match.complete&&seat in approved&&seat in humanGuests)
        try{book.markNetworkDelivered(match,seat)}catch(e:Exception){live=false;damaged=true;throw e}
    }
    fun resultsDelivered(){
        require(live&&!damaged&&match.complete&&guests.isEmpty())
        try{book.finishNetworkDelivery(match)}catch(e:Exception){live=false;damaged=true;throw e}
    }
}
