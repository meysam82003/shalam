package com.meysam.divanemtiaz

/** The joiner can request actions, never provide the result of a roll or change scores. */
internal object NardRoom {
    const val TOPIC="NARD.1"
    fun seat(g:NardGame)=if(g.turn==0 || g.winner!=0) 1 else g.actor
    fun request(g:NardGame,s:Int,text:String) {
        require(g.rules.mode==NardMode.PAIR && s==seat(g) && text.length<=48)
        val fields=text.split(':')
        require(fields.size==2)
        val rev=fields[0].toInt()
        require(g.revision==rev)
        when(val action=fields[1]) {
            "roll" -> g.roll(rev)
            "offer" -> g.offer(rev)
            "accept","drop" -> g.reply(rev,action=="accept")
            "next" -> g.next(rev)
            else -> g.play(rev,requireNotNull(g.moves.singleOrNull { code(it)==action }))
        }
    }
    fun code(m:NardMove)="p"+(10*m.from+m.die)
    // Each chunk fits one authenticated LocalLink frame. Checkpoint transfer waits for an ACK.
    fun chunk(g:NardGame,from:Int):String {
        val batch=g.segment(from)
        require(batch.isNotEmpty())
        return "state:data:$from:"+batch.joinToString(",")
    }
    fun receive(mirror:NardGame,message:String):NardMove? {
        require(message.startsWith("state:data:") && message.length<=1200 && mirror.rules.mode==NardMode.PAIR)
        val body=message.removePrefix("state:data:")
        var rev=body.substringBefore(':').toInt()
        require(rev==mirror.revision)
        val events=body.substringAfter(':',"").split(',')
        require(events.size<=180)
        var move:NardMove?=null
        for(item in events) {
            val value=item.toInt()
            if(events.size==1 && value>=1000) move=mirror.moves.single { value==1000+10*it.from+it.die }
            mirror.applyHostEvent(rev++,value)
        }
        return move
    }
}
