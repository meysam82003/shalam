package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class DoloModelTest {
    private fun rules()=DoloRules(minUpTo4=0,min5to6=0,minFrom7=0,handsPerRound=1,tieExtraHands=2)
    private fun roster(n:Int=4,r:DoloRules=rules(),mode:String="local",final:Int?=null)=
        DoloRoster(List(n){"p$it"},List(n){10001+it},List(n){it!=0&&mode!="network"},r,mode,finalTwoMinimum=final)
    private fun make(n:Int=4,r:DoloRules=rules(),seed:Int=41,final:Int?=null)=DoloMatch(roster(n,r,final=final),firstDeck=DoloDeck.cards(n).shuffled(Random(seed)))
    private fun fails(block:()->Unit){try{block();fail("invalid move accepted")}catch(_:IllegalArgumentException){}}
    private fun drive(m:DoloMatch,bids:Map<Int,Int> = emptyMap(),suit:Int=0){
        if(m.phase==DoloPhase.TRUMP)m.chooseTrump(m.holder,m.rev,suit)
        if(m.phase==DoloPhase.DECLARE)for(seat in m.active.reversed())m.declare(seat,m.rev,bids[seat]?:m.minimum)
        while(m.phase==DoloPhase.PLAY){val v=m.view(m.turn);m.play(v.seat,v.rev,v.legal.first());assertTrue(m.conservesCards())}
    }
    private fun cutOne(m:DoloMatch):Int{
        val trial=DoloMatch.decode(m.encode());drive(trial)
        val victim=m.active.first{trial.view(-1).wins[it]<m.handSize}
        drive(m,mapOf(victim to m.handSize));assertEquals(DoloPhase.CUT,m.phase);assertEquals(listOf(victim),m.view(-1).cut!!.confirmed)
        m.eliminate(m.rev,listOf(victim));return victim
    }
    @Test fun exactDeckShareAndProtectedTwoForEverySupportedRoster(){
        for(n in 2..12){
            val deck=DoloDeck.cards(n);val gone=DoloDeck.removed(n)
            assertEquals(52%n,gone.size);assertEquals(52/n,DoloDeck.size(n));assertTrue(DoloDeck.TWO_CLUBS in deck)
            assertEquals(52,(deck+gone).toSet().size)
            assertTrue(gone.all{g->deck.filter{it!=DoloDeck.TWO_CLUBS}.all{g%13<=it%13}})
            if(n>=3){val m=make(n);assertEquals(List(n){52/n},m.view(0).counts);assertTrue(DoloDeck.TWO_CLUBS in m.view(m.holder).hand);assertEquals(m.holder,m.turn)}
        }
    }
    @Test fun trumpAndIndependentMinimumDeclarationsAndHolderLead(){
        val m=make(5,DoloRules());val h=m.holder
        fails{m.chooseTrump((h+1)%5,m.rev,3)};fails{m.chooseTrump(h,m.rev,4)};m.chooseTrump(h,m.rev,3)
        assertEquals(2,m.minimum)
        for(s in m.active.reversed()){fails{m.declare(s,m.rev,1)};m.declare(s,m.rev,DoloDeck.size(5))}
        assertEquals(DoloPhase.PLAY,m.phase);assertEquals(h,m.turn)
        val other=m.view(h).legal.first{it!=DoloDeck.TWO_CLUBS};m.play(h,m.rev,other)
        assertEquals((h+1)%5,m.turn);assertEquals(5*DoloDeck.size(5),m.view(0).bids.sum())
    }
    @Test fun followSuitAndHighestTrumpWithActualTricks(){
        val m=make(4);m.chooseTrump(m.holder,m.rev,3);m.active.forEach{m.declare(it,m.rev,0)};var checkedWrong=false
        while(m.phase==DoloPhase.PLAY){val v=m.view(m.turn)
            if(v.trick.isNotEmpty()){
                val lead=v.trick.first().card/13;val matching=v.hand.filter{it/13==lead}
                if(matching.isNotEmpty()){assertEquals(matching,v.legal);val wrong=v.hand.firstOrNull{it/13!=lead};if(wrong!=null){fails{m.play(v.seat,v.rev,wrong)};checkedWrong=true}}
                else assertEquals(v.hand,v.legal)
            }
            val before=m.rev;m.play(v.seat,before,v.legal.first());fails{m.play(v.seat,before,v.legal.first())}
        }
        val end=m.view(0);assertTrue(checkedWrong);assertEquals(DoloDeck.size(4),end.played.size)
        for(trick in end.played){assertEquals(4,trick.cards.size);assertEquals(trick.cards.maxBy{Tricks.power(it.card,trick.cards.first().card/13,3)}.seat,trick.winner)}
        assertEquals(DoloDeck.size(4),end.wins.sum())
    }
    @Test fun atLeastDeclaredScoresAndUniqueCutThroughFinalTwoPlayers(){
        var m=make(4,final=0)
        while(!m.complete){
            val trial=DoloMatch.decode(m.encode());drive(trial);val won=trial.view(0).wins
            val victim=m.active.first{won[it]<m.handSize};val target=m.active.firstOrNull{it!=victim&&won[it]>0}
            val announced=target?.let{(won[it]-1).coerceAtLeast(0)}?:0
            val bids=mutableMapOf(victim to m.handSize);if(target!=null)bids[target]=announced
            drive(m,bids);val row=m.rounds.last();assertEquals(-m.handSize,row.scores[victim]);if(target!=null)assertEquals(announced,row.scores[target])
            assertEquals(DoloPhase.CUT,m.phase);val cut=m.view(-1).cut!!;assertEquals(listOf(victim),cut.confirmed);assertTrue(cut.tied.isEmpty())
            fails{m.eliminate(m.rev,listOf(m.active.first{it!=victim}))}
            val restored=DoloMatch.decode(m.encode());assertEquals(m.view(-1),restored.view(-1));restored.eliminate(restored.rev,listOf(victim));m=restored
        }
        assertEquals(1,m.winners.size);assertEquals(3,m.rounds.count{it.kind==RoundKind.DOLO_ELIM});assertEquals(26,m.handSize)
    }
    @Test fun finalTwoMinimumNeverInventedAndExplicitDecisionSurvivesRestore(){
        val m=make(3);cutOne(m);assertEquals(2,m.active.size);assertEquals(-1,m.minimum);assertTrue(m.view(-1).needsMinimum)
        m.chooseTrump(m.holder,m.rev,2);fails{m.declare(m.holder,m.rev,3)};assertFalse(m.view(m.holder).mayDeclare)
        val restored=DoloMatch.decode(m.encode());assertTrue(restored.view(-1).needsMinimum)
        restored.setMinimum(restored.rev,4);assertEquals(4,restored.minimum);assertTrue(restored.view(restored.holder).mayDeclare)
        restored.declare(restored.holder,restored.rev,4);fails{restored.setMinimum(restored.rev,3)}
        assertEquals(restored.view(-1),DoloMatch.decode(restored.encode()).view(-1))
    }
    @Test fun tiedCutRequiresExtraHandsAndNoSilentElimination(){
        val m=make(3);drive(m);assertEquals(DoloPhase.CUT,m.phase);val cut=m.view(-1).cut!!
        assertEquals(emptyList<Int>(),cut.confirmed);assertEquals(3,cut.tied.size);fails{m.eliminate(m.rev,listOf(0))}
        m.extend(m.rev);assertEquals(3,m.active.size);assertEquals(2,m.view(-1).handsDue);drive(m);assertEquals(DoloPhase.HAND_END,m.phase)
        val restored=DoloMatch.decode(m.encode());restored.next(restored.rev);drive(restored);assertEquals(DoloPhase.CUT,restored.phase);assertEquals(3,restored.view(-1).cut!!.tied.size)
    }
    @Test fun checkpointPrivacyAndNetworkLock(){
        val r=roster(3,mode="network");val m=DoloMatch(r,firstDeck=DoloDeck.cards(3).shuffled(Random(31)))
        fails{m.chooseTrump(m.holder,m.rev,0)};m.lockRoster();val p=m.view(-1);assertTrue(p.hand.isEmpty());assertTrue(p.legal.isEmpty())
        for(s in m.active)assertEquals(DoloDeck.size(3),m.view(s).hand.size)
        m.chooseTrump(m.holder,m.rev,2);m.declare(1,m.rev,0);val copy=DoloMatch.decode(m.encode());assertEquals(m.view(0),copy.view(0));assertEquals(m.view(1),copy.view(1))
        m.declare(0,m.rev,0);assertTrue(copy.isPrefixOf(m));assertFalse(m.isPrefixOf(copy))
    }
    @Test fun existingGameCodecPreservesAllDoloRulesAndPublicRows(){
        val r=DoloRules(2,1,0,2,3,1,1,1,3,true);assertEquals(r,GameCodec.decodeDolo(GameCodec.encodeDolo(r)))
        val m=make(5,r);drive(m,suit=3);assertEquals(Suit.CLUB,m.rounds.last().suit)
        for(row in m.rounds)assertEquals(row,GameCodec.decodeRound(GameCodec.encodeRound(row)))
        assertEquals(m.view(-1),DoloMatch.decode(m.encode()).view(-1))
    }
    @Test fun confirmedEditableMinimumIsLockedAfterFirstDeclaration(){
        for(n in 3..12){val m=make(n,DoloRules());assertEquals(if(n<=4)3 else if(n<=6)2 else 1,m.minimum)
            m.setMinimum(m.rev,1);m.chooseTrump(m.holder,m.rev,0);m.setMinimum(m.rev,2);m.declare(m.active.first(),m.rev,2)
            fails{m.setMinimum(m.rev,3)};fails{m.declare(m.active.first(),m.rev,2)}
        }
    }
}
