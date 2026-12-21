package com.meysam.divanemtiaz

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID

/** Separate protocol topic for each Dolo seat; usable by the existing ConnectSession/LocalLink. */
internal fun doloTopic(seat:Int):String {
    require(seat in 1..11)
    return "DOLO1.$seat"
}

/** Offer contains names/rules only. The caller must additionally check the authenticated
 * ConnectSession room binding and obtain the host's approval before disclosing a hand. */
internal data class DoloOffer(val roster:DoloRoster,val seat:Int,val matchId:String,val token:String=UUID.randomUUID().toString()){
    init{
        require(roster.mode=="network"&&seat in 1 until roster.names.size&&!roster.bots[seat])
        require(UUID.fromString(matchId).toString()==matchId&&UUID.fromString(token).toString()==token)
    }
    fun message()="state:dolo-offer:"+JSONObject().put("r",roster.encode()).put("s",seat).put("id",matchId).put("k",token)
        .toString().also{require(("state:dolo-offer:"+it).toByteArray().size<=2048)}
    fun ready()="move:dolo-ready:$token"
    fun verify(authenticatedSeat:Int,raw:String){require(authenticatedSeat==seat&&raw==ready())}
    companion object{
        fun read(raw:String,expectedSeat:Int):DoloOffer{
            require(raw.startsWith("state:dolo-offer:")&&raw.toByteArray().size<=2048)
            val j=JSONObject(raw.removePrefix("state:dolo-offer:"))
            require(j.keys().asSequence().toSet()==setOf("r","s","id","k")&&j.get("s") is Int&&j.getInt("s")==expectedSeat)
            return DoloOffer(DoloRoster.decode(j.getJSONObject("r")),expectedSeat,j.getString("id"),j.getString("k"))
        }
    }
}

/** Deliver only the completed public archive, paced by one acknowledgement per chunk.
 * This is a room payload helper, not a discovery, approval UI or transport implementation. */
internal object DoloResultWire {
    private const val CHUNK=1200
    private const val MAX_BYTES=6_000_000
    private const val MAX_FRAMES=MAX_BYTES/CHUNK
    private const val PREFIX="state:dolo-result:"
    private const val ACK="move:dolo-result-ack:"
    fun frames(m:DoloMatch):List<String>{
        require(m.complete&&m.roster.mode=="network"&&m.rosterLocked)
        val data=DoloResult.from(m).encode().toByteArray(Charsets.UTF_8)
        require(data.size in 1..MAX_BYTES)
        val count=(data.size+CHUNK-1)/CHUNK
        return List(count){i->("$PREFIX$i:$count:"+B64.encode(data.copyOfRange(i*CHUNK,minOf((i+1)*CHUNK,data.size)),true)).also{require(it.toByteArray().size<=2048)}}
    }
    fun ack(index:Int):String{require(index in 0 until MAX_FRAMES);return "$ACK$index"}
    fun ackIndex(raw:String):Int{
        require(raw.startsWith(ACK)&&raw.length<=32)
        val index=raw.removePrefix(ACK).toInt()
        require(raw==ack(index));return index
    }
    class Receiver(private val offer:DoloOffer){
        private var next=0
        private var count=0
        private val data=ByteArrayOutputStream()
        private var result:DoloResult?=null
        fun accept(raw:String,view:DoloView):Pair<Int,DoloResult?>{
            require(view.phase==DoloPhase.COMPLETE&&view.seat==offer.seat&&view.roster==offer.roster)
            require(result==null&&raw.startsWith(PREFIX)&&raw.toByteArray().size<=2048)
            val f=raw.removePrefix(PREFIX).split(':',limit=3);require(f.size==3)
            val index=f[0].toInt();val frames=f[1].toInt()
            require(index==next&&frames in 1..MAX_FRAMES&&index in 0 until frames)
            require(f[0]==index.toString()&&f[1]==frames.toString())
            if(next==0)count=frames else require(count==frames)
            val chunk=B64.decode(f[2])
            require(chunk.size in 1..CHUNK&&B64.encode(chunk,true)==f[2]&&(index==frames-1||chunk.size==CHUNK))
            data.write(chunk);next++
            if(next<count)return index to null
            val r=DoloResult.read(data.toByteArray().toString(Charsets.UTF_8))
            val hands=r.rounds.filter{it.kind==RoundKind.DOLO_HAND};val last=hands.last()
            require(r.id==offer.matchId&&r.roster==offer.roster&&r.rev==view.rev&&r.winners==view.winners&&
                r.controllers==view.controllers&&r.totals==view.totals&&hands.size==view.handNumber)
            require(last.bid==view.minimum&&last.suit==view.trump+1&&last.numbers==view.bids&&
                last.contractTeam==view.holder&&last.dealerName==view.roster.names[view.dealer]&&
                last.raw==view.bids.indices.map{i->if(view.bids[i]>=0&&view.wins[i]>=view.bids[i])1 else 0})
            result=r
            return index to r
        }
    }
}
