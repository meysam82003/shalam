package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject

/** Public record only. Neither an unplayed card nor an estimate is part of this type. */
internal data class PublicDeal(
    val number:Int, val trump:Int, val first:Int, val step:Int, val caller:Int, val contract:Int,
    val bids:List<Int>, val points:List<Int>, val tricks:List<WonTrick>, val tally:HokmTally?=null, val manualSweep:Boolean?=null
) {
    val bySeat get() = List(4) { seat -> tricks.count { it.winner==seat } }
    fun encode()=JSONObject().put("round",number).put("trump",trump).put("first",first)
        .put("step",step).put("caller",caller).put("contract",contract)
        .put("bids",JSONArray(bids)).put("points",JSONArray(points))
        .put("played",JSONArray(tricks.flatMap { row -> row.cards.map { it.card } }))
        .apply { tally?.let { put("hokmTricks",it.order) }; manualSweep?.let { put("hokmSweep",it) } }

    companion object {
        fun from(match:TableMatch):PublicDeal {
            val v=match.table.view(0)
            require(v.phase==Phase.END)
            return PublicDeal(match.round,v.trump,v.archive.firstOrNull()?.cards?.first()?.seat ?: match.table.leader,
                v.step,v.caller,v.contract,v.commitments.map { it?:0 },v.points,v.archive,match.tally.takeIf { match.manual && it.winner!=null },match.manualSweep)
        }

        // Derive seats and winners again. Never import a claimed trick count.
        fun read(j:JSONObject,game:TableGame):PublicDeal {
            val first=j.getInt("first")
            val step=j.getInt("step")
            val trump=j.getInt("trump")
            val caller=j.getInt("caller")
            val contract=j.getInt("contract")
            require(first in 0..3 && caller in 0..3 && (step==1 || step== -1))
            val bids=j.pair("bids")
            val points=j.pair("points")
            val raw=j.getJSONArray("played")
            val count=raw.length()
            require(count in 0..52 && count%4==0)
            require(if(count==0) trump in -1..3 else trump in 0..3)
            when(game) {
                TableGame.MENFI -> require(count==52 && trump==0 && bids.all { it in 3..13 })
                TableGame.HOKM -> require(count==0 || count in 28..52)
                TableGame.SHALAM -> require(if(contract==0) count==0 else count==48 && contract in 50..210 &&
                    first==caller && points.all { it in 0..200 } && points.sum() in listOf(165,200))
            }
            val seen=mutableSetOf<Int>()
            val missing=List(4) { mutableSetOf<Int>() }
            var lead=first
            val rows=List(count/4) { row ->
                val cards=List(4) { i ->
                    val id=raw.getInt(4*row+i)
                    require(id in 0..(if(game==TableGame.SHALAM && points.sum()==200) 53 else 51) && seen.add(id))
                    Played((lead+i*step+4)%4,id)
                }
                val suit=Tricks.suit(cards.first().card,trump)
                for(play in cards) {
                    val actual=Tricks.suit(play.card,trump)
                    require(actual !in missing[play.seat])
                    if(actual!=suit) missing[play.seat].add(suit)
                }
                WonTrick.read(cards,trump).also { lead=it.winner }
            }
            if(game==TableGame.HOKM && count>0) {
                val last=rows.last().winner%2
                require(rows.count { it.winner%2==last }==7 && rows.size<=13)
            }
            val tally=if(j.has("hokmTricks")) {
                require(game==TableGame.HOKM && count==0)
                HokmTally(j.getString("hokmTricks")).also { require(it.winner!=null) }
            } else null
            val sweep=if(j.has("hokmSweep")) j.getBoolean("hokmSweep").also {
                require(game==TableGame.HOKM && count==0 && (tally==null || tally.shutout==it))
            } else tally?.shutout
            return PublicDeal(j.getInt("round"),trump,first,step,caller,contract,bids,points,rows,tally,sweep)
        }
    }
}

private fun JSONObject.pair(key:String)=getJSONArray(key).let { a ->
    require(a.length()==2)
    List(2) { a.getInt(it) }
}

internal data class CourtReview(val id:String,val game:TableGame,val names:List<String>,val scores:List<List<Int>>,
    val rounds:List<PublicDeal>,val highWins:Boolean,val at:Long,val mode:ClubMode=ClubMode.LEGACY,val avatars:List<Int> = emptyList()) {
    fun total(n:Int) = List(2) { team -> scores.take(n).sumOf { it[team] } }
    val taken get() = List(4) { seat -> rounds.sumOf { r -> r.tricks.count { it.winner==seat } } }
    fun encode()=JSONObject().put("v",1).put("id",id).put("game",game.name).put("names",JSONArray(names))
        .put("rows",JSONArray(scores.map { JSONArray(it) })).put("rounds",JSONArray(rounds.map { it.encode() }))
        .put("high",highWins).put("at",at).put("mode",mode.name).apply{if(avatars.isNotEmpty())put("portraits",JSONArray(avatars))}
    companion object {
        fun read(j:JSONObject):CourtReview {
            require(j.getInt("v")==1)
            val id=j.getString("id")
            require(id.length in 1..64 && id.all { it.isLetterOrDigit() || it=='-' || it=='_' })
            val game=TableGame.valueOf(j.getString("game"))
            val names=List(4) { j.getJSONArray("names").getString(it) }
            require(names.all { it.isNotBlank() && it.length<=40 })
            val scores=j.getJSONArray("rows")
            require(scores.length() in 1..10000)
            val rows=List(scores.length()) { i ->
                val a=scores.getJSONArray(i)
                require(a.length()==2)
                List(2) { a.getInt(it).also { n -> require(n in -100000..100000) } }
            }
            val deals=j.getJSONArray("rounds")
            require(deals.length() in 1..rows.size)
            val rounds=List(deals.length()) { i ->
                PublicDeal.read(deals.getJSONObject(i),game).also { require(it.number==rows.size-deals.length()+i+1) }
            }
            return CourtReview(id,game,names,rows,rounds,j.getBoolean("high"),j.getLong("at"),
                ClubMode.valueOf(j.optString("mode","LEGACY")),j.optJSONArray("portraits")?.points()?.takeIf{it.size==4}.orEmpty())
        }
    }
}

internal class CourtBook(private val store:KeyValueStore) {
    val ids get()=JSONArray(store.get("court_ids")?:"[]").let { a -> List(a.length()) { a.getString(it) } }
    fun read(id:String)=CourtReview.read(JSONObject(requireNotNull(store.get("court_game_"+id))))
    fun finish(m:TableMatch,at:Long) {
        if(m.practice || !m.complete || store.get("court_game_"+m.id)!=null) return
        val review=m.review(at)
        store.write(mapOf("court_game_"+m.id to review.encode().toString(),
            "court_ids" to JSONArray((listOf(m.id)+ids).distinct()).toString()))
    }
    fun removeSingle(id:String){
        require(!id.startsWith("hk_"))
        store.write(mapOf("court_game_"+id to null,"court_ids" to JSONArray(ids-id).toString()))
    }
    fun backup()=JSONArray().apply { ids.forEach { put(read(it).encode()) } }
    fun merge(data:JSONArray):Map<String,String?> {
        val known=ids.toMutableSet()
        val changes=linkedMapOf<String,String?>()
        repeat(data.length()) {
            val r=CourtReview.read(data.getJSONObject(it))
            if(known.add(r.id)) changes["court_game_"+r.id]=r.encode().toString()
        }
        changes["court_ids"]=JSONArray(known.toList()).toString()
        return changes
    }
}
