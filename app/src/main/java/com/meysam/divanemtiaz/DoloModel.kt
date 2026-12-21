package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Owner preset: equal shares of a standard deck; remove lowest ranks except two of clubs.
 * Equal-rank ties use stable suit order (spade, heart, diamond, club). */
internal object DoloDeck {
    const val TWO_CLUBS=39
    fun removed(players:Int):List<Int>{
        require(players in 2..12)
        return (0..51).filter{it!=TWO_CLUBS}.sortedWith(compareBy<Int>{it%13}.thenBy{it/13}).take(52%players)
    }
    fun cards(players:Int)=(0..51).filter{it !in removed(players).toSet()}
    fun size(players:Int)=cards(players).size/players
}
internal data class DoloRoster(
    val names:List<String>,val avatars:List<Int>,val bots:List<Boolean>,
    val rules:DoloRules=DoloRules(),val mode:String="local",val skill:Skill=Skill.NORMAL,
    val dealer:Int=0,
    /** No unconfirmed automatic minimum for the final two seats. */
    val finalTwoMinimum:Int?=null
){
    init{
        require(names.size in 3..12&&avatars.size==names.size&&bots.size==names.size)
        require(names.all{it.isNotBlank()&&it==it.trim()&&it.length<=32&&it.none(Char::isISOControl)}&&names.toSet().size==names.size)
        require(dealer in names.indices&&bots.any{!it}&&mode in listOf("local","practice","network"))
        require(mode!="network"||!bots[0]&&bots.count{!it}>=2)
        require(rules.minUpTo4 in 0..26&&rules.min5to6 in 0..26&&rules.minFrom7 in 0..26)
        require((3..names.size).all{rules.minimumFor(it)<=DoloDeck.size(it)})
        require(finalTwoMinimum==null||finalTwoMinimum in 0..DoloDeck.size(2))
        require(rules.madeMultiplier in 1..10&&rules.failMultiplier in 1..10&&rules.handsPerRound in 0..50)
        require(rules.eliminateEvery in 1..10&&rules.eliminateCount in 1..11&&rules.tieExtraHands in 1..50)
    }
    fun encode()=JSONObject().put("names",JSONArray(names)).put("avatars",JSONArray(avatars))
        .put("bots",JSONArray(bots)).put("rules",GameCodec.encodeDolo(rules)).put("mode",mode).put("skill",skill.name).put("dealer",dealer)
        .apply{finalTwoMinimum?.let{put("finalTwoMinimum",it)}}
    companion object{
        fun decode(j:JSONObject):DoloRoster{
            val a=j.getJSONArray("names");val n=a.length();require(n in 3..12&&j.getJSONArray("avatars").length()==n&&j.getJSONArray("bots").length()==n)
            return DoloRoster(List(n){a.getString(it)},List(n){j.getJSONArray("avatars").getInt(it)},List(n){j.getJSONArray("bots").getBoolean(it)},
                GameCodec.decodeDolo(j.getJSONObject("rules")),j.getString("mode"),Skill.valueOf(j.getString("skill")),j.getInt("dealer"),
                if(j.has("finalTwoMinimum")&&!j.isNull("finalTwoMinimum"))j.getInt("finalTwoMinimum")else null)
        }
    }
}
internal enum class DoloPhase { TRUMP, DECLARE, PLAY, HAND_END, CUT, COMPLETE }
internal data class DoloDigitalTrick(val cards:List<Played>,val winner:Int)
internal data class DoloView(
    val roster:DoloRoster,val seat:Int,val rev:Int,val phase:DoloPhase,val handNumber:Int,
    val dealer:Int,val holder:Int,val turn:Int,val active:List<Int>,val handSize:Int,val removed:List<Int>,
    val minimum:Int,val trump:Int,val bids:List<Int>,val hand:List<Int>,val counts:List<Int>,val legal:List<Int>,
    val trick:List<Played>,val last:DoloDigitalTrick?,val wins:List<Int>,val played:List<DoloDigitalTrick>,
    val totals:List<Int>,val stageTotals:List<Int>,val stageHands:Int,val handsDue:Int,val cut:DoloEliminationCut?,
    val winners:List<Int>,val controllers:List<Boolean>
){
    val needsMinimum get()=minimum<0
    val mayDeclare get()=phase==DoloPhase.DECLARE&&!needsMinimum&&seat in active&&bids[seat]<0
}

/** Separate real-game authority. Old score arithmetic and elimination engine are reused exactly. */
internal class DoloMatch(initialRoster:DoloRoster,val id:String=UUID.randomUUID().toString(),
    firstDeck:List<Int>?=null,private var replayDecks:List<List<Int>>?=null){
    var roster=initialRoster.copy(names=initialRoster.names.toList(),avatars=initialRoster.avatars.toList(),bots=initialRoster.bots.toList())
        private set
    private val n=roster.names.size
    private val cards=List(n){mutableListOf<Int>()}
    private val declarations=MutableList(n){-1}
    private val taken=MutableList(n){0}
    private val current=mutableListOf<Played>()
    private val history=mutableListOf<DoloDigitalTrick>()
    private val orders=mutableListOf<List<Int>>()
    private val journal=mutableListOf<String>()
    private val score=GameSession(1,GameType.DOLO,roster.names.mapIndexed{i,s->Side(s,roster.avatars[i])},rules=GameRules(dolo=roster.rules))
    private val cover=roster.bots.toMutableList()
    var rosterLocked=false;private set
    var phase=DoloPhase.TRUMP;private set
    var rev=0;private set
    var dealer=roster.dealer;private set
    var holder=-1;private set
    var turn=-1;private set
    var trump=-1;private set
    var minimum=-1;private set
    private var dealt=emptyList<Int>()
    private var removedCards=emptyList<Int>()
    val active get()=DoloEngine.state(score).active
    val handNumber get()=orders.size
    val complete get()=phase==DoloPhase.COMPLETE
    val controllers get()=cover.toList()
    val rounds get()=score.rounds.toList()
    val totals get()=List(n){i->rounds.sumOf{it.scores.getOrElse(i){0}}}
    val winners get()=if(complete)active else emptyList()
    val handSize get()=dealt.size/(if(complete)history.first().cards.size else active.size)
    init{require(UUID.fromString(id).toString()==id);begin(firstDeck)}
    private fun nextAfter(seat:Int,a:List<Int> = active):Int{
        require(a.isNotEmpty());return (1..n).map{(seat+it)%n}.first{it in a}
    }
    private fun orderFrom(first:Int,a:List<Int> = active):List<Int>{
        require(first in a);return (0 until n).map{(first+it)%n}.filter{it in a}
    }
    private fun begin(first:List<Int>?=null){
        val a=active;require(a.size>=2)
        if(dealer !in a)dealer=nextAfter(dealer,a)
        val allowed=DoloDeck.cards(a.size)
        val order=if(replayDecks!=null)requireNotNull(replayDecks?.getOrNull(orders.size))else first?.toList()?:allowed.shuffled()
        require(order.size==allowed.size&&order.toSet()==allowed.toSet())
        dealt=allowed;removedCards=DoloDeck.removed(a.size);orders.add(order.toList())
        cards.forEach{it.clear()};declarations.indices.forEach{declarations[it]=-1;taken[it]=0}
        current.clear();history.clear()
        val shuffled=order.toMutableList();val seats=orderFrom(nextAfter(dealer,a),a)
        repeat(allowed.size/a.size){for(seat in seats)cards[seat].add(shuffled.removeAt(shuffled.lastIndex))}
        holder=a.single{DoloDeck.TWO_CLUBS in cards[it]};turn=holder;trump=-1
        minimum=if(a.size==2)roster.finalTwoMinimum?:-1 else roster.rules.minimumFor(a.size)
        phase=DoloPhase.TRUMP;check(conservesCards())
    }
    private fun ready(expected:Int){require(expected==rev&&!complete&&(roster.mode!="network"||rosterLocked))}
    private fun append(kind:String,write:(JSONObject)->Unit={}){
        val e=JSONObject().put("kind",kind);write(e);journal.add(e.toString());rev++
    }
    @Synchronized fun configureLobby(names:List<String>,avatars:List<Int>,bots:List<Boolean>){
        require(roster.mode=="network"&&!rosterLocked&&rev==0&&names.size==n)
        roster=roster.copy(names=names.toList(),avatars=avatars.toList(),bots=bots.toList())
        for(i in 0 until n){cover[i]=bots[i];score.sides[i]=Side(names[i],avatars[i])}
    }
    @Synchronized fun lockRoster(){require(roster.mode=="network");rosterLocked=true}
    @Synchronized fun coverSeat(seat:Int){require(roster.mode=="network"&&rosterLocked&&seat in 1 until n&&!cover[seat]&&!complete)
        cover[seat]=true;append("cover"){it.put("seat",seat)}}
    /** Explicit referee/host decision only. A negative sentinel means the final-two value is unset. */
    @Synchronized fun setMinimum(expected:Int,value:Int){
        ready(expected);require(phase==DoloPhase.TRUMP||phase==DoloPhase.DECLARE&&declarations.all{it<0})
        require(value in 0..handSize);minimum=value;append("min"){it.put("value",value)}
    }
    @Synchronized fun chooseTrump(seat:Int,expected:Int,suit:Int){
        ready(expected);require(phase==DoloPhase.TRUMP&&seat==holder&&suit in 0..3)
        trump=suit;phase=DoloPhase.DECLARE;turn=holder;append("trump"){it.put("seat",seat).put("suit",suit)}
    }
    /** Public declarations are independent; keep minimum or raise it. No aggregate cap. */
    @Synchronized fun declare(seat:Int,expected:Int,number:Int){
        ready(expected);require(phase==DoloPhase.DECLARE&&minimum>=0&&seat in active&&declarations[seat]<0&&number in minimum..handSize)
        declarations[seat]=number;append("declare"){it.put("seat",seat).put("value",number)}
        val next=orderFrom(holder).firstOrNull{declarations[it]<0}
        if(next==null){phase=DoloPhase.PLAY;turn=holder}else turn=next
    }
    private fun legal(seat:Int):List<Int>{
        if(phase!=DoloPhase.PLAY||seat!=turn||seat !in active)return emptyList()
        val lead=current.firstOrNull()?.card?.div(13)?:return cards[seat].toList()
        return cards[seat].filter{it/13==lead}.ifEmpty{cards[seat].toList()}
    }
    @Synchronized fun play(seat:Int,expected:Int,card:Int){
        ready(expected);require(card in legal(seat))
        check(cards[seat].remove(card));current.add(Played(seat,card));append("play"){it.put("seat",seat).put("card",card)}
        val a=active
        if(current.size==a.size){
            val lead=current.first().card/13
            val w=current.maxBy{Tricks.power(it.card,lead,trump)}.seat
            taken[w]++;history.add(DoloDigitalTrick(current.toList(),w));current.clear();turn=w
            if(a.all{cards[it].isEmpty()})finishHand()
        }else turn=nextAfter(seat,a)
        check(conservesCards())
    }
    private fun finishHand(){
        val flags=List(n){i->if(i in active&&taken[i]>=declarations[i])1 else 0}
        // Trick suits are 0..3; the existing referee/GameCodec uses Suit 1..4.
        val row=Round(RoundKind.DOLO_HAND,emptyList(),note="دیجیتال",contractTeam=holder,bid=minimum,
            suit=trump+1,numbers=declarations.toList(),raw=flags,dealerName=roster.names[dealer],dealerTeam=dealer.takeIf{it in 0..1}?:-1)
        score.rounds.add(row.copy(scores=DoloEngine.scoreRound(row,n,roster.rules)))
        turn=-1;phase=if(DoloEngine.state(score).eliminationDue)DoloPhase.CUT else DoloPhase.HAND_END
    }
    @Synchronized fun next(expected:Int){ready(expected);require(phase==DoloPhase.HAND_END);append("next");dealer=nextAfter(dealer);begin()}
    @Synchronized fun extend(expected:Int){
        ready(expected);require(phase==DoloPhase.CUT)
        val cut=DoloEngine.eliminationCut(DoloEngine.state(score),roster.rules);require(cut.tied.isNotEmpty())
        score.rounds.add(Round(RoundKind.DOLO_ELIM,List(n){0},note="تساوی در خط حذف",bid=roster.rules.tieExtraHands,raw=List(n){0}))
        append("extend");dealer=nextAfter(dealer);begin()
    }
    @Synchronized fun eliminate(expected:Int,seats:List<Int>){
        ready(expected);require(phase==DoloPhase.CUT)
        val cut=DoloEngine.eliminationCut(DoloEngine.state(score),roster.rules)
        require(cut.tied.isEmpty()&&seats.distinct().size==seats.size&&seats.toSet()==cut.confirmed.toSet())
        score.rounds.add(Round(RoundKind.DOLO_ELIM,List(n){0},note="حذف",raw=List(n){if(it in seats)1 else 0}))
        append("eliminate"){it.put("seats",JSONArray(seats.sorted()))}
        if(active.size==1){phase=DoloPhase.COMPLETE;turn=-1;score.finished=true}
        else {dealer=nextAfter(dealer);begin()}
    }
    @Synchronized fun view(seat:Int):DoloView{
        require(seat in -1 until n)
        val st=DoloEngine.state(score);val cut=if(phase==DoloPhase.CUT)DoloEngine.eliminationCut(st,roster.rules)else null
        return DoloView(roster,seat,rev,phase,handNumber,dealer,holder,turn,st.active,handSize,removedCards.toList(),
            minimum,trump,declarations.toList(),if(seat<0)emptyList()else cards[seat].toList(),cards.map{it.size},legal(seat),
            current.toList(),history.lastOrNull(),taken.toList(),history.toList(),totals,st.stageTotals,st.handsInStage,st.handsDue,cut,winners,controllers)
    }
    fun conservesCards():Boolean{
        val all=cards.flatten()+current.map{it.card}+history.flatMap{t->t.cards.map{it.card}}
        return all.size==dealt.size&&all.toSet()==dealt.toSet()&&removedCards.none{it in all}
    }
    @Synchronized fun isPrefixOf(other:DoloMatch):Boolean=id==other.id&&
        (roster==other.roster||roster.mode=="network"&&other.roster.mode=="network"&&!rosterLocked&&rev==0&&
            roster.copy(names=other.roster.names,avatars=other.roster.avatars,bots=other.roster.bots)==other.roster)&&
        (!rosterLocked||other.rosterLocked)&&journal.size<=other.journal.size&&journal==other.journal.take(journal.size)&&
        orders.size<=other.orders.size&&orders==other.orders.take(orders.size)
    @Synchronized fun encode():String=JSONObject().put("schema",1).put("id",id).put("roster",roster.encode()).put("locked",rosterLocked)
        .put("orders",JSONArray(orders.map{JSONArray(it)})).put("journal",JSONArray(journal)).toString()
    companion object{
        fun decode(raw:String):DoloMatch{
            require(raw.length<=6_000_000);val j=JSONObject(raw);require(j.getInt("schema")==1)
            val a=j.getJSONArray("orders");val events=j.getJSONArray("journal");require(a.length() in 1..2000&&events.length()<=130000)
            val orders=List(a.length()){i->val o=a.getJSONArray(i);require(o.length() in 2..52);List(o.length()){o.getInt(it)}}
            val m=DoloMatch(DoloRoster.decode(j.getJSONObject("roster")),j.getString("id"),replayDecks=orders)
            if(j.getBoolean("locked"))m.lockRoster()
            repeat(events.length()){i->
                val e=JSONObject(events.getString(i));val rev=m.rev
                when(e.getString("kind")){
                    "min"->m.setMinimum(rev,e.getInt("value"))
                    "trump"->m.chooseTrump(e.getInt("seat"),rev,e.getInt("suit"))
                    "declare"->m.declare(e.getInt("seat"),rev,e.getInt("value"))
                    "play"->m.play(e.getInt("seat"),rev,e.getInt("card"))
                    "next"->m.next(rev)
                    "extend"->m.extend(rev)
                    "eliminate"->{val s=e.getJSONArray("seats");m.eliminate(rev,List(s.length()){s.getInt(it)})}
                    "cover"->m.coverSeat(e.getInt("seat"))
                    else->error("invalid Dolo event")
                }
            }
            require(m.orders==orders&&m.conservesCards());m.replayDone();return m
        }
    }
    private fun replayDone(){replayDecks=null}
}
