package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject

/** The wire format is an allow-list. No deck, kitty, offline save or history of private commands. */
internal class SeatPacket private constructor(
    val seat:Int,val round:Int,val game:TableGame,val names:List<String>,val avatars:List<Int>,
    val bots:List<Boolean>,val totals:List<Int>,val complete:Boolean,val leader:Int,val remaining:Int,
    val maximum:Int,val maxOffers:Int,val maybe:Int,val mode:BidMode,val highWins:Boolean,val view:SeatView,val packet:Int,val announced:List<Estimate?>,val opening:List<Int>,val showResult:Boolean,val showDeal:Boolean,val concealed:Boolean
) {
    private fun plays(cards:List<Played>)=JSONArray(cards.map { it.seat*64+it.card })
    fun encode():String {
        val v=view
        val data=JSONObject().put("seat",seat).put("round",round).put("game",game.name)
            .put("names",JSONArray(names)).put("avatars",JSONArray(avatars)).put("bots",JSONArray(bots))
            .put("totals",JSONArray(totals)).put("end",complete).put("leader",leader).put("time",remaining)
            .put("max",maximum).put("offers",maxOffers).put("maybe",maybe).put("mode",mode.name)
            .put("rev",v.revision).put("turn",v.turn).put("phase",v.phase.name)
            .put("hand",JSONArray(v.hand)).put("legal",JSONArray(v.legal))
            .put("trick",plays(v.trick)).put("last",plays(v.last)).put("counts",JSONArray(v.counts))
            .put("wins",JSONArray(v.wins)).put("trump",v.trump).put("contract",v.contract)
            .put("teams",JSONArray(v.commitments.map { it?:-1 })).put("caller",v.caller).put("step",v.step)
        // Only completed, publicly played tricks travel. No discards, hands or bids are reconstructed.
        data.put("taken",plays(v.archive.flatMap { it.cards })).put("high",highWins)
        data.put("packet",packet)
        if(concealed)data.put("concealed",true)
        if(showDeal)data.put("deal",true)
        if(showResult)data.put("celebrate",true)
        if(opening.isNotEmpty())data.put("opening",JSONArray(opening))
        if(announced.any { it!=null }) {
            require(v.phase in listOf(Phase.PLAY,Phase.END) && v.commitments.none { it==null })
            require(announced.indices.all { (announced[it]==null)==(announced[(it+2)%4]==null) })
            data.put("announced",JSONArray(announced.map { if(it==null) -2 else if(it.uncertain) -1 else it.halves }))
        }
        v.scores?.let { data.put("result",JSONArray(it)) }
        v.bid?.let { a ->
            require(v.phase in listOf(Phase.ESTIMATE,Phase.AGREE) && seat%2==a.firstSeat%2 && seat%2==v.turn%2)
            fun half(e:Estimate?)=when { e==null -> -2; e.uncertain -> -1; else -> e.halves }
            data.put("pair",JSONArray(listOf(half(a.first),half(a.second),a.proposal?:-1,
                a.halfRule.ordinal,a.firstSeat,a.edits,a.proposals)))
        }
        return data.toString().also { require(it.toByteArray().size<=2042) }
    }
    fun command(n:Int,edit:Boolean=false,announce:Boolean=false):String {
        val action=when { edit -> "edit"; announce -> "declare"; else -> "play" }
        return "move:$round:${view.revision}:$action:$n"
    }
    companion object {
        fun forSeat(m:TableMatch,seat:Int,opening:Boolean=true):SeatPacket {
            require(!m.manual && !m.controllers[seat])
            val r=m.rules
            return SeatPacket(seat,m.round,r.game,m.names,m.avatars,m.controllers,if(m.concealed)listOf(0,0) else m.totals,m.complete,
                m.table.leader,m.remaining,r.shalam.maximum,r.maxProposals,r.maybeHalf,r.mode,m.highWins,m.table.view(seat),
                r.shalam.packet,m.announcements(),if(opening && m.round==1 && m.table.revision==0)m.opening else emptyList(),
                r.game==TableGame.MENFI && !m.concealed && m.table.view(seat).phase==Phase.END,
                opening && r.game==TableGame.MENFI && m.table.revision==0,m.concealed)
        }
        fun decode(raw:String,game:TableGame,seat:Int):SeatPacket {
            require(raw.toByteArray().size<=2042 && seat in 0..3)
            val j=JSONObject(raw)
            require(j.getString("game")==game.name && j.getInt("seat")==seat)
            fun nums(key:String,count:IntRange):List<Int> {
                val a=j.getJSONArray(key)
                require(a.length() in count)
                return List(a.length()) { a.getInt(it) }
            }
            fun plays(key:String,max:Int=4)=nums(key,0..max).map {
                require(it in 0..245 && it%64 in 0..53)
                Played(it/64,it%64)
            }
            val turn=j.getInt("turn")
            val maybe=j.getInt("maybe")
            val phase=Phase.valueOf(j.getString("phase"))
            val privateBid=if(!j.has("pair")) null else {
                val a=nums("pair",7..7)
                require(seat%2==turn%2 && a[4] in 0..3 && a[4]%2==seat%2 && phase in listOf(Phase.ESTIMATE,Phase.AGREE))
                fun est(n:Int)=if(n== -1) Estimate(maybe,true) else Estimate(n)
                Negotiation(est(a[0]),a[1].takeIf { it!= -2 }?.let { est(it) },a[2].takeIf { it>=0 },
                    HalfRule.values()[a[3]],a[4],a[5],a[6])
            }
            val taken=plays("taken",52)
            require(taken.size%4==0 && taken.map { it.card }.distinct().size==taken.size)
            val archive=taken.chunked(4).map { WonTrick.read(it,j.getInt("trump")) }
            val v=SeatView(j.getInt("rev"),turn,phase,nums("hand",0..16),nums("legal",0..40),
                plays("trick"),plays("last"),nums("counts",4..4),nums("wins",2..2),
                j.getInt("trump"),j.getInt("contract"),privateBid,nums("teams",2..2).map { it.takeIf { x -> x>=0 } },
                j.getInt("caller"),emptyList(),if(phase==Phase.END) nums("result",2..2) else null,
                step=j.getInt("step"),archive=archive)
            require(v.wins==List(2) { t -> archive.count { it.winner%2==t } })
            require(taken.none { it.card in v.hand } && v.last==archive.lastOrNull()?.cards.orEmpty())
            require(v.hand.distinct().size==v.hand.size && v.hand.all { it in 0..53 })
            require(turn in 0..3 && (turn==seat || v.legal.isEmpty()) && v.trump in -1..3)
            if(phase==Phase.TRUMP) require(v.legal.all { it in 0..3 })
            if(phase==Phase.ESTIMATE) require(v.legal.all { it in -1..26 })
            if(phase==Phase.PICKUP) require(game==TableGame.SHALAM && v.counts.all { it==12 } &&
                (turn!=seat || v.legal==listOf(TAKE_KITTY)))
            val bots=List(4){ j.getJSONArray("bots").getBoolean(it) }
            val packet=j.optInt("packet",1)
            require(packet in listOf(1,4,6,12))
            val announced=if(!j.has("announced")) List(4){null} else {
                require(game==TableGame.MENFI && phase in listOf(Phase.PLAY,Phase.END) && v.commitments.none { it==null })
                val numbers=nums("announced",4..4)
                require(numbers.indices.all { (numbers[it]== -2)==(numbers[(it+2)%4]== -2) })
                numbers.map { n ->
                    when(n) { -2 -> null; -1 -> Estimate(maybe,true); else -> Estimate(n) }
                }
            }
            val names=List(4) { j.getJSONArray("names").getString(it).take(40) }
            return SeatPacket(seat,j.getInt("round"),game,names,nums("avatars",4..4),
                bots,nums("totals",2..2),j.getBoolean("end"),
                j.getInt("leader"),j.getInt("time"),j.getInt("max"),j.getInt("offers"),maybe,
                BidMode.valueOf(j.getString("mode")),j.getBoolean("high"),v,packet,announced,
                if(j.has("opening"))nums("opening",1..49).also{ require(game==TableGame.HOKM && v.revision==0 &&
                    j.getInt("round")==1 && FirstAce.owner(it,v.step)==j.getInt("leader")) } else emptyList(),
                game==TableGame.MENFI && v.phase==Phase.END && v.commitments.none{it==null} && j.optBoolean("celebrate",false),j.optBoolean("deal",false),j.optBoolean("concealed",false))
        }

        /** Only the authenticated socket assigns a seat. Never accept a seat number from a command. */
        fun accept(m:TableMatch,seat:Int,command:String):Boolean {
            require(!m.manual && seat in 0..3 && !m.controllers[seat] && command.length<=64)
            val fields=command.split(':')
            require(fields.size==5 && fields.first()=="move")
            val rev=fields[2].toInt()
            if(fields[1].toInt()!=m.round || rev!=m.table.revision) return false
            require(seat==m.table.turn)
            val value=fields[4].toInt()
            when(fields[3]) {
                "play" -> m.move(seat,rev,value)
                "declare" -> m.move(seat,rev,value,true)
                "edit" -> {
                    val v=m.table.view(seat)
                    require(v.phase==Phase.AGREE && requireNotNull(v.bid).proposals<m.rules.maxProposals)
                    // A guest may only send choices offered by the current rules. In particular
                    // a separate numeric 0.5 is reserved for old saves, not a second live entry.
                    val other=requireNotNull(requireNotNull(v.bid).teammate(seat))
                    require(value in estimateChoices(26-other.halves,m.rules.maybeHalf))
                    m.revise(seat,rev,value)
                }
                else -> error("command")
            }
            return true
        }
    }
}
