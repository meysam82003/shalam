package com.meysam.divanemtiaz

import java.io.ByteArrayOutputStream

/** A public, validated result only. Chunked acknowledgements keep even long
 * leagues within the same encrypted transport's frame and queue limits. */
internal object HezarResultWire {
    const val CHUNK=1200
    const val MAX_FRAMES=320
    fun frames(m:HezarMatch):List<String> {
        require(m.complete && m.roster.mode=="network")
        val bytes=HezarResult.from(m).encode().toByteArray(Charsets.UTF_8)
        val count=(bytes.size+CHUNK-1)/CHUNK
        require(count in 1..MAX_FRAMES)
        return List(count){i ->
            HezarPacket.size("state:result:"+i+":"+count+":"+B64.encode(bytes.copyOfRange(i*CHUNK,minOf(bytes.size,(i+1)*CHUNK)),true))
        }
    }
    fun ack(index:Int)="move:result_ack:"+index
    fun ackIndex(raw:String):Int {
        require(raw.startsWith("move:result_ack:") && raw.length<=32)
        val n=raw.removePrefix("move:result_ack:").toInt()
        require(n in 0 until MAX_FRAMES && raw==ack(n))
        return n
    }
    class Receiver(private val offer:HezarOffer) {
        private var next=0
        private var count=0
        private var content=ByteArrayOutputStream()
        fun accept(raw:String,state:HezarSeatState):Pair<Int,HezarResult?> {
            val v=state.view
            require(v.complete && v.ended && v.seat==offer.seat && v.roster==offer.roster)
            require(raw.startsWith("state:result:"))
            val f=HezarPacket.size(raw).split(':',limit=5)
            require(f.size==5)
            val index=f[2].toInt();val frames=f[3].toInt()
            require(frames in 1..MAX_FRAMES && index in 0 until frames)
            val data=B64.decode(f[4])
            require(data.size in 1..CHUNK && B64.encode(data,true)==f[4] && (index==frames-1 || data.size==CHUNK))
            if(index==0) { next=0;count=frames;content=ByteArrayOutputStream() }
            require(index==next && count==frames)
            content.write(data)
            next++
            if(next<count) return index to null
            val result=HezarResult.read(content.toByteArray().toString(Charsets.UTF_8))
            require(result.id==offer.matchId && result.roster==offer.roster && result.rev==v.rev &&
                result.ledger.size==v.round && result.totals==v.totals &&
                result.winners==v.winners && result.ledger.lastOrNull()==v.ledger.lastOrNull() && result.controllers==state.controllers)
            return index to result
        }
    }
}
