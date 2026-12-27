package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** An offer contains the public roster and rules only, never a serialized match.
 * A ready message is valid for one offer on one authenticated seat. */
internal data class ConnectLobby(
    val game:TableGame,val seat:Int,val names:List<String>,val avatars:List<Int>,
    val bots:List<Boolean>,val rules:String,val grace:Int,val token:String
) {
    init {
        require(seat in 1..3 && names.size==4 && avatars.size==4 && bots.size==4 && !bots[0] && !bots[seat])
        require(names.all { it.isNotBlank() && it.length<=40 } && rules.length in 1..300)
        require(grace in graceOptions && UUID.fromString(token).toString()==token)
    }
    fun encode():String = JSONObject().put("game",game.name).put("seat",seat).put("names",JSONArray(names))
        .put("avatars",JSONArray(avatars)).put("bots",JSONArray(bots)).put("rules",rules)
        .put("grace",grace).put("token",token).toString().also { require(it.toByteArray().size<=2036) }
    fun ready()="move:ready:$token"
    fun verify(seat:Int,message:String) { require(this.seat==seat && message==ready()) }

    companion object {
        val graceOptions=listOf(15,30,60,120)
        fun offer(m:TableMatch,seat:Int,grace:Int):ConnectLobby {
            require(m.network)
            val r=m.rules
            val note=when(r.game) {
                TableGame.HOKM -> "هدف ${r.hokmTarget} • کوت ${r.sweep} • پرکوت ${r.reverseSweep}"
                TableGame.MENFI -> "${r.mode.title} • شاید ۱ معادل ${Estimate(r.maybeHalf).label()} • گرد کردن ${r.halfRule.title} • ${r.maxProposals} پیشنهاد • مهلت ${r.timeout} ثانیه • ${r.menfi.hands} دور"+if(r.menfi.hidden)" • جمع پنهان" else ""
                TableGame.SHALAM -> r.shalam.run {
                    (if(joker) "با جوکر" else "بدون جوکر")+" • حداقل $minimum • هدف $target • پخش $packet تایی"+if(positiveOnly) " • بدون منفی" else ""
                }
            }
            val trump=if(r.game==TableGame.MENFI || r.game==TableGame.HOKM && r.fixedSpades) "پیک ثابت" else "انتخاب حکم"
            return ConnectLobby(r.game,seat,m.names,m.avatars,m.controllers,
                "$trump • $note • ربات ${m.skill.title}",grace,UUID.randomUUID().toString())
        }
        fun decode(raw:String,game:TableGame,seat:Int):ConnectLobby {
            require(raw.toByteArray().size<=2036)
            val j=JSONObject(raw)
            require(j.getString("game")==game.name && j.getInt("seat")==seat)
            fun list(key:String)=j.getJSONArray(key).also { require(it.length()==4) }
            val names=list("names")
            val avatars=list("avatars")
            val bots=list("bots")
            return ConnectLobby(game,seat,List(4){names.getString(it)},List(4){avatars.getInt(it)},
                List(4){bots.getBoolean(it)},j.getString("rules"),j.getInt("grace"),j.getString("token"))
        }
        fun waitSeconds(grace:Int,since:Long,now:Long):Int {
            require(grace in graceOptions && now>=since)
            return ((grace*1000L-(now-since)).coerceAtLeast(0)+999).div(1000).toInt()
        }
    }
}

/** Initiation by the host counts as the host vote. All remaining human guests
 * must be present and each must consent to this particular vacancy. */
internal class CoverVote(val missing:Int, eligible:Set<Int>,val token:String=UUID.randomUUID().toString()) {
    private val voters=eligible.toSet()
    private val pending=voters.toMutableSet()
    var rejected=false
        private set
    val agreed get()=!rejected && pending.isEmpty()
    init {
        require(missing in 1..3 && voters.all { it in 1..3 && it!=missing })
        require(UUID.fromString(token).toString()==token)
    }
    fun query()="state:vote:$missing:$token"
    fun reply(accept:Boolean)="move:vote:$token:"+if(accept) "yes" else "no"
    fun receive(seat:Int,msg:String) {
        require(!rejected && seat in pending && (msg==reply(true) || msg==reply(false)))
        pending.remove(seat)
        if(msg==reply(false)) rejected=true
    }
    fun apply(m:TableMatch,connected:Set<Int>) {
        require(agreed && voters==connected && m.network)
        require(connected==(1..3).filter { !m.controllers[it] && it!=missing }.toSet())
        m.cover(missing)
    }
    companion object {
        fun parse(msg:String,seat:Int):CoverVote {
            val p=msg.split(':')
            require(p.size==4 && seat in 1..3)
            return CoverVote(p[2].toInt(),setOf(seat),p[3]).also { require(it.query()==msg) }
        }
    }
}
